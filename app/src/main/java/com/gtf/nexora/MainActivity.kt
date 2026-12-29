package com.gtf.nexora

import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.credentials.*
import androidx.lifecycle.lifecycleScope
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import org.json.JSONArray
import java.security.SecureRandom
import android.util.Base64
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val http = OkHttpClient()
    private val credentialManager by lazy { CredentialManager.create(this) }
    private var sessionToken: String? = null
    private lateinit var status: TextView
    private lateinit var account: TextView
    private lateinit var conversationId: EditText
    private lateinit var messageInput: EditText
    private lateinit var passphrase: EditText
    private lateinit var messages: TextView
    private lateinit var conversations: TextView
    private val apiBaseUrl get() = BuildConfig.NEXORA_API_BASE_URL.trim().trimEnd('/')
    private val webClientId get() = BuildConfig.GOOGLE_OAUTH_CLIENT_ID.trim()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(7, 10, 25)
        window.navigationBarColor = Color.rgb(7, 10, 25)
        buildUi()
        if (apiBaseUrl.isBlank()) status.text = "آدرس API آزمایشی هنوز تنظیم نشده است؛ Gmail از برنامه حذف شده است."
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(26, 34, 26, 24)
            setBackgroundColor(Color.rgb(7, 10, 25))
        }
        root.addView(TextView(this).apply {
            text = "NEXORA"; textSize = 30f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
        })
        root.addView(TextView(this).apply {
            text = "CLOUDFLARE MESSENGER"; textSize = 12f; setTextColor(Color.CYAN); gravity = Gravity.CENTER
        })
        status = textView("برای ورود، حساب Google خود را تأیید کنید.")
        root.addView(status)
        account = textView("وارد نشده‌اید")
        root.addView(account)
        root.addView(button("ورود با Google") { signIn() })
        root.addView(button("خروج از NEXORA") { signOut() })
        root.addView(button("به‌روزرسانی گفتگوها") { loadConversations() })
        conversations = textView("گفتگویی بارگذاری نشده است.")
        root.addView(conversations)
        conversationId = editText("شناسه گفتگوی NEXORA")
        root.addView(conversationId)
        root.addView(button("دریافت پیام‌های گفتگو") { loadMessages() })
        passphrase = editText("عبارت عبور مشترک برای رمزنگاری پیام")
        passphrase.inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        root.addView(passphrase)
        messageInput = editText("متن پیام")
        messageInput.minLines = 3
        root.addView(messageInput)
        root.addView(button("ارسال پیام به Cloudflare") { sendMessage() })
        messages = textView("پیام‌ها اینجا نمایش داده می‌شوند.")
        root.addView(messages)
        root.addView(TextView(this).apply {
            text = "پیام‌ها از طریق API اختصاصی NEXORA روی Cloudflare منتقل می‌شوند. این نسخه هنوز ارسال زنده، اعلان فوری، جستجوی کاربران و WebSocket را ندارد. رمزنگاری فعلی فقط AES-GCM با عبارت عبور مشترک است و رمزنگاری سرتاسری کامل محسوب نمی‌شود."
            setTextColor(Color.rgb(255, 190, 120)); textSize = 12f; setPadding(0, 22, 0, 0)
        })
        ScrollView(this).also { it.addView(root); setContentView(it) }
    }

    private fun button(label: String, action: () -> Unit) = Button(this).apply {
        text = label; setOnClickListener { action() }
    }
    private fun textView(value: String) = TextView(this).apply {
        text = value; setTextColor(Color.WHITE); textSize = 14f; setPadding(0, 14, 0, 14)
    }
    private fun editText(label: String) = EditText(this).apply {
        hint = label; setTextColor(Color.WHITE); setHintTextColor(Color.GRAY)
    }

    private fun signIn() {
        if (!configurationReady()) return
        if (webClientId.isBlank()) {
            status.text = "Google OAuth Web Client ID هنوز در تنظیمات ساخت اندروید قرار نگرفته است."
            return
        }
        status.text = "در حال بازکردن ورود Google…"
        lifecycleScope.launch {
            try {
                val nonce = createNonce()
                val option = GetGoogleIdOption.Builder()
                    .setFilterByAuthorizedAccounts(false)
                    .setServerClientId(webClientId)
                    .setNonce(nonce)
                    .setAutoSelectEnabled(false)
                    .build()
                val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
                val result = credentialManager.getCredential(this@MainActivity, request)
                val credential = result.credential
                if (credential !is CustomCredential ||
                    credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                    status.text = "نوع اعتبارنامه Google پشتیبانی نمی‌شود."
                    return@launch
                }
                exchangeGoogleToken(GoogleIdTokenCredential.createFrom(credential.data).idToken, nonce)
            } catch (e: Exception) {
                status.text = "ورود Google انجام نشد: " + (e.localizedMessage ?: "خطای نامشخص")
            }
        }
    }

    private fun exchangeGoogleToken(idToken: String, nonce: String) {
        runApi("در حال تأیید حساب در NEXORA…") {
            val payload = JSONObject().put("id_token", idToken).put("nonce", nonce)
            val response = request("POST", "/v1/auth/google", payload, false)
            sessionToken = response.getString("access_token")
            val user = response.optJSONObject("user") ?: JSONObject()
            runOnUiThread {
                account.text = user.optString("display_name") + " · " + user.optString("email")
                status.text = "ورود به NEXORA موفق بود."
            }
            loadConversations()
        }
    }

    private fun signOut() {
        if (sessionToken == null) { status.text = "نشست فعالی وجود ندارد."; return }
        runApi("در حال خروج…") {
            request("POST", "/v1/auth/logout", JSONObject(), true)
            sessionToken = null
            runOnUiThread {
                account.text = "وارد نشده‌اید"
                conversations.text = "گفتگویی بارگذاری نشده است."
                messages.text = "پیام‌ها اینجا نمایش داده می‌شوند."
                status.text = "از NEXORA خارج شدید."
            }
        }
    }

    private fun loadConversations() {
        if (sessionToken == null) { status.text = "ابتدا وارد NEXORA شوید."; return }
        runApi("در حال دریافت گفتگوها…") {
            val rows = request("GET", "/v1/conversations", null, true).optJSONArray("conversations") ?: JSONArray()
            val output = StringBuilder()
            for (i in 0 until rows.length()) {
                val item = rows.optJSONObject(i) ?: continue
                output.append(item.optString("title").ifBlank { item.optString("kind") })
                    .append("\nشناسه: ").append(item.optString("id")).append("\n\n")
            }
            runOnUiThread {
                conversations.text = if (output.isEmpty()) "هنوز گفتگویی ندارید." else output.toString()
                status.text = "فهرست گفتگوها به‌روزرسانی شد."
            }
        }
    }

    private fun loadMessages() {
        val id = conversationId.text.toString().trim()
        if (sessionToken == null) { status.text = "ابتدا وارد NEXORA شوید."; return }
        if (!isUuid(id)) { status.text = "شناسه گفتگوی معتبر وارد کنید."; return }
        runApi("در حال دریافت پیام‌ها…") {
            val rows = request("GET", "/v1/conversations/" + id + "/messages?limit=50", null, true)
                .optJSONArray("messages") ?: JSONArray()
            val output = StringBuilder()
            val pass = passphrase.text.toString()
            for (i in rows.length() - 1 downTo 0) {
                val item = rows.optJSONObject(i) ?: continue
                val plain = CryptoHelper.decrypt(item.optString("body_ciphertext"), pass)
                output.append(item.optString("sender_id")).append(": ")
                    .append(plain ?: "[پیام رمز‌شده؛ عبارت عبور نامعتبر یا متفاوت است]")
                    .append("\n\n")
            }
            runOnUiThread {
                messages.text = if (output.isEmpty()) "هنوز پیامی در این گفتگو نیست." else output.toString()
                status.text = "پیام‌ها دریافت شدند."
            }
        }
    }

    private fun sendMessage() {
        val id = conversationId.text.toString().trim()
        val plain = messageInput.text.toString()
        val pass = passphrase.text.toString()
        if (sessionToken == null) { status.text = "ابتدا وارد NEXORA شوید."; return }
        if (!isUuid(id) || plain.isBlank() || pass.isBlank()) {
            status.text = "شناسه گفتگو، متن پیام و عبارت عبور را وارد کنید."; return
        }
        runApi("در حال ارسال پیام به Cloudflare…") {
            val payload = JSONObject()
                .put("body_ciphertext", CryptoHelper.encrypt(plain, pass))
                .put("client_nonce", createNonce())
            request("POST", "/v1/conversations/" + id + "/messages", payload, true)
            runOnUiThread { messageInput.setText(""); status.text = "پیام در سرور NEXORA ثبت شد." }
            loadMessages()
        }
    }

    private fun request(method: String, path: String, payload: JSONObject?, authenticated: Boolean): JSONObject {
        val body = payload?.toString()?.toRequestBody("application/json; charset=utf-8".toMediaType())
        val builder = Request.Builder().url(apiBaseUrl + path).header("Accept", "application/json")
        if (authenticated) sessionToken?.let { builder.header("Authorization", "Bearer " + it) }
        when (method) {
            "POST" -> builder.post(body ?: "{}".toRequestBody("application/json; charset=utf-8".toMediaType()))
            "PUT" -> builder.put(body ?: "{}".toRequestBody("application/json; charset=utf-8".toMediaType()))
            else -> builder.get()
        }
        http.newCall(builder.build()).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            val parsed = try { JSONObject(raw) } catch (_: Exception) { JSONObject() }
            if (!response.isSuccessful) throw IllegalStateException(
                parsed.optString("error").ifBlank { "HTTP " + response.code }
            )
            return parsed
        }
    }

    private fun runApi(progress: String, action: () -> Unit) {
        if (!configurationReady()) return
        runOnUiThread { status.text = progress }
        Thread {
            try { action() }
            catch (e: Exception) {
                runOnUiThread { status.text = "خطا: " + (e.localizedMessage ?: "ارتباط با سرور ناموفق بود") }
            }
        }.start()
    }

    private fun configurationReady(): Boolean {
        if (apiBaseUrl.isBlank()) {
            runOnUiThread { status.text = "آدرس API آزمایشی Cloudflare هنوز تنظیم نشده است." }
            return false
        }
        return true
    }

    private fun createNonce(): String {
        val bytes = ByteArray(32)
        SecureRandom().nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    private fun isUuid(value: String): Boolean =
        Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[1-8][0-9a-fA-F]{3}-[89abAB][0-9a-fA-F]{3}-[0-9a-fA-F]{12}$").matches(value)
}
