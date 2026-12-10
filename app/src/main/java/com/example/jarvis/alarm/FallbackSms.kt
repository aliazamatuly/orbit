package com.example.jarvis.alarm

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.SmsManager
import androidx.core.app.NotificationCompat
import com.example.ali.R
import com.example.jarvis.core.AppSettings
import com.example.jarvis.reminders.Notifications

/**
 * Подстраховка: если ты не реагируешь на будильник N раундов подряд,
 * Jarvis один раз за утро отправляет СМС выбранному человеку.
 * Выключено по умолчанию, включается только вручную в Настройках.
 */
object FallbackSms {

    fun maybeSend(context: Context, session: AlarmSession) {
        val s = AppSettings(context)
        if (!s.smsEnabled || session.smsSent) return
        if (session.missedRounds < s.smsAfterRounds) return
        if (s.smsPhone.isBlank() || s.smsText.isBlank()) return
        if (context.checkSelfPermission(Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) return

        val who = s.smsContactName.ifBlank { s.smsPhone }
        val ok = send(context, s.smsPhone, s.smsText)
        if (ok) session.smsSent = true
        val n = NotificationCompat.Builder(context, Notifications.CH_INFO)
            .setSmallIcon(R.drawable.ic_stat_jarvis)
            .setContentTitle(if (ok) "Отправил сообщение: $who" else "Не смог отправить СМС: $who")
            .setContentText(if (ok) s.smsText else "Проверь баланс и разрешение на СМС в настройках Jarvis.")
            .setAutoCancel(true)
            .build()
        Notifications.notify(context, 20, n)
    }

    fun send(context: Context, phone: String, text: String): Boolean = try {
        val sms: SmsManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(SmsManager::class.java)
        } else {
            @Suppress("DEPRECATION")
            SmsManager.getDefault()
        }
        val parts = sms.divideMessage(text)
        sms.sendMultipartTextMessage(phone, null, parts, null, null)
        true
    } catch (_: Exception) {
        false
    }
}
