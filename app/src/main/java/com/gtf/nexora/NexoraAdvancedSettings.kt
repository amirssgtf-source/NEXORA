package com.gtf.nexora

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions

@Composable
fun NexoraAdvancedSettings(
    user: FirebaseUser,
    db: FirebaseFirestore,
    themeMode: String,
    onThemeModeChange: (String) -> Unit,
    accent: String,
    onAccentChange: (String) -> Unit,
    onSignOut: () -> Unit
) {
    var values by remember(user.uid) { mutableStateOf<Map<String, Any>>(emptyMap()) }
    var loading by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var language by remember { mutableStateOf("system") }
    val settingsRef = remember(user.uid) { db.collection("user_settings").document(user.uid) }

    DisposableEffect(settingsRef) {
        val registration = settingsRef.addSnapshotListener { snapshot, error ->
            loading = false
            if (error != null) message = "دریافت تنظیمات ناموفق بود: ${error.localizedMessage}"
            else {
                @Suppress("UNCHECKED_CAST")
                values = snapshot?.get("preferences") as? Map<String, Any> ?: emptyMap()
                language = values["language"] as? String ?: "system"
                (values["themeMode"] as? String)?.let(onThemeModeChange)
                (values["accent"] as? String)?.let(onAccentChange)
            }
        }
        onDispose { registration.remove() }
    }

    fun save(key: String, value: Any) {
        val updated = values.toMutableMap().apply { put(key, value) }
        values = updated
        saving = true
        settingsRef.set(
            mapOf("preferences" to updated, "updatedAt" to FieldValue.serverTimestamp()),
            SetOptions.merge()
        ).addOnCompleteListener { task ->
            saving = false
            message = if (task.isSuccessful) "تنظیم ذخیره شد." else "ذخیره‌سازی ناموفق بود: ${task.exception?.localizedMessage}"
        }
    }

    fun enabled(key: String, default: Boolean = false) = values[key] as? Boolean ?: default

    val sections = listOf(
        Triple("حریم خصوصی", "privacy", listOf(
            Triple("ترجیح نمایش تصویر پروفایل", "profilePhotoVisible", "ذخیره ترجیح نمایش؛ محدودسازی دسترسی تصویر هنوز به قوانین Storage متصل نشده است"),
            Triple("نمایش آخرین بازدید", "lastSeenVisible", "ترجیح نمایش آخرین بازدید؛ اجرای سمت سرور هنوز لازم است"),
            Triple("رسید خواندن", "readReceipts", "ترجیح رسید خواندن؛ نمایش رسید در گفتگو هنوز متصل نشده است"),
            Triple("نمایش وضعیت تایپ", "typingIndicators", "ترجیح نمایش نشانگر تایپ")
        )),
        Triple("اعلان‌ها", "notifications", listOf(
            Triple("اعلان پیام خصوصی", "privateNotifications", "ترجیح دریافت اعلان پیام‌های خصوصی"),
            Triple("اعلان گروه‌ها", "groupNotifications", "ترجیح دریافت اعلان گروه‌ها"),
            Triple("پیش‌نمایش پیام", "messagePreviews", "نمایش متن پیام در اعلان، در صورت پشتیبانی سیستم"),
            Triple("لرزش اعلان", "notificationVibration", "لرزش هنگام دریافت اعلان")
        )),
        Triple("گفتگوها", "chats", listOf(
            Triple("پیش‌نمایش پیوند", "linkPreviews", "نمایش پیش‌نمایش لینک‌ها؛ پردازش لینک هنوز متصل نشده است"),
            Triple("دانلود خودکار رسانه", "autoDownloadMedia", "ترجیح دانلود خودکار؛ انتقال رسانه هنوز پیاده‌سازی نشده است"),
            Triple("ذخیره خودکار رسانه", "saveMediaAutomatically", "ترجیح ذخیره رسانه؛ ارسال و ذخیره رسانه هنوز در دست توسعه است")
        )),
        Triple("دسترس‌پذیری", "accessibility", listOf(
            Triple("کاهش حرکت", "reducedMotion", "کاهش انیمیشن‌های رابط در بخش‌های پشتیبانی‌شده"),
            Triple("کنتراست بالا", "highContrast", "ترجیح کنتراست بالا؛ اعمال سراسری تم هنوز لازم است")
        ))
    )

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(10.dp))
        Text("تنظیمات", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text("حساب، حریم خصوصی و تجربه NEXORA را مدیریت کن.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = search, onValueChange = { search = it }, modifier = Modifier.fillMaxWidth(),
            singleLine = true, leadingIcon = { Icon(Icons.Default.Search, null) },
            placeholder = { Text("جست‌وجو در تنظیمات") }, shape = RoundedCornerShape(16.dp)
        )
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
        if (saving) Text("در حال ذخیره…", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        if (message.isNotBlank()) Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
        LazyColumn(contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                ElevatedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.AccountCircle, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(34.dp))
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(if (user.email.equals("amirssgtf1390@gmail.com", true) && user.isEmailVerified) "NEXORA" else user.displayName ?: "حساب NEXORA", fontWeight = FontWeight.Bold)
                                Text(user.email ?: user.uid, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (user.email.equals("amirssgtf1390@gmail.com", true) && user.isEmailVerified) {
                                Icon(Icons.Default.Verified, "مالک تأییدشده", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                        Text("UID: ${user.uid}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item {
                SettingsGroupCard("ظاهر و شخصی‌سازی", Icons.Default.Palette) {
                    Text("حالت نمایش", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("system" to "خودکار", "light" to "روشن", "dark" to "تاریک").forEach { (key, title) ->
                            FilterChip(selected = themeMode == key, onClick = { onThemeModeChange(key); save("themeMode", key) }, label = { Text(title) })
                        }
                    }
                    Text("رنگ برنامه", style = MaterialTheme.typography.labelLarge)
                    val colors = listOf("midnight" to "نیمه‌شب", "navy" to "سرمه‌ای", "ocean" to "اقیانوسی", "emerald" to "زمردی", "lavender" to "بنفش", "rose" to "رز")
                    colors.chunked(3).forEach { line ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            line.forEach { (key, title) -> FilterChip(modifier = Modifier.weight(1f), selected = accent == key, onClick = { onAccentChange(key); save("accent", key) }, label = { Text(title) }) }
                        }
                    }
                }
            }
            item {
                SettingsGroupCard("زبان برنامه", Icons.Default.Language) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("system" to "سیستم", "fa" to "فارسی", "en" to "English", "ar" to "العربية").forEach { (key, title) ->
                            FilterChip(selected = language == key, onClick = { language = key; save("language", key) }, label = { Text(title) })
                        }
                    }
                    Text("انتخاب زبان ذخیره می‌شود؛ ترجمه کامل همه صفحه‌ها و تغییر سراسری RTL/LTR هنوز نیازمند تکمیل منابع ترجمه است.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            sections.forEach { (heading, _, rows) ->
                val filtered = rows.filter { search.isBlank() || it.first.contains(search, true) || it.third.contains(search, true) }
                if (filtered.isNotEmpty()) item {
                    SettingsGroupCard(heading, when (heading) { "حریم خصوصی" -> Icons.Default.Security; "اعلان‌ها" -> Icons.Default.Notifications; "گفتگوها" -> Icons.Default.Chat; else -> Icons.Default.Accessibility }) {
                        filtered.forEach { (title, key, description) ->
                            SettingsToggle(title, description, enabled(key)) { save(key, it) }
                        }
                    }
                }
            }
            item { GoogleAccountManagement(user) }
            item { NexoraProfileManagement(user, db, onSignOut) }
            item { NexoraSupportCenter(user, db) }
            item { NexoraAccountTools(user, db) }
            item {
                SettingsGroupCard("امنیت حساب", Icons.Default.Lock) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.EnhancedEncryption, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text("رمزنگاری گفتگو", fontWeight = FontWeight.SemiBold)
                            Text("کد فعلی از AES-GCM و RSA-OAEP استفاده می‌کند؛ پروتکل ممیزی‌شده، تأیید هویت کلیدها و امنیت چنددستگاهی هنوز اثبات نشده‌اند.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Text("قفل برنامه و تأیید دومرحله‌ای هنوز پیاده‌سازی نشده‌اند. مدیریت نشست‌های ثبت‌شده در بخش پایین‌تر قرار دارد.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedButton(onClick = {
                        val email = user.email
                        if (email.isNullOrBlank()) message = "برای بازیابی رمز، ایمیل حساب در دسترس نیست."
                        else user.let { FirebaseUser -> 
                            com.google.firebase.auth.FirebaseAuth.getInstance().sendPasswordResetEmail(email)
                                .addOnCompleteListener { task -> message = if (task.isSuccessful) "پیوند بازیابی رمز به ایمیل حساب ارسال شد." else "ارسال پیوند ناموفق بود: ${task.exception?.localizedMessage}" }
                        }
                    }, modifier = Modifier.fillMaxWidth()) { Text("ارسال پیوند بازیابی رمز") }
                }
            }
            item {
                SettingsGroupCard("درباره و حساب", Icons.Default.Info) {
                    Text("NEXORA Messenger · نسخه آزمایشی", style = MaterialTheme.typography.bodyMedium)
                    Text("مدیریت نشست‌ها، پشتیبان‌گیری از تنظیمات، ذخیره‌سازی رسانه و تیکت پشتیبانی در این صفحه قرار دارند.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedButton(onClick = {
                        values = emptyMap()
                        settingsRef.set(mapOf("preferences" to emptyMap<String, Any>(), "updatedAt" to FieldValue.serverTimestamp()), SetOptions.merge())
                            .addOnCompleteListener { message = if (it.isSuccessful) "ترجیحات تنظیمات بازنشانی شد." else "بازنشانی ناموفق بود." }
                    }, modifier = Modifier.fillMaxWidth()) { Text("بازنشانی ترجیحات") }
                    Button(onClick = onSignOut, modifier = Modifier.fillMaxWidth()) { Text("خروج از حساب") }
                }
            }
        }
    }
}

@Composable
fun SettingsGroupCard(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, content: @Composable ColumnScope.() -> Unit) {
    ElevatedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(9.dp))
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            content()
        }
    }
}

@Composable
private fun SettingsToggle(title: String, description: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, fontWeight = FontWeight.Medium)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
