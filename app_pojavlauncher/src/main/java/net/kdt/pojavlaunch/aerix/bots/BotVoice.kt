package net.kdt.pojavlaunch.aerix.bots

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import java.io.File
import java.util.Locale

/**
 * Bots talk out loud and the player can talk back.
 *
 * The Blanc bot mod writes each line it says to config/blanc_bot_speech.txt. This reads it and
 * speaks it with the phone's text-to-speech: Hindi voice for Hindi and Hinglish, Indian English for
 * English, and a slightly different pitch and pace per bot so they do not all sound the same.
 * [listen] turns the player's own voice into a chat line for the bots to answer.
 */
object BotVoice {
    private val main = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var ready = false
    private var gameDir: File? = null
    private var lastSeq = -1
    private var running = false
    private var recognizer: SpeechRecognizer? = null

    fun start(context: Context, dir: File) {
        gameDir = dir
        if (running) return
        running = true
        tts = TextToSpeech(context.applicationContext) { status -> ready = status == TextToSpeech.SUCCESS }
        main.post(poll)
    }

    private val poll = object : Runnable {
        override fun run() {
            runCatching { readLine() }
            main.postDelayed(this, 400L)
        }
    }

    private fun readLine() {
        val dir = gameDir ?: return
        val f = File(dir, "config/blanc_bot_speech.txt")
        if (!ready || !f.isFile) return
        val parts = f.readText().trim().split("|", limit = 4)
        if (parts.size < 4) return
        val seq = parts[0].toIntOrNull() ?: return
        if (lastSeq == -1) { lastSeq = seq; return } // a line from an earlier session
        if (seq <= lastSeq) return
        lastSeq = seq
        speak(parts[1], parts[2], parts[3])
    }

    private fun speak(name: String, lang: String, text: String) {
        val t = tts ?: return
        t.language = if (lang == "english") Locale("en", "IN") else Locale("hi", "IN")
        val h = (name.hashCode() and 0x7fffffff) % 7
        t.setPitch(0.82f + h * 0.06f)
        t.setSpeechRate(0.94f + ((h * 3) % 5) * 0.03f)
        t.speak(text, TextToSpeech.QUEUE_ADD, null, "bot-$lastSeq")
    }

    /** One spoken sentence from the player, sent to the game as a chat message. */
    fun listen(activity: Activity, onText: (String) -> Unit, onState: (String) -> Unit) {
        if (!SpeechRecognizer.isRecognitionAvailable(activity)) { onState("Is phone me voice recognition nahi hai."); return }
        if (activity.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            activity.requestPermissions(arrayOf(android.Manifest.permission.RECORD_AUDIO), 4711)
            onState("Mic ki permission do, phir dobara dabao.")
            return
        }
        recognizer?.destroy()
        val r = SpeechRecognizer.createSpeechRecognizer(activity)
        recognizer = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: Bundle?) {
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                if (text.isNotBlank()) { onState("Suna: $text"); onText(text) } else onState("Kuch suna nahi.")
                r.destroy()
            }
            override fun onError(error: Int) { onState("Suna nahi, dobara try karo."); r.destroy() }
            override fun onReadyForSpeech(params: Bundle?) { onState("Bolo...") }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false))
    }
}
