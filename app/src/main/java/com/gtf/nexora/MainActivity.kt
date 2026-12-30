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
    private lateinit var conversations: LinearLayout
    private lateinit var chatPanel: LinearLayout
    private lateinit var chatTitle: TextView
    private val apiBaseUrl get() = BuildConfig.NEXORA_API_BASE_URL.trim().trimEnd('/')
    private val webClientId get() = BuildConfig.GOOGLE_OAUTH_CLIENT_ID.trim()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(244, 247, 252)
        window.navigationBarColor = Color.rgb(244, 247, 252)
        buildUi()
        if (apiBaseUrl.isBlank()) status.text = "آدرس API آزمایشی هنوز تنظیم نشده است."
    }

    override fun onDestroy() {
        liveSocket?.close(1000, "activity destroyed")
        liveSocket = null
        super.onDestroy()
    }

    private fun buildUi() {
        val ink = Color.rgb(25, 39, 61)
        val muted = Color.rgb(112, 127, 149)
        val blue = Color.rgb(35, 112, 224)
        val pale = Color.rgb(239, 245, 253)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(247, 249, 252))
            layoutDirection = android.view.View.LAYOUT_DIRECTION_RTL
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            setBackgroundColor(Color.WHITE)
        }
        val brand = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        brand.addView(TextView(this).apply {
            text = "پیام‌رسان"
            textSize = 24f
            setTextColor(ink)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        })
        brand.addView(TextView(this).apply {
            text = "گفت‌وگوهای شما"
            textSize = 12f
            setTextColor(muted)
        })
        header.addView(brand)
        header.addView(TextView(this).apply {
            text = "N"
            textSize = 22f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            background = rounded(blue, 16)
            layoutParams = LinearLayout.LayoutParams(dp(46), dp(46))
        })
        root.addView(header)

        val accountBar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(12))
            setBackgroundColor(Color.WHITE)
        }
        account = TextView(this).apply {
            text = "مهمان"
            textSize = 14f
            setTextColor(ink)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        status = TextView(this).apply {
            text = "برای شروع با حساب گوگل وارد شوید."
            textSize = 11f
            setTextColor(muted)
            setPadding(0, dp(3), 0, 0)
        }
        accountBar.addView(account)
        accountBar.addView(status)
        val authActions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        authActions.addView(actionButton("ورود با گوگل", blue) { signIn() },
            LinearLayout.LayoutParams(0, dp(42), 1f).apply { marginEnd = dp(5) })
        authActions.addView(actionButton("خروج", pale) { signOut() }.apply { setTextColor(ink) },
            LinearLayout.LayoutParams(0, dp(42), 1f).apply { marginStart = dp(5) })
        accountBar.addView(authActions, marginParams(-1, -2, 0, 10, 0, 0))
        root.addView(accountBar)
        root.addView(android.view.View(this).apply { setBackgroundColor(Color.rgb(235, 240, 247)) },
            LinearLayout.LayoutParams(-1, dp(1)))

        val listPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(12))
        }
        val listHeading = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        listHeading.addView(TextView(this).apply {
            text = "گفت‌وگوها"
            textSize = 21f
            setTextColor(ink)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        listHeading.addView(actionButton("تازه‌سازی", pale) { loadConversations() }.apply {
            setTextColor(blue)
            textSize = 12f
        }, LinearLayout.LayoutParams(dp(92), dp(38)))
        listPanel.addView(listHeading)

        val search = EditText(this).apply {
            hint = "جست‌وجوی گفتگو"
            textSize = 14f
            singleLine = true
            setTextColor(ink)
            setHintTextColor(muted)
            setPadding(dp(14), 0, dp(14), 0)
            background = rounded(Color.WHITE, 15)
        }
        listPanel.addView(search, marginParams(-1, dp(48), 0, 14, 0, 12))
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val query = s?.toString()?.trim().orEmpty()
                for (index in 0 until conversations.childCount) {
                    val child = conversations.getChildAt(index)
                    val title = child.tag?.toString().orEmpty()
                    child.visibility = if (query.isBlank() || title.contains(query, ignoreCase = true))
                        android.view.View.VISIBLE else android.view.View.GONE
                }
            }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })

        conversations = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        listPanel.addView(conversations)
        val listScroll = ScrollView(this).apply {
            isFillViewport = true
            addView(listPanel)
        }
        root.addView(listScroll, LinearLayout.LayoutParams(-1, 0, 1f))

        chatPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = android.view.View.GONE
            setPadding(dp(14), dp(12), dp(14), dp(14))
        }
        val chatToolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = rounded(Color.WHITE, 16)
        }
        chatToolbar.addView(actionButton("بازگشت", pale) {
            chatPanel.visibility = android.view.View.GONE
            listScroll.visibility = android.view.View.VISIBLE
        }.apply { setTextColor(blue); textSize = 12f },
            LinearLayout.LayoutParams(dp(76), dp(40)))
        chatTitle = TextView(this).apply {
            text = "گفت‌وگو"
            textSize = 16f
            setTextColor(ink)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), 0, dp(12), 0)
        }
        chatToolbar.addView(chatTitle)
        chatPanel.addView(chatToolbar)

        messages = TextView(this).apply {
            text = "هنوز پیامی در این گفتگو نیست."
            textSize = 14f
            setTextColor(ink)
            setPadding(dp(14), dp(16), dp(14), dp(16))
            background = rounded(Color.WHITE, 16)
            gravity = Gravity.TOP or Gravity.START
        }
        val messageScroll = ScrollView(this).apply {
            addView(messages)
        }
        chatPanel.addView(messageScroll, LinearLayout.LayoutParams(-1, 0, 1f).apply {
            topMargin = dp(12)
            bottomMargin = dp(10)
        })
        messageInput = editText("پیام خود را بنویسید…")
        styleField(messageInput)
        messageInput.minLines = 1
        messageInput.maxLines = 4
        chatPanel.addView(messageInput, marginParams(-1, -2, 0, 0, 0, 8))
        chatPanel.addView(actionButton("ارسال پیام", blue) { sendMessage() },
            marginParams(-1, dp(48), 0, 0, 0, 8))
        passphrase = editText("عبارت عبور پیام‌های قدیمی (اختیاری)")
        passphrase.inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        styleField(passphrase)
        chatPanel.addView(passphrase, marginParams(-1, dp(48), 0, 0, 0, 0))
        root.addView(chatPanel, LinearLayout.LayoutParams(-1, 0, 1f))

        setContentView(root)
        if (apiBaseUrl.isBlank()) status.text = "آدرس API آزمایشی هنوز تنظیم نشده است."
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int, radius: Int): android.graphics.drawable.GradientDrawable =
        android.graphics.drawable.GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }

    private fun marginParams(width: Int, height: Int, left: Int, top: Int, right: Int, bottom: Int) =
        LinearLayout.LayoutParams(width, height).apply {
            setMargins(dp(left), dp(top), dp(right), dp(bottom))
        }

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(16), dp(16), dp(16))
        background = rounded(Color.WHITE, 20)
    }

    private fun sectionTitle(title: String, subtitle: String) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        addView(TextView(this@MainActivity).apply {
            text = title; textSize = 18f; setTextColor(Color.rgb(24, 38, 61))
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        })
        addView(TextView(this@MainActivity).apply {
            text = subtitle; textSize = 11f; setTextColor(Color.rgb(105, 121, 145)); setPadding(0, dp(4), 0, dp(12))
        })
    }

    private fun actionButton(label: String, color: Int, action: () -> Unit) = TextView(this).apply {
        text = label; textSize = 14f; gravity = Gravity.CENTER
        typeface = android.graphics.Typeface.DEFAULT_BOLD
        setTextColor(Color.WHITE); background = rounded(color, 14)
        isClickable = true; isFocusable = true
        setOnClickListener { action() }
    }

    private fun textView(value: String) = TextView(this).apply {
        text = value; setTextColor(Color.rgb(24, 38, 61)); textSize = 14f; setPadding(0, dp(14), 0, dp(14))
    }

    private fun editText(label: String) = EditText(this).apply {
        hint = label; textSize = 14f; setTextColor(Color.rgb(24, 38, 61))
        setHintTextColor(Color.rgb(135, 148, 168))
    }

    private fun styleField(field: EditText) {
        field.setPadding(dp(14), dp(10), dp(14), dp(10))
        field.background = rounded(Color.rgb(246, 249, 253), 13)
        field.textDirection = android.view.View.TEXT_DIRECTION_FIRST_STRONG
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
            val identity = deviceIdentity!!
            request(
                "POST",
                "/v1/devices/register",
                JSONObject().put("device_id", identity.deviceId).put("public_key", identity.publicKey),
                true
            )
            runOnUiThread {
                val accountLabel = user.optString("display_name") + " · " + user.optString("email")
                val verifiedSuffix = if (user.optBoolean("verified")) "  ✓" else ""
                val styledAccount = android.text.SpannableString(accountLabel + verifiedSuffix)
                if (verifiedSuffix.isNotEmpty()) {
                    styledAccount.setSpan(
                        android.text.style.ForegroundColorSpan(Color.rgb(34, 112, 220)),
                        accountLabel.length,
                        styledAccount.length,
                        android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }
                account.text = styledAccount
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
            runOnUiThread {
                conversations.removeAllViews()
                if (rows.length() == 0) {
                    conversations.addView(TextView(this).apply {
                        text = "هنوز گفت‌وگویی ندارید."
                        textSize = 14f
                        setTextColor(Color.rgb(112, 127, 149))
                        gravity = Gravity.CENTER
                        setPadding(dp(16), dp(36), dp(16), dp(36))
                        background = rounded(Color.WHITE, 16)
                    })
                }
                for (i in 0 until rows.length()) {
                    val item = rows.optJSONObject(i) ?: continue
                    val id = item.optString("id")
                    val title = item.optString("title").ifBlank { "گفت‌وگوی جدید" }
                    val kind = item.optString("kind").ifBlank { "گفت‌وگو" }
                    val row = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(dp(12), dp(12), dp(12), dp(12))
                        background = rounded(Color.WHITE, 16)
                        isClickable = true
                        isFocusable = true
                    }
                    row.tag = title
                    row.addView(TextView(this).apply {
                        text = title.take(1).uppercase()
                        textSize = 19f
                        gravity = Gravity.CENTER
                        setTextColor(Color.WHITE)
                        typeface = android.graphics.Typeface.DEFAULT_BOLD
                        background = rounded(Color.rgb(69, 137, 226), 24)
                        layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
                    })
                    val detail = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(dp(12), 0, dp(8), 0)
                        layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                    }
                    detail.addView(TextView(this).apply {
                        text = title
                        textSize = 15f
                        setTextColor(Color.rgb(25, 39, 61))
                        typeface = android.graphics.Typeface.DEFAULT_BOLD
                    })
                    detail.addView(TextView(this).apply {
                        text = kind
                        textSize = 12f
                        setTextColor(Color.rgb(112, 127, 149))
                        setPadding(0, dp(4), 0, 0)
                    })
                    row.addView(detail)
                    row.addView(TextView(this).apply {
                        text = "‹"
                        textSize = 25f
                        setTextColor(Color.rgb(145, 158, 177))
                    })
                    row.setOnClickListener {
                        conversationId.setText(id)
                        chatTitle.text = title
                        listScrollToChat()
                        loadMessages()
                    }
                    conversations.addView(row, LinearLayout.LayoutParams(-1, -2).apply {
                        bottomMargin = dp(9)
                    })
                }
                status.text = "فهرست گفتگوها به‌روزرسانی شد."
            }
        }
    }

    private fun listScrollToChat() {
        val root = findViewById<LinearLayout>(android.R.id.content).getChildAt(0) as? LinearLayout
        if (root != null) {
            val scroll = root.getChildAt(3)
            scroll?.visibility = android.view.View.GONE
        }
        chatPanel.visibility = android.view.View.VISIBLE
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
                chatPanel.visibility = android.view.View.VISIBLE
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
