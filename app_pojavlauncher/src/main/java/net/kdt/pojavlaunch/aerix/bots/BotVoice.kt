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
        if (context is Activity && File(dir, "config/blanc_bots.properties").isFile) attachMic(context)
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
        val parts = f.readText().trim().split("|", limit = 5)
        if (parts.size < 5) return
        val seq = parts[0].toIntOrNull() ?: return
        if (lastSeq == -1) { lastSeq = seq; return } // a line from an earlier session
        if (seq <= lastSeq) return
        lastSeq = seq
        speak(parts[1], parts[2], parts[3], parts[4])
    }

    /** Each bot keeps its own voice; feelings bend pitch and pace so it does not sound read off a page. */
    private fun speak(name: String, lang: String, emotion: String, text: String) {
        val t = tts ?: return
        val locale = if (lang == "english") Locale("en", "IN") else Locale("hi", "IN")
        t.language = locale
        val h = (name.hashCode() and 0x7fffffff)
        runCatching {
            val voices = t.voices.filter { it.locale.language == locale.language && !it.isNetworkConnectionRequired }
                .ifEmpty { t.voices.filter { it.locale.language == locale.language } }
                .sortedBy { it.name }
            if (voices.isNotEmpty()) t.voice = voices[h % voices.size]
        }
        var pitch = 0.82f + (h % 7) * 0.06f
        var rate = 0.94f + ((h / 7 % 5)) * 0.03f
        when (emotion) {
            "happy" -> { pitch += 0.08f; rate += 0.05f }
            "excited" -> { pitch += 0.12f; rate += 0.12f }
            "angry" -> { pitch -= 0.06f; rate += 0.14f }
            "pain" -> { pitch += 0.10f; rate += 0.16f }
            "sad" -> { pitch -= 0.10f; rate -= 0.10f }
            "smug" -> { pitch -= 0.03f; rate -= 0.06f }
        }
        t.setPitch(pitch.coerceIn(0.5f, 1.6f))
        t.setSpeechRate(rate.coerceIn(0.6f, 1.5f))
        t.speak(text, TextToSpeech.QUEUE_ADD, null, "bot-$lastSeq")
    }

    /** A small mic button on the game screen: tap, speak, and the bots hear it as chat. */
    private fun attachMic(activity: Activity) {
        activity.runOnUiThread {
            runCatching {
                val root = activity.findViewById<android.view.ViewGroup>(android.R.id.content)
                if (root.findViewWithTag<android.view.View>("blanc_mic") != null) return@runCatching
                val d = activity.resources.displayMetrics.density
                val b = android.widget.Button(activity)
                b.tag = "blanc_mic"
                b.text = "MIC"
                b.textSize = 12f
                b.alpha = 0.65f
                b.setOnClickListener {
                    listen(activity, { said ->
                        net.kdt.pojavlaunch.aerix.client.AerixClientInputBridge.sendInGameChatMessage(said)
                    }, { msg -> android.widget.Toast.makeText(activity, msg, android.widget.Toast.LENGTH_SHORT).show() })
                }
                val lp = android.widget.FrameLayout.LayoutParams((64 * d).toInt(), (40 * d).toInt())
                lp.gravity = android.view.Gravity.TOP or android.view.Gravity.END
                lp.topMargin = (96 * d).toInt(); lp.rightMargin = (8 * d).toInt()
                root.addView(b, lp)
            }
        }
    }

    /** One spoken sentence from the player, sent to the game as a chat message. */
    fun listen(activity: Activity, onText: (String) -> Unit, onState: (String) -> Unit) {
        if (!SpeechRecognizer.isRecognitionAvailable(activity)) { onState("Voice recognition is not available on this phone."); return }
        if (activity.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            activity.requestPermissions(arrayOf(android.Manifest.permission.RECORD_AUDIO), 4711)
            onState("Allow microphone permission, then press again.")
            return
        }
        recognizer?.destroy()
        val r = SpeechRecognizer.createSpeechRecognizer(activity)
        recognizer = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: Bundle?) {
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                if (text.isNotBlank()) { onState("Heard: $text"); onText(text) } else onState("Heard nothing.")
                r.destroy()
            }
            override fun onError(error: Int) { onState("Could not hear you, please try again."); r.destroy() }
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
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "hi-IN")
            .putExtra("android.speech.extra.ADDITIONAL_LANGUAGES", arrayOf("en-IN", "pa-IN", "ta-IN", "te-IN", "bn-IN", "mr-IN", "gu-IN", "ur-IN", "es-ES", "ar-SA", "fr-FR"))
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false))
    }
}
