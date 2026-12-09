package com.jarvis.assistant

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch

private val PERMS = buildList {
    add(Manifest.permission.RECORD_AUDIO)
    add(Manifest.permission.CALL_PHONE)
    add(Manifest.permission.ANSWER_PHONE_CALLS)
    add(Manifest.permission.READ_PHONE_STATE)
    add(Manifest.permission.READ_CALL_LOG)
    add(Manifest.permission.READ_CONTACTS)
    add(Manifest.permission.SEND_SMS)
    if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
}.toTypedArray()

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Core.init(this)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFF00E5FF),
                    background = Color(0xFF05080F),
                    surface = Color(0xFF0D1522),
                    onBackground = Color(0xFFE6F7FF),
                    onSurface = Color(0xFFE6F7FF)
                )
            ) { JarvisScreen() }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JarvisScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val log by Core.log.collectAsState()
    var input by remember { mutableStateOf("") }
    var showSettings by remember { mutableStateOf(false) }
    var listening by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}

    LaunchedEffect(Unit) { permLauncher.launch(PERMS) }
    LaunchedEffect(log.size) { if (log.isNotEmpty()) listState.animateScrollToItem(log.lastIndex) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("J.A.R.V.I.S", color = MaterialTheme.colorScheme.primary) },
                actions = { TextButton(onClick = { showSettings = true }) { Text("Settings") } }
            )
        }
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(log) { m ->
                    Box(Modifier.fillMaxWidth(), contentAlignment = if (m.fromUser) Alignment.CenterEnd else Alignment.CenterStart) {
                        Text(
                            m.text,
                            modifier = Modifier
                                .background(
                                    if (m.fromUser) Color(0xFF12324A) else MaterialTheme.colorScheme.surface,
                                    RoundedCornerShape(14.dp)
                                )
                                .padding(12.dp)
                        )
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Type a command…") },
                    singleLine = true
                )
                Button(
                    onClick = {
                        val t = input.trim()
                        if (t.isNotEmpty()) {
                            input = ""
                            scope.launch { Core.handle(t) }
                        }
                    },
                    modifier = Modifier.padding(start = 6.dp)
                ) { Text("Send") }
                Button(
                    onClick = {
                        if (!listening) scope.launch {
                            listening = true
                            val t = Core.ears.listen()
                            listening = false
                            if (t.isNullOrBlank()) Core.voice.speak("I didn't catch that.") else Core.handle(t)
                        }
                    },
                    modifier = Modifier.padding(start = 6.dp)
                ) { Text(if (listening) "…" else "🎤") }
            }
        }
    }

    if (showSettings) SettingsDialog { showSettings = false }
}

@Composable
fun SettingsDialog(onClose: () -> Unit) {
    val ctx = LocalContext.current
    var claude by remember { mutableStateOf(Prefs.get(ctx, Prefs.ANTHROPIC)) }
    var eleven by remember { mutableStateOf(Prefs.get(ctx, Prefs.ELEVEN)) }
    var voiceId by remember { mutableStateOf(Prefs.get(ctx, Prefs.VOICE)) }
    var model by remember { mutableStateOf(Prefs.get(ctx, Prefs.MODEL)) }
    var localPath by remember { mutableStateOf(Prefs.get(ctx, Prefs.LOCAL_MODEL)) }
    var alwaysOn by remember { mutableStateOf(Prefs.bool(ctx, Prefs.ALWAYS_ON)) }

    fun save() {
        Prefs.put(ctx, Prefs.ANTHROPIC, claude.trim())
        Prefs.put(ctx, Prefs.ELEVEN, eleven.trim())
        Prefs.put(ctx, Prefs.VOICE, voiceId.trim())
        Prefs.put(ctx, Prefs.MODEL, model.trim())
        Prefs.put(ctx, Prefs.LOCAL_MODEL, localPath.trim())
    }

    AlertDialog(
        onDismissRequest = { save(); onClose() },
        confirmButton = { TextButton(onClick = { save(); onClose() }) { Text("Save") } },
        title = { Text("Jarvis settings") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(claude, { claude = it }, label = { Text("Anthropic API key (online brain)") },
                    visualTransformation = PasswordVisualTransformation(), singleLine = true)
                OutlinedTextField(model, { model = it }, label = { Text("Claude model (default claude-sonnet-5-5)") }, singleLine = true)
                OutlinedTextField(eleven, { eleven = it }, label = { Text("ElevenLabs API key (voice)") },
                    visualTransformation = PasswordVisualTransformation(), singleLine = true)
                OutlinedTextField(voiceId, { voiceId = it }, label = { Text("ElevenLabs voice ID") }, singleLine = true)
                OutlinedTextField(localPath, { localPath = it }, label = { Text("Offline model path (.task, optional)") }, singleLine = true)

                Button(onClick = {
                    save()
                    alwaysOn = !alwaysOn
                    Prefs.putBool(ctx, Prefs.ALWAYS_ON, alwaysOn)
                    val i = Intent(ctx, JarvisService::class.java)
                    if (alwaysOn) ContextCompat.startForegroundService(ctx, i) else ctx.stopService(i)
                }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (alwaysOn) "Stop always-on listening" else "Start always-on (\"Jarvis…\")")
                }
                OutlinedButton(onClick = { ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                    modifier = Modifier.fillMaxWidth()) { Text("Enable accessibility control") }
                OutlinedButton(onClick = {
                    ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")))
                }, modifier = Modifier.fillMaxWidth()) { Text("Allow display over other apps") }
            }
        }
    )
}
