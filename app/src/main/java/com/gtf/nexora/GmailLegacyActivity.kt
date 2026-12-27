package com.gtf.nexora

import androidx.activity.ComponentActivity
import android.content.Context
import android.os.Bundle
import android.graphics.Color
import android.view.Gravity
import android.widget.*
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import org.json.JSONArray
import java.io.IOException
import android.util.Base64

class GmailLegacyActivity : ComponentActivity() {
    private val http = OkHttpClient()
    private var token: String? = null
    private lateinit var status: TextView
    private lateinit var messages: TextView
    private lateinit var recipient: EditText
    private lateinit var body: EditText
    private lateinit var passphrase: EditText

    private val prefs by lazy { getSharedPreferences("nexora_prefs", Context.MODE_PRIVATE) }

    private val authLauncher = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        try {
            val auth = Identity.getAuthorizationClient(this).getAuthorizationResultFromIntent(result.data)
            token = auth.accessToken
            status.text = "اتصال Gmail برقرار شد."
            refreshInbox()
        } catch (e: Exception) {
            status.text = "مجوز صادر نشد: " + e.message
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(7, 10, 25)
        window.navigationBarColor = Color.rgb(7, 10, 25)
        buildUi()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(26, 34, 26, 24)
            setBackgroundColor(Color.rgb(7, 10, 25))
        }

        root.addView(TextView(this).apply {
            text = "NEXORA"
            textSize = 30f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        })
        root.addView(TextView(this).apply {
            text = "MESSENGER · ANDROID"
            textSize = 12f
            setTextColor(Color.CYAN)
            gravity = Gravity.CENTER
        })

        status = TextView(this).apply {
            text = "برای اتصال، مجوز Gmail را از گوگل تأیید کنید."
            setTextColor(Color.LTGRAY)
            setPadding(0, 22, 0, 16)
        }
        root.addView(status)

        root.addView(button("اتصال امن به Google / Gmail") { authorizeGmail() })

        // Passphrase for body encryption
        passphrase = EditText(this).apply {
            hint = "عبارت عبور مشترک (برای رمزنگاری بدنه پیام)"
            setSingleLine()
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            setText(prefs.getString("passphrase", "") ?: "")
        }
        root.addView(passphrase)

        root.addView(button("ذخیره عبارت عبور") {
            val p = passphrase.text.toString()
            prefs.edit().putString("passphrase", p).apply()
            status.text = if (p.isBlank()) "عبارت عبور پاک شد." else "عبارت عبور ذخیره شد."
        })

        recipient = EditText(this).apply {
            hint = "ایمیل گیرنده"
            setSingleLine()
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
        }
        body = EditText(this).apply {
            hint = "پیام شما"
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            minLines = 3
        }
        root.addView(recipient)
        root.addView(body)

        root.addView(button("ارسال پیام رمزشده از طریق Gmail") { sendMessage() })
        root.addView(button("دریافت و رمزگشایی پیام‌های NEXORA") { refreshInbox() })

