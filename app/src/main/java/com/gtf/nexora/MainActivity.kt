package com.gtf.nexora

import android.os.Bundle
import android.content.Intent
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.google.firebase.firestore.SetOptions
import com.gtf.nexora.ui.theme.NexoraTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val preferences = remember { getSharedPreferences("nexora_preferences", Context.MODE_PRIVATE) }
            var themeMode by remember { mutableStateOf(preferences.getString("theme_mode", "dark") ?: "dark") }
            var accent by remember { mutableStateOf(preferences.getString("accent", "midnight") ?: "midnight") }
            NexoraTheme(themeMode = themeMode, accent = accent) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    NexoraApp(
                        FirebaseAuth.getInstance(), FirebaseFirestore.getInstance(),
                        themeMode, { value -> themeMode = value; preferences.edit().putString("theme_mode", value).apply() },
                        accent, { value -> accent = value; preferences.edit().putString("accent", value).apply() }
                    )
                }
            }
        }
    }
}

data class ChatItem(
    val id: String,
    val peerUid: String,
    val lastMessage: String,
    val updatedAt: Timestamp?
)

data class ChatMessage(
    val id: String,
    val senderUid: String,
    val text: String,
    val createdAt: Timestamp?
)

@Composable
private fun NexoraApp(auth: FirebaseAuth, db: FirebaseFirestore, themeMode: String, onThemeModeChange: (String) -> Unit, accent: String, onAccentChange: (String) -> Unit) {
    var user by remember { mutableStateOf(auth.currentUser) }
    var busy by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }

    DisposableEffect(auth) {
        val listener = FirebaseAuth.AuthStateListener { user = it.currentUser }
        auth.addAuthStateListener(listener)
        onDispose { auth.removeAuthStateListener(listener) }
    }

    LaunchedEffect(user?.uid) {
        val current = user ?: return@LaunchedEffect
        db.collection("users").document(current.uid).set(
            mapOf(
                "uid" to current.uid,
                "email" to (current.email ?: ""),
                "updatedAt" to FieldValue.serverTimestamp()
            ),
            SetOptions.merge()
        )
        val isPlatformOwner = current.email.equals("amirssgtf1390@gmail.com", ignoreCase = true) && current.isEmailVerified
        db.collection("public_profiles").document(current.uid).set(
            mapOf(
                "uid" to current.uid,
                "displayName" to if (isPlatformOwner) "NEXORA" else (current.displayName ?: current.email?.substringBefore("@") ?: "کاربر"),
                "verified" to isPlatformOwner,
                "updatedAt" to FieldValue.serverTimestamp()
            ),
            SetOptions.merge()
        )
    }

    if (user == null) {
        PremiumAuthScreen(
            busy = busy,
            notice = notice,
            onSignIn = { email, password ->
                busy = true
                notice = ""
                auth.signInWithEmailAndPassword(email.trim(), password)
                    .addOnCompleteListener { task ->
                        busy = false
                        notice = if (task.isSuccessful) "ورود موفق بود."
                        else task.exception?.localizedMessage ?: "ورود ناموفق بود."
                    }
            },
            onRegister = { email, password ->
                busy = true
                notice = ""
                auth.createUserWithEmailAndPassword(email.trim(), password)
                    .addOnCompleteListener { task ->
                        busy = false
                        notice = if (task.isSuccessful) "حساب ساخته شد."
                        else task.exception?.localizedMessage ?: "ثبت‌نام ناموفق بود."
                    }
            }
        )
    } else {
        MessengerScreen(user = user!!, db = db, onSignOut = { auth.signOut() }, themeMode = themeMode, onThemeModeChange = onThemeModeChange, accent = accent, onAccentChange = onAccentChange)
    }
}

