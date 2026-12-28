package com.gtf.nexora

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import coil.compose.AsyncImage
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.storage.FirebaseStorage
import java.util.Locale

@Composable
fun NexoraProfileManagement(
    user: FirebaseUser,
    db: FirebaseFirestore,
    onSignOut: () -> Unit
) {
    var displayName by remember(user.uid) { mutableStateOf(user.displayName.orEmpty()) }
    var username by remember(user.uid) { mutableStateOf("") }
    var photoUrl by remember(user.uid) { mutableStateOf(user.photoUrl?.toString().orEmpty()) }
    var originalUsername by remember(user.uid) { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    val owner = user.email.equals("amirssgtf1390@gmail.com", true) && user.isEmailVerified
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            busy = true
            val ref = FirebaseStorage.getInstance().reference.child("profile-images/${user.uid}/avatar")
            ref.putFile(uri).continueWithTask { task ->
                if (!task.isSuccessful) throw (task.exception ?: IllegalStateException("آپلود تصویر ناموفق بود"))
                ref.downloadUrl
            }.addOnSuccessListener { download ->
                val request = UserProfileChangeRequest.Builder().setPhotoUri(download).build()
                user.updateProfile(request).addOnCompleteListener { task ->
                    if (task.isSuccessful) {
                        photoUrl = download.toString()
                        db.collection("public_profiles").document(user.uid)
                            .update(mapOf("photoUrl" to photoUrl, "updatedAt" to FieldValue.serverTimestamp()))
                            .addOnCompleteListener {
                                busy = false
                                notice = if (it.isSuccessful) "تصویر پروفایل به‌روزرسانی شد." else "تصویر بارگذاری شد؛ همگام‌سازی پروفایل ناموفق بود."
                            }
                    } else { busy = false; notice = task.exception?.localizedMessage ?: "به‌روزرسانی تصویر حساب ناموفق بود." }
                }
            }.addOnFailureListener { busy = false; notice = it.localizedMessage ?: "آپلود تصویر ناموفق بود." }
        }
    }

    DisposableEffect(user.uid) {
        val registration = db.collection("public_profiles").document(user.uid).addSnapshotListener { snap, error ->
            if (error != null) notice = error.localizedMessage ?: "خطا در دریافت پروفایل"
            if (snap != null && snap.exists()) {
                displayName = snap.getString("displayName") ?: displayName
                username = snap.getString("username") ?: ""
                originalUsername = username
                photoUrl = snap.getString("photoUrl") ?: photoUrl
            }
        }
        onDispose { registration.remove() }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("پروفایل من", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        ElevatedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)) {
            Column(Modifier.fillMaxWidth().padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(contentAlignment = Alignment.BottomEnd) {
                    if (photoUrl.isNotBlank()) AsyncImage(model = photoUrl, contentDescription = "تصویر پروفایل", modifier = Modifier.size(112.dp).clip(CircleShape))
                    else Surface(Modifier.size(112.dp), shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                        Box(contentAlignment = Alignment.Center) { Icon(Icons.Default.Person, null, Modifier.size(62.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer) }
                    }
                    FilledIconButton(onClick = { picker.launch("image/*") }, enabled = !busy) {
                        Icon(Icons.Default.CameraAlt, contentDescription = "انتخاب تصویر")
                    }
                }
                Text(if (owner) "NEXORA" else displayName.ifBlank { "کاربر NEXORA" }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(user.email.orEmpty(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedButton(onClick = { picker.launch("image/*") }, enabled = !busy) { Text("تغییر عکس پروفایل") }
            }
        }
        OutlinedTextField(
            value = displayName, onValueChange = { displayName = it.take(48) }, modifier = Modifier.fillMaxWidth(),
            label = { Text("نام نمایشی") }, singleLine = true, enabled = !owner
        )
        if (owner) Text("نام رسمی حساب مالک برای حفظ نشان تأیید، NEXORA باقی می‌ماند.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(
            value = username, onValueChange = { username = it.lowercase(Locale.ROOT).filter { ch -> ch.isLetterOrDigit() || ch == '_' }.take(24) },
            modifier = Modifier.fillMaxWidth(), label = { Text("نام کاربری") }, prefix = { Text("@") }, singleLine = true,
            supportingText = { Text("۳ تا ۲۴ حرف؛ فقط حروف انگلیسی، عدد و زیرخط. نام کاربری باید یکتا باشد.") }
        )
        Button(
            onClick = {
                val cleanName = if (owner) "NEXORA" else displayName.trim()
                val cleanUsername = username.trim().lowercase(Locale.ROOT)
                if (cleanName.length < 2) { notice = "نام نمایشی باید حداقل ۲ حرف باشد."; return@Button }
                if (!cleanUsername.matches(Regex("^[a-z0-9_]{3,24}$"))) { notice = "نام کاربری معتبر نیست."; return@Button }
                busy = true; notice = ""
                val profileRef = db.collection("public_profiles").document(user.uid)
                val newNameRef = db.collection("usernames").document(cleanUsername)
                val oldNameRef = if (originalUsername.isNotBlank()) db.collection("usernames").document(originalUsername) else null
                db.runTransaction { tx ->
                    val newName = tx.get(newNameRef)
                    if (newName.exists() && newName.getString("uid") != user.uid) throw IllegalStateException("این نام کاربری قبلاً انتخاب شده است.")
                    if (oldNameRef != null && oldNameRef.id != newNameRef.id) {
                        val old = tx.get(oldNameRef)
                        if (old.exists() && old.getString("uid") == user.uid) tx.delete(oldNameRef)
                    }
                    tx.set(newNameRef, mapOf("uid" to user.uid, "createdAt" to FieldValue.serverTimestamp()))
                    tx.set(profileRef, mapOf("uid" to user.uid, "displayName" to cleanName, "username" to cleanUsername, "photoUrl" to photoUrl, "updatedAt" to FieldValue.serverTimestamp()), com.google.firebase.firestore.SetOptions.merge())
                    true
                }.addOnSuccessListener {
                    val request = UserProfileChangeRequest.Builder().setDisplayName(cleanName).build()
                    user.updateProfile(request).addOnCompleteListener { task ->
                        busy = false
                        originalUsername = cleanUsername
                        notice = if (task.isSuccessful) "پروفایل ذخیره شد." else "پروفایل ذخیره شد؛ همگام‌سازی نام حساب Firebase ناموفق بود."
                    }
                }.addOnFailureListener { busy = false; notice = it.localizedMessage ?: "ذخیره پروفایل ناموفق بود." }
            },
            modifier = Modifier.fillMaxWidth(), enabled = !busy
        ) { Text(if (busy) "در حال انجام…" else "ذخیره تغییرات پروفایل") }
        Text("شناسه حساب: ${user.uid}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (notice.isNotBlank()) Text(notice, color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = onSignOut, modifier = Modifier.fillMaxWidth()) { Text("خروج از حساب") }
    }
}

@Composable
fun NexoraSupportCenter(user: FirebaseUser, db: FirebaseFirestore) {
    var subject by remember { mutableStateOf("") }
    var details by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    var tickets by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    DisposableEffect(user.uid) {
        val reg = db.collection("support_tickets").whereEqualTo("uid", user.uid)
            .addSnapshotListener { snap, error ->
                if (error != null) notice = error.localizedMessage ?: "دریافت درخواست‌ها ناموفق بود."
                else tickets = snap?.documents.orEmpty().map { it.id to (it.getString("status") ?: "ثبت‌شده") }
            }
        onDispose { reg.remove() }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("مرکز پشتیبانی", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text("درخواستت را ثبت کن؛ وضعیت آن در همین صفحه نمایش داده می‌شود.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(subject, { subject = it.take(100) }, Modifier.fillMaxWidth(), label = { Text("موضوع") }, singleLine = true)
        OutlinedTextField(details, { details = it.take(4000) }, Modifier.fillMaxWidth(), label = { Text("شرح مشکل") }, minLines = 4)
        Button(onClick = {
            if (subject.trim().length < 3 || details.trim().length < 10) { notice = "موضوع و شرح مشکل را کامل‌تر وارد کن."; return@Button }
            busy = true
            db.collection("support_tickets").add(mapOf("uid" to user.uid, "subject" to subject.trim(), "details" to details.trim(), "status" to "open", "createdAt" to FieldValue.serverTimestamp()))
                .addOnSuccessListener { busy = false; subject = ""; details = ""; notice = "درخواست پشتیبانی ثبت شد." }
                .addOnFailureListener { busy = false; notice = it.localizedMessage ?: "ثبت درخواست ناموفق بود." }
        }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "در حال ارسال…" else "ثبت درخواست پشتیبانی") }
        if (notice.isNotBlank()) Text(notice, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
        Text("درخواست‌های من", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        tickets.forEach { (id, status) -> ListItem(headlineContent = { Text("درخواست ${id.take(8)}") }, supportingContent = { Text("وضعیت: $status") }, leadingContent = { Icon(Icons.Default.SupportAgent, null) }) }
        if (tickets.isEmpty()) Text("هنوز درخواستی ثبت نکرده‌ای.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
