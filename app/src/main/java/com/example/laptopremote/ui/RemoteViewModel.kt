package com.example.laptopremote.ui

import android.content.Context
import android.content.Intent
import androidx.activity.result.ActivityResult
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.laptopremote.Protocol
import com.example.laptopremote.data.ConnectionState
import com.example.laptopremote.data.FirebaseRepository
import com.example.laptopremote.data.LaptopDevice
import com.example.laptopremote.webrtc.WebRtcClient
import com.google.android.gms.auth.api.signin.*
import com.google.android.gms.common.api.ApiException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack

data class RemoteUiState(
    val signedIn: Boolean = FirebaseAuth.getInstance().currentUser != null,
    val busy: Boolean = false,
    val error: String? = null,
    val devices: List<LaptopDevice> = emptyList(),
    val activeDevice: LaptopDevice? = null,
    val connection: ConnectionState = ConnectionState.IDLE,
    val status: String = "",
    val quality: String = "medium",
    val keepAwake: Boolean = false,
    val renderer: SurfaceViewRenderer? = null
)

class RemoteViewModel(private val appContext: Context) : ViewModel() {
    private val repo = FirebaseRepository()
    private val auth = FirebaseAuth.getInstance()
    private val _ui = MutableStateFlow(RemoteUiState())
    val ui = _ui.asStateFlow()
    private var webRtc: WebRtcClient? = null
    private var sessionId: String? = null
    private var googleClient: GoogleSignInClient? = null

    fun googleSignInIntent(): Intent {
        val options = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestIdToken(appContext.getString(com.example.laptopremote.R.string.default_web_client_id))
            .requestEmail().build()
        googleClient = GoogleSignIn.getClient(appContext, options)
        return googleClient!!.signInIntent
    }

    fun signIn() {
        _ui.value = _ui.value.copy(error = "Use the Google sign-in button flow from the Activity. If it does not open, check google-services.json and OAuth configuration.")
    }

    fun onSignInResult(result: ActivityResult) {\n        viewModelScope.launch { completeSignIn(result) }\n    }\n\n    private suspend fun completeSignIn(result: ActivityResult) {
        try {
            val task = GoogleSignIn.getSignedInAccountFromIntent(result.data)
            val account = task.getResult(ApiException::class.java)
            val credential = GoogleAuthProvider.getCredential(account.idToken, null)
            auth.signInWithCredential(credential).await()
            _ui.value = _ui.value.copy(signedIn = true, error = null)
            refreshDevices()
        } catch (e: Exception) { _ui.value = _ui.value.copy(error = "Google sign-in failed: ${e.message}") }
    }

    fun signOut() {
        disconnect()
        auth.signOut()
        googleClient?.signOut()
        _ui.value = RemoteUiState(signedIn = false)
    }

    fun refreshDevices() {
        if (auth.currentUser == null) {
            _ui.value = _ui.value.copy(signedIn = false)
            return
        }
        viewModelScope.launch {
            _ui.value = _ui.value.copy(busy = true, error = null)
            try { _ui.value = _ui.value.copy(devices = repo.listDevices(), busy = false, signedIn = true) }
            catch (e: Exception) { _ui.value = _ui.value.copy(busy = false, error = "Could not load laptops: ${e.message}") }
        }
    }

    fun pairAndConnect(pin: String) {
        viewModelScope.launch {
            _ui.value = _ui.value.copy(busy = true, error = null)
            try { connect(repo.pairWithPin(pin)) }
            catch (e: Exception) { _ui.value = _ui.value.copy(error = e.message, busy = false) }
        }
    }

    fun connect(device: LaptopDevice) {
        viewModelScope.launch {
            _ui.value = _ui.value.copy(busy = true, error = null, activeDevice = device, connection = ConnectionState.CONNECTING)
            try {
                val id = repo.createRequest(device)
                sessionId = id
                val rtc = WebRtcClient(appContext, repo, viewModelScope,
                    onVideoTrack = { track -> attachTrack(track) },
                    onState = { message ->
                        val connected = message.equals("Connected", true)
                        _ui.value = _ui.value.copy(
                            status = message,
                            connection = when {
                                connected -> ConnectionState.CONNECTED
                                message.contains("failed", true) -> ConnectionState.FAILED
                                message.equals("Disconnected", true) -> ConnectionState.DISCONNECTED
                                else -> ConnectionState.CONNECTING
                            },
                            error = if (message.contains("failed", true) || message.contains("not open", true)) message else null
                        )
                    },
                    onScreenInfo = { _, _ -> })
                webRtc = rtc
                rtc.connect(id)
                _ui.value = _ui.value.copy(busy = false)
            } catch (e: Exception) {
                _ui.value = _ui.value.copy(busy = false, connection = ConnectionState.FAILED, error = "Connection failed: ${e.message}")
            }
        }
    }

    private fun attachTrack(track: VideoTrack) {
        val renderer = SurfaceViewRenderer(appContext)
        val egl = org.webrtc.EglBase.create()
        renderer.init(egl.eglBaseContext, null)
        renderer.setEnableHardwareScaler(true)
        track.addSink(renderer)
        _ui.value = _ui.value.copy(renderer = renderer)
    }

    fun disconnect() {
        val id = sessionId
        webRtc?.close()
        webRtc = null
        sessionId = null
        if (id != null) viewModelScope.launch(Dispatchers.IO) { runCatching { repo.endSession(id) } }
        _ui.value = _ui.value.copy(connection = ConnectionState.DISCONNECTED, renderer = null, activeDevice = null)
    }

    fun mouseMove(dx: Float, dy: Float) = webRtc?.send(Protocol.mouseMove(dx, dy))
    fun mouseAbs(x: Float, y: Float) = webRtc?.send(Protocol.mouseAbs(x, y))
    fun click(button: String) = webRtc?.send(Protocol.click(button))
    fun scroll(dx: Int, dy: Int) = webRtc?.send(Protocol.scroll(dx, dy))
    fun key(code: String, action: String) = webRtc?.send(Protocol.key(code, action))
    fun sendText(value: String) = webRtc?.send(Protocol.text(value))
    fun system(command: String) = webRtc?.send(Protocol.system(command))
    fun setQuality(value: String) {
        _ui.value = _ui.value.copy(quality = value)
        webRtc?.send(Protocol.settings(value))
    }
    fun setKeepAwake(value: Boolean) { _ui.value = _ui.value.copy(keepAwake = value) }

    override fun onCleared() { webRtc?.close(); super.onCleared() }
}

class RemoteViewModelFactory(private val context: Context) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = RemoteViewModel(context) as T
}
