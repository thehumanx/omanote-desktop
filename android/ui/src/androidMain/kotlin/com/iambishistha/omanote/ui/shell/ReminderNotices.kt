package com.iambishistha.omanote.ui.shell

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import com.iambishistha.omanote.ui.theme.Omanote
import com.iambishistha.omanote.ui.theme.Radius


/**
 * Makers whose battery managers delete a backgrounded app's alarms unless the user lets it run
 * in the background (dontkillmyapp.com). Seen on a vivo V2503: every alarm gone ~20s after
 * the screen went off, exact-alarm permission or not.
 */
private val ALARM_DELETING_MAKERS = setOf("vivo", "iqoo", "oppo", "realme", "oneplus", "xiaomi", "redmi", "poco", "huawei", "honor", "meizu", "asus", "samsung")

fun needsBackgroundAllowance(manufacturer: String, ignoringBatteryOptimizations: Boolean): Boolean =
    !ignoringBatteryOptimizations && manufacturer.trim().lowercase() in ALARM_DELETING_MAKERS

/** What stands between the user and their reminders, as notices. Empty when nothing does. */
fun reminderNotices(context: Context, hasReminders: Boolean, exactAllowed: Boolean, backgroundRestricted: Boolean): List<Notice> {
    if (!hasReminders) return emptyList()
    val notices = mutableListOf<Notice>()
    if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
        notices += Notice("Turn on notifications", "to get reminders.") {
            context.startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }
    if (!exactAllowed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        notices += Notice("Reminders may arrive a few minutes late.", "Let them arrive on time") {
            context.startActivity(
                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }
    if (backgroundRestricted) {
        // The maker's own background and battery switches live on the app's info page.
        notices += Notice("Reminders may not arrive while your phone sleeps.", "Tap, then Battery → Unrestricted") {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }
    // One at a time, most important first: a new user's first reminder shouldn't raise three at once.
    return notices.take(1)
}

