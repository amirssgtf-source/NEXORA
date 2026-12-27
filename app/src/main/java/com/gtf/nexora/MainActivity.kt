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
import com.google.firebase.firestore.SetOptions
import com.gtf.nexora.ui.theme.NexoraTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val preferences = remember { getSharedPreferences("nexora_preferences", Context.MODE_PRIVATE) }
            var themeMode by remember { mutableStateOf(preferences.getString("theme_mode", "dark") ?: "dark") }
            var accent by remember { mutableStateOf(preferences.getString("accent", "violet") ?: "violet") }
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

private data class ChatItem(
    val id: String,
    val peerUid: String,
    val lastMessage: String,
    val updatedAt: Timestamp?
)

private data class ChatMessage(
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
    }

    if (user == null) {
        AuthScreen(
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
        Scaffold(
            topBar = {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("NEXORA", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                        Text("حساب NEXORA", style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = { showSettings = true }) { Text("تنظیمات") }
                    TextButton(onClick = { context.startActivity(Intent(context, GmailLegacyActivity::class.java)) }) { Text("Gmail") }
                    TextButton(onClick = onSignOut) { Text("خروج") }
                }
            }
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
                Text("شناسه کاربری شما", style = MaterialTheme.typography.titleSmall)
                Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(10.dp)) {
                    Text(user.uid, modifier = Modifier.fillMaxWidth().padding(12.dp), style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(18.dp))
                Text("شروع گفتگوی خصوصی", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = newPeerUid,
                    onValueChange = { newPeerUid = it.trim() },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("شناسه کاربری طرف مقابل (UID)") },
                    singleLine = true
                )
                Button(
                    onClick = {
                        val peer = newPeerUid.trim()
                        if (peer.isBlank() || peer == user.uid) {
                            notice = "شناسه طرف مقابل معتبر نیست."
                        } else {
                            val participants = listOf(user.uid, peer).sorted()
                            val chatId = participants.joinToString("_")
                            val chatRef = db.collection("chats").document(chatId)
                            db.runTransaction { transaction ->
                                val existing = transaction.get(chatRef)
                                if (!existing.exists()) {
                                    transaction.set(
                                        chatRef,
                                        mapOf(
                                            "participants" to participants,
                                            "createdAt" to FieldValue.serverTimestamp(),
                                            "updatedAt" to FieldValue.serverTimestamp()
                                        )
                                    )
                                } else {
                                    val existingParticipants =
                                        existing.get("participants") as? List<*>
                                    if (existingParticipants?.filterIsInstance<String>()?.toSet() != participants.toSet()) {
                                        throw IllegalStateException("اطلاعات اعضای گفتگوی موجود معتبر نیست.")
                                    }
                                }
                                true
                            }.addOnSuccessListener {
                                selected = ChatItem(chatId, peer, "", null)
                                newPeerUid = ""
                                notice = ""
                            }.addOnFailureListener {
                                notice = it.localizedMessage ?: "ساخت گفتگو ناموفق بود."
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = newPeerUid.isNotBlank()
                ) { Text("ایجاد گفتگو") }
                if (notice.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(notice, color = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.height(20.dp))
                Text("گفتگوهای شما", style = MaterialTheme.typography.titleMedium)
                if (chats.isEmpty()) {
                    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        Text("هنوز گفتگویی ندارید.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(chats, key = { it.id }) { chat ->
                            Card(
                                onClick = { selected = chat },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Column(Modifier.padding(16.dp)) {
                                    Text("کاربر: ${chat.peerUid}", style = MaterialTheme.typography.titleSmall)
                                    Text(chat.lastMessage.ifBlank { "برای شروع گفتگو انتخاب کنید" },
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
        if (showSettings) {
            NexoraSettingsDialog(themeMode, onThemeModeChange, accent, onAccentChange) { showSettings = false }
        }
    }
}

@Composable
private fun ChatDetailScreen(user: FirebaseUser, chat: ChatItem, db: FirebaseFirestore, onBack: () -> Unit) {
    var messages by remember { mutableStateOf<List<ChatMessage>>(emptyList()) }
    var draft by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf("") }

    DisposableEffect(chat.id) {
        val registration = db.collection("chats").document(chat.id).collection("messages")
            .orderBy("createdAt", Query.Direction.ASCENDING)
            .addSnapshotListener { snapshot, error ->
                if (error != null) notice = error.localizedMessage ?: "خطا در دریافت پیام‌ها"
                else messages = snapshot?.documents.orEmpty().map { doc ->
                    ChatMessage(
                        id = doc.id,
                        senderUid = doc.getString("senderUid").orEmpty(),
                        text = doc.getString("text").orEmpty(),
                        createdAt = doc.getTimestamp("createdAt")
                    )
                }
            }
        onDispose { registration.remove() }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("بازگشت") }
            Text("گفتگو با ${chat.peerUid}", style = MaterialTheme.typography.titleMedium)
        }
        if (notice.isNotBlank()) {
            Text(notice, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 12.dp))
        }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(messages, key = { it.id }) { message ->
                val outgoing = message.senderUid == user.uid
                Row(Modifier.fillMaxWidth(), horizontalArrangement = if (outgoing) Arrangement.End else Arrangement.Start) {
                    Surface(
                        color = if (outgoing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Text(
                            message.text,
                            modifier = Modifier.widthIn(max = 300.dp).padding(12.dp),
                            color = if (outgoing) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = draft, onValueChange = { if (it.length <= 10000) draft = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("پیام بنویسید…") },
                supportingText = { Text("${draft.length}/10000") },
                maxLines = 4
            )
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = {
                    val messageText = draft.trim()
                    if (messageText.isNotEmpty()) {
                        val chatRef = db.collection("chats").document(chat.id)
                        chatRef.collection("messages").add(
                            mapOf(
                                "senderUid" to user.uid,
                                "text" to messageText,
                                "createdAt" to FieldValue.serverTimestamp()
                            )
                        ).addOnSuccessListener {
                            chatRef.set(
                                mapOf("lastMessage" to messageText, "updatedAt" to FieldValue.serverTimestamp()),
                                SetOptions.merge()
                            )
                            draft = ""
                            notice = ""
                        }.addOnFailureListener { notice = it.localizedMessage ?: "ارسال پیام ناموفق بود." }
                    }
                },
                enabled = draft.isNotBlank()
            ) { Text("ارسال") }
        }
    }
}
