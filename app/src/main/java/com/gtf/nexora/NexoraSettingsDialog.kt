package com.gtf.nexora

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun NexoraSettingsDialog(
    themeMode: String,
    onThemeModeChange: (String) -> Unit,
    accent: String,
    onAccentChange: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("تنظیمات NEXORA") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("حالت نمایش", style = MaterialTheme.typography.titleSmall)
                listOf("system" to "خودکار", "light" to "روشن", "dark" to "تاریک").forEach { (value, label) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = themeMode == value, onClick = { onThemeModeChange(value) })
                        Text(label, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                HorizontalDivider()
                Text("پالت رنگی برنامه", style = MaterialTheme.typography.titleSmall)
                val accents = listOf(
                    "midnight" to "نیمه‌شب",
                    "navy" to "آبی تیره",
                    "ocean" to "اقیانوسی",
                    "emerald" to "زمردی",
                    "lavender" to "اسطوخودوسی",
                    "rose" to "رز",
                    "sunset" to "غروب",
                    "arctic" to "قطبی",
                    "white" to "سفید",
                    "graphite" to "گرافیتی",
                    "amoled" to "AMOLED",
                    "aurora" to "شفق قطبی"
                )
                accents.chunked(3).forEach { line ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        line.forEach { (value, label) ->
                            FilterChip(
                                modifier = Modifier.weight(1f),
                                selected = accent == value,
                                onClick = { onAccentChange(value) },
                                label = { Text(label, maxLines = 1) }
                            )
                        }
                    }
                }
                HorizontalDivider()
                Text("حریم خصوصی و امنیت", style = MaterialTheme.typography.titleSmall)
                Text(
                    "در نسخه فعلی، ایمیل برای احراز هویت Firebase استفاده می‌شود و متن گفتگوها در Firestore ذخیره می‌شود. رمزنگاری سرتاسری هنوز پیاده‌سازی نشده است؛ بنابراین این نسخه را نباید پیام‌رسان E2EE دانست.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    "کنترل آنلاین بودن، آخرین بازدید، رسید خواندن، نشست‌های دیگر و قفل برنامه هنوز در دست توسعه هستند.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("بستن") }
        }
    )
}
