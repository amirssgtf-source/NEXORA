package com.gtf.nexora

import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.credentials.*
import androidx.lifecycle.lifecycleScope
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import org.json.JSONArray
import java.security.SecureRandom
import android.util.Base64
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val http = OkHttpClient.Builder().retryOnConnectionFailure(true).build()
    private val credentialManager by lazy { CredentialManager.create(this) }
    private val mainHandler = Handler(Looper.getMainLooper())
    private var sessionToken: String? = null
    private var currentUserId: String? = null
    private var deviceIdentity: E2eeHelper.Identity? = null
    private var liveSocket: WebSocket? = null
    private var liveConversationId: String? = null
    private var reconnectAttempt = 0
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
        if (apiBaseUrl.isBlank()) status.text = "آدرس API آزمایشی هنوز تنظیم نشده است."
    }

    override fun onDestroy() {
        liveSocket?.close(1000, "activity destroyed")
        liveSocket = null
        super.onDestroy()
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
            text = "CLOUDFLARE · LIVE · E2EE"; textSize = 12f; setTextColor(Color.CYAN); gravity = Gravity.CENTER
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
        root.addView(button("بازکردن گفتگوی زنده و دریافت پیام‌ها") { loadMessages() })
        passphrase = editText("عبارت عبور پیام‌های قدیمی (اختیاری)")
        passphrase.inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        root.addView(passphrase)
        messageInput = editText("متن پیام")
        messageInput.minLines = 3
        root.addView(messageInput)
        root.addView(button("ارسال رمز‌شده") { sendMessage() })
        messages = textView("پیام‌ها اینجا نمایش داده می‌شوند.")
        root.addView(messages)
        root.addView(TextView(this).apply {
            text = "پیام‌های جدید برای هر دستگاه به‌صورت جداگانه رمز می‌شوند. کلید خصوصی دستگاه روی گوشی و با Android Keystore محافظت می‌شود. پیام‌های قدیمی ممکن است همچنان به عبارت عبور قبلی نیاز داشته باشند."
            setTextColor(Color.rgb(150, 210, 255)); textSize = 12f; setPadding(0, 22, 0, 0)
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
            currentUserId = user.optString("id").takeIf { it.isNotBlank() }
            deviceIdentity = E2eeHelper.loadOrCreate(this)
            E2eeHelper.setIdentity(deviceIdentity!!)
            val identity = deviceIdentity!!
            request(
                "POST",
                "/v1/devices/register",
                JSONObject().put("device_id", identity.deviceId).put("public_key", identity.publicKey),
                true
            )
            runOnUiThread {
                account.text = user.optString("display_name") + " · " + user.optString("email")
                status.text = "ورود موفق؛ کلید امن این دستگاه ثبت شد."
            }
            loadConversations()
        }
    }

    private fun signOut() {
        if (sessionToken == null) { status.text = "نشست فعالی وجود ندارد."; return }
        runApi("در حال خروج…") {
            liveSocket?.close(1000, "signed out")
            liveSocket = null
            liveConversationId = null
            request("POST", "/v1/auth/logout", JSONObject(), true)
            sessionToken = null
            currentUserId = null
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
                    .append("\\nشناسه: ").append(item.optString("id")).append("\\n\\n")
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
        val legacyPassphrase = passphrase.text.toString()
        runApi("در حال دریافت پیام‌ها…") {
            val rows = request("GET", "/v1/conversations/" + id + "/messages?limit=50", null, true)
                .optJSONArray("messages") ?: JSONArray()
            val output = StringBuilder()
            val identity = deviceIdentity ?: E2eeHelper.loadOrCreate(this).also {
                deviceIdentity = it
                E2eeHelper.setIdentity(it)
            }
            for (i in rows.length() - 1 downTo 0) {
                val item = rows.optJSONObject(i) ?: continue
                val senderId = item.optString("sender_id")
                val encrypted = item.optString("body_ciphertext")
                val plain = E2eeHelper.decryptForThisDevice(encrypted, id, senderId, identity)
                    ?: CryptoHelper.decrypt(encrypted, legacyPassphrase)
                output.append(senderId).append(": ")
                    .append(plain ?: "[این پیام برای دستگاه دیگری رمز شده یا کلید/عبارت عبور در دسترس نیست]")
                    .append("\\n\\n")
            }
            runOnUiThread {
                messages.text = if (output.isEmpty()) "هنوز پیامی در این گفتگو نیست." else output.toString()
                status.text = "پیام‌ها دریافت شدند؛ اتصال زنده در حال برقراری است."
            }
            connectLive(id)
        }
    }

    private fun sendMessage() {
        val id = conversationId.text.toString().trim()
        val plain = messageInput.text.toString()
        val userId = currentUserId
        val identity = deviceIdentity
        if (sessionToken == null || userId == null || identity == null) {
            status.text = "ابتدا وارد NEXORA شوید."; return
        }
        if (!isUuid(id) || plain.isBlank()) {
            status.text = "شناسه گفتگو و متن پیام را وارد کنید."; return
        }
        runApi("در حال رمزنگاری برای دستگاه‌های اعضا…") {
            val devices = request("GET", "/v1/conversations/" + id + "/devices", null, true)
                .optJSONArray("devices") ?: JSONArray()
            if (devices.length() == 0) throw IllegalStateException("هیچ کلید دستگاهی برای اعضای گفتگو ثبت نشده است")
            for (index in 0 until devices.length()) {
                val row = devices.optJSONObject(index)
                if (row == null || row.isNull("device_id") || row.isNull("public_key")) {
                    throw IllegalStateException("همه اعضای گفتگو باید حداقل یک‌بار با نسخه جدید وارد شوند تا کلید امن دستگاهشان ثبت شود")
                }
            }
            val hasSelf = (0 until devices.length()).any {
                devices.optJSONObject(it)?.optString("device_id") == identity.deviceId
            }
            if (!hasSelf) throw IllegalStateException("کلید دستگاه فعلی در فهرست گفتگو نیست؛ دوباره وارد شوید")
            val encrypted = E2eeHelper.encryptForDevices(plain, id, userId, devices)
            val payload = JSONObject()
                .put("body_ciphertext", encrypted)
                .put("client_nonce", createNonce())
            request("POST", "/v1/conversations/" + id + "/messages", payload, true)
            runOnUiThread { messageInput.setText(""); status.text = "پیام به‌صورت رمز‌شده ارسال شد." }
            loadMessages()
        }
    }

    private fun connectLive(id: String) {
        val token = sessionToken ?: return
        if (liveConversationId == id && liveSocket != null) return
        liveSocket?.close(1000, "switch conversation")
        liveConversationId = id
        val wsBase = apiBaseUrl.replaceFirst("https://", "wss://").replaceFirst("http://", "ws://")
        val request = Request.Builder()
            .url(wsBase + "/v1/conversations/" + id + "/live")
            .header("Authorization", "Bearer " + token)
            .build()
        liveSocket = http.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                reconnectAttempt = 0
                runOnUiThread { status.text = "اتصال زنده NEXORA برقرار شد." }
            }
            override fun onMessage(webSocket: WebSocket, text: String) {
                try {
                    val event = JSONObject(text)
                    if (event.optString("type") == "message_created" &&
                        event.optString("conversation_id") == liveConversationId) {
                        runOnUiThread { loadMessages() }
                    }
                } catch (_: Exception) { }
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (liveConversationId != id || sessionToken == null) return
                val delay = (1000L shl reconnectAttempt.coerceAtMost(5)).coerceAtMost(30000L)
                reconnectAttempt++
                runOnUiThread { status.text = "اتصال زنده قطع شد؛ تلاش مجدد…" }
                mainHandler.postDelayed({ if (liveConversationId == id && sessionToken != null) {
                    liveSocket = null
                    connectLive(id)
                } }, delay)
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (liveSocket === webSocket) liveSocket = null
            }
        })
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
