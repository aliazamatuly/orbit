package com.example.study.ical

import com.example.study.data.local.DeadlineEntity
import com.example.study.data.local.DeadlineSource
import com.example.study.data.local.TaskStatus
import com.example.study.domain.AutoImportanceClassifier
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

data class ParsedIcalEvent(
    val uid: String,
    val summary: String,
    val description: String,
    val dueAtEpochMs: Long,
    val category: String = ""
)

object IcalImporter {

    fun fetchIcalText(urlString: String): String {
        val url = URL(urlString.trim())
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 15_000
            setRequestProperty("User-Agent", "StudyApp-Android/0.3")
        }
        return try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code при загрузке iCal")
            }
            BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    fun parseEvents(icsText: String): List<ParsedIcalEvent> {
        val unfoldedLines = unfoldLines(icsText)
        val events = mutableListOf<ParsedIcalEvent>()
        var inEvent = false
        var uid = ""
        var summary = ""
        var description = ""
        var dtEndOrStart = ""
        var category = ""

        for (line in unfoldedLines) {
            when {
                line == "BEGIN:VEVENT" -> {
                    inEvent = true
                    uid = ""
                    summary = ""
                    description = ""
                    dtEndOrStart = ""
                    category = ""
                }
                line == "END:VEVENT" && inEvent -> {
                    inEvent = false
                    val dueMs = parseIcalDateTimeToEpochMs(dtEndOrStart)
                    // Moodle пишет «Lab 6 Submission is due» — убираем хвост «is due»
                    val cleanTitle = unescapeIcalText(summary)
                        .replace(Regex("\\s+is due$", RegexOption.IGNORE_CASE), "")
                        .ifBlank { "Событие Moodle" }
                    if (dueMs != null) {
                        val effectiveUid = uid.ifBlank { "${cleanTitle.hashCode()}_$dueMs" }
                        events += ParsedIcalEvent(
                            uid = effectiveUid,
                            summary = cleanTitle,
                            description = unescapeIcalText(description),
                            dueAtEpochMs = dueMs,
                            category = unescapeIcalText(category)
                        )
                    }
                }
                inEvent -> {
                    when {
                        line.startsWith("UID:") -> uid = line.removePrefix("UID:").trim()
                        line.startsWith("SUMMARY") -> summary = line.substringAfter(":", "").trim()
                        line.startsWith("DESCRIPTION") -> description = line.substringAfter(":", "").trim()
                        line.startsWith("CATEGORIES") -> category = line.substringAfter(":", "").trim()
                        line.startsWith("DTEND") -> dtEndOrStart = line.substringAfter(":", "").trim()
                        line.startsWith("DTSTART") && dtEndOrStart.isEmpty() -> {
                            dtEndOrStart = line.substringAfter(":", "").trim()
                        }
                    }
                }
            }
        }
        return events
    }

    fun toDeadlineEntity(
        event: ParsedIcalEvent,
        existing: DeadlineEntity?,
        courseId: Long?
    ): DeadlineEntity {
        val courseName = courseNameFor(event)
        val classified = AutoImportanceClassifier.classify(
            title = event.summary,
            notes = event.description,
            dueAtEpochMs = event.dueAtEpochMs
        )
        return DeadlineEntity(
            id = existing?.id ?: 0L,
            title = event.summary,
            courseName = courseName,
            courseId = courseId,
            dueAtEpochMs = event.dueAtEpochMs,
            status = existing?.status ?: TaskStatus.NOT_STARTED,
            importance = existing?.importance ?: classified.importance,
            taskType = existing?.taskType ?: classified.taskType,
            notes = if (existing != null && existing.notes.isNotBlank()) existing.notes else event.description,
            completedAtEpochMs = existing?.completedAtEpochMs,
            externalUid = event.uid,
            source = DeadlineSource.ICAL
        )
    }

    /** Предмет: из CATEGORIES Moodle («AIT201 2026/09» → «AIT201»), иначе из [квадратных скобок]. */
    fun courseNameFor(event: ParsedIcalEvent): String {
        val cat = event.category.split(",").firstOrNull().orEmpty().trim()
            .replace(Regex("\\s+\\d{4}/\\d{1,2}$"), "")
            .trim()
        if (cat.isNotEmpty()) return cat
        val bracketMatch = Regex("\\[([^\\]]{2,40})\\]").find("${event.summary} ${event.description}")
        if (bracketMatch != null) return bracketMatch.groupValues[1].trim()
        return "Moodle"
    }

    private fun unfoldLines(raw: String): List<String> {
        val normalized = raw.replace("\r\n", "\n").replace("\r", "\n").lines()
        val result = mutableListOf<String>()
        for (line in normalized) {
            if ((line.startsWith(" ") || line.startsWith("\t")) && result.isNotEmpty()) {
                result[result.lastIndex] = result.lastIndex.let { idx -> result[idx] + line.drop(1) }
            } else {
                result += line
            }
        }
        return result
    }

    private fun unescapeIcalText(value: String): String =
        value.replace("\\n", "\n")
            .replace("\\,", ",")
            .replace("\\;", ";")
            .replace("\\\\", "\\")
            .trim()

    private fun parseIcalDateTimeToEpochMs(raw: String): Long? {
        val clean = raw.trim()
        if (clean.isEmpty()) return null
        val zone = ZoneId.systemDefault()
        return try {
            when {
                clean.endsWith("Z") && clean.length >= 16 -> {
                    val fmt = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC)
                    Instant.from(fmt.parse(clean.take(16))).toEpochMilli()
                }
                clean.length >= 15 && clean[8] == 'T' -> {
                    val fmt = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")
                    val ldt = LocalDateTime.parse(clean.take(15), fmt)
                    ldt.atZone(zone).toInstant().toEpochMilli()
                }
                clean.length >= 8 -> {
                    val fmt = DateTimeFormatter.ofPattern("yyyyMMdd")
                    val ld = LocalDate.parse(clean.take(8), fmt)
                    LocalDateTime.of(ld, LocalTime.of(23, 59)).atZone(zone).toInstant().toEpochMilli()
                }
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }
}
