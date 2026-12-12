package com.example.ali.digest

import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.ali.R
import com.example.ali.security.AliSecrets
import com.example.jarvis.ai.Gemini
import com.example.jarvis.core.AppSettings
import com.example.jarvis.core.QuietMode
import com.example.jarvis.reminders.Notifications
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Дайджест новостей на каждый день: 5–7 строк по темам пользователя, через Gemini с поиском Google.
 * Хранится в обычных настройках «orbit_digest» по дням, последние 30 дней.
 */
object Digest {
    private const val PREFS = "orbit_digest"
    private const val WORK = "orbit_daily_digest"
    private const val KEEP_DAYS = 30
    private const val NOTIFY_ID = 5
    private val lock = Mutex()

    /** Растёт, когда дайджест обновился: экраны перечитывают. */
    val changed = MutableStateFlow(0)
    /** Идёт загрузка. */
    val loading = MutableStateFlow(false)

    private fun p(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun topics(c: Context): List<String> =
        p(c).getString("topics", null)?.lines()?.map { it.trim() }?.filter { it.isNotEmpty() }
            ?.takeIf { it.isNotEmpty() } ?: DigestParser.DEFAULT_TOPICS

    fun setTopics(c: Context, list: List<String>) {
        p(c).edit().putString("topics", list.map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")).apply()
    }

    var Context.digestNotify: Boolean
        get() = p(this).getBoolean("notify", true)
        set(v) { p(this).edit().putBoolean("notify", v).apply() }

    fun forDay(c: Context, day: Long): List<DigestItem> = DigestParser.decode(p(c).getString("d_$day", null))

    /** Все сохранённые дни, свежие сверху. */
    fun days(c: Context): List<Pair<Long, List<DigestItem>>> =
        p(c).all.keys.filter { it.startsWith("d_") }.mapNotNull { it.removePrefix("d_").toLongOrNull() }
            .sortedDescending().map { it to forDay(c, it) }.filter { it.second.isNotEmpty() }

    /** Сегодняшний, а если его ещё нет — последний. */
    fun latest(c: Context): Pair<Long, List<DigestItem>>? = days(c).firstOrNull()

    fun lastError(c: Context): String? = p(c).getString("error", null)

    /** Сегодняшняя новость «рассказать папе». */
    fun dadItem(c: Context): DigestItem? = latest(c)?.second?.firstOrNull { it.forDad }

    /** Для Jarvis: строки сегодняшнего (или последнего) дайджеста. */
    fun contextLines(c: Context): String {
        val (day, items) = latest(c) ?: return ""
        val label = if (day == LocalDate.now().toEpochDay()) "сегодня" else LocalDate.ofEpochDay(day).toString()
        return "Дайджест новостей ($label), пользователь мог его читать:\n" + items.joinToString("\n") {
            "- [${it.topic}] ${it.text}${if (it.forDad) " (выбрана, чтобы рассказать папе)" else ""}"
        }
    }

    /** Загружает дайджест на сегодня. Ошибку сохраняет и возвращает понятным текстом. */
    suspend fun refresh(c: Context): Result<List<DigestItem>> = withContext(Dispatchers.IO) {
        lock.withLock {
            loading.value = true
            try {
                val key = AliSecrets.geminiKey(c)
                if (key.isBlank()) return@withLock fail(c, "Нужен ключ Gemini: вставь его на вкладке «Сегодня».")
                val date = LocalDate.now().format(DateTimeFormatter.ofPattern("d MMMM yyyy, EEEE", Locale("ru")))
                val model = AppSettings(c).geminiModel
                val r = Gemini.grounded(key, model, DigestParser.prompt(topics(c), date))
                val g = r.getOrElse { e -> return@withLock fail(c, e.message ?: "Не получилось загрузить новости.") }
                val items = DigestParser.parse(g.text, g.sources)
                if (items.isEmpty()) return@withLock fail(c, "Gemini не нашёл новостей. Попробуй обновить позже.")
                val today = LocalDate.now().toEpochDay()
                val e = p(c).edit().putString("d_$today", DigestParser.encode(items)).remove("error")
                p(c).all.keys.filter { it.startsWith("d_") }
                    .filter { (it.removePrefix("d_").toLongOrNull() ?: today) < today - KEEP_DAYS }
                    .forEach { e.remove(it) }
                e.apply()
                changed.value++
                Result.success(items)
            } catch (t: Throwable) {
                fail(c, "Не получилось загрузить новости.")
            } finally {
                loading.value = false
            }
        }
    }

    private fun fail(c: Context, msg: String): Result<List<DigestItem>> {
        p(c).edit().putString("error", msg).apply()
        changed.value++
        return Result.failure(IllegalStateException(msg))
    }

    /** Каждый день около 08:00, только с интернетом. */
    fun schedule(c: Context) {
        val now = LocalDateTime.now()
        var at = now.toLocalDate().atTime(8, 0)
        if (!at.isAfter(now)) at = at.plusDays(1)
        val req = PeriodicWorkRequestBuilder<DigestWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(Duration.between(now, at).toMinutes().coerceAtLeast(1), TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(c).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, req)
    }

    fun notifyReady(c: Context, items: List<DigestItem>) {
        if (!c.digestNotify || QuietMode.isQuiet(c)) return
        val first = items.firstOrNull()?.text ?: return
        val n = NotificationCompat.Builder(c, Notifications.CH_INFO)
            .setSmallIcon(R.drawable.ic_stat_jarvis)
            .setContentTitle("Orbit: дайджест готов")
            .setContentText(first)
            .setStyle(NotificationCompat.BigTextStyle().bigText(items.take(3).joinToString("\n") { "• ${it.text}" }))
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setSilent(true)
            .setAutoCancel(true)
            .setContentIntent(Notifications.openAppIntent(c, "today"))
            .build()
        Notifications.notify(c, NOTIFY_ID, n)
    }
}

class DigestWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val c = applicationContext
        if (Digest.forDay(c, LocalDate.now().toEpochDay()).isNotEmpty()) return Result.success()
        val r = Digest.refresh(c)
        r.getOrNull()?.let { Digest.notifyReady(c, it); return Result.success() }
        // Нет ключа — повторять бессмысленно; лимит или сеть — попробуем позже
        return if (AliSecrets.hasGeminiKey(c) && runAttemptCount < 3) Result.retry() else Result.success()
    }
}
