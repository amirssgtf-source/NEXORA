package com.gtf.nexora

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.common.api.ApiException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider

@Composable
fun GoogleAccountManagement(user: FirebaseUser) {
    val context = LocalContext.current
    var action by remember { mutableStateOf("link") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    val googleProvider = user.providerData.firstOrNull { it.providerId == GoogleAuthProvider.PROVIDER_ID }
    val hasAlternativeProvider = user.providerData.any { it.providerId != GoogleAuthProvider.PROVIDER_ID && it.providerId != "firebase" }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK) {
            busy = false
            status = "عملیات اتصال گوگل لغو شد."
        } else {
            try {
                val account = GoogleSignIn.getSignedInAccountFromIntent(result.data).getResult(ApiException::class.java)
                val token = account.idToken
                if (token.isNullOrBlank()) {
                    busy = false
                    status = "شناسه Web OAuth تنظیم نشده است."
                } else if (!account.email.equals(user.email, ignoreCase = true)) {
                    busy = false
                    status = "برای حفظ مالکیت حساب، فقط حساب گوگل با ایمیل همین حساب NEXORA قابل اتصال است."
                } else {
                    val credential = GoogleAuthProvider.getCredential(token, null)
                    val current = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
                    if (current == null) {
                        busy = false
                        status = "نشست ورود منقضی شده است؛ دوباره وارد شوید."
                    } else if (action == "link") {
                        current.linkWithCredential(credential).addOnCompleteListener { task ->
                            busy = false
                            status = if (task.isSuccessful) "حساب Google با موفقیت به همین UID متصل شد."
                            else if (task.exception?.message?.contains("already-in-use") == true) "این حساب گوگل به حساب دیگری متصل است."
                            else task.exception?.localizedMessage ?: "اتصال حساب گوگل ناموفق بود."
                        }
                    } else {
                        current.reauthenticate(credential).addOnCompleteListener { reauth ->
                            if (!reauth.isSuccessful) {
                                busy = false
                                status = reauth.exception?.localizedMessage ?: "تأیید دوباره هویت ناموفق بود."
                            } else if (current.providerData.none { it.providerId != GoogleAuthProvider.PROVIDER_ID && it.providerId != "firebase" }) {
                                busy = false
                                status = "ابتدا یک روش ورود دیگر اضافه کنید؛ تنها روش ورود قطع نمی‌شود."
                            } else {
                                current.unlink(GoogleAuthProvider.PROVIDER_ID).addOnCompleteListener { unlink ->
                                    busy = false
                                    status = if (unlink.isSuccessful) "اتصال Google قطع شد." else unlink.exception?.localizedMessage ?: "قطع اتصال ناموفق بود."
                                }
                            }
                        }
                    }
                }
            } catch (error: ApiException) {
                busy = false
                status = when (error.statusCode) {
                    12501 -> "عملیات گوگل لغو شد."
                    10 -> "خطای OAuth؛ شناسه برنامه و اثرانگشت SHA را بررسی کنید."
                    else -> "خطای ورود گوگل: " + error.statusCode
                }
            }
        }
    }

    SettingsGroupCard("حساب Google", Icons.Default.Person) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!googleProvider?.photoUrl?.toString().isNullOrBlank()) {
                AsyncImage(model = googleProvider?.photoUrl, contentDescription = "تصویر حساب Google", modifier = Modifier.size(48.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(googleProvider?.displayName ?: user.displayName ?: "حساب Google متصل نیست", fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                Text(googleProvider?.email ?: user.email.orEmpty(), style = MaterialTheme.typography.bodySmall)
                Text(if (googleProvider != null) "وضعیت اتصال: متصل" else "وضعیت اتصال: متصل نیست", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                Text(if (user.isEmailVerified) "ایمیل تأیید شده" else "ایمیل هنوز تأیید نشده", style = MaterialTheme.typography.labelSmall)
            }
        }
        if (googleProvider == null) {
            OutlinedButton(
                onClick = {
                    if (!NexoraGoogleAuth.isConfigured(context)) status = "شناسه Web OAuth در تنظیمات Android تعریف نشده است."
                    else { action = "link"; busy = true; status = ""; launcher.launch(NexoraGoogleAuth.client(context).signInIntent) }
                },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (busy) "در حال اتصال…" else "اتصال حساب Google") }
        } else {
            OutlinedButton(
                onClick = {
                    if (!NexoraGoogleAuth.isConfigured(context)) status = "شناسه Web OAuth تنظیم نشده است."
                    else { action = "unlink"; busy = true; status = "برای قطع اتصال، هویت گوگل دوباره تأیید می‌شود."; launcher.launch(NexoraGoogleAuth.client(context).signInIntent) }
                },
                enabled = !busy && hasAlternativeProvider,
                modifier = Modifier.fillMaxWidth()
            ) { Text("قطع اتصال Google") }
            if (!hasAlternativeProvider) Text("برای جلوگیری از قفل‌شدن حساب، ابتدا یک روش ورود دیگر اضافه کنید.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
        Text("توکن‌های Google فقط برای تبادل امن با Firebase استفاده می‌شوند و در Firestore ذخیره نمی‌شوند.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
