package com.doomless.launcher

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Keeps listening through pauses until it is stopped. Uses the phone's own speech service. */
private class Ears(private val c: android.content.Context, val onWords: (String) -> Unit, val onGuess: (String) -> Unit, val onStop: (String?) -> Unit) : RecognitionListener {
    private var rec: SpeechRecognizer? = null
    private var on = false
    private var fails = 0
    fun start() { on = true; fails = 0; listen() }
    fun stop() { on = false; rec?.stopListening() }
    fun close() { on = false; rec?.destroy(); rec = null }
    private fun listen() {
        rec?.destroy()
        rec = SpeechRecognizer.createSpeechRecognizer(c).also {
            it.setRecognitionListener(this)
            it.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true))
        }
    }
    private fun best(b: Bundle?) = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
    override fun onPartialResults(b: Bundle?) = onGuess(best(b))
    override fun onResults(b: Bundle?) { fails = 0; onGuess(""); best(b).takeIf { it.isNotBlank() }?.let(onWords); if (on) listen() else onStop(null) }
    override fun onError(e: Int) {
        onGuess("")
        val silence = e == SpeechRecognizer.ERROR_NO_MATCH || e == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
        if (on && silence && ++fails < 4) return listen()
        val asked = on; on = false
        onStop(if (silence || !asked) null else if (e == SpeechRecognizer.ERROR_NETWORK || e == SpeechRecognizer.ERROR_NETWORK_TIMEOUT) "Listening needs a connection. You can type it instead." else "Couldn't listen just now. You can type it instead.")
    }
    override fun onReadyForSpeech(b: Bundle?) {}
    override fun onBeginningOfSpeech() {}
    override fun onRmsChanged(v: Float) {}
    override fun onBufferReceived(b: ByteArray?) {}
    override fun onEndOfSpeech() {}
    override fun onEvent(t: Int, b: Bundle?) {}
}

@Composable
fun VoiceBriefScreen(onSignIn: () -> Unit, onBack: () -> Unit) {
    val c = LocalContext.current
    val hq = remember { Hq(c) }
    val store = remember { Store(c) }
    val scope = rememberCoroutineScope()
    val names = remember { hq.cached()?.second?.associate { it.id to it.name }.orEmpty() }
    var words by remember { mutableStateOf(store.text("voice_brief")) }
    var guess by remember { mutableStateOf("") }
    var listening by remember { mutableStateOf(false) }
    var client by remember { mutableStateOf<String?>(null) }
    var format by remember { mutableStateOf("Any format") }
    var note by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    fun keep(t: String) { words = t; store.setText("voice_brief", t) }
    val ears = remember {
        Ears(c, { said -> keep((words.trimEnd() + " " + said.replaceFirstChar(Char::uppercase) + if (said.last() in ".!?") "" else ".").trim()) }, { guess = it }, { why -> listening = false; note = why })
    }
    DisposableEffect(Unit) { onDispose { ears.close() } }
    fun listen() { note = null; if (!SpeechRecognizer.isRecognitionAvailable(c)) note = "This phone has no speech service. You can type it instead." else { listening = true; ears.start() } }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) listen() else note = "Allow the microphone to talk, or type it instead." }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)) {
        TopBar("Voice brief", onBack)
        if (!hq.signedIn) return@Column NeedsHq("Say the idea, and your strategists turn it into a brief.", onSignIn)
        Column(Modifier.fillMaxWidth().padding(vertical = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            RoundButton(if (listening) Icons.STOP else Icons.MIC, if (listening) "Stop" else "Talk", accent = true, size = 96.dp) {
                if (listening) { ears.stop() } else if (c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) listen() else ask.launch(Manifest.permission.RECORD_AUDIO)
            }
            Text(if (listening) guess.ifEmpty { "Listening. Tap when you're done." } else "Who is it for, what's the idea, what should they feel?", Modifier.padding(top = 14.dp), style = Body.copy(color = if (guess.isEmpty()) C.muted else C.ink))
        }
        Field(words, "Brief", "Your words land here. Fix anything it misheard.", minHeight = 150) { keep(it) }
        Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { Catalog.clients.forEach { id -> Pill(names[id] ?: id, client == id) { client = id } } }
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("Any format", "Static", "Video").forEach { Pill(it, format == it) { format = it } } }
        note?.let { Text(it, Modifier.padding(top = 14.dp), style = Body.copy(color = C.accent)) }
        Pill(if (busy) "Sending…" else "Send to the strategists", words.isNotBlank() && client != null, Modifier.padding(vertical = 18.dp).fillMaxWidth()) {
            val to = client
            if (busy || words.isBlank()) return@Pill
            if (to == null) { note = "Which client is it for?"; return@Pill }
            busy = true; if (listening) ears.stop()
            scope.launch {
                try {
                    val n = hq.brief(to, words.trim(), format)
                    keep(""); note = "Sent. $n strategist${if (n == 1) " is" else "s are"} on it. Their work comes back to Approvals."
                } catch (e: SignedOut) { onSignIn() } catch (e: Exception) { note = "That didn't send, so your words are still here. ${e.message ?: ""}" }
                busy = false
            }
        }
    }
}