@Composable
private fun AuthScreen(
    busy: Boolean,
    notice: String,
    onSignIn: (String, String) -> Unit,
    onRegister: (String, String) -> Unit
) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("NEXORA", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
        Text("پیام‌رسان خصوصی شما", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(28.dp))
        OutlinedTextField(
            value = email, onValueChange = { email = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("ایمیل") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email)
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = password, onValueChange = { password = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("رمز عبور (حداقل ۶ کاراکتر)") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation()
        )
        Spacer(Modifier.height(18.dp))
        Button(
            onClick = { onSignIn(email, password) },
            modifier = Modifier.fillMaxWidth(),
            enabled = !busy && email.isNotBlank() && password.length >= 6
        ) { Text(if (busy) "لطفاً صبر کنید…" else "ورود") }
        OutlinedButton(
            onClick = { onRegister(email, password) },
            modifier = Modifier.fillMaxWidth(),
            enabled = !busy && email.isNotBlank() && password.length >= 6
        ) { Text("ساخت حساب جدید") }
        if (notice.isNotBlank()) {
            Spacer(Modifier.height(12.dp))
            Text(notice, color = MaterialTheme.colorScheme.secondary)
        }
        Spacer(Modifier.height(16.dp))
        Text(
            "برای ورود، از ایمیل و رمز عبور حساب NEXORA استفاده کنید؛ رمز Gmail شما دریافت نمی‌شود.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun MessengerScreen(user: FirebaseUser, db: FirebaseFirestore, onSignOut: () -> Unit, themeMode: String, onThemeModeChange: (String) -> Unit, accent: String, onAccentChange: (String) -> Unit) {
    val context = LocalContext.current
    var chats by remember { mutableStateOf<List<ChatItem>>(emptyList()) }
    var selected by remember { mutableStateOf<ChatItem?>(null) }
    var newPeerUid by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf("") }
    var showSettings by remember { mutableStateOf(false) }

    DisposableEffect(user.uid) {
        val registration: ListenerRegistration = db.collection("chats")
            .whereArrayContains("participants", user.uid)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    notice = error.localizedMessage ?: "خطا در دریافت گفتگوها"
                } else {
                    chats = snapshot?.documents.orEmpty().mapNotNull { doc ->
                        val participants = doc.get("participants") as? List<*> ?: return@mapNotNull null
                        val peer = participants.filterIsInstance<String>().firstOrNull { it != user.uid }
                            ?: return@mapNotNull null
                        ChatItem(doc.id, peer, doc.getString("lastMessage").orEmpty(), doc.getTimestamp("updatedAt"))
                    }.sortedByDescending { it.updatedAt?.seconds ?: 0L }
                }
            }
        onDispose { registration.remove() }
    }

    if (selected != null) {
        ChatDetailScreen(user = user, chat = selected!!, db = db, onBack = { selected = null })
    } else {
        PremiumMessengerHome(
            user = user,
            chats = chats,
            notice = notice,
            themeMode = themeMode,
            accent = accent,
            onThemeModeChange = onThemeModeChange,
            onAccentChange = onAccentChange,
            onOpenChat = { selected = it },
            onStartChat = { peer ->
                if (peer.isBlank() || peer == user.uid) {
                    notice = "شناسه طرف مقابل معتبر نیست."
                } else {
                    val participants = listOf(user.uid, peer).sorted()
                    val chatId = participants.joinToString("_")
                    val chatRef = db.collection("chats").document(chatId)
                    db.runTransaction { transaction ->
                        val existing = transaction.get(chatRef)
                        if (!existing.exists()) {
                            transaction.set(chatRef, mapOf(
                                "participants" to participants,
                                "createdAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            ))
                        } else {
                            val existingParticipants = existing.get("participants") as? List<*>
                            if (existingParticipants?.filterIsInstance<String>()?.toSet() != participants.toSet()) {
                                throw IllegalStateException("اطلاعات اعضای گفتگوی موجود معتبر نیست.")
                            }
                        }
                        true
                    }.addOnSuccessListener {
                        selected = ChatItem(chatId, peer, "", null)
                        notice = ""
                    }.addOnFailureListener {
                        notice = it.localizedMessage ?: "ساخت گفتگو ناموفق بود."
                    }
                }
            },
            onSignOut = onSignOut,
            onGmail = { context.startActivity(Intent(context, GmailLegacyActivity::class.java)) },
            db = db
        )
    }
}

@Composable
private fun ChatDetailScreen(user: FirebaseUser, chat: ChatItem, db: FirebaseFirestore, onBack: () -> Unit) {
    var messages by remember { mutableStateOf<List<ChatMessage>>(emptyList()) }
    var draft by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf("در حال آماده‌سازی کلید امن…") }
    var peerTyping by remember { mutableStateOf(false) }
    var encryptionReady by remember { mutableStateOf(false) }
    val typingScope = rememberCoroutineScope()
    val typingJob = remember { mutableStateOf<Job?>(null) }
    val typingRef = remember(chat.id, user.uid) {
        db.collection("chats").document(chat.id).collection("typing_status").document(user.uid)
    }

    LaunchedEffect(user.uid) {
        try {
            val publicKey = CryptoHelper.getOrCreatePublicKey()
            db.collection("public_profiles").document(user.uid)
                .set(mapOf("encryptionPublicKey" to publicKey, "updatedAt" to FieldValue.serverTimestamp()), SetOptions.merge())
                .addOnSuccessListener { encryptionReady = true; notice = "" }
                .addOnFailureListener { notice = "ثبت کلید عمومی ناموفق بود: ${it.localizedMessage}" }
        } catch (e: Exception) {
            notice = "راه‌اندازی رمزنگاری ناموفق بود: ${e.localizedMessage}"
        }
    }

    DisposableEffect(chat.id, user.uid) {
        val registration = db.collection("chats").document(chat.id).collection("messages")
            .orderBy("createdAt", Query.Direction.ASCENDING)
            .addSnapshotListener { snapshot, error ->
                if (error != null) notice = error.localizedMessage ?: "خطا در دریافت پیام‌ها"
                else messages = snapshot?.documents.orEmpty().map { doc ->
                    val stored = doc.getString("text").orEmpty()
                    val readable = if (CryptoHelper.isE2ee(stored)) {
                        CryptoHelper.decryptForUser(stored, user.uid) ?: "🔒 این پیام برای این دستگاه قابل رمزگشایی نیست"
                    } else stored
                    ChatMessage(doc.id, doc.getString("senderUid").orEmpty(), readable, doc.getTimestamp("createdAt"))
                }
            }
        onDispose { registration.remove() }
    }

    DisposableEffect(chat.id, chat.peerUid) {
        val typingRegistration = db.collection("chats").document(chat.id)
            .collection("typing_status").document(chat.peerUid)
            .addSnapshotListener { snapshot, error -> peerTyping = error == null && snapshot?.getBoolean("isTyping") == true }
        onDispose { typingRegistration.remove() }
    }

    DisposableEffect(typingRef) {
        onDispose {
            typingJob.value?.cancel()
            typingRef.set(mapOf("isTyping" to false, "updatedAt" to FieldValue.serverTimestamp()), SetOptions.merge())
        }
    }

    PremiumChatLayout(
        peerUid = chat.peerUid,
        currentUid = user.uid,
        messages = messages,
        draft = draft,
        onDraftChange = { value ->
            if (value.length <= 10000) {
                draft = value
                typingJob.value?.cancel()
                typingRef.set(mapOf("isTyping" to value.isNotBlank(), "updatedAt" to FieldValue.serverTimestamp()), SetOptions.merge())
                if (value.isNotBlank()) typingJob.value = typingScope.launch {
                    delay(1800)
                    typingRef.set(mapOf("isTyping" to false, "updatedAt" to FieldValue.serverTimestamp()), SetOptions.merge())
                }
            }
        },
        peerTyping = peerTyping,
        notice = notice,
        onBack = onBack,
        onSend = {
            val messageText = draft.trim()
            if (messageText.isNotEmpty() && encryptionReady) {
                notice = "در حال رمزگذاری پیام…"
                db.collection("public_profiles").document(chat.peerUid).get()
                    .addOnSuccessListener { peerDoc ->
                        val peerPublicKey = peerDoc.getString("encryptionPublicKey")
                        if (peerPublicKey.isNullOrBlank()) {
                            notice = "مخاطب هنوز نسخه جدید NEXORA را باز نکرده و کلید امن ندارد؛ پیام ارسال نشد."
                        } else {
                            try {
                                val ownPublicKey = CryptoHelper.getOrCreatePublicKey()
                                val encrypted = CryptoHelper.encryptForUsers(
                                    messageText,
                                    mapOf(user.uid to ownPublicKey, chat.peerUid to peerPublicKey)
                                )
                                db.collection("chats").document(chat.id).collection("messages").add(
                                    mapOf("senderUid" to user.uid, "text" to encrypted, "createdAt" to FieldValue.serverTimestamp())
                                ).addOnSuccessListener {
                                    db.collection("chats").document(chat.id).set(
                                        mapOf("lastMessage" to "🔒 پیام رمزگذاری‌شده", "updatedAt" to FieldValue.serverTimestamp()),
                                        SetOptions.merge()
                                    )
                                    draft = ""
                                    typingJob.value?.cancel()
                                    typingRef.set(mapOf("isTyping" to false, "updatedAt" to FieldValue.serverTimestamp()), SetOptions.merge())
                                    notice = ""
                                }.addOnFailureListener { notice = "ارسال پیام ناموفق بود: ${it.localizedMessage}" }
                            } catch (e: Exception) {
                                notice = "رمزگذاری پیام ناموفق بود: ${e.localizedMessage}"
                            }
                        }
                    }
                    .addOnFailureListener { notice = "دریافت کلید عمومی مخاطب ناموفق بود: ${it.localizedMessage}" }
            } else if (!encryptionReady) {
                notice = "رمزنگاری هنوز آماده نیست؛ کمی صبر کن."
            }
        }
    )
}
