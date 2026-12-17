package com.example.laptopremote

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.laptopremote.data.LaptopDevice
import com.example.laptopremote.data.ConnectionState
import com.example.laptopremote.ui.RemoteViewModel
import com.example.laptopremote.ui.RemoteViewModelFactory
import com.example.laptopremote.ui.theme.LaptopRemoteTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: RemoteViewModel = viewModel(factory = RemoteViewModelFactory(applicationContext))
            LaptopRemoteTheme {
                Surface(Modifier.fillMaxSize()) {
                    RemoteApp(vm)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RemoteApp(vm: RemoteViewModel) {
    val state by vm.ui.collectAsState()
    val context = LocalContext.current
    SideEffect {
        val activity = context as? ComponentActivity
        if (state.keepAwake) activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
    var pin by remember { mutableStateOf("") }
    var directTouch by remember { mutableStateOf(true) }
    var showKeyboard by remember { mutableStateOf(false) }
    var typedText by remember { mutableStateOf("") }
    var settingsOpen by remember { mutableStateOf(false) }

    val signInLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycleScope
        vm.onSignInResult(result)
    }

    LaunchedEffect(Unit) { vm.refreshDevices() }

    if (!state.signedIn) {
        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Default.LaptopMac, null, Modifier.size(72.dp))
            Spacer(Modifier.height(16.dp))
            Text("Laptop Remote", style = MaterialTheme.typography.headlineMedium)
            Text("Sign in with the same Google account used by your laptop host.", modifier = Modifier.padding(vertical = 12.dp))
            Button(onClick = { signInLauncher.launch(vm.googleSignInIntent()) }, enabled = !state.busy) {
                Icon(Icons.Default.Login, null); Spacer(Modifier.width(8.dp)); Text("Continue with Google")
            }
            ErrorText(state.error)
        }
        return
    }

    if (state.connection == ConnectionState.CONNECTED || state.connection == ConnectionState.CONNECTING) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { vm.disconnect() }) { Icon(Icons.Default.Close, "Disconnect") }
                Text(state.activeDevice?.name ?: "Remote laptop", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Text(if (state.connection == ConnectionState.CONNECTED) "Connected" else "Connecting…")
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                val renderer = state.renderer
                if (renderer != null) {
                    AndroidViewCompatRemoteVideo(renderer, Modifier.fillMaxSize(),
                        onMove = { dx, dy -> vm.mouseMove(dx, dy) },
                        onAbsolute = { x, y -> if (directTouch) vm.mouseAbs(x, y) else vm.mouseMove(x, y) },
                        onClick = { vm.click("left") }, onRightClick = { vm.click("right") },
                        onScroll = { dx, dy -> vm.scroll(dx, dy) })
                } else {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                        Text("Waiting for laptop video…", Modifier.padding(top = 96.dp))
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                IconButton(onClick = { showKeyboard = !showKeyboard }) { Icon(Icons.Default.Keyboard, "Keyboard") }
                IconButton(onClick = { vm.key("Escape", "down"); vm.key("Escape", "up") }) { Text("Esc") }
                IconButton(onClick = { vm.key("Tab", "down"); vm.key("Tab", "up") }) { Text("Tab") }
                IconButton(onClick = { vm.system("volume_down") }) { Icon(Icons.Default.VolumeDown, "Volume down") }
                IconButton(onClick = { vm.system("volume_up") }) { Icon(Icons.Default.VolumeUp, "Volume up") }
                IconButton(onClick = { vm.system("brightness_down") }) { Icon(Icons.Default.BrightnessLow, "Brightness down") }
                IconButton(onClick = { vm.system("brightness_up") }) { Icon(Icons.Default.BrightnessHigh, "Brightness up") }
                IconButton(onClick = { vm.disconnect() }) { Icon(Icons.Default.CallEnd, "Disconnect") }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Direct touch")
                Switch(checked = directTouch, onCheckedChange = { directTouch = it })
                Text("Touchpad")
            }
            if (showKeyboard) {
                Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(typedText, { typedText = it }, Modifier.weight(1f),
                        label = { Text("Send text") }, singleLine = true)
                    IconButton(onClick = { vm.sendText(typedText); typedText = "" }) {
                        Icon(Icons.Default.Send, "Send text")
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    listOf("Control" to "ControlLeft", "Alt" to "AltLeft", "Shift" to "ShiftLeft", "Win" to "MetaLeft")
                        .forEach { (label, code) ->
                            OutlinedButton(onClick = { vm.key(code, "down"); vm.key(code, "up") }) { Text(label) }
                        }
                }
            }
            ErrorText(state.error)
        }
    } else {
        Scaffold(
            topBar = {
                TopAppBar(title = { Text("My laptops") }, actions = {
                    IconButton(onClick = { settingsOpen = true }) { Icon(Icons.Default.Settings, "Settings") }
                    IconButton(onClick = { vm.refreshDevices() }) { Icon(Icons.Default.Refresh, "Refresh") }
                    IconButton(onClick = { vm.signOut() }) { Icon(Icons.Default.Logout, "Sign out") }
                })
            }
        ) { padding ->
            Column(Modifier.padding(padding).fillMaxSize().padding(16.dp)) {
                Text("Pair a laptop", style = MaterialTheme.typography.titleLarge)
                OutlinedTextField(
                    value = pin, onValueChange = { pin = it.filter(Char::isDigit).take(6) },
                    label = { Text("6-digit laptop PIN") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                Button(onClick = { vm.pairAndConnect(pin) }, enabled = pin.length == 6 && !state.busy,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    if (state.busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    else Text("Pair and connect")
                }
                ErrorText(state.error)
                Spacer(Modifier.height(16.dp))
                Text("Available laptops", style = MaterialTheme.typography.titleLarge)
                if (state.devices.isEmpty()) Text("No laptops found for this account.", Modifier.padding(vertical = 12.dp))
                LazyColumn {
                    items(state.devices, key = { it.id }) { device ->
                        DeviceCard(device) { vm.connect(device) }
                    }
                }
            }
        }
        if (settingsOpen) {
            AlertDialog(
                onDismissRequest = { settingsOpen = false },
                title = { Text("Settings") },
                text = {
                    Column {
                        Text("Video quality")
                        listOf("low", "medium", "high").forEach { quality ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(selected = state.quality == quality, onClick = { vm.setQuality(quality) })
                                Text(quality.replaceFirstChar { it.uppercase() })
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Keep screen awake", Modifier.weight(1f))
                            Switch(checked = state.keepAwake, onCheckedChange = { vm.setKeepAwake(it) })
                        }
                        Text("Language: English / हिन्दी (basic UI labels currently English)")
                    }
                },
                confirmButton = { TextButton(onClick = { settingsOpen = false }) { Text("Done") } }
            )
        }
    }
}

@Composable
private fun DeviceCard(device: LaptopDevice, onConnect: () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(vertical = 5.dp), onClick = onConnect) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.LaptopWindows, null, Modifier.size(36.dp))
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(device.name, style = MaterialTheme.typography.titleMedium)
                Text(if (device.online) "Online" else "Offline",
                    color = if (device.online) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                Text(device.os.uppercase(), style = MaterialTheme.typography.labelSmall)
            }
            Icon(Icons.Default.ChevronRight, "Connect")
        }
    }
}

@Composable
private fun ErrorText(error: String?) {
    if (!error.isNullOrBlank()) Text(error, color = MaterialTheme.colorScheme.error,
        modifier = Modifier.padding(vertical = 8.dp))
}
