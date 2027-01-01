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
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import androidx.credentials.exceptions.NoCredentialException
import java.net.URLEncoder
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
    private lateinit var inboxStatus: TextView
    private lateinit var account: TextView
    private lateinit var signInButton: TextView
    private lateinit var authPanel: LinearLayout
    private lateinit var inboxPanel: LinearLayout
    private lateinit var messageInput: EditText
    private lateinit var passphrase: EditText
    private lateinit var messageList: LinearLayout
    private lateinit var conversations: LinearLayout
    private lateinit var listScroll: ScrollView
    private lateinit var messageScroll: ScrollView
    private lateinit var chatPanel: LinearLayout
    private lateinit var chatTitle: TextView
    private var currentConversationId: String? = null
    private var currentConversationTitle: String = ""
    private var isSigningIn: Boolean = false
    private val apiBaseUrl get() = BuildConfig.NEXORA_API_BASE_URL.trim().trimEnd('/')
    private val webClientId get() = BuildConfig.GOOGLE_OAUTH_CLIENT_ID.trim()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(9, 13, 24)
        window.navigationBarColor = Color.rgb(9, 13, 24)
        buildUi()
        if (apiBaseUrl.isBlank()) updateStatus("آدرس API هنوز تنظیم نشده است.")
    }

    override fun onDestroy() {
        liveSocket?.close(1000, "activity destroyed")
        liveSocket = null
        super.onDestroy()
    }

    private fun buildUi() {
        val bg = Color.rgb(9, 13, 24)
        val surface = Color.rgb(17, 26, 43)
        val surfaceRaised = Color.rgb(23, 35, 56)
        val accent = Color.rgb(112, 99, 245)
        val mint = Color.rgb(54, 217, 195)
        val white = Color.rgb(242, 246, 255)
        val muted = Color.rgb(141, 157, 184)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = android.view.View.LAYOUT_DIRECTION_RTL
            setBackgroundColor(bg)
        }

        authPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
        }
        val authScroll = ScrollView(this).apply { isFillViewport = true }
        val authContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(28), dp(46), dp(28), dp(30))
            layoutDirection = android.view.View.LAYOUT_DIRECTION_RTL
        }
        val logo = TextView(this).apply {
            text = "N"
            textSize = 34f
            gravity = Gravity.CENTER
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            background = rounded(accent, 22)
            elevation = dp(8).toFloat()
        }
        authContent.addView(logo, LinearLayout.LayoutParams(dp(82), dp(82)).apply {
            bottomMargin = dp(22)
        })
        authContent.addView(TextView(this).apply {
            text = "NEXORA"
            textSize = 30f
            letterSpacing = 0.12f
            gravity = Gravity.CENTER
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(white)
        })
        authContent.addView(TextView(this).apply {
            text = "پیام‌رسان امن؛ نزدیک‌تر از همیشه"
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(mint)
            setPadding(0, dp(8), 0, dp(30))
        })
        val welcome = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(24), dp(22), dp(22))
            background = rounded(surface, 24)
            elevation = dp(3).toFloat()
        }
        welcome.addView(TextView(this).apply {
            text = "به دنیای NEXORA خوش آمدید"
            textSize = 20f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(white)
        })
        welcome.addView(TextView(this).apply {
            text = "برای شروع گفتگوهای خصوصی، با حساب گوگل وارد شوید. پیام‌های جدید از مسیر امن NEXORA ارسال می‌شوند."
            textSize = 13f
            setLineSpacing(dp(4).toFloat(), 1f)
            setTextColor(muted)
            setPadding(0, dp(10), 0, dp(20))
        })
        signInButton = actionButton("ادامه با Google", accent) { signIn() }.apply {
            textSize = 15f
            setTextColor(Color.WHITE)
        }
        welcome.addView(signInButton, LinearLayout.LayoutParams(-1, dp(54)))
        status = TextView(this).apply {
            text = "ورود امن با حساب گوگل"
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(muted)
            setPadding(dp(4), dp(18), dp(4), dp(4))
        }
        welcome.addView(status)
        authContent.addView(welcome, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(18)
        })
        authContent.addView(TextView(this).apply {
            text = "رمزنگاری پیام‌ها در دستگاه انجام می‌شود"
            textSize = 11f
            gravity = Gravity.CENTER
            setTextColor(muted)
            setPadding(0, dp(28), 0, 0)
        })
        authScroll.addView(authContent)
        authPanel.addView(authScroll, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(authPanel, LinearLayout.LayoutParams(-1, 0, 1f))

        inboxPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = android.view.View.GONE
            setPadding(dp(18), dp(16), dp(18), dp(12))
            setBackgroundColor(bg)
        }
        val inboxHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val brand = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        brand.addView(TextView(this).apply {
            text = "NEXORA"
            textSize = 24f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            letterSpacing = 0.08f
            setTextColor(white)
        })
        brand.addView(TextView(this).apply {
            text = "پیام‌ها و ارتباط‌های شما"
            textSize = 11f
            setTextColor(muted)
            setPadding(0, dp(3), 0, 0)
        })
        inboxHeader.addView(brand)
        inboxHeader.addView(actionButton("+ گفتگو", accent) { showNewChatDialog() },
            LinearLayout.LayoutParams(dp(94), dp(42)))
        inboxHeader.addView(actionButton("+ گروه", surfaceRaised) { showCreateGroupDialog() },
            LinearLayout.LayoutParams(dp(76), dp(42)).apply { leftMargin = dp(7) })
        inboxPanel.addView(inboxHeader)

        val accountRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = rounded(surface, 16)
        }
        account = TextView(this).apply {
            text = "حساب شما"
            textSize = 12f
            setTextColor(white)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        accountRow.addView(account)
        accountRow.addView(actionButton("خروج", surfaceRaised) { signOut() }.apply {
            textSize = 11f
        }, LinearLayout.LayoutParams(dp(62), dp(34)))
        inboxPanel.addView(accountRow, marginParams(-1, -2, 0, 16, 0, 12))

        val search = EditText(this).apply {
            hint = "جست‌وجوی گفتگوها"
            textSize = 13f
            setTextColor(white)
            setHintTextColor(muted)
            setSingleLine(true)
            setPadding(dp(16), 0, dp(16), 0)
            background = rounded(surfaceRaised, 16)
        }
        inboxPanel.addView(search, marginParams(-1, dp(48), 0, 0, 0, 14))

        val section = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        section.addView(TextView(this).apply {
            text = "گفتگوها"
            textSize = 19f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(white)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        section.addView(actionButton("تازه‌سازی", surfaceRaised) { loadConversations() }.apply {
            textSize = 11f
        }, LinearLayout.LayoutParams(dp(88), dp(36)))
        inboxPanel.addView(section, marginParams(-1, -2, 0, 2, 0, 12))

        conversations = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(2), 0, dp(8))
        }
        listScroll = ScrollView(this).apply {
            isFillViewport = true
            addView(conversations)
        }
        inboxPanel.addView(listScroll, LinearLayout.LayoutParams(-1, 0, 1f))
        inboxStatus = TextView(this).apply {
            text = "برای شروع، یک گفتگوی جدید بسازید."
            textSize = 11f
            setTextColor(muted)
            gravity = Gravity.CENTER
            setPadding(dp(4), dp(10), dp(4), dp(4))
        }
        inboxPanel.addView(inboxStatus)

        val bottomNav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(6), dp(8), dp(6), dp(8))
            background = rounded(surface, 18)
        }
        fun navItem(label: String, action: () -> Unit) = TextView(this).apply {
            text = label
            textSize = 11f
            gravity = Gravity.CENTER
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(white)
            setPadding(dp(5), dp(12), dp(5), dp(12))
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
        }
        bottomNav.addView(navItem("گفتگوها") { loadConversations() }, LinearLayout.LayoutParams(0, -2, 1f))
        bottomNav.addView(navItem("مخاطبین") { showNewChatDialog() }, LinearLayout.LayoutParams(0, -2, 1f))
        bottomNav.addView(navItem("ذخیره‌شده‌ها") { showSavedMessagesDialog() }, LinearLayout.LayoutParams(0, -2, 1f))
        bottomNav.addView(navItem("پروفایل") { showProfileDialog() }, LinearLayout.LayoutParams(0, -2, 1f))
        inboxPanel.addView(bottomNav, marginParams(-1, -2, 0, 8, 0, 0))
        root.addView(inboxPanel, LinearLayout.LayoutParams(-1, 0, 1f))

        chatPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = android.view.View.GONE
            setPadding(dp(14), dp(12), dp(14), dp(12))
            setBackgroundColor(bg)
        }
        val chatToolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(9), dp(10), dp(9))
            background = rounded(surface, 18)
        }
        chatToolbar.addView(actionButton("‹", surfaceRaised) { showInbox() }.apply {
            textSize = 23f
        }, LinearLayout.LayoutParams(dp(42), dp(42)))
        chatTitle = TextView(this).apply {
            text = "گفتگو"
            textSize = 16f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(white)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), 0, dp(8), 0)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        chatToolbar.addView(chatTitle)
        chatToolbar.addView(actionButton("قدیمی", surfaceRaised) {
            passphrase.visibility = if (passphrase.visibility == android.view.View.VISIBLE)
                android.view.View.GONE else android.view.View.VISIBLE
        }.apply { textSize = 11f }, LinearLayout.LayoutParams(dp(58), dp(38)))
        chatPanel.addView(chatToolbar)

        passphrase = editText("عبارت عبور پیام‌های قدیمی (اختیاری)").apply {
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            visibility = android.view.View.GONE
        }
        styleField(passphrase)
        chatPanel.addView(passphrase, marginParams(-1, dp(46), 0, 8, 0, 0))

        messageList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(12), dp(4), dp(12))
        }
        messageScroll = ScrollView(this).apply {
            isFillViewport = true
            addView(messageList)
        }
        chatPanel.addView(messageScroll, LinearLayout.LayoutParams(-1, 0, 1f).apply {
            topMargin = dp(12)
            bottomMargin = dp(12)
        })

        val composer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(6), dp(8), dp(6))
            background = rounded(surface, 20)
        }
        messageInput = editText("نوشتن پیام…").apply {
            minLines = 1
            maxLines = 4
            background = null
            setPadding(dp(10), dp(8), dp(10), dp(8))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        messageInput.setTextColor(white)
        messageInput.setHintTextColor(muted)
        composer.addView(messageInput)
        composer.addView(actionButton("ارسال", accent) { sendMessage() },
            LinearLayout.LayoutParams(dp(76), dp(42)))
        chatPanel.addView(composer)
        root.addView(chatPanel, LinearLayout.LayoutParams(-1, 0, 1f))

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

        setContentView(root)
        showAuth()
    }

    private fun showAuth() {
        authPanel.visibility = android.view.View.VISIBLE
        inboxPanel.visibility = android.view.View.GONE
        chatPanel.visibility = android.view.View.GONE
    }

    private fun showInbox() {
        authPanel.visibility = android.view.View.GONE
        inboxPanel.visibility = android.view.View.VISIBLE
        chatPanel.visibility = android.view.View.GONE
    }

    private fun showChat() {
        authPanel.visibility = android.view.View.GONE
        inboxPanel.visibility = android.view.View.GONE
        chatPanel.visibility = android.view.View.VISIBLE
    }

    private fun updateStatus(message: String) {
        if (::status.isInitialized) status.text = message
        if (::inboxStatus.isInitialized) inboxStatus.text = message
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
        hint = label
        textSize = 14f
        setTextColor(Color.rgb(242, 246, 255))
        setHintTextColor(Color.rgb(141, 157, 184))
    }

    private fun styleField(field: EditText) {
        field.setPadding(dp(14), dp(10), dp(14), dp(10))
        field.background = rounded(Color.rgb(23, 35, 56), 14)
        field.textDirection = android.view.View.TEXT_DIRECTION_FIRST_STRONG
        field.setTextColor(Color.rgb(242, 246, 255))
        field.setHintTextColor(Color.rgb(141, 157, 184))
    }

    private fun showCreateGroupDialog() {
        if (sessionToken == null) return
        val titleInput = EditText(this).apply {
            hint = "نام گروه"
            setSingleLine(true)
        }
        val membersInput = EditText(this).apply {
            hint = "ایمیل اعضا را با ویرگول جدا کنید"
            minLines = 2
            maxLines = 3
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        }
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(titleInput, LinearLayout.LayoutParams(-1, dp(50)))
            addView(membersInput, LinearLayout.LayoutParams(-1, dp(90)).apply { topMargin = dp(8) })
        }
        android.app.AlertDialog.Builder(this)
            .setTitle("ساخت گروه جدید")
            .setMessage("ایمیل دقیق اعضای ثبت‌نام‌شده NEXORA را وارد کنید. حداقل یک عضو دیگر لازم است.")
            .setView(form)
            .setPositiveButton("ساخت گروه") { _, _ ->
                val title = titleInput.text.toString().trim()
                val emails = membersInput.text.toString().split(',', '،', '\\n')
                    .map { it.trim().lowercase() }.filter { it.isNotBlank() }.distinct()
                if (title.isBlank() || title.length > 100 || emails.isEmpty() || emails.size > 50 ||
                    emails.any { !android.util.Patterns.EMAIL_ADDRESS.matcher(it).matches() }) {
                    updateStatus("نام گروه و حداقل یک ایمیل معتبر لازم است.")
                    return@setPositiveButton
                }
                runApi("در حال بررسی اعضای گروه…") {
                    val memberIds = LinkedHashSet<String>()
                    for (email in emails) {
                        val query = URLEncoder.encode(email, "UTF-8")
                        val users = request("GET", "/v1/users/search?q=" + query, null, true)
                            .optJSONArray("users") ?: JSONArray()
                        if (users.length() == 0) throw IllegalStateException("عضو پیدا نشد: " + email)
                        memberIds.add(users.optJSONObject(0)?.optString("id").orEmpty())
                    }
                    currentUserId?.let { memberIds.remove(it) }
                    if (memberIds.isEmpty()) throw IllegalStateException("حداقل یک عضو دیگر انتخاب کنید")
                    val members = JSONArray()
                    memberIds.forEach { members.put(it) }
                    val payload = JSONObject().put("kind", "group").put("title", title).put("member_ids", members)
                    val response = request("POST", "/v1/conversations", payload, true)
                    val id = response.getString("id")
                    runOnUiThread {
                        currentConversationId = id
                        currentConversationTitle = title
                        chatTitle.text = title
                        showChat()
                        updateStatus("گروه ساخته شد.")
                        loadConversations()
                        loadMessages()
                    }
                }
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    private fun showProfileDialog() {
        if (sessionToken == null) return
        val usernameInput = EditText(this).apply {
            hint = "نام کاربری (۳ تا ۲۴ حرف انگلیسی، عدد یا زیرخط)"
            setSingleLine(true)
        }
        val bioInput = EditText(this).apply {
            hint = "درباره من (حداکثر ۲۸۰ نویسه)"
            minLines = 3
            maxLines = 4
        }
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(usernameInput, LinearLayout.LayoutParams(-1, dp(52)))
            addView(bioInput, LinearLayout.LayoutParams(-1, dp(104)).apply { topMargin = dp(8) })
        }
        val dialog = android.app.AlertDialog.Builder(this)
            .setTitle("پروفایل NEXORA")
            .setView(form)
            .setPositiveButton("ذخیره", null)
            .setNegativeButton("بستن", null)
            .create()
        dialog.setOnShowListener {
            val save = dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE)
            save.setOnClickListener {
                val username = usernameInput.text.toString().trim().lowercase()
                val bio = bioInput.text.toString().trim()
                if (username.isNotEmpty() && !Regex("^[a-z0-9_]{3,24}$").matches(username)) {
                    usernameInput.error = "نام کاربری معتبر نیست"
                    return@setOnClickListener
                }
                if (bio.length > 280) {
                    bioInput.error = "حداکثر ۲۸۰ نویسه"
                    return@setOnClickListener
                }
                runApi("در حال ذخیره پروفایل…") {
                    val payload = JSONObject()
                        .put("username", username.ifBlank { JSONObject.NULL })
                        .put("bio", bio)
                    request("PUT", "/v1/profile", payload, true)
                    runOnUiThread {
                        dialog.dismiss()
                        updateStatus("پروفایل با موفقیت ذخیره شد.")
                    }
                }
            }
        }
        dialog.show()
        runApi("در حال دریافت پروفایل…") {
            val profile = request("GET", "/v1/profile", null, true).optJSONObject("profile") ?: JSONObject()
            runOnUiThread {
                usernameInput.setText(profile.optString("username"))
                bioInput.setText(profile.optString("bio"))
            }
        }
    }

    private fun showSavedMessagesDialog() {
        if (sessionToken == null) return
        runApi("در حال دریافت موارد ذخیره‌شده…") {
            val rows = request("GET", "/v1/saved-messages", null, true)
                .optJSONArray("saved_messages") ?: JSONArray()
            val labels = ArrayList<String>()
            val ids = ArrayList<String>()
            val contents = ArrayList<String>()
            for (i in 0 until rows.length()) {
                val item = rows.optJSONObject(i) ?: continue
                val title = item.optString("title").ifBlank { "یادداشت" }
                val body = item.optString("content")
                labels.add("$title — " + body.replace("\n", " ").take(72))
                ids.add(item.optString("id"))
                contents.add(body)
            }
            runOnUiThread {
                val dialog = android.app.AlertDialog.Builder(this)
                    .setTitle("ذخیره‌شده‌های من")
                    .setItems(labels.toTypedArray()) { _, which ->
                        android.app.AlertDialog.Builder(this)
                            .setTitle(labels[which].substringBefore(" — "))
                            .setMessage(contents[which])
                            .setPositiveButton("حذف") { _, _ ->
                                runApi("در حال حذف یادداشت…") {
                                    request("DELETE", "/v1/saved-messages/" + ids[which], null, true)
                                    runOnUiThread { updateStatus("یادداشت حذف شد.") }
                                }
                            }
                            .setNegativeButton("بستن", null)
                            .show()
                    }
                    .setPositiveButton("یادداشت جدید") { _, _ -> showCreateSavedMessageDialog() }
                    .setNegativeButton("بستن", null)
                    .create()
                if (labels.isEmpty()) {
                    dialog.setMessage("هنوز چیزی ذخیره نکرده‌اید. برای نگهداری یادداشت شخصی، «یادداشت جدید» را انتخاب کنید.")
                }
                dialog.show()
            }
        }
    }

    private fun showCreateSavedMessageDialog() {
        val titleInput = EditText(this).apply { hint = "عنوان یادداشت"; setSingleLine(true) }
        val bodyInput = EditText(this).apply { hint = "متن یادداشت"; minLines = 4; maxLines = 7 }
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(titleInput, LinearLayout.LayoutParams(-1, dp(50)))
            addView(bodyInput, LinearLayout.LayoutParams(-1, dp(130)).apply { topMargin = dp(8) })
        }
        android.app.AlertDialog.Builder(this)
            .setTitle("یادداشت جدید")
            .setView(form)
            .setPositiveButton("ذخیره") { _, _ ->
                val content = bodyInput.text.toString().trim()
                if (content.isBlank()) {
                    updateStatus("متن یادداشت نمی‌تواند خالی باشد.")
                    return@setPositiveButton
                }
                runApi("در حال ذخیره یادداشت…") {
                    val payload = JSONObject()
                        .put("title", titleInput.text.toString().trim())
                        .put("content", content)
                    request("POST", "/v1/saved-messages", payload, true)
                    runOnUiThread { updateStatus("یادداشت ذخیره شد.") }
                }
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    private fun signIn() {
        if (isSigningIn) return
        if (!configurationReady()) return
        if (webClientId.isBlank()) {
            updateStatus("شناسه Web OAuth در تنظیمات ساخت اندروید خالی است.")
            return
        }
        isSigningIn = true
        signInButton.isEnabled = false
        signInButton.text = "در حال اتصال به Google…"
        updateStatus("در حال بازکردن ورود امن Google…")
        lifecycleScope.launch {
            try {
                val nonce = createNonce()
                val explicitOption = GetSignInWithGoogleOption.Builder(webClientId)
                    .setNonce(nonce)
                    .build()
                val credential = try {
                    val request = GetCredentialRequest.Builder()
                        .addCredentialOption(explicitOption)
                        .build()
                    credentialManager.getCredential(this@MainActivity, request).credential
                } catch (_: NoCredentialException) {
                    val fallbackOption = GetGoogleIdOption.Builder()
                        .setFilterByAuthorizedAccounts(false)
                        .setServerClientId(webClientId)
                        .setNonce(nonce)
                        .setAutoSelectEnabled(false)
                        .build()
                    val fallbackRequest = GetCredentialRequest.Builder()
                        .addCredentialOption(fallbackOption)
                        .build()
                    credentialManager.getCredential(this@MainActivity, fallbackRequest).credential
                }

                if (credential !is CustomCredential ||
                    credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                    updateStatus("Google اعتبارنامهٔ قابل‌استفاده برنگرداند؛ دوباره تلاش کنید.")
                    return@launch
                }
                val idToken = GoogleIdTokenCredential.createFrom(credential.data).idToken
                exchangeGoogleToken(idToken, nonce)
            } catch (e: Exception) {
                updateStatus(GoogleSignInErrorMapper.message(e.javaClass.simpleName, e.localizedMessage))
            } finally {
                isSigningIn = false
                signInButton.isEnabled = true
                signInButton.text = "ادامه با Google"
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
                        android.text.style.ForegroundColorSpan(Color.rgb(54, 217, 195)),
                        accountLabel.length,
                        styledAccount.length,
                        android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }
                account.text = styledAccount
                showInbox()
                updateStatus("ورود موفق؛ دستگاه امن شما ثبت شد.")
                loadConversations()
            }
        }
    }

    private fun signOut() {
        if (sessionToken == null) {
            updateStatus("نشست فعالی وجود ندارد.")
            showAuth()
            return
        }
        runApi("در حال خروج…") {
            liveSocket?.close(1000, "signed out")
            liveSocket = null
            liveConversationId = null
            currentConversationId = null
            request("POST", "/v1/auth/logout", JSONObject(), true)
            sessionToken = null
            currentUserId = null
            deviceIdentity = null
            runOnUiThread {
                account.text = "حساب شما"
                conversations.removeAllViews()
                messageList.removeAllViews()
                messageInput.setText("")
                showAuth()
                updateStatus("از NEXORA خارج شدید.")
            }
        }
    }

    private fun loadConversations() {
        if (sessionToken == null) {
            updateStatus("ابتدا با حساب گوگل وارد NEXORA شوید.")
            return
        }
        runApi("در حال دریافت گفتگوها…") {
            val rows = request("GET", "/v1/conversations", null, true)
                .optJSONArray("conversations") ?: JSONArray()
            runOnUiThread {
                conversations.removeAllViews()
                if (rows.length() == 0) {
                    val empty = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER
                        setPadding(dp(24), dp(42), dp(24), dp(42))
                        background = rounded(Color.rgb(17, 26, 43), 20)
                    }
                    empty.addView(TextView(this).apply {
                        text = "هنوز گفتگویی ندارید"
                        textSize = 17f
                        typeface = android.graphics.Typeface.DEFAULT_BOLD
                        setTextColor(Color.rgb(242, 246, 255))
                        gravity = Gravity.CENTER
                    })
                    empty.addView(TextView(this).apply {
                        text = "با دکمهٔ «گفتگوی جدید» اولین ارتباط خود را شروع کنید."
                        textSize = 12f
                        setTextColor(Color.rgb(141, 157, 184))
                        gravity = Gravity.CENTER
                        setPadding(0, dp(8), 0, 0)
                    })
                    conversations.addView(empty)
                }
                for (i in 0 until rows.length()) {
                    val item = rows.optJSONObject(i) ?: continue
                    val id = item.optString("id")
                    val title = item.optString("title")
                        .ifBlank { item.optString("participants").ifBlank { "گفتگوی جدید" } }
                    val kind = if (item.optString("kind") == "group") "گروه" else "گفتگوی خصوصی"
                    val row = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        layoutDirection = android.view.View.LAYOUT_DIRECTION_RTL
                        setPadding(dp(13), dp(13), dp(13), dp(13))
                        background = rounded(Color.rgb(17, 26, 43), 18)
                        isClickable = true
                        isFocusable = true
                        tag = title
                    }
                    row.addView(TextView(this).apply {
                        text = title.trim().take(1).uppercase()
                        textSize = 19f
                        gravity = Gravity.CENTER
                        setTextColor(Color.WHITE)
                        typeface = android.graphics.Typeface.DEFAULT_BOLD
                        background = rounded(Color.rgb(89, 78, 205), 24)
                        layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
                    })
                    val detail = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(dp(12), 0, dp(8), 0)
                        layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                    }
                    detail.addView(TextView(this).apply {
                        text = title
                        textSize = 14f
                        setTextColor(Color.rgb(242, 246, 255))
                        typeface = android.graphics.Typeface.DEFAULT_BOLD
                        maxLines = 1
                    })
                    detail.addView(TextView(this).apply {
                        text = kind
                        textSize = 11f
                        setTextColor(Color.rgb(141, 157, 184))
                        setPadding(0, dp(4), 0, 0)
                    })
                    row.addView(detail)
                    row.addView(TextView(this).apply {
                        text = "‹"
                        textSize = 24f
                        setTextColor(Color.rgb(141, 157, 184))
                    })
                    row.setOnClickListener {
                        currentConversationId = id
                        currentConversationTitle = title
                        chatTitle.text = title
                        showChat()
                        loadMessages()
                    }
                    conversations.addView(row, LinearLayout.LayoutParams(-1, -2).apply {
                        bottomMargin = dp(9)
                    })
                }
                updateStatus("فهرست گفتگوها به‌روز است.")
            }
        }
    }

    private fun showNewChatDialog() {
        if (sessionToken == null) {
            updateStatus("برای شروع گفتگو ابتدا وارد شوید.")
            return
        }
        val emailInput = EditText(this).apply {
            hint = "name@example.com"
            textSize = 14f
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
            setSingleLine(true)
            setPadding(dp(14), dp(10), dp(14), dp(10))
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(TextView(this@MainActivity).apply {
                text = "برای پیدا کردن حساب، ایمیل دقیق طرف مقابل را وارد کنید."
                textSize = 13f
                setTextColor(Color.rgb(55, 65, 81))
                setPadding(0, 0, 0, dp(10))
            })
            addView(emailInput, LinearLayout.LayoutParams(-1, dp(50)))
        }
        android.app.AlertDialog.Builder(this)
            .setTitle("شروع گفتگوی جدید")
            .setView(content)
            .setPositiveButton("جست‌وجو") { _, _ -> searchUsers(emailInput.text.toString()) }
            .setNegativeButton("انصراف", null)
            .show()
    }

    private fun searchUsers(email: String) {
        val normalized = email.trim().lowercase()
        if (!android.util.Patterns.EMAIL_ADDRESS.matcher(normalized).matches()) {
            updateStatus("یک آدرس ایمیل معتبر وارد کنید.")
            return
        }
        runApi("در حال جست‌وجوی حساب…") {
            val path = "/v1/users/search?q=" + URLEncoder.encode(normalized, "UTF-8")
            val users = request("GET", path, null, true).optJSONArray("users") ?: JSONArray()
            val ids = ArrayList<String>()
            val names = ArrayList<String>()
            for (index in 0 until users.length()) {
                val user = users.optJSONObject(index) ?: continue
                ids.add(user.optString("id"))
                names.add(user.optString("display_name").ifBlank { user.optString("email") })
            }
            runOnUiThread {
                if (ids.isEmpty()) {
                    updateStatus("حساب تأییدشده‌ای با این ایمیل پیدا نشد.")
                } else {
                    android.app.AlertDialog.Builder(this)
                        .setTitle("حساب پیدا شد")
                        .setItems(names.toTypedArray()) { _, which ->
                            createDirectConversation(ids[which], names[which])
                        }
                        .setNegativeButton("بستن", null)
                        .show()
                }
            }
        }
    }

    private fun createDirectConversation(userId: String, displayName: String) {
        runApi("در حال ساخت گفتگوی خصوصی…") {
            val payload = JSONObject()
                .put("kind", "direct")
                .put("member_ids", JSONArray().put(userId))
            val response = request("POST", "/v1/conversations", payload, true)
            val id = response.getString("id")
            runOnUiThread {
                currentConversationId = id
                currentConversationTitle = displayName
                chatTitle.text = displayName
                showChat()
                updateStatus("گفتگوی خصوصی ساخته شد.")
                loadConversations()
                loadMessages()
            }
        }
    }

    private fun loadMessages() {
        val id = currentConversationId
        if (sessionToken == null) {
            updateStatus("ابتدا وارد NEXORA شوید.")
            return
        }
        if (id == null || !isUuid(id)) {
            updateStatus("ابتدا یک گفتگو را انتخاب کنید.")
            return
        }
        val legacyPassphrase = passphrase.text.toString()
        runApi("در حال دریافت پیام‌ها…") {
            val rows = request("GET", "/v1/conversations/" + id + "/messages?limit=50", null, true)
                .optJSONArray("messages") ?: JSONArray()
            val rendered = mutableListOf<Pair<String, Boolean>>()
            val identity = deviceIdentity ?: E2eeHelper.loadOrCreate(this).also {
                deviceIdentity = it
            }
            for (i in rows.length() - 1 downTo 0) {
                val item = rows.optJSONObject(i) ?: continue
                val senderId = item.optString("sender_id")
                val encrypted = item.optString("body_ciphertext")
                val plain = E2eeHelper.decryptForThisDevice(encrypted, id, senderId, identity)
                    ?: CryptoHelper.decrypt(encrypted, legacyPassphrase)
                rendered.add(
                    (plain ?: "[این پیام برای دستگاه دیگری رمز شده یا کلید/عبارت عبور در دسترس نیست]") to
                        (senderId == currentUserId)
                )
            }
            runOnUiThread {
                messageList.removeAllViews()
                if (rendered.isEmpty()) {
                    messageList.addView(TextView(this).apply {
                        text = "هنوز پیامی نیست؛ اولین پیام را بفرستید."
                        textSize = 13f
                        gravity = Gravity.CENTER
                        setTextColor(Color.rgb(141, 157, 184))
                        setPadding(dp(18), dp(38), dp(18), dp(38))
                    })
                }
                rendered.forEach { (body, isMine) ->
                    val row = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = if (isMine) Gravity.RIGHT else Gravity.LEFT
                        setPadding(dp(2), dp(3), dp(2), dp(3))
                    }
                    val bubble = TextView(this).apply {
                        text = body
                        textSize = 14f
                        setTextColor(Color.rgb(245, 247, 255))
                        setPadding(dp(14), dp(10), dp(14), dp(10))
                        maxWidth = dp(300)
                        textDirection = android.view.View.TEXT_DIRECTION_FIRST_STRONG
                        background = rounded(
                            if (isMine) Color.rgb(89, 78, 205) else Color.rgb(27, 41, 63),
                            18
                        )
                    }
                    row.addView(bubble, LinearLayout.LayoutParams(-2, -2))
                    messageList.addView(row, LinearLayout.LayoutParams(-1, -2))
                }
                showChat()
                updateStatus("پیام‌ها دریافت شدند؛ اتصال زنده در حال برقراری است.")
                messageScroll.post { messageScroll.fullScroll(android.view.View.FOCUS_DOWN) }
            }
            connectLive(id)
        }
    }

    private fun sendMessage() {
        val id = currentConversationId
        val plain = messageInput.text.toString()
        val userId = currentUserId
        val identity = deviceIdentity
        if (sessionToken == null || userId == null || identity == null) {
            updateStatus("ابتدا وارد NEXORA شوید.")
            return
        }
        if (id == null || !isUuid(id) || plain.isBlank()) {
            updateStatus("متن پیام را وارد کنید.")
            return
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
            runOnUiThread {
                messageInput.setText("")
                updateStatus("پیام به‌صورت رمز‌شده ارسال شد.")
            }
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
                runOnUiThread { updateStatus("اتصال زنده NEXORA برقرار شد.") }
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
                runOnUiThread { updateStatus("اتصال زنده قطع شد؛ تلاش مجدد…") }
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
            "DELETE" -> builder.delete()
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
        runOnUiThread { updateStatus(progress) }
        Thread {
            try { action() }
            catch (e: Exception) {
                val raw = e.message.orEmpty()
                val friendly = when (raw) {
                    "invalid_google_id_token" -> "Google توکن را نپذیرفت؛ شناسه Web OAuth و تنظیمات Android package/SHA-1 را بررسی کنید."
                    "google_sign_in_not_configured" -> "ورود گوگل روی سرور تنظیم نشده است."
                    "sign_in_nonce_already_used" -> "درخواست ورود تکراری شد؛ دوباره با گوگل وارد شوید."
                    "unauthorized" -> "نشست معتبر نیست؛ دوباره وارد شوید."
                    "exact_email_required" -> "برای جست‌وجو ایمیل دقیق و معتبر لازم است."
                    "member_not_found" -> "این حساب پیدا نشد یا هنوز تأیید نشده است."
                    else -> raw.ifBlank { e.localizedMessage ?: "ارتباط با سرور ناموفق بود" }
                }
                runOnUiThread { updateStatus("خطا: " + friendly) }
            }
        }.start()
    }

    private fun configurationReady(): Boolean {
        if (apiBaseUrl.isBlank()) {
            runOnUiThread { updateStatus("آدرس API آزمایشی Cloudflare هنوز تنظیم نشده است.") }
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