        messages = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 14f
            setPadding(0, 20, 0, 0)
            text = "هنوز پیامی بارگذاری نشده است."
        }
        root.addView(messages)

        root.addView(TextView(this).apply {
            text = "⚠️ توجه مهم:\n" +
                    "• فقط بدنه پیام با AES-GCM رمزنگاری می‌شود.\n" +
                    "• فراداده ایمیل (فرستنده، گیرنده، موضوع، زمان) برای گوگل قابل مشاهده است.\n" +
                    "• هر دو طرف باید عبارت عبور یکسانی داشته باشند.\n" +
                    "• این رمزنگاری سرتاسری کامل (مثل Signal) نیست.\n" +
                    "• پیام‌رسانی لحظه‌ای نیست و از Gmail به‌عنوان مسیر انتقال استفاده می‌کند."
            setTextColor(Color.rgb(255, 180, 100))
            textSize = 12f
            setPadding(0, 22, 0, 0)
        })

        val scroll = ScrollView(this)
        scroll.addView(root)
        setContentView(scroll)
    }

    private fun button(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        setOnClickListener { action() }
    }

    private fun authorizeGmail() {
        status.text = "درخواست مجوز از Google…"
        val scopes = listOf(
            Scope("openid"), Scope("email"),
            Scope("https://www.googleapis.com/auth/gmail.send"),
            Scope("https://www.googleapis.com/auth/gmail.readonly")
        )
        val request = AuthorizationRequest.builder().setRequestedScopes(scopes).build()
        Identity.getAuthorizationClient(this).authorize(request)
            .addOnSuccessListener { result ->
                if (result.hasResolution()) {
                    val pending = result.pendingIntent ?: return@addOnSuccessListener
                    authLauncher.launch(IntentSenderRequest.Builder(pending.intentSender).build())
                } else {
                    token = result.accessToken
                    status.text = "Gmail متصل شد."
                    refreshInbox()
                }
            }
            .addOnFailureListener { status.text = "اتصال ناموفق: " + it.message }
    }

    private fun sendMessage() {
        val access = token
        val to = recipient.text.toString().trim()
        val plain = body.text.toString()
        val pass = passphrase.text.toString()

        if (access == null) {
            status.text = "ابتدا به Gmail متصل شوید."
            return
        }
        if (!android.util.Patterns.EMAIL_ADDRESS.matcher(to).matches() || plain.isBlank()) {
            status.text = "ایمیل گیرنده و متن پیام را کامل کنید."
            return
        }

        val finalBody = if (pass.isNotBlank()) {
            try {
                CryptoHelper.encrypt(plain, pass)
            } catch (e: Exception) {
                status.text = "خطا در رمزنگاری: " + e.message
                return
            }
        } else {
            plain
        }

        val mail = "To: $to\r\nSubject: NEXORA\r\nMIME-Version: 1.0\r\nContent-Type: text/plain; charset=UTF-8\r\n\r\n$finalBody"
        val encoded = Base64.encodeToString(mail.toByteArray(Charsets.UTF_8), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        val json = JSONObject().put("raw", encoded)
        val req = Request.Builder()
            .url("https://gmail.googleapis.com/gmail/v1/users/me/messages/send")
            .addHeader("Authorization", "Bearer $access")
            .post(json.toString().toRequestBody("application/json".toMediaType()))
            .build()

        status.text = if (pass.isNotBlank()) "در حال ارسال پیام رمزشده…" else "در حال ارسال (بدون رمزنگاری)…"
        http.newCall(req).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                runOnUiThread { status.text = "خطای شبکه: " + e.message }
            }

            override fun onResponse(call: Call, response: Response) {
                response.use {
                    runOnUiThread {
                        status.text = if (it.isSuccessful) {
                            if (pass.isNotBlank()) "پیام رمزشده از طریق Gmail ارسال شد." else "پیام (بدون رمز) ارسال شد."
                        } else {
                            "ارسال ناموفق (${it.code})."
                        }
                    }
                }
            }
        })
    }

    private fun refreshInbox() {
        val access = token ?: run {
            status.text = "ابتدا به Gmail متصل شوید."
            return
        }
        val pass = passphrase.text.toString()
        status.text = "در حال بررسی صندوق ورودی…"

        val req = Request.Builder()
            .url("https://gmail.googleapis.com/gmail/v1/users/me/messages?q=subject%3ANEXORA&maxResults=12")
            .addHeader("Authorization", "Bearer $access")
            .get()
            .build()

        http.newCall(req).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                runOnUiThread { status.text = "خطای شبکه: " + e.message }
            }

            override fun onResponse(call: Call, response: Response) {
                response.use {
                    if (!it.isSuccessful) {
                        runOnUiThread { status.text = "دریافت ناموفق (${it.code})." }
                        return
                    }
                    val ids = JSONObject(it.body?.string().orEmpty()).optJSONArray("messages") ?: JSONArray()
                    val out = StringBuilder()

                    for (i in 0 until ids.length()) {
                        val id = ids.getJSONObject(i).optString("id")
                        // Fetch full message to get body for decryption
                        val detailReq = Request.Builder()
                            .url("https://gmail.googleapis.com/gmail/v1/users/me/messages/$id?format=full")
                            .addHeader("Authorization", "Bearer $access")
                            .get()
                            .build()

                        try {
                            http.newCall(detailReq).execute().use { detail ->
                                if (detail.isSuccessful) {
                                    val obj = JSONObject(detail.body?.string().orEmpty())
                                    val headers = obj.optJSONObject("payload")?.optJSONArray("headers") ?: JSONArray()
                                    var from = "فرستنده نامشخص"
                                    for (j in 0 until headers.length()) {
                                        val h = headers.getJSONObject(j)
                                        if (h.optString("name").equals("From", true)) {
                                            from = h.optString("value")
                                        }
                                    }

                                    val bodyText = extractBody(obj.optJSONObject("payload"))
                                    val displayText = when {
                                        CryptoHelper.isEncrypted(bodyText) -> {
                                            val decrypted = CryptoHelper.decrypt(bodyText, pass)
                                            if (decrypted != null) {
                                                "🔓 $decrypted"
                                            } else {
                                                "🔒 [پیام رمزشده – عبارت عبور اشتباه یا خالی است]"
                                            }
                                        }
                                        else -> bodyText.ifBlank { obj.optString("snippet") }
                                    }

                                    out.append("• ").append(from).append("\n")
                                        .append(displayText).append("\n\n")
                                }
                            }
                        } catch (e: Exception) {
                            out.append("• خطا در خواندن پیام: ${e.message}\n\n")
                        }
                    }

                    runOnUiThread {
                        messages.text = if (out.isEmpty()) "پیام NEXORA پیدا نشد." else out.toString()
                        status.text = "صندوق ورودی به‌روزرسانی شد."
                    }
                }
            }
        })
    }

    /** Extract plain text body from Gmail payload (handles simple and multipart). */
    private fun extractBody(payload: JSONObject?): String {
        if (payload == null) return ""
        val mimeType = payload.optString("mimeType")
        val bodyData = payload.optJSONObject("body")?.optString("data")

        if (!bodyData.isNullOrBlank() && (mimeType.startsWith("text/plain") || mimeType.isBlank())) {
            return try {
                String(Base64.decode(bodyData, Base64.URL_SAFE or Base64.NO_WRAP), Charsets.UTF_8)
            } catch (e: Exception) {
                ""
            }
        }

        val parts = payload.optJSONArray("parts") ?: return ""
        for (i in 0 until parts.length()) {
            val part = parts.getJSONObject(i)
            val partMime = part.optString("mimeType")
            if (partMime == "text/plain") {
                val data = part.optJSONObject("body")?.optString("data") ?: continue
                return try {
                    String(Base64.decode(data, Base64.URL_SAFE or Base64.NO_WRAP), Charsets.UTF_8)
                } catch (e: Exception) {
                    continue
                }
            }
            // recursive for nested multipart
            val nested = extractBody(part)
            if (nested.isNotBlank()) return nested
        }
        return ""
    }
}
