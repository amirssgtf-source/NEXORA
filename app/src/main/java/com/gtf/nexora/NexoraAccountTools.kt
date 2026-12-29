package com.gtf.nexora

import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.functions.FirebaseFunctions
import org.json.JSONObject
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

private data class NexoraSession(
    val id: String,
    val device: String,
    val lastSeen: String,
    val current: Boolean,
    val revoked: Boolean
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NexoraAccountTools(user: FirebaseUser, db: FirebaseFirestore) {
    val context = LocalContext.current
    val prefs = remember(user.uid) { context.getSharedPreferences("nexora_session", 0) }
    val sessionId = remember(user.uid) {
        prefs.getString("session_id", null) ?: java.util.UUID.randomUUID().toString().also {
            prefs.edit().putString("session_id", it).apply()
        }
    }
    var sessions by remember(user.uid) { mutableStateOf<List<NexoraSession>>(emptyList()) }
    var sessionNotice by remember { mutableStateOf("") }
    var ticketCategory by remember { mutableStateOf("پشتیبانی فنی") }
    var ticketSubject by remember { mutableStateOf("") }
    var ticketBody by remember { mutableStateOf("") }
    var supportNotice by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var backupPassword by remember { mutableStateOf("") }
    var backupNotice by remember { mutableStateOf("") }
    var backupBytes by remember { mutableStateOf<ByteArray?>(null) }
    var mediaNames by remember { mutableStateOf<List<String>>(emptyList()) }
    var mediaBusy by remember { mutableStateOf(false) }
    var mediaNotice by remember { mutableStateOf("برای مشاهده فایل‌ها، فهرست رسانه‌های حساب را تازه‌سازی کن.") }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var deleteConfirmText by remember { mutableStateOf("") }

    val sessionsRef = remember(user.uid) { db.collection("users").document(user.uid).collection("sessions") }
    DisposableEffect(user.uid, sessionId) {
        val own = sessionsRef.document(sessionId)
        own.get().addOnSuccessListener { existing ->
            if (existing.exists()) {
                own.update("lastSeenAt", FieldValue.serverTimestamp())
            } else {
                own.set(mapOf(
                    "device" to "${Build.MANUFACTURER} ${Build.MODEL}".take(100),
                    "platform" to "android",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "lastSeenAt" to FieldValue.serverTimestamp(),
                    "revoked" to false
                ))
            }
        }
        val ownListener = own.addSnapshotListener { snap, _ ->
            if (snap?.getBoolean("revoked") == true) FirebaseAuth.getInstance().signOut()
        }
        val listListener = sessionsRef.addSnapshotListener { snap, error ->
            if (error != null) {
                sessionNotice = "دریافت نشست‌ها ناموفق بود: ${error.localizedMessage}"
            } else {
                sessions = snap?.documents?.map { doc ->
                    NexoraSession(
                        id = doc.id,
                        device = doc.getString("device") ?: "دستگاه ناشناس",
                        lastSeen = doc.getTimestamp("lastSeenAt")?.toDate()?.toString() ?: "نامشخص",
                        current = doc.id == sessionId,
                        revoked = doc.getBoolean("revoked") == true
                    )
                }?.sortedByDescending { it.current } ?: emptyList()
            }
        }
        onDispose { ownListener.remove(); listListener.remove() }
    }

    val createBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) {
            val payload = backupBytes
            try {
                if (payload == null) error("داده پشتیبان آماده نیست")
                context.contentResolver.openOutputStream(uri)?.use { it.write(payload) }
                    ?: error("فایل برای نوشتن باز نشد")
                backupNotice = "پشتیبان رمزگذاری‌شده ذخیره شد."
            } catch (e: Exception) {
                backupNotice = "ذخیره پشتیبان ناموفق بود: ${e.localizedMessage}"
            }
        }
        backupBytes = null
    }
    val openBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            try {
                require(backupPassword.length >= 10) { "عبارت عبور باید حداقل ۱۰ نویسه باشد." }
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: error("خواندن فایل ممکن نشد")
                val json = decryptNexoraBackup(bytes, backupPassword)
                val root = JSONObject(json)
                require(root.optString("format") == "NEXORA_SETTINGS_BACKUP_V1") { "قالب فایل پشتیبان معتبر نیست." }
                require(root.optString("uid") == user.uid) { "این پشتیبان متعلق به حساب دیگری است." }
                val preferences = root.optJSONObject("preferences") ?: JSONObject()
                val map = mutableMapOf<String, Any>()
                preferences.keys().forEach { key ->
                    val value = preferences.get(key)
                    if (value is String || value is Boolean || value is Int || value is Long || value is Double) map[key] = value
                }
                db.collection("user_settings").document(user.uid).set(
                    mapOf("preferences" to map, "updatedAt" to FieldValue.serverTimestamp()),
                    com.google.firebase.firestore.SetOptions.merge()
                ).addOnSuccessListener {
                    backupNotice = "ترجیحات تنظیمات بازیابی شد. این نسخه فقط تنظیمات را بازیابی می‌کند؛ پیام‌ها و رسانه‌ها داخل این پشتیبان نیستند."
                }.addOnFailureListener { backupNotice = "بازیابی ناموفق بود: ${it.localizedMessage}" }
            } catch (e: Exception) {
                backupNotice = "بازیابی ناموفق بود: ${e.localizedMessage}"
            }
        }
    }

    SettingsGroupCard("نشست‌ها و دستگاه‌ها", Icons.Default.Devices) {
        Text("نشست جاری با شناسه نصب این برنامه ثبت می‌شود. با لغو یک نشست، برنامه روی آن دستگاه پس از اتصال مجدد باید از حساب خارج شود.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (sessions.isEmpty()) Text("هنوز نشستی ثبت نشده است.", style = MaterialTheme.typography.bodySmall)
        sessions.forEach { session ->
            ListItem(
                headlineContent = { Text(session.device + if (session.current) " · این دستگاه" else "") },
                supportingContent = { Text(if (session.revoked) "لغوشده" else "آخرین فعالیت: ${session.lastSeen}") },
                leadingContent = { Icon(if (session.current) Icons.Default.PhoneAndroid else Icons.Default.DevicesOther, null) },
                trailingContent = {
                    if (!session.current && !session.revoked) {
                        TextButton(onClick = {
                            sessionsRef.document(session.id).update(
                                mapOf("revoked" to true, "revokedAt" to FieldValue.serverTimestamp())
                            ).addOnSuccessListener { sessionNotice = "درخواست لغو نشست ثبت شد." }
                                .addOnFailureListener { sessionNotice = "لغو نشست ناموفق بود: ${it.localizedMessage}" }
                        }) { Text("لغو") }
                    }
                }
            )
            HorizontalDivider()
        }
        if (sessionNotice.isNotBlank()) Text(sessionNotice, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
    }

    SettingsGroupCard("پشتیبان‌گیری و بازیابی", Icons.Default.Backup) {
        Text("یک نسخه رمزگذاری‌شده از ترجیحات و تنظیمات حساب می‌سازد. این قابلیت در حال حاضر آرشیو کامل پیام‌ها، فایل‌ها یا کلیدهای رمزنگاری را تهیه نمی‌کند.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(
            value = backupPassword, onValueChange = { backupPassword = it },
            modifier = Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("عبارت عبور پشتیبان (حداقل ۱۰ نویسه)") },
            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation()
        )
        Button(
            onClick = {
                if (backupPassword.length < 10) {
                    backupNotice = "عبارت عبور باید حداقل ۱۰ نویسه باشد."
                } else {
                    busy = true
                    db.collection("user_settings").document(user.uid).get()
                        .addOnSuccessListener { settings ->
                            val preferences = settings.get("preferences") as? Map<*, *> ?: emptyMap<Any, Any>()
                            val json = JSONObject().put("format", "NEXORA_SETTINGS_BACKUP_V1")
                                .put("uid", user.uid).put("createdAt", System.currentTimeMillis())
                                .put("preferences", JSONObject(preferences))
                            try {
                                backupBytes = encryptNexoraBackup(json.toString(), backupPassword)
                                createBackup.launch("NEXORA-settings-backup.nxb")
                                backupNotice = "در حال آماده‌سازی فایل پشتیبان…"
                            } catch (e: Exception) {
                                backupNotice = "ساخت پشتیبان ناموفق بود: ${e.localizedMessage}"
                            }
                            busy = false
                        }
                        .addOnFailureListener { busy = false; backupNotice = "خواندن تنظیمات ناموفق بود: ${it.localizedMessage}" }
                }
            },
            modifier = Modifier.fillMaxWidth(), enabled = !busy && backupPassword.length >= 10
        ) { Text(if (busy) "در حال آماده‌سازی…" else "ساخت پشتیبان رمزگذاری‌شده") }
        OutlinedButton(
            onClick = { if (backupPassword.length < 10) backupNotice = "ابتدا عبارت عبور را وارد کن." else openBackup.launch(arrayOf("application/octet-stream", "application/*")) },
            modifier = Modifier.fillMaxWidth()
        ) { Text("بازیابی تنظیمات از فایل پشتیبان") }
        if (backupNotice.isNotBlank()) Text(backupNotice, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
    }

    SettingsGroupCard("ذخیره‌سازی رسانه", Icons.Default.PhotoLibrary) {
        Text("فهرست فایل‌های مسیر اختصاصی حساب در Firebase Storage بررسی می‌شود. رسانه‌های گفتگو تا زمانی که بارگذاری رسانه در برنامه فعال نشده باشد، در این فهرست ظاهر نمی‌شوند.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedButton(
            onClick = {
                mediaBusy = true
                val folder = FirebaseStorage.getInstance().reference.child("users/${user.uid}/media")
                folder.listAll().addOnSuccessListener { result ->
                    mediaNames = result.items.map { it.name }
                    mediaBusy = false
                    mediaNotice = if (mediaNames.isEmpty()) "فایلی در مسیر رسانه این حساب پیدا نشد." else "${mediaNames.size} فایل پیدا شد."
                }.addOnFailureListener {
                    mediaBusy = false
                    mediaNotice = "دسترسی به رسانه‌ها ناموفق بود: ${it.localizedMessage}"
                }
            },
            enabled = !mediaBusy, modifier = Modifier.fillMaxWidth()
        ) { Text(if (mediaBusy) "در حال بررسی…" else "تازه‌سازی فهرست رسانه‌ها") }
        Text(mediaNotice, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
        mediaNames.forEach { name ->
            ListItem(
                headlineContent = { Text(name, maxLines = 1) },
                leadingContent = { Icon(Icons.Default.InsertDriveFile, null) },
                trailingContent = {
                    IconButton(onClick = {
                        FirebaseStorage.getInstance().reference.child("users/${user.uid}/media/$name").delete()
                            .addOnSuccessListener { mediaNames = mediaNames - name; mediaNotice = "فایل حذف شد." }
                            .addOnFailureListener { mediaNotice = "حذف فایل ناموفق بود: ${it.localizedMessage}" }
                    }) { Icon(Icons.Default.DeleteOutline, "حذف فایل") }
                }
            )
            HorizontalDivider()
        }
    }


    SettingsGroupCard("امنیت و حذف حساب", Icons.Default.Security) {
        Text("خروج از همه دستگاه‌ها با سرویس امن Firebase انجام می‌شود. حذف حساب، پروفایل، گفتگوها، پیام‌ها، تیکت‌ها و فایل‌های وابسته را پاک می‌کند و برگشت‌پذیر نیست.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        var sessionActionBusy by remember { mutableStateOf(false) }
        var securityNotice by remember { mutableStateOf("") }
        OutlinedButton(
            onClick = {
                sessionActionBusy = true
                securityNotice = ""
                FirebaseFunctions.getInstance().getHttpsCallable("revokeAllSessions").call()
                    .addOnSuccessListener {
                        sessionActionBusy = false
                        securityNotice = "نشست‌های قبلی لغو شدند؛ برای ادامه دوباره وارد حساب شو."
                        FirebaseAuth.getInstance().signOut()
                    }
                    .addOnFailureListener {
                        sessionActionBusy = false
                        securityNotice = "لغو نشست‌ها ناموفق بود: ${it.localizedMessage}"
                    }
            },
            enabled = !sessionActionBusy,
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (sessionActionBusy) "در حال لغو نشست‌ها…" else "خروج از همه دستگاه‌ها") }
        Button(
            onClick = { showDeleteConfirm = true; deleteConfirmText = "" },
            enabled = !sessionActionBusy,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
        ) { Text("حذف کامل حساب") }
        if (securityNotice.isNotBlank()) Text(securityNotice, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
    }

    SettingsGroupCard("مرکز پشتیبانی NEXORA", Icons.Default.SupportAgent) {
        Text("برای گزارش مشکل یا درخواست حذف حساب، یک تیکت خصوصی برای تیم پشتیبانی ثبت کن.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        var expanded by remember { mutableStateOf(false) }
        ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
            OutlinedTextField(
                value = ticketCategory, onValueChange = {}, readOnly = true,
                modifier = Modifier.menuAnchor().fillMaxWidth(), label = { Text("موضوع درخواست") },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) }
            )
            ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                listOf("پشتیبانی فنی", "گزارش مشکل", "امنیت حساب", "درخواست حذف حساب").forEach { option ->
                    DropdownMenuItem(text = { Text(option) }, onClick = { ticketCategory = option; expanded = false })
                }
            }
        }
        OutlinedTextField(ticketSubject, { ticketSubject = it }, Modifier.fillMaxWidth(), label = { Text("عنوان") }, singleLine = true)
        OutlinedTextField(ticketBody, { ticketBody = it }, Modifier.fillMaxWidth(), label = { Text("شرح درخواست") }, minLines = 3)
        Button(
            onClick = {
                val subject = ticketSubject.trim()
                val body = ticketBody.trim()
                if (subject.length < 4 || body.length < 10) {
                    supportNotice = "عنوان (حداقل ۴ نویسه) و شرح (حداقل ۱۰ نویسه) لازم است."
                } else {
                    busy = true
                    db.collection("support_tickets").add(mapOf(
                        "uid" to user.uid, "category" to ticketCategory,
                        "subject" to subject.take(120), "description" to body.take(4000),
                        "status" to "open", "createdAt" to FieldValue.serverTimestamp()
                    )).addOnSuccessListener {
                        busy = false; ticketSubject = ""; ticketBody = ""
                        supportNotice = "درخواست پشتیبانی ثبت شد. شناسه: ${it.id}"
                    }.addOnFailureListener {
                        busy = false; supportNotice = "ثبت درخواست ناموفق بود: ${it.localizedMessage}"
                    }
                }
            },
            enabled = !busy, modifier = Modifier.fillMaxWidth()
        ) { Text("ارسال درخواست") }
        if (supportNotice.isNotBlank()) Text(supportNotice, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
        if (ticketCategory == "درخواست حذف حساب") {
            Text("درخواست حذف حساب به پشتیبانی ارسال می‌شود. حذف کامل حساب و پاک‌سازی گفتگوها/رسانه‌ها تا زمان فعال‌شدن سرویس امن سمت سرور انجام نمی‌شود.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { if (!busy) showDeleteConfirm = false },
            title = { Text("حذف کامل حساب NEXORA؟") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("این کار برگشت‌پذیر نیست و گفتگوها، پیام‌ها، رسانه‌ها، پروفایل و تیکت‌های متعلق به حساب حذف می‌شوند. برای جلوگیری از حذف تصادفی، عبارت زیر را دقیق وارد کن:")
                    Text("DELETE NEXORA ACCOUNT", fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = deleteConfirmText,
                        onValueChange = { deleteConfirmText = it },
                        singleLine = true,
                        label = { Text("عبارت تأیید") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Firebase ممکن است ورود دوباره را برای تأیید هویت اخیر الزامی کند.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !busy && deleteConfirmText == "DELETE NEXORA ACCOUNT",
                    onClick = {
                        busy = true
                        FirebaseFunctions.getInstance().getHttpsCallable("deleteMyAccount")
                            .call(mapOf("confirmation" to deleteConfirmText))
                            .addOnSuccessListener {
                                busy = false
                                showDeleteConfirm = false
                                FirebaseAuth.getInstance().signOut()
                            }
                            .addOnFailureListener {
                                busy = false
                                supportNotice = "حذف حساب انجام نشد: ${it.localizedMessage}"
                            }
                    }
                ) { Text(if (busy) "در حال حذف…" else "حذف دائمی", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("انصراف") }
            }
        )
    }
}

private fun encryptNexoraBackup(plainText: String, password: String): ByteArray {
    val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
    val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
    val spec = PBEKeySpec(password.toCharArray(), salt, 210_000, 256)
    val keyBytes = try {
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    } finally { spec.clearPassword() }
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(128, iv))
    val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
    return byteArrayOf(78, 88, 66, 49) + salt + iv + encrypted
}

private fun decryptNexoraBackup(bytes: ByteArray, password: String): String {
    require(bytes.size > 48 && bytes.copyOfRange(0, 4).contentEquals(byteArrayOf(78, 88, 66, 49))) { "فایل پشتیبان NEXORA معتبر نیست." }
    val salt = bytes.copyOfRange(4, 20)
    val iv = bytes.copyOfRange(20, 32)
    val encrypted = bytes.copyOfRange(32, bytes.size)
    val spec = PBEKeySpec(password.toCharArray(), salt, 210_000, 256)
    val keyBytes = try {
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    } finally { spec.clearPassword() }
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(128, iv))
    return String(cipher.doFinal(encrypted), Charsets.UTF_8)
}
