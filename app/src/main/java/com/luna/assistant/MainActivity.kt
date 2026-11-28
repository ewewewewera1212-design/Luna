package com.luna.assistant

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.*
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private val prefs by lazy { getSharedPreferences("trader_settings", MODE_PRIVATE) }
    private lateinit var status: TextView
    private lateinit var gatewayText: TextView
    private lateinit var startButton: Button
    private lateinit var stopButton: Button
    private var monitoring = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(7, 12, 23)
        window.navigationBarColor = Color.rgb(7, 12, 23)
        buildUi()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(18))
            setBackgroundColor(Color.rgb(7, 12, 23))
        }
        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(content)

        val top = TextView(this).apply {
            text = "IBKR  /  FREE TRADER"
            textSize = 12f; letterSpacing = .16f
            setTextColor(Color.rgb(119, 218, 207))
            typeface = Typeface.DEFAULT_BOLD
        }
        content.addView(top)
        content.addView(TextView(this).apply {
            text = "Trading cockpit"
            textSize = 30f; setTextColor(Color.WHITE)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setPadding(0, dp(7), 0, dp(3))
        })
        status = TextView(this).apply {
            text = "PAPER MODE  •  NOT CONNECTED"
            textSize = 11f; letterSpacing = .08f
            setTextColor(Color.rgb(255, 202, 112))
            setPadding(0, dp(4), 0, dp(18))
        }
        content.addView(status)

        val account = panel()
        account.addView(sectionTitle("ACCOUNT OVERVIEW"))
        account.addView(TextView(this).apply {
            text = "Account balance"; textSize = 12f; setTextColor(muted())
            setPadding(0, dp(14), 0, dp(3))
        })
        account.addView(TextView(this).apply {
            text = "— — —"; textSize = 30f; setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
        })
        val pnl = TextView(this).apply {
            text = "Unrealized P/L     — — —       Today's P/L     — — —"
            textSize = 12f; setTextColor(Color.rgb(180, 194, 216))
            setPadding(0, dp(10), 0, dp(2))
        }
        account.addView(pnl)
        content.addView(account)

        val markets = panel()
        markets.addView(sectionTitle("FOREX WATCHLIST"))
        markets.addView(TextView(this).apply {
            text = "PAIR                         BID                 ASK"
            textSize = 10f; setTextColor(muted())
            setPadding(0, dp(15), 0, dp(7))
        })
        listOf("EUR / USD", "GBP / USD", "USD / JPY").forEach { pair ->
            markets.addView(TextView(this).apply {
                text = "$pair                     — — —             — — —"
                textSize = 15f; setTextColor(Color.WHITE)
                setPadding(0, dp(10), 0, dp(10))
            })
            markets.addView(View(this).apply { setBackgroundColor(Color.rgb(36, 49, 69)) },
                LinearLayout.LayoutParams(-1, dp(1)))
        }
        markets.addView(TextView(this).apply {
            text = "No market feed connected. Prices are intentionally blank—not simulated."
            textSize = 11f; setTextColor(muted())
            setPadding(0, dp(12), 0, dp(2))
        })
        content.addView(markets)

        val controls = panel()
        controls.addView(sectionTitle("AUTOMATION CONTROL"))
        controls.addView(TextView(this).apply {
            text = "Start and stop the paper-mode monitor. Order execution stays disabled until a verified IBKR paper connection and risk checks are implemented."
            textSize = 12f; setTextColor(muted())
            setPadding(0, dp(12), 0, dp(12))
        })
        startButton = Button(this).apply {
            text = "START MONITOR"
            isAllCaps = false
            setOnClickListener {
                monitoring = true
                status.text = "MONITOR ON  •  PAPER MODE  •  NO ORDERS"
                status.setTextColor(Color.rgb(119, 218, 207))
                startButton.isEnabled = false
                stopButton.isEnabled = true
            }
        }
        stopButton = Button(this).apply {
            text = "STOP"
            isAllCaps = false
            isEnabled = false
            setOnClickListener {
                monitoring = false
                status.text = "MONITOR STOPPED  •  PAPER MODE"
                status.setTextColor(Color.rgb(255, 202, 112))
                startButton.isEnabled = true
                stopButton.isEnabled = false
            }
        }
        controls.addView(startButton, LinearLayout.LayoutParams(-1, dp(52)))
        controls.addView(stopButton, LinearLayout.LayoutParams(-1, dp(48)))
        content.addView(controls)

        val connection = panel()
        connection.addView(sectionTitle("BROKER CONNECTION"))
        gatewayText = TextView(this).apply {
            text = "Gateway URL: " + (prefs.getString("gateway", "")?.ifBlank { "Not configured" } ?: "Not configured")
            textSize = 12f; setTextColor(muted()); setPadding(0, dp(12), 0, dp(10))
        }
        connection.addView(gatewayText)
        val connect = Button(this).apply {
            text = "SET UP IBKR GATEWAY"; isAllCaps = false
            setOnClickListener { configureGateway() }
        }
        connection.addView(connect, LinearLayout.LayoutParams(-1, dp(48)))
        content.addView(connection)

        content.addView(TextView(this).apply {
            text = "SAFETY: This build cannot place trades. It does not invent prices or P/L. IBKR Client Portal Gateway, an authenticated paper session, market-data permissions and contract IDs are required before live broker data can be displayed. Never enter your IBKR password or API credentials into this app."
            textSize = 11f; setTextColor(Color.rgb(144, 160, 184))
            setPadding(dp(4), dp(16), dp(4), dp(20))
        })
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        stopButton.isEnabled = false
    }

    private fun configureGateway() {
        val input = EditText(this).apply {
            hint = "https://your-trusted-gateway:5000"
            setSingleLine(true)
            setText(prefs.getString("gateway", ""))
        }
        AlertDialog.Builder(this)
            .setTitle("IBKR Client Portal Gateway")
            .setMessage("Enter the HTTPS address of your own trusted Client Portal Gateway. This app does not host the gateway or collect your broker password.")
            .setView(input)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save") { _, _ ->
                val value = input.text.toString().trim().trimEnd('/')
                if (!value.startsWith("https://")) {
                    Toast.makeText(this, "Use a trusted HTTPS gateway address.", Toast.LENGTH_LONG).show()
                } else {
                    prefs.edit().putString("gateway", value).apply()
                    gatewayText.text = "Gateway URL: $value"
                    status.text = "GATEWAY ADDRESS SAVED  •  NOT YET VERIFIED"
                }
            }.show()
    }

    private fun panel() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(16), dp(16), dp(16))
        background = GradientDrawable().apply {
            setColor(Color.rgb(16, 25, 42))
            cornerRadius = dp(18).toFloat()
            setStroke(dp(1), Color.rgb(39, 57, 82))
        }
        val params = LinearLayout.LayoutParams(-1, -2)
        params.bottomMargin = dp(14)
        layoutParams = params
    }

    private fun sectionTitle(value: String) = TextView(this).apply {
        text = value; textSize = 11f; letterSpacing = .12f
        setTextColor(Color.rgb(119, 218, 207)); typeface = Typeface.DEFAULT_BOLD
    }

    private fun muted() = Color.rgb(151, 168, 192)
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        worker.shutdownNow()
        super.onDestroy()
    }
}
