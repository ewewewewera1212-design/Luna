package com.luna.assistant

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import android.provider.Settings
import android.os.BatteryManager
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.widget.ImageView
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : Activity(), TextToSpeech.OnInitListener {
    private lateinit var status: TextView
    private lateinit var conversation: TextView
    private lateinit var tts: TextToSpeech
    private var recognizer: SpeechRecognizer? = null
    private var ttsReady = false
    private var listening = false
    private var speaking = false
    private var requestInProgress = false
    private var apiKey = ""
    private var setupStarted = false
    private val handler = Handler(Looper.getMainLooper())
    private val listenRunnable = Runnable { listenNow() }
    private var recognitionActive = false
    private var partialTranscript = ""
    private val finalizePartialRunnable = Runnable {
        if (recognitionActive && partialTranscript.isNotBlank() && !speaking && !requestInProgress) {
            val recovered = partialTranscript.trim()
            recognitionActive = false
            listening = false
            handler.removeCallbacks(recognitionWatchdog)
            try { recognizer?.cancel() } catch (_: Exception) { }
            partialTranscript = ""
            handleUserMessage(recovered)
        }
    }
    private val recognitionWatchdog = Runnable {
        if (recognitionActive && !speaking && !requestInProgress) {
            status.text = "Finishing your message…"
            try { recognizer?.stopListening() } catch (_: Exception) { }
        }
    }
    private val network = Executors.newSingleThreadExecutor()
    private val history = JSONArray()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        tts = TextToSpeech(this, this)
        apiKey = getSharedPreferences("luna_private", MODE_PRIVATE).getString("gemini_key", "") ?: ""
        buildInterface()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 100)
        } else {
            beginSetup()
        }
    }

    private fun buildInterface() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(22), dp(22), dp(18))
            setBackgroundColor(0xFF070914.toInt())
        }
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val brand = TextView(this).apply {
            text = "LUNA"; textSize = 24f; letterSpacing = .20f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(0xFFF2F4FF.toInt())
        }
        header.addView(brand, LinearLayout.LayoutParams(0, dp(42), 1f))
        val live = TextView(this).apply {
            text = "●  AI ASSISTANT"; textSize = 10f; letterSpacing = .08f
            setTextColor(0xFF91F5E1.toInt()); background = panel(0xFF142B30.toInt(), 0xFF276A65.toInt(), 40)
            setPadding(dp(11), dp(9), dp(11), dp(9))
        }
        header.addView(live); root.addView(header, matchWrap())

        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            background = panel(0xFF11182B.toInt(), 0xFF293653.toInt(), 28)
            setPadding(dp(18), dp(18), dp(18), dp(18))
        }
        val avatar = ImageView(this).apply { setImageResource(R.drawable.luna_icon); scaleType = ImageView.ScaleType.FIT_CENTER }
        hero.addView(avatar, LinearLayout.LayoutParams(dp(142), dp(142)))
        val welcome = TextView(this).apply {
            text = "Your personal AI"; textSize = 21f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(0xFFF4F6FF.toInt()); gravity = Gravity.CENTER; setPadding(0, dp(8), 0, dp(4))
        }
        hero.addView(welcome, matchWrap())
        status = TextView(this).apply {
            text = "Connecting securely…"; textSize = 13f; setTextColor(0xFF9AAAC6.toInt())
            gravity = Gravity.CENTER; setPadding(0, dp(5), 0, dp(4))
        }
        hero.addView(status, matchWrap())
        root.addView(hero, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(20); bottomMargin = dp(16) })

        val label = TextView(this).apply {
            text = "QUICK ACTIONS"; textSize = 10f; letterSpacing = .18f
            typeface = Typeface.DEFAULT_BOLD; setTextColor(0xFF8292B2.toInt())
            setPadding(dp(2), dp(2), 0, dp(10))
        }
        root.addView(label, matchWrap())
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        quickAction(actions, "Camera", "◎") { launch(Intent(MediaStore.ACTION_IMAGE_CAPTURE)) }
        quickAction(actions, "Photos", "▧") {
            launch(Intent.createChooser(Intent(Intent.ACTION_GET_CONTENT).apply { type = "image/*" }, "Choose a photo"))
        }
        quickAction(actions, "Web", "⌕") { launch(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com"))) }
        quickAction(actions, "Settings", "⚙") { launch(Intent(Settings.ACTION_SETTINGS)) }
        root.addView(actions, LinearLayout.LayoutParams(-1, dp(82)))

        val chatLabel = TextView(this).apply {
            text = "CONVERSATION"; textSize = 10f; letterSpacing = .18f
            typeface = Typeface.DEFAULT_BOLD; setTextColor(0xFF8292B2.toInt())
            setPadding(dp(2), dp(12), 0, dp(8))
        }
        root.addView(chatLabel, matchWrap())
        val scroll = ScrollView(this).apply {
            isFillViewport = true; background = panel(0xFF0D1322.toInt(), 0xFF202B42.toInt(), 20)
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        conversation = TextView(this).apply {
            text = "Luna is ready. Speak naturally — I'll listen, think, and reply.\n"
            textSize = 14f; setTextColor(0xFFDCE5F7.toInt())
            setLineSpacing(dp(3).toFloat(), 1f); setPadding(dp(4), dp(8), dp(4), dp(8))
        }
        scroll.addView(conversation)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f).apply { bottomMargin = dp(10) })
        val footer = TextView(this).apply {
            text = "VOICE  •  AI CHAT  •  DEVICE SHORTCUTS"; textSize = 9f
            letterSpacing = .12f; setTextColor(0xFF61708D.toInt())
            gravity = Gravity.CENTER; setPadding(0, dp(7), 0, 0)
        }
        root.addView(footer, matchWrap()); setContentView(root)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun panel(fill: Int, stroke: Int, radius: Int) = GradientDrawable().apply {
        setColor(fill); cornerRadius = dp(radius).toFloat(); setStroke(dp(1), stroke)
    }
    private fun quickAction(parent: LinearLayout, name: String, glyph: String, action: () -> Unit) {
        val tile = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            background = panel(0xFF121B2D.toInt(), 0xFF263653.toInt(), 18)
            isClickable = true; isFocusable = true; setOnClickListener { action() }
        }
        val symbol = TextView(this).apply { text = glyph; textSize = 23f; setTextColor(0xFF9BDAFF.toInt()); gravity = Gravity.CENTER }
        tile.addView(symbol, matchWrap())
        val caption = TextView(this).apply { text = name; textSize = 10f; setTextColor(0xFFCAD6EB.toInt()); gravity = Gravity.CENTER; setPadding(0, dp(3), 0, 0) }
        tile.addView(caption, matchWrap())
        parent.addView(tile, LinearLayout.LayoutParams(0, -1, 1f).apply { marginEnd = dp(7) })
    }
    private fun launch(intent: Intent) {
        try { startActivity(intent) } catch (_: Exception) {
            Toast.makeText(this, "That feature is unavailable on this phone.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun matchWrap() = LinearLayout.LayoutParams(-1, -2)

    private fun beginSetup() {
        if (setupStarted) return
        setupStarted = true
        if (apiKey.isBlank()) {
            askForApiKey()
        } else {
            startAssistant()
        }
    }

    private fun askForApiKey() {
        val field = EditText(this).apply {
            hint = "Paste your Gemini API key"
            setSingleLine(true)
            inputType =  android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        AlertDialog.Builder(this)
            .setTitle("Connect Luna's AI")
            .setMessage("Luna needs a Gemini API key to have real conversations. Create a free key at aistudio.google.com, then paste it here. The key is stored only in this app on your phone.")
            .setView(field)
            .setCancelable(false)
            .setPositiveButton("Connect") { _, _ ->
                val entered = field.text.toString().trim()
                if (entered.isBlank()) {
                    Toast.makeText(this, "Please enter your API key.", Toast.LENGTH_LONG).show()
                    askForApiKey()
                } else {
                    apiKey = entered
                    getSharedPreferences("luna_private", MODE_PRIVATE).edit().putString("gemini_key", apiKey).apply()
                    startAssistant()
                }
            }
            .setNegativeButton("Not now") { _, _ -> status.text = "AI connection required" }
            .show()
    }

    private fun startAssistant() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            status.text = "Speech recognition service unavailable"
            return
        }
        status.text = "Luna is online • Listening"
        addLine("Luna", "I'm here. What would you like to talk about?")
        speak("I'm here. What would you like to talk about?")
    }

    private fun ensureRecognizer() {
        if (recognizer != null) return
        recognizer = SpeechRecognizer.createSpeechRecognizer(this).also { sr ->
            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    listening = true
                    recognitionActive = true
                    status.text = "Listening — speak now"
                                handler.removeCallbacks(recognitionWatchdog)
                    handler.postDelayed(recognitionWatchdog, 25000)
                }
                override fun onBeginningOfSpeech() { partialTranscript = ""; handler.removeCallbacks(finalizePartialRunnable); status.text = "I'm listening…" }
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {
                    status.text = "Processing what you said…"
                    handler.removeCallbacks(finalizePartialRunnable)
                    handler.postDelayed(finalizePartialRunnable, 2200)
                }
                override fun onError(error: Int) {
                    handler.removeCallbacks(recognitionWatchdog)
                    handler.removeCallbacks(finalizePartialRunnable)
                    recognitionActive = false
                    listening = false
                    if (speaking || requestInProgress || isFinishing) return
                    if (partialTranscript.isNotBlank()) {
                        val recovered = partialTranscript.trim(); partialTranscript = ""
                        handleUserMessage(recovered); return
                    }
                    status.text = when (error) {
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT, SpeechRecognizer.ERROR_NO_MATCH -> "I didn't catch that — try speaking again"
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech service needs an internet connection"
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is needed"
                        else -> "Restarting voice listening…"
                    }
                    scheduleListen(if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) 1400 else 900)
                }
                override fun onResults(results: Bundle?) {
                    handler.removeCallbacks(recognitionWatchdog)
                    handler.removeCallbacks(finalizePartialRunnable)
                    recognitionActive = false
                    listening = false
                    val words = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty().trim()
                    partialTranscript = ""
                    if (words.isNotBlank()) handleUserMessage(words) else {
                        status.text = "I didn't catch that — listening again"
                        scheduleListen(650)
                    }
                }
                override fun onPartialResults(partialResults: Bundle?) {
                    val preview = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    if (!preview.isNullOrBlank()) { partialTranscript = preview; status.text = "Hearing: " + preview }
                }
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        }
    }

    private fun listenNow() {
        if (isFinishing || speaking || requestInProgress || listening) return
        if (apiKey.isBlank()) return
        ensureRecognizer()
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-PH")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 11200L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 800L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 500L)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        try {
            status.text = "Listening — speak now"
            listening = true; recognitionActive = true; partialTranscript = ""
            recognizer?.startListening(intent)
        } catch (_: Exception) {
            listening = false
            recognitionActive = false
            handler.removeCallbacks(recognitionWatchdog)
            scheduleListen(1400)
        }
    }

    private fun scheduleListen(delay: Long) {
        if (isFinishing || speaking || requestInProgress) return
        handler.removeCallbacks(listenRunnable)
        handler.postDelayed(listenRunnable, delay)
    }

    private fun handleUserMessage(message: String) {
        if (runLocalCommand(message)) return
        addLine("You", message)
        requestInProgress = true
        status.text = "Luna is thinking…"
        network.execute {
            try {
                val reply = askGemini(message)
                runOnUiThread {
                    requestInProgress = false
                    addLine("Luna", reply)
                    speak(reply)
                }
            } catch (e: Exception) {
                runOnUiThread {
                    requestInProgress = false
                    status.text = "Connection problem"
                    val detail = e.message ?: "Please check your internet and API key."
                    addLine("Luna", "I couldn't reach my AI service. $detail")
                    speak("I'm having trouble connecting. Please check your internet connection.")
                    scheduleListen(3500)
                }
            }
        }
    }

    // Local commands work without spending AI quota. Only launch supported Android intents/apps.
    private fun runLocalCommand(raw: String): Boolean {
        val command = raw.lowercase(Locale.US).trim()
        val reply: String
        try {
            when {
                command.contains("open camera") || command == "camera" -> {
                    startActivity(Intent(MediaStore.ACTION_IMAGE_CAPTURE))
                    reply = "Opening the camera."
                }
                command.contains("open gallery") || command.contains("open photos") || command.contains("show my photos") -> {
                    val intent = Intent(Intent.ACTION_GET_CONTENT).apply { type = "image/*" }
                    startActivity(Intent.createChooser(intent, "Choose a photo"))
                    reply = "Opening your photo picker. I can open photos, but I cannot yet search every image in your gallery."
                }
                command.contains("open settings") || command == "settings" -> {
                    startActivity(Intent(Settings.ACTION_SETTINGS))
                    reply = "Opening Android settings."
                }
                command.contains("open browser") || command.contains("open internet") -> {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com")))
                    reply = "Opening your browser."
                }
                command.contains("open play store") || command.contains("open google play") -> {
                    val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.android.chrome"))
                    try { startActivity(market) } catch (_: Exception) {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store")))
                    }
                    reply = "Opening Google Play."
                }
                command.contains("open youtube") || command == "youtube" -> {
                    val launch = packageManager.getLaunchIntentForPackage("com.google.android.youtube")
                    if (launch != null) startActivity(launch) else startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com")))
                    reply = "Opening YouTube."
                }
                command.contains("open maps") || command.contains("open google maps") -> {
                    val launch = packageManager.getLaunchIntentForPackage("com.google.android.apps.maps")
                    if (launch != null) startActivity(launch) else startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://maps.google.com")))
                    reply = "Opening Maps."
                }
                command.contains("what time") || command.contains("current time") -> {
                    reply = "The time is " + java.text.SimpleDateFormat("h:mm a", Locale.getDefault()).format(java.util.Date()) + "."
                }
                command.contains("what date") || command.contains("today's date") || command == "date" -> {
                    reply = "Today is " + java.text.SimpleDateFormat("EEEE, MMMM d, yyyy", Locale.getDefault()).format(java.util.Date()) + "."
                }
                command.contains("battery level") || command.contains("battery percentage") || command == "battery" -> {
                    val battery = getSystemService(BATTERY_SERVICE) as BatteryManager
                    val level = battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
                    reply = if (level >= 0) "Your battery is at $level percent." else "I couldn't read the battery level."
                }
                command.contains("search my gallery") || command.contains("find a photo") || command.contains("find the picture") -> {
                    reply = "I can open your photo picker, but image-by-image gallery search is not implemented yet."
                }
                else -> return false
            }
        } catch (_: Exception) {
            addLine("Luna", "I couldn't open that on this phone. The app or Android feature may be unavailable.")
            speak("I couldn't open that on this phone.")
            return true
        }
        addLine("You", raw)
        addLine("Luna", reply)
        speak(reply)
        return true
    }

    private fun askGemini(message: String): String {
        history.put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", message))))
        while (history.length() > 16) history.remove(0)
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text",
                "You are Luna, a capable, warm, natural female-voiced personal AI assistant inspired by a futuristic JARVIS. Speak conversationally, intelligently and clearly. Keep spoken replies concise unless detail is requested. Remember the conversation context. Never claim to control the phone or perform actions unless an available tool actually did it. The user is in the Philippines; use Philippine context when relevant."))))
            .put("contents", history)
            .put("generationConfig", JSONObject().put("temperature", 0.7).put("maxOutputTokens", 700))
        val url = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent")
        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20000
            readTimeout = 45000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("x-goog-api-key", apiKey)
        }
        try {
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val response = stream.bufferedReader().use { it.readText() }
            if (code !in 200..299) {
                val serverMessage = try {
                    JSONObject(response).optJSONObject("error")?.optString("message").orEmpty()
                } catch (_: Exception) { "" }
                val detail = serverMessage.ifBlank { response.take(500) }
                throw Exception("Gemini error $code: $detail")
            }
            val json = JSONObject(response)
            val answer = json.getJSONArray("candidates").getJSONObject(0)
                .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text").trim()
            history.put(JSONObject().put("role", "model").put("parts", JSONArray().put(JSONObject().put("text", answer))))
            while (history.length() > 16) history.remove(0)
            return answer
        } finally {
            connection.disconnect()
        }
    }

    private fun addLine(who: String, message: String) {
        conversation.append("$who\n$message\n\n")
    }

    private fun speak(message: String) {
        if (!ttsReady) {
            scheduleListen(900)
            return
        }
        speaking = true
        status.text = "Luna is speaking…"
        tts.speak(message, TextToSpeech.QUEUE_FLUSH, null, "LUNA_REPLY")
    }

    override fun onInit(statusCode: Int) {
        ttsReady = statusCode == TextToSpeech.SUCCESS
        if (ttsReady) {
            tts.language = Locale.US
            // Prefer an installed feminine English voice when the Android TTS engine exposes one.
            val availableVoices = tts.voices.orEmpty()
            val feminineVoice = availableVoices.firstOrNull { voice ->
                val identity = (voice.name + " " + voice.features.joinToString(" ")).lowercase(Locale.US)
                voice.locale.language == "en" &&
                    (identity.contains("female") || identity.contains("woman") ||
                     identity.contains("samantha") || identity.contains("jenny") ||
                     identity.contains("aria") || identity.contains("zira") ||
                     identity.contains("susan"))
            } ?: availableVoices.firstOrNull { voice ->
                voice.locale.language == "en" && voice.locale.country == "US" && !voice.isNetworkConnectionRequired
            }
            if (feminineVoice != null) tts.voice = feminineVoice
            tts.setPitch(1.12f)
            tts.setSpeechRate(0.92f)
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) {
                    runOnUiThread {
                        speaking = false
                        status.text = "Listening"
                        scheduleListen(650)
                    }
                }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    runOnUiThread { speaking = false; scheduleListen(900) }
                }
            })
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) beginSetup()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 100 && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) beginSetup()
        else status.text = "Microphone permission is required"
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        recognitionActive = false
        recognizer?.cancel()
        recognizer?.destroy()
        tts.stop()
        tts.shutdown()
        network.shutdownNow()
        super.onDestroy()
    }
}
