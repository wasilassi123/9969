package com.example.laptopremote.webrtc

import android.content.Context
import android.util.Log
import com.example.laptopremote.Protocol
import com.example.laptopremote.data.FirebaseRepository
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.webrtc.*

/** Phone-side WebRTC peer: phone publishes offer, host publishes answer. */
class WebRtcClient(
    context: Context,
    private val repository: FirebaseRepository,
    private val scope: CoroutineScope,
    private val onVideoTrack: (VideoTrack) -> Unit,
    private val onState: (String) -> Unit,
    private val onScreenInfo: (Int, Int) -> Unit
) {
    private val appContext = context.applicationContext
    private val egl = EglBase.create()
    private val factory: PeerConnectionFactory
    private var peer: PeerConnection? = null
    private var control: DataChannel? = null
    private var sessionId: String? = null
    private var sessionListener: ListenerRegistration? = null
    private var hostListener: ListenerRegistration? = null
    private val seenCandidates = mutableSetOf<String>()

    init {
        PeerConnectionFactory.initialize(
            PeerConnectionFactory.InitializationOptions.builder(appContext).createInitializationOptions()
        )
        factory = PeerConnectionFactory.builder()
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(egl.eglBaseContext, true, true))
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(egl.eglBaseContext))
            .createPeerConnectionFactory()
    }

    fun connect(id: String) {
        sessionId = id
        onState("Connecting")
        val config = PeerConnection.RTCConfiguration(listOf(
            PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer()
        )).apply { sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN }

        peer = factory.createPeerConnection(config, object : PeerConnection.Observer {
            override fun onSignalingChange(state: PeerConnection.SignalingState) {}
            override fun onIceConnectionChange(state: PeerConnection.IceConnectionState) {
                when (state) {
                    PeerConnection.IceConnectionState.CONNECTED,
                    PeerConnection.IceConnectionState.COMPLETED -> onState("Connected")
                    PeerConnection.IceConnectionState.FAILED -> onState("Connection failed. Check host status, network, and TURN configuration.")
                    PeerConnection.IceConnectionState.DISCONNECTED -> onState("Connection interrupted")
                    else -> {}
                }
            }
            override fun onIceConnectionReceivingChange(receiving: Boolean) {}
            override fun onIceGatheringChange(state: PeerConnection.IceGatheringState) {}
            override fun onIceCandidate(candidate: IceCandidate) {
                scope.launch(Dispatchers.IO) {
                    try {
                        repository.addPhoneCandidate(id, mapOf(
                            "candidate" to candidate.sdp,
                            "sdpMid" to (candidate.sdpMid ?: ""),
                            "sdpMLineIndex" to candidate.sdpMLineIndex
                        ))
                    } catch (e: Exception) { Log.e("WebRtcClient", "Could not publish ICE candidate", e) }
                }
            }
            override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>) {}
            override fun onAddStream(stream: MediaStream) { stream.videoTracks.firstOrNull()?.let(onVideoTrack) }
            override fun onRemoveStream(stream: MediaStream) {}
            override fun onDataChannel(channel: DataChannel) {
                if (channel.label() == "control") {
                    control = channel
                    channel.registerObserver(object : DataChannel.Observer {
                        override fun onBufferedAmountChange(previousAmount: Long) {}
                        override fun onStateChange() {
                            if (channel.state() == DataChannel.State.OPEN) onState("Connected")
                        }
                        override fun onMessage(buffer: DataChannel.Buffer) {
                            if (buffer.binary) return
                            val bytes = ByteArray(buffer.data.remaining())
                            buffer.data.get(bytes)
                            try {
                                val json = org.json.JSONObject(String(bytes, Charsets.UTF_8))
                                if (json.optString("type") == "screen_info") {
                                    onScreenInfo(json.optInt("width"), json.optInt("height"))
                                }
                            } catch (_: Exception) {}
                        }
                    })
                }
            }
            override fun onRenegotiationNeeded() {}
            override fun onAddTrack(receiver: RtpReceiver, streams: Array<out MediaStream>) {
                (receiver.track() as? VideoTrack)?.let(onVideoTrack)
            }
            override fun onTrack(transceiver: RtpTransceiver) {
                (transceiver.receiver.track() as? VideoTrack)?.let(onVideoTrack)
            }
        }) ?: run { onState("Could not create WebRTC peer."); return }

        // Create the single, protocol-defined control channel.
        control = peer?.createDataChannel("control", DataChannel.Init())
        control?.registerObserver(object : DataChannel.Observer {
            override fun onBufferedAmountChange(previousAmount: Long) {}
            override fun onStateChange() {}
            override fun onMessage(buffer: DataChannel.Buffer) {}
        })

        scope.launch(Dispatchers.IO) {
            try {
                hostListener = repository.listenCandidates(id, "hostCandidates") { data ->
                    val candidateSdp = data["candidate"] as? String ?: return@listenCandidates
                    val mid = data["sdpMid"] as? String ?: ""
                    val line = (data["sdpMLineIndex"] as? Number)?.toInt() ?: 0
                    val key = "$mid|$line|$candidateSdp"
                    if (seenCandidates.add(key)) peer?.addIceCandidate(IceCandidate(mid, line, candidateSdp))
                }
                sessionListener = repository.listenSession(id) { snap -> handleHostSession(snap) }
                createOffer()
            } catch (e: Exception) {
                onState("WebRTC setup failed: ${e.message}")
            }
        }
    }

    private fun createOffer() {
        val p = peer ?: return
        p.createOffer(object : SdpObserver {
            override fun onCreateSuccess(desc: SessionDescription) {
                p.setLocalDescription(object : SdpObserver {
                    override fun onSetSuccess() {
                        val id = sessionId ?: return
                        scope.launch(Dispatchers.IO) {
                            try { repository.setOffer(id, desc) }
                            catch (e: Exception) { onState("Could not publish offer: ${e.message}") }
                        }
                    }
                    override fun onSetFailure(error: String) { onState("Local SDP failed: $error") }
                    override fun onCreateSuccess(p0: SessionDescription?) {}
                    override fun onCreateFailure(p0: String?) {}
                }, desc)
            }
            override fun onCreateFailure(error: String) { onState("Offer creation failed: $error") }
            override fun onSetSuccess() {}
            override fun onSetFailure(error: String) {}
        }, MediaConstraints())
    }

    private fun handleHostSession(snap: DocumentSnapshot) {
        val status = snap.getString("status") ?: return
        if (status == "rejected") { onState("Laptop host rejected the connection request."); return }
        if (status == "ended") { onState("Host ended the session."); return }
        val answer = snap.get("answer") as? Map<*, *> ?: return
        val sdp = answer["sdp"] as? String ?: return
        if (peer?.remoteDescription != null) return
        val type = SessionDescription.Type.ANSWER
        peer?.setRemoteDescription(object : SdpObserver {
            override fun onSetSuccess() { onState("Host answer received; establishing media connection…") }
            override fun onSetFailure(error: String) { onState("Host answer failed: $error") }
            override fun onCreateSuccess(p0: SessionDescription?) {}
            override fun onCreateFailure(p0: String?) {}
        }, SessionDescription(type, sdp))
    }

    fun send(json: org.json.JSONObject) {
        val channel = control
        if (channel == null || channel.state() != DataChannel.State.OPEN) {
            onState("Control channel is not open yet.")
            return
        }
        val bytes = json.toString().toByteArray(Charsets.UTF_8)
        channel.send(DataChannel.Buffer(java.nio.ByteBuffer.wrap(bytes), false))
    }

    fun close() {
        runCatching { send(Protocol.disconnect()) }
        sessionListener?.remove()
        hostListener?.remove()
        control?.close()
        peer?.close()
        peer = null
        control = null
        sessionId = null
        onState("Disconnected")
    }
}
