package com.gtf.nexora

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.common.api.ApiException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Locale
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FieldValue

private val NexoraThemes = listOf(
    "midnight" to "نیمه‌شب مشکی",
    "navy" to "آبی نیمه‌شب",
    "ocean" to "اقیانوسی",
    "emerald" to "زمردی",
    "lavender" to "اسطوخودوسی",
    "rose" to "رز",
    "sunset" to "غروب",
    "arctic" to "قطبی",
    "white" to "سفید مینیمال",
    "graphite" to "گرافیتی",
    "amoled" to "AMOLED",
    "aurora" to "شفق قطبی"
)

@Composable
fun PremiumAuthScreen(
    busy: Boolean,
    notice: String,
    onSignIn: (String, String) -> Unit,
    onRegister: (String, String) -> Unit
) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var googleBusy by remember { mutableStateOf(false) }
    var googleNotice by remember { mutableStateOf("") }
    val context = androidx.compose.ui.platform.LocalContext.current
    val googleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        googleBusy = false
        if (result.resultCode != Activity.RESULT_OK) {
            googleNotice = "ورود با گوگل لغو شد."
        } else {
            try {
                val account = GoogleSignIn.getSignedInAccountFromIntent(result.data).getResult(ApiException::class.java)
                val token = account.idToken
                if (token.isNullOrBlank()) {
                    googleNotice = "پیکربندی OAuth ناقص است؛ شناسه Web Client را در تنظیمات برنامه وارد کنید."
                } else {
                    googleBusy = true
                    FirebaseAuth.getInstance().signInWithCredential(GoogleAuthProvider.getCredential(token, null))
                        .addOnCompleteListener { task ->
                            googleBusy = false
                            val collision = task.exception?.message?.contains("account-exists-with-different-credential") == true
                            googleNotice = if (task.isSuccessful) "" else if (collision) {
                                "این ایمیل قبلاً با روش دیگری ثبت شده است؛ ابتدا با روش قبلی وارد شوید و گوگل را از تنظیمات متصل کنید."
                            } else task.exception?.localizedMessage ?: "ورود با گوگل ناموفق بود."
                        }
                }
            } catch (error: ApiException) {
                googleNotice = when (error.statusCode) {
                    12501 -> "ورود با گوگل لغو شد."
                    10 -> "خطای پیکربندی OAuth؛ شناسه برنامه و SHA-1/SHA-256 را بررسی کنید."
                    else -> "ورود با گوگل ناموفق بود (کد " + error.statusCode + ")."
                }
            }
        }
    }
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.Center) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 26.dp).widthIn(max = 440.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(shape = RoundedCornerShape(26.dp), color = MaterialTheme.colorScheme.primary, shadowElevation = 12.dp) {
                Box(Modifier.size(76.dp), contentAlignment = Alignment.Center) {
                    Text("N", color = MaterialTheme.colorScheme.onPrimary, fontSize = 38.sp, fontWeight = FontWeight.Black)
                }
            }
            Spacer(Modifier.height(22.dp))
            Text("NEXORA", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold, letterSpacing = 3.sp)
            Text("ارتباطی ساده، تجربه‌ای متفاوت", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(30.dp))
            ElevatedCard(shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("خوش برگشتی", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text("برای ادامه وارد حساب NEXORA شو.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedTextField(email, { email = it }, Modifier.fillMaxWidth(), label = { Text("ایمیل") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), shape = RoundedCornerShape(16.dp))
                    OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), label = { Text("رمز عبور") }, singleLine = true, shape = RoundedCornerShape(16.dp))
                    Button(onClick = { onSignIn(email, password) }, Modifier.fillMaxWidth().height(52.dp), enabled = !busy && email.isNotBlank() && password.length >= 6, shape = RoundedCornerShape(16.dp)) {
                        Text(if (busy) "در حال ورود…" else "ورود به حساب")
                    }
                    OutlinedButton(onClick = { onRegister(email, password) }, Modifier.fillMaxWidth().height(50.dp), enabled = !busy && email.isNotBlank() && password.length >= 6, shape = RoundedCornerShape(16.dp)) {
                        Text("ساخت حساب جدید")
                    }
                    OutlinedButton(
                        onClick = {
                            if (!NexoraGoogleAuth.isConfigured(context)) {
                                googleNotice = "شناسه Web OAuth هنوز در app/src/main/res/values/strings.xml تنظیم نشده است."
                            } else {
                                googleBusy = true
                                googleLauncher.launch(NexoraGoogleAuth.client(context).signInIntent)
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                        enabled = !busy && !googleBusy,
                        shape = RoundedCornerShape(16.dp)
                    ) { Text(if (googleBusy) "در حال اتصال به گوگل…" else "ادامه با Google") }
                    if (googleNotice.isNotBlank()) Text(googleNotice, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    if (notice.isNotBlank()) Text(notice, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
            Spacer(Modifier.height(18.dp))
            Text("رمز Gmail شما دریافت نمی‌شود؛ احراز هویت از طریق Firebase انجام می‌شود.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PremiumMessengerHome(
    user: FirebaseUser,
    chats: List<ChatItem>,
    notice: String,
    themeMode: String,
    accent: String,
    onThemeModeChange: (String) -> Unit,
    onAccentChange: (String) -> Unit,
    onOpenChat: (ChatItem) -> Unit,
    onStartChat: (String) -> Unit,
    onSignOut: () -> Unit,
    onGmail: () -> Unit,
    db: FirebaseFirestore
) {
    var destination by remember { mutableStateOf("chats") }
    var peerUid by remember { mutableStateOf("") }
    var showSettings by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    var adminTargetUid by remember { mutableStateOf("") }
    var adminNotice by remember { mutableStateOf("") }
    var adminBusy by remember { mutableStateOf(false) }
    var hideEmailFromContacts by remember { mutableStateOf(true) }
    var hidePhoneFromContacts by remember { mutableStateOf(true) }
    val isPlatformOwner = user.email.equals("amirssgtf1390@gmail.com", ignoreCase = true) && user.isEmailVerified
    DisposableEffect(user.uid) {
        val privacyListener = db.collection("private_users").document(user.uid)
            .addSnapshotListener { snapshot, _ ->
                hideEmailFromContacts = snapshot?.getBoolean("hideEmailFromContacts") != false
                hidePhoneFromContacts = snapshot?.getBoolean("hidePhoneFromContacts") != false
            }
        onDispose { privacyListener.remove() }
    }
    val visibleChats = chats.filter { it.peerUid.contains(search.trim(), true) || it.lastMessage.contains(search.trim(), true) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("NEXORA", fontWeight = FontWeight.ExtraBold, letterSpacing = 2.sp)
                        Text(
                            when (destination) { "contacts" -> "شروع ارتباط تازه"; "profile" -> "حساب کاربری"; "settings" -> "تنظیمات"; else -> "پیام‌های شما" },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    Surface(Modifier.padding(start = 12.dp), shape = RoundedCornerShape(13.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                        Box(Modifier.size(38.dp), contentAlignment = Alignment.Center) {
                            Text("N", color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.Black)
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { destination = "profile" }) {
                        Icon(Icons.Default.AccountCircle, contentDescription = "پروفایل")
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
                listOf(
                    Triple("chats", "گفتگوها", Icons.Default.ChatBubble),
                    Triple("contacts", "مخاطب جدید", Icons.Default.PersonAdd),
                    Triple("profile", "پروفایل", Icons.Default.Person),
                    Triple("settings", "تنظیمات", Icons.Default.Settings)
                ).forEach { (key, label, icon) ->
                    NavigationBarItem(
                        selected = destination == key,
                        onClick = { destination = key },
                        icon = { Icon(icon, contentDescription = label) },
                        label = { Text(label, maxLines = 1) },
                        alwaysShowLabel = true
                    )
                }
            }
        },
        floatingActionButton = {
            if (destination == "chats") {
                FloatingActionButton(onClick = { destination = "contacts" }, shape = RoundedCornerShape(18.dp), containerColor = MaterialTheme.colorScheme.primary) {
                    Icon(Icons.Default.Edit, contentDescription = "گفتگوی تازه", tint = MaterialTheme.colorScheme.onPrimary)
                }
            }
        }
    ) { padding ->
        AnimatedContent(destination, modifier = Modifier.fillMaxSize().padding(padding), transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "home-navigation") { page ->
            when (page) {
                "contacts" -> Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text("با شناسه کاربری متصل شو", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text("UID مخاطب را وارد کن تا گفتگوی خصوصی ایجاد شود.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    ElevatedCard(shape = RoundedCornerShape(22.dp)) {
                        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedTextField(peerUid, { peerUid = it.trim() }, Modifier.fillMaxWidth(), label = { Text("شناسه UID مخاطب") }, singleLine = true, shape = RoundedCornerShape(15.dp))
                            Button(onClick = { onStartChat(peerUid) }, Modifier.fillMaxWidth().height(50.dp), enabled = peerUid.isNotBlank() && peerUid != user.uid, shape = RoundedCornerShape(15.dp)) {
                                Icon(Icons.Default.Chat, contentDescription = null); Spacer(Modifier.width(8.dp)); Text("شروع گفتگوی خصوصی")
                            }
                        }
                    }
                    if (notice.isNotBlank()) Text(notice, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    Text("شناسه خودت", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                        Text(user.uid, Modifier.fillMaxWidth().padding(14.dp), style = MaterialTheme.typography.bodySmall)
                    }
                }
                "profile" -> Column(Modifier.fillMaxSize().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Spacer(Modifier.height(12.dp))
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                        Box(Modifier.size(104.dp), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Person, null, Modifier.size(58.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(if (isPlatformOwner) "NEXORA" else (user.displayName ?: "کاربر NEXORA"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        if (isPlatformOwner) Icon(Icons.Default.CheckCircle, contentDescription = "تأیید رسمی NEXORA", tint = Color(0xFF2588F5), modifier = Modifier.size(23.dp))
                    }
                    Text(if (isPlatformOwner) "مالک رسمی و مدیر اصلی NEXORA" else "حساب احراز هویت‌شده", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    ElevatedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("شناسه یکتای کاربری", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(user.uid, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (isPlatformOwner) {
                        ElevatedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Default.AdminPanelSettings, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Text("مدیریت تأیید رسمی کاربران", fontWeight = FontWeight.Bold)
                                }
                                Text("فقط حساب مالک NEXORA می‌تواند نشان تأیید را اعطا یا لغو کند. شناسه UID کاربر را وارد کن.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                OutlinedTextField(
                                    value = adminTargetUid, onValueChange = { adminTargetUid = it.trim() },
                                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                                    label = { Text("UID کاربر") }, shape = RoundedCornerShape(14.dp)
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = {
                                            adminBusy = true
                                            adminNotice = ""
                                            db.collection("public_profiles").document(adminTargetUid).update(
                                                mapOf("verified" to true, "updatedAt" to FieldValue.serverTimestamp())
                                            ).addOnCompleteListener { task ->
                                                adminBusy = false
                                                adminNotice = if (task.isSuccessful) "تیک آبی کاربر اعطا شد." else "عملیات ناموفق بود؛ ابتدا باید پروفایل عمومی کاربر ساخته شده باشد."
                                            }
                                        },
                                        enabled = !adminBusy && adminTargetUid.isNotBlank() && adminTargetUid != user.uid,
                                        modifier = Modifier.weight(1f)
                                    ) { Text("اعطای تیک آبی") }
                                    OutlinedButton(
                                        onClick = {
                                            adminBusy = true
                                            adminNotice = ""
                                            db.collection("public_profiles").document(adminTargetUid).update(
                                                mapOf("verified" to false, "updatedAt" to FieldValue.serverTimestamp())
                                            ).addOnCompleteListener { task ->
                                                adminBusy = false
                                                adminNotice = if (task.isSuccessful) "تیک آبی کاربر لغو شد." else "عملیات ناموفق بود؛ شناسه یا پروفایل را بررسی کن."
                                            }
                                        },
                                        enabled = !adminBusy && adminTargetUid.isNotBlank() && adminTargetUid != user.uid,
                                        modifier = Modifier.weight(1f)
                                    ) { Text("لغو تیک آبی") }
                                }
                                if (adminNotice.isNotBlank()) Text(adminNotice, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                            }
                        }
                    }
                    OutlinedButton(onClick = onGmail, Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) { Text("اتصال Gmail (نسخه آزمایشی موجود)") }
                    OutlinedButton(onClick = onSignOut, Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) { Text("خروج از حساب") }
                }
                "settings" -> NexoraAdvancedSettings(
                    user = user,
                    db = db,
                    themeMode = themeMode,
                    onThemeModeChange = onThemeModeChange,
                    accent = accent,
                    onAccentChange = onAccentChange,
                    onSignOut = onSignOut
                )
                else -> Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
                    Spacer(Modifier.height(8.dp))
                    Text("گفتگوها", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Text("فضای ارتباطی تو، مرتب و یک‌جا", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(16.dp))
                    OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(), placeholder = { Text("جست‌وجو در گفتگوها") }, leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true, shape = RoundedCornerShape(17.dp))
                    Spacer(Modifier.height(10.dp))
                    if (notice.isNotBlank()) Text(notice, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    if (visibleChats.isEmpty()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                                    Icon(Icons.Default.Forum, null, Modifier.padding(22.dp).size(42.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                                }
                                Text(if (search.isBlank()) "هنوز گفتگویی نداری" else "گفتگویی پیدا نشد", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text("با دکمه گفتگوی تازه، اولین ارتباطت را بساز.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                                if (search.isBlank()) FilledTonalButton(onClick = { destination = "contacts" }) { Text("شروع گفتگوی تازه") }
                            }
                        }
                    } else {
                        LazyColumn(contentPadding = PaddingValues(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(visibleChats, key = { it.id }) { chat ->
                                ElevatedCard(onClick = { onOpenChat(chat) }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(19.dp), colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                                    Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                                            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                                                Text(chat.peerUid.take(1).uppercase(), color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            VerifiedPeerLabel(peerUid = chat.peerUid, db = db)
                                            Text(chat.lastMessage.ifBlank { "برای شروع گفتگو انتخاب کن" }, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (showSettings) {
        ModalBottomSheet(onDismissRequest = { showSettings = false }, containerColor = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 30.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("شخصی‌سازی ظاهر", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("تغییرات بلافاصله در برنامه اعمال و ذخیره می‌شوند.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                Text("حالت نمایش", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("system" to "خودکار", "light" to "روشن", "dark" to "تاریک").forEach { (key, label) ->
                        FilterChip(selected = themeMode == key, onClick = { onThemeModeChange(key) }, label = { Text(label) })
                    }
                }
                Text("پوسته رنگی", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                NexoraThemes.chunked(3).forEach { line ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        line.forEach { (key, label) ->
                            FilterChip(selected = accent == key, onClick = { onAccentChange(key) }, modifier = Modifier.weight(1f), label = { Text(label, maxLines = 1, fontSize = 10.sp) })
                        }
                    }
                }
                HorizontalDivider()
                Text("حریم خصوصی اطلاعات تماس", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text("ایمیل و شماره تلفن به‌صورت پیش‌فرض از مخاطبان پنهان می‌مانند. این اطلاعات در نمایه عمومی ذخیره نمی‌شوند.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("پنهان‌کردن ایمیل از مخاطبان", fontWeight = FontWeight.Medium)
                        Text("ایمیل فقط برای ورود و حساب خودت است.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = hideEmailFromContacts, onCheckedChange = { enabled ->
                        hideEmailFromContacts = enabled
                        db.collection("private_users").document(user.uid).set(
                            mapOf("hideEmailFromContacts" to enabled, "updatedAt" to FieldValue.serverTimestamp()),
                            com.google.firebase.firestore.SetOptions.merge()
                        )
                    })
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("پنهان‌کردن شماره تلفن", fontWeight = FontWeight.Medium)
                        Text("شماره‌ای در نمایه عمومی منتشر نمی‌شود.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = hidePhoneFromContacts, onCheckedChange = { enabled ->
                        hidePhoneFromContacts = enabled
                        db.collection("private_users").document(user.uid).set(
                            mapOf("hidePhoneFromContacts" to enabled, "updatedAt" to FieldValue.serverTimestamp()),
                            com.google.firebase.firestore.SetOptions.merge()
                        )
                    })
                }
                HorizontalDivider()
                Text("شفافیت امنیتی", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text("ایمیل برای احراز هویت Firebase استفاده می‌شود و متن پیام‌ها در Firestore ذخیره می‌شود. در حال حاضر رمزنگاری سرتاسری، تماس، استوری و ارسال فایل در این نسخه پیاده‌سازی نشده‌اند.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = { showSettings = false }, Modifier.fillMaxWidth()) { Text("بستن تنظیمات") }
            }
        }
    }
}

@Composable
private fun VerifiedPeerLabel(peerUid: String, db: FirebaseFirestore) {
    var displayName by remember(peerUid) { mutableStateOf("کاربر ${peerUid.take(12)}") }
    var verified by remember(peerUid) { mutableStateOf(false) }
    DisposableEffect(peerUid) {
        val registration = db.collection("public_profiles").document(peerUid)
            .addSnapshotListener { snapshot, error ->
                if (error == null && snapshot != null && snapshot.exists()) {
                    displayName = snapshot.getString("displayName")?.takeIf { it.isNotBlank() } ?: "کاربر ${peerUid.take(12)}"
                    verified = snapshot.getBoolean("verified") == true
                }
            }
        onDispose { registration.remove() }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(displayName, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (verified) Icon(Icons.Default.CheckCircle, contentDescription = "حساب تأییدشده", tint = Color(0xFF2588F5), modifier = Modifier.size(17.dp))
    }
}

@Composable
private fun SettingsPreviewCard(title: String, description: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    ElevatedCard(onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, fontWeight = FontWeight.SemiBold)
                Text(description, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun PremiumChatLayout(
    peerUid: String,
    currentUid: String,
    messages: List<ChatMessage>,
    draft: String,
    onDraftChange: (String) -> Unit,
    peerTyping: Boolean,
    notice: String,
    onBack: () -> Unit,
    onSend: () -> Unit
) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 1.dp) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "بازگشت") }
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                    Box(Modifier.size(42.dp), contentAlignment = Alignment.Center) {
                        Text(peerUid.take(1).uppercase(), color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("گفتگوی خصوصی", fontWeight = FontWeight.SemiBold)
                    Text(if (peerTyping) "در حال نوشتن…" else peerUid, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
                Text("Firebase", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (notice.isNotBlank()) Text(notice, Modifier.padding(horizontal = 14.dp, vertical = 6.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        if (messages.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.WavingHand, null, Modifier.size(38.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(10.dp))
                    Text("شروع یک گفتگوی تازه", fontWeight = FontWeight.SemiBold)
                    Text("اولین پیام را ارسال کن.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
            }
        } else {
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                items(messages, key = { it.id }) { message ->
                    val outgoing = message.senderUid == currentUid
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (outgoing) Arrangement.End else Arrangement.Start) {
                        Surface(
                            color = if (outgoing) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = if (outgoing) 18.dp else 5.dp, bottomEnd = if (outgoing) 5.dp else 18.dp),
                            modifier = Modifier.widthIn(max = 320.dp)
                        ) {
                            Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                                Text(message.text, color = if (outgoing) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyMedium)
                                Text(message.createdAt?.toDate()?.let { SimpleDateFormat("HH:mm", Locale("fa")).format(it) } ?: " ", Modifier.align(Alignment.End), style = MaterialTheme.typography.labelSmall, color = if (outgoing) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = .65f) else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
        Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
            Row(Modifier.fillMaxWidth().imePadding().padding(horizontal = 10.dp, vertical = 9.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = draft, onValueChange = onDraftChange, modifier = Modifier.weight(1f),
                    placeholder = { Text("پیام خود را بنویس…") }, maxLines = 5, shape = RoundedCornerShape(22.dp),
                    supportingText = { Text("${draft.length}/10000") }
                )
                FilledIconButton(onClick = onSend, enabled = draft.isNotBlank(), modifier = Modifier.size(48.dp)) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "ارسال پیام")
                }
            }
        }
    }
}
