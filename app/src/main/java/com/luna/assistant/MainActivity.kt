package com.luna.assistant

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.Locale

class MainActivity : Activity(), TextToSpeech.OnInitListener {
    private lateinit var status: TextView
    private lateinit var transcript: TextView
    private lateinit var listenButton: Button
    private lateinit var tts: TextToSpeech
    private var recognizer: SpeechRecognizer? = null
    private var listening = false
    private var ttsReady = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)
        buildInterface()
        requestAudioPermission()
    }

    private fun buildInterface() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(28, 40, 28, 28)
            setBackgroundColor(0xFF080D1B.toInt())
        }

        val title = TextView(this).apply {
            text = "L U N A"
            textSize = 30f
            letterSpacing = 0.22f
            setTextColor(0xFF8DEBFF.toInt())
            gravity = Gravity.CENTER
        }
        root.addView(title, matchWrap())

        val subtitle = TextView(this).apply {
            text = "YOUR PERSONAL AI ASSISTANT"
            textSize = 11f
            letterSpacing = 0.16f
            setTextColor(0xFF9BAEC8.toInt())
            gravity = Gravity.CENTER
            setPadding(0, 8, 0, 30)
        }
        root.addView(subtitle, matchWrap())

        val orb = TextView(this).apply {
            text = "◉"
            textSize = 88f
            gravity = Gravity.CENTER
            setTextColor(0xFF65DDF5.toInt())
            setPadding(0, 16, 0, 16)
        }
        root.addView(orb, matchWrap())

        status = TextView(this).apply {
            text = "Luna is ready"
            textSize = 17f
            setTextColor(0xFFEAF7FF.toInt())
            gravity = Gravity.CENTER
            setPadding(0, 12, 0, 18)
        }
        root.addView(status, matchWrap())

        transcript = TextView(this).apply {
            text = "Tap the microphone and speak to me."
            textSize = 15f
            setTextColor(0xFFB7C7DA.toInt())
            gravity = Gravity.CENTER
            setPadding(18, 22, 18, 22)
            setBackgroundColor(0xFF121D30.toInt())
        }
        root.addView(transcript, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        listenButton = Button(this).apply {
            text = "🎙  START LISTENING"
            textSize = 16f
            isAllCaps = false
            setOnClickListener { toggleListening() }
        }
        val buttonParams = matchWrap()
        buttonParams.topMargin = 24
        root.addView(listenButton, buttonParams)

        val stopButton = Button(this).apply {
            text = "STOP"
            isAllCaps = false
            setOnClickListener {
                stopListening()
                status.text = "Luna paused"
                speak("I'm here when you need me.")
            }
        }
        root.addView(stopButton, matchWrap())

        val footer = TextView(this).apply {
            text = "Voice features use your phone's speech services."
            textSize = 11f
            setTextColor(0xFF71839C.toInt())
            gravity = Gravity.CENTER
            setPadding(0, 18, 0, 0)
        }
        root.addView(footer, matchWrap())
        setContentView(root)
    }

    private fun matchWrap() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    )

    private fun requestAudioPermission() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 100)
        }
    }

    private fun toggleListening() {
        if (listening) stopListening() else startListening()
    }

    private fun startListening() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestAudioPermission()
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            status.text = "Speech recognition unavailable"
            Toast.makeText(this, "Install or enable a speech recognition service.", Toast.LENGTH_LONG).show()
            return
        }
        if (recognizer == null) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(this).also { sr ->
                sr.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) { status.text = "Listening…" }
                    override fun onBeginningOfSpeech() { status.text = "I'm listening" }
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() { status.text = "Thinking…" }
                    override fun onError(error: Int) {
                        listening = false
                        listenButton.text = "🎙  START LISTENING"
                        status.text = "Ready when you are"
                    }
                    override fun onResults(results: Bundle?) {
                        listening = false
                        listenButton.text = "🎙  START LISTENING"
                        val words = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull().orEmpty()
                        transcript.text = words.ifBlank { "I didn't catch that. Please try again." }
                        respondTo(words)
                    }
                    override fun onPartialResults(partialResults: Bundle?) {}
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
            }
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
        }
        listening = true
        listenButton.text = "LISTENING…"
        recognizer?.startListening(intent)
    }

    private fun stopListening() {
        listening = false
        recognizer?.cancel()
        listenButton.text = "🎙  START LISTENING"
    }

    private fun respondTo(command: String) {
        val input = command.lowercase(Locale.getDefault())
        val reply = when {
            "hello" in input || "hi luna" in input -> "Hello. I'm Luna. How can I help?"
            "time" in input -> "You can check the current time on your phone."
            "stop" in input || "cancel" in input -> "Okay. Stopping."
            "who are you" in input -> "I'm Luna, your personal assistant."
            else -> "I heard you say: $command. Online AI chat is not connected yet."
        }
        status.text = "Luna responded"
        speak(reply)
    }

    private fun speak(message: String) {
        if (ttsReady) tts.speak(message, TextToSpeech.QUEUE_FLUSH, null, "LUNA_REPLY")
    }

    override fun onInit(statusCode: Int) {
        ttsReady = statusCode == TextToSpeech.SUCCESS
        if (ttsReady) {
            tts.language = Locale.getDefault()
            tts.setSpeechRate(0.94f)
        }
    }

    override fun onDestroy() {
        stopListening()
        recognizer?.destroy()
        tts.stop()
        tts.shutdown()
        super.onDestroy()
    }
}
