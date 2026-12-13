package dev.swifthome.launcher

import android.accounts.Account
import android.accounts.AccountManager
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import dev.swifthome.launcher.ambient.YouTubeFeed
import java.util.concurrent.Executors

/**
 * "Connect YouTube": shows the short code to type at google.com/device on a
 * phone, then waits until the user approves. Built in code (a few TextViews).
 */
class YouTubeLoginActivity : Activity() {

    private val io = Executors.newSingleThreadExecutor()
    private val ui = Handler(Looper.getMainLooper())
    @Volatile private var running = true

    private lateinit var code: TextView
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val t = TemplateStore(this).current
        val pad = Styles.dp(this, 64)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(pad, pad, pad, pad)
            background = Styles.background(t)
        }
        fun text(size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
            textSize = size
            setTextColor(color)
            gravity = Gravity.CENTER
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }
        root.addView(text(30f, t.text, bold = true).apply { setText(R.string.yt_connect_title) })
        root.addView(
            text(18f, t.textDim).apply {
                setText(R.string.yt_connect_steps)
                setPadding(0, Styles.dp(this@YouTubeLoginActivity, 16), 0, Styles.dp(this@YouTubeLoginActivity, 24))
            },
        )
        code = text(64f, t.text, bold = true).apply {
            letterSpacing = 0.12f
            text = "· · ·"
        }
        root.addView(code)
        status = text(16f, t.textDim).apply {
            setPadding(0, Styles.dp(this@YouTubeLoginActivity, 24), 0, 0)
            setText(R.string.yt_connect_waiting)
        }
        root.addView(status)
        setContentView(root)
        start()
    }

    override fun onDestroy() {
        running = false
        io.shutdownNow()
        super.onDestroy()
    }

    private fun start() {
        val feed = YouTubeFeed(this)
        if (!feed.isConfigured) {
            status.setText(R.string.yt_not_configured)
            return
        }
        // First choice: the Google account already on this TV (no phone, no code).
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(
                AccountManager.newChooseAccountIntent(
                    null, null, arrayOf(YouTubeFeed.GOOGLE_TYPE), null, null, null, null,
                ),
                REQ_ACCOUNT,
            )
            status.setText(R.string.yt_choose_account)
        } catch (_: ActivityNotFoundException) {
            startCodeLogin()
        }
    }

    @Deprecated("Plain Activity result API; this screen has no AndroidX.")
    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        when (requestCode) {
            REQ_ACCOUNT -> {
                val name = data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME)
                if (resultCode == RESULT_OK && name != null) {
                    account = Account(name, YouTubeFeed.GOOGLE_TYPE)
                    connectWithAccount()
                } else {
                    startCodeLogin()
                }
            }
            // Back from Google's "Allow" screen: try again (cancelled -> code sign-in).
            REQ_CONSENT -> if (resultCode == RESULT_OK) connectWithAccount() else startCodeLogin()
        }
    }

    private var account: Account? = null

    private fun connectWithAccount() {
        val acc = account ?: return startCodeLogin()
        status.setText(R.string.yt_connect_waiting)
        io.execute {
            val (token, consent) = try {
                YouTubeFeed(this).connectAccount(acc)
            } catch (_: Exception) {
                null to null
            }
            ui.post {
                when {
                    token != null -> done()
                    consent != null -> try {
                        @Suppress("DEPRECATION")
                        startActivityForResult(consent, REQ_CONSENT)
                    } catch (_: ActivityNotFoundException) {
                        startCodeLogin()
                    }
                    else -> startCodeLogin()
                }
            }
        }
    }

    private fun done() {
        status.setText(R.string.yt_connected)
        ui.postDelayed({ finish() }, 1500)
    }

    /** Fallback: Google's TV sign-in with a short code typed on a phone. */
    private fun startCodeLogin() {
        val feed = YouTubeFeed(this)
        status.setText(R.string.yt_connect_waiting)
        io.execute {
            try {
                val dc = feed.startLogin()
                ui.post { code.text = dc.userCode }
                // Poll at the interval Google asks for, until approved or the code expires.
                while (running) {
                    Thread.sleep(dc.intervalSec * 1000L)
                    if (feed.pollLogin(dc)) {
                        ui.post { done() }
                        return@execute
                    }
                }
            } catch (_: InterruptedException) {
                // Activity closed.
            } catch (_: Exception) {
                ui.post { if (running) status.setText(R.string.yt_connect_failed) }
            }
        }
    }

    private companion object {
        const val REQ_ACCOUNT = 1
        const val REQ_CONSENT = 2
    }
}
