package com.example.study.outlook

import android.app.Notification
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.example.ali.AliApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class OutlookNotificationListener : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notification = sbn ?: return
        // Один слушатель на всё приложение: банки → бюджет, Outlook → учёба
        if (notification.packageName in com.example.ali.budget.PaymentParser.PACKAGES) {
            val n = notification.notification
            if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
            val ex = n.extras ?: return
            val t = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
            val body = (ex.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: ex.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
            com.example.ali.budget.BankNotifications.handle(applicationContext, notification.packageName, "$t\n$body", notification.postTime)
            return
        }
        if (notification.packageName != OUTLOOK_PACKAGE) return

        val extras = notification.notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty().trim()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty().trim()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty().trim()
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty().trim()

        val body = if (bigText.length > text.length) bigText else text
        val combined = buildString {
            if (title.isNotEmpty()) append("Тема/отправитель: ").append(title).append('\n')
            if (subText.isNotEmpty()) append("Раздел: ").append(subText).append('\n')
            if (body.isNotEmpty()) append(body)
        }.trim()

        if (combined.isBlank()) return

        val app = applicationContext as? AliApp ?: return
        CoroutineScope(Dispatchers.IO).launch {
            app.container.studyRepository.ingestOutlookNotificationText(
                rawText = combined,
                postedAtMs = notification.postTime
            )
        }
    }

    companion object {
        const val OUTLOOK_PACKAGE = "com.microsoft.office.outlook"

        fun isNotificationAccessEnabled(context: Context): Boolean {
            val enabledListeners = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ) ?: return false
            return enabledListeners.contains(context.packageName)
        }

        fun openNotificationAccessSettings(context: Context) {
            val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }
}
