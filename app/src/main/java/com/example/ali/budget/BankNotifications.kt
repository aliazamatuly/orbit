package com.example.ali.budget

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.ali.AliApp
import com.example.ali.MainActivity
import com.example.jarvis.reminders.Notifications
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Автоучёт: уведомление Kaspi / Wallet → трата или пополнение в бюджете.
 * Всё считается на телефоне, сохраняются только сумма и название магазина.
 */
object BankNotifications {
    const val CHANNEL = "budget_auto"
    private const val ACTION_CONFIRM = "com.example.ali.budget.CONFIRM"
    private const val ACTION_DISMISS = "com.example.ali.budget.DISMISS"
    private const val ACTION_UNDO = "com.example.ali.budget.UNDO"
    private const val EXTRA_ID = "id"
    private const val DEDUPE_MS = 2 * 60 * 1000L

    fun handle(context: Context, pkg: String, text: String, postedAt: Long) {
        val parsed = PaymentParser.parse(text, pkg) ?: return
        if (parsed.currency == "USD") return // курса доллара в бюджете нет
        val app = context.applicationContext as AliApp
        CoroutineScope(Dispatchers.IO).launch {
            val repo = app.budget
            val dao = repo.daoForAuto
            val since = System.currentTimeMillis() - DEDUPE_MS
            if (dao.recentAuto(since, parsed.amount, parsed.isIncome) > 0) return@launch
            if (dao.recentPending(since, parsed.amount, parsed.isIncome) > 0) return@launch

            if (repo.settings.autoMode == "auto") {
                val e = repo.add(
                    parsed.amount, parsed.currency, Category.guess(parsed.merchant), parsed.merchant,
                    source = "auto", isIncome = parsed.isIncome
                )
                notifyRecorded(app, e)
            } else {
                val id = dao.insertPending(
                    PendingTx(
                        amount = parsed.amount, currency = parsed.currency, merchant = parsed.merchant,
                        isIncome = parsed.isIncome, postedAt = postedAt, pkg = pkg
                    )
                )
                notifyAsk(app, id, parsed)
            }
            BudgetWidget.refresh(app)
        }
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Траты из Kaspi и Wallet", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Спрашивает, записать ли трату или пополнение из уведомления банка"
            }
        )
    }

    private fun money(amount: Double, currency: String) =
        if (currency == "MYR") "${"%.2f".format(amount).trimEnd('0').trimEnd('.', ',')} RM" else BudgetMath.kzt(amount)

    private fun notifyAsk(context: Context, id: Long, p: PaymentParser.Parsed) {
        ensureChannel(context)
        val sign = if (p.isIncome) "+" else "−"
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(com.example.ali.R.drawable.ic_stat_jarvis)
            .setContentTitle(if (p.isIncome) "Пополнение $sign${money(p.amount, p.currency)}" else "Трата $sign${money(p.amount, p.currency)}")
            .setContentText(p.merchant.ifBlank { "Записать в бюджет?" })
            .setContentIntent(openBudget(context))
            .addAction(0, "Записать", action(context, ACTION_CONFIRM, id))
            .addAction(0, if (p.isIncome) "Не записывать" else "Не трата", action(context, ACTION_DISMISS, id))
            .setAutoCancel(true)
            .build()
        Notifications.notify(context, notifId(id), n)
    }

    private fun notifyRecorded(context: Context, e: Expense) {
        ensureChannel(context)
        val sign = if (e.isIncome) "+" else "−"
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(com.example.ali.R.drawable.ic_stat_jarvis)
            .setContentTitle("Записал $sign${BudgetMath.kzt(e.amountKzt)}")
            .setContentText(e.note.ifBlank { if (e.isIncome) "Пополнение" else Category.of(e.category).label })
            .setContentIntent(openBudget(context))
            .addAction(0, "Отменить", action(context, ACTION_UNDO, e.id))
            .setAutoCancel(true)
            .setSilent(true)
            .build()
        Notifications.notify(context, 6000 + e.id.toInt(), n)
    }

    fun cancel(context: Context, pendingId: Long) = Notifications.cancel(context, notifId(pendingId))

    private fun notifId(id: Long) = 5000 + id.toInt()

    private fun openBudget(context: Context): PendingIntent {
        val i = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(MainActivity.EXTRA_SECTION, MainActivity.SECTION_BUDGET)
        return PendingIntent.getActivity(context, 4200, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun action(context: Context, act: String, id: Long): PendingIntent {
        val i = Intent(context, BankActionReceiver::class.java).setAction(act).putExtra(EXTRA_ID, id)
        return PendingIntent.getBroadcast(context, (act.hashCode() * 31 + id).toInt(), i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    internal fun onAction(context: Context, intent: Intent, done: () -> Unit) {
        val id = intent.getLongExtra(EXTRA_ID, -1)
        val app = context.applicationContext as AliApp
        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    ACTION_CONFIRM -> { app.budget.confirmPending(id); cancel(app, id) }
                    ACTION_DISMISS -> { app.budget.dismissPending(id); cancel(app, id) }
                    ACTION_UNDO -> { app.budget.delete(id); Notifications.cancel(app, 6000 + id.toInt()) }
                }
                BudgetWidget.refresh(app)
            } finally {
                done()
            }
        }
    }
}

class BankActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val r = goAsync()
        BankNotifications.onAction(context, intent) { r.finish() }
    }
}
