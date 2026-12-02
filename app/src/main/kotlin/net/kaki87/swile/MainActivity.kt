package net.kaki87.swile

import android.app.Activity
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class MainActivity : Activity() {
    private lateinit var session: Session
    private lateinit var api: Api

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Palette.init(this)
        session = Session(this)
        api = Api(session)
        if (session.token != null) showDashboard() else showLogin()
    }

    private fun background(thread: () -> Unit) = Thread(thread).start()

    private fun showLogin(error: String? = null) {
        val email = field("Email", InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS).apply { setText(session.email) }
        val password = field("Password", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD).apply {
            setText(session.savedPassword ?: "")
        }
        val remember = CheckBox(this).apply {
            text = "Remember password"
            setTextColor(Palette.MUTED)
            isChecked = session.savedPassword != null
        }
        val code = field("Confirmation code", InputType.TYPE_CLASS_NUMBER).apply { visibility = View.GONE }
        val message = text(error ?: "", 13f, Palette.ERROR)
        val submit = Button(this).apply { text = "Sign in" }

        submit.setOnClickListener {
            submit.isEnabled = false
            message.text = ""
            val e = email.text.toString().trim()
            val p = password.text.toString()
            val c = code.text.toString().trim()
            val keep = remember.isChecked
            background {
                try {
                    api.login(e, p, c.ifBlank { null })
                    session.savedPassword = if (keep) p else null
                    runOnUiThread { showDashboard() }
                } catch (ex: ApiException) {
                    runOnUiThread {
                        val needsCode = ex.code == "missing_authentication_code" ||
                            (ex.message ?: "").contains("authentication_code", true) ||
                            (ex.message ?: "").contains("code", true) && ex.status == 401
                        if (needsCode && code.visibility != View.VISIBLE) {
                            code.visibility = View.VISIBLE
                            message.setTextColor(Palette.MUTED)
                            message.text = "A confirmation code was sent to your email."
                        } else {
                            message.setTextColor(Palette.ERROR)
                            message.text = ex.message ?: "Network error"
                        }
                        submit.isEnabled = true
                    }
                } catch (ex: Exception) {
                    runOnUiThread {
                        message.setTextColor(Palette.ERROR)
                        message.text = ex.message ?: "Network error"
                        submit.isEnabled = true
                    }
                }
            }
        }

        setContentView(ScrollView(this).apply {
            setBackgroundColor(Palette.BG)
            fitSystemBars()
            addView(column(24).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                addView(text("Swile", 28f, Palette.ACCENT, bold = true))
                addView(text("Sign in to view your balances and operations in read-only mode.", 14f, Palette.MUTED))
                addView(email); addView(password); addView(remember); addView(code); addView(message); addView(submit)
            })
        })
    }

    private fun showDashboard() {
        val content = column()
        val status = text("Loading…", 14f, Palette.MUTED).apply { setPadding(dp(16), dp(16), dp(16), 0) }
        val refresh = iconButton(R.drawable.ic_refresh, "Refresh")
        val logout = iconButton(R.drawable.ic_logout, "Sign out")
        refresh.setOnClickListener { load(content, status) }
        logout.setOnClickListener { session.clearToken(); showLogin() }

        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Palette.BG)
            fitSystemBars()
            addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(8), dp(8), dp(8))
                addView(text("Swile", 22f, Palette.ACCENT, bold = true).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
                addView(refresh); addView(logout)
            })
            addView(column().apply {
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
                addView(status)
                addView(content.apply {
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
                })
            })
        })
        load(content, status)
    }

    private fun load(content: LinearLayout, status: TextView) {
        status.text = "Loading…"
        status.visibility = View.VISIBLE
        background {
            try {
                val dashboard = loadSwileDashboard(api)
                runOnUiThread {
                    content.removeAllViews()
                    content.addView(dashboardView(dashboard, session.token))
                    status.visibility = View.GONE
                }
            } catch (ex: ApiException) {
                if (ex.status == 401 && api.refresh()) {
                    try {
                        val dashboard = loadSwileDashboard(api)
                        runOnUiThread {
                            content.removeAllViews()
                            content.addView(dashboardView(dashboard, session.token))
                            status.visibility = View.GONE
                        }
                        return@background
                    } catch (_: Exception) {}
                }
                runOnUiThread {
                    if (ex.status == 401) { session.clearToken(); showLogin("Session expired, sign in again.") }
                    else status.text = ex.message
                }
            } catch (ex: Exception) {
                runOnUiThread { status.text = ex.message ?: "Network error" }
            }
        }
    }

    private fun field(hint: String, type: Int) = EditText(this).apply {
        this.hint = hint
        isSingleLine = true
        inputType = type
    }
}
