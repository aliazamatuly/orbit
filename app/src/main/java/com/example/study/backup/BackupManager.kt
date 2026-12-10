package com.example.study.backup

import com.example.study.data.local.AppSettingsEntity
import com.example.study.data.local.DeadlineEntity
import com.example.study.data.local.DeadlineSource
import com.example.study.data.local.ScheduleItemEntity
import com.example.study.data.local.TaskStatus
import com.example.study.data.local.TaskType
import com.example.study.data.local.WeekParity
import org.json.JSONArray
import org.json.JSONObject

data class BackupBundle(
    val settings: AppSettingsEntity?,
    val deadlines: List<DeadlineEntity>,
    val scheduleItems: List<ScheduleItemEntity>
)

object BackupManager {

    fun exportToJson(bundle: BackupBundle): String {
        val root = JSONObject()
        root.put("version", 4)

        if (bundle.settings != null) {
            val s = bundle.settings
            root.put("settings", JSONObject().apply {
                put("darkTheme", s.darkTheme)
                put("currentWeekParity", s.currentWeekParity.name)
                put("referenceMondayEpochMs", s.referenceMondayEpochMs)
                put("icalUrl", s.icalUrl)
                put("lastIcalSyncEpochMs", s.lastIcalSyncEpochMs ?: JSONObject.NULL)
                put("geminiModel", s.geminiModel)
            })
        }

        val deadlinesArr = JSONArray()
        for (d in bundle.deadlines) {
            deadlinesArr.put(JSONObject().apply {
                put("title", d.title)
                put("courseName", d.courseName)
                put("dueAtEpochMs", d.dueAtEpochMs)
                put("status", d.status.name)
                put("importance", d.importance)
                put("taskType", d.taskType.name)
                put("notes", d.notes)
                put("completedAtEpochMs", d.completedAtEpochMs ?: JSONObject.NULL)
                put("externalUid", d.externalUid ?: JSONObject.NULL)
                put("source", d.source.name)
            })
        }
        root.put("deadlines", deadlinesArr)

        val scheduleArr = JSONArray()
        for (item in bundle.scheduleItems) {
            scheduleArr.put(JSONObject().apply {
                put("title", item.title)
                put("courseName", item.courseName)
                put("dayOfWeek", item.dayOfWeek)
                put("startMinutes", item.startMinutes)
                put("endMinutes", item.endMinutes)
                put("weekParity", item.weekParity?.name ?: JSONObject.NULL)
                put("location", item.location)
                put("courseCode", item.courseCode)
                put("teacher", item.teacher)
                put("weeks", item.weeks)
            })
        }
        root.put("scheduleItems", scheduleArr)

        return root.toString(2)
    }

    fun importFromJson(jsonText: String): BackupBundle {
        val root = JSONObject(jsonText)

        val settingsJson = root.optJSONObject("settings")
        val settings = if (settingsJson != null) {
            AppSettingsEntity(
                id = 1,
                darkTheme = settingsJson.optBoolean("darkTheme", true),
                currentWeekParity = runCatching {
                    WeekParity.valueOf(settingsJson.optString("currentWeekParity", WeekParity.ODD.name))
                }.getOrDefault(WeekParity.ODD),
                referenceMondayEpochMs = settingsJson.optLong("referenceMondayEpochMs", 0L),
                icalUrl = settingsJson.optString("icalUrl", ""),
                lastIcalSyncEpochMs = if (settingsJson.isNull("lastIcalSyncEpochMs")) null
                else settingsJson.optLong("lastIcalSyncEpochMs"),
                lastSyncMessage = "Импортировано из JSON",
                geminiModel = settingsJson.optString("geminiModel", "gemini-flash-latest")
            )
        } else null

        val deadlines = mutableListOf<DeadlineEntity>()
        val deadlinesArr = root.optJSONArray("deadlines") ?: JSONArray()
        for (i in 0 until deadlinesArr.length()) {
            val obj = deadlinesArr.optJSONObject(i) ?: continue
            val title = obj.optString("title", "").trim()
            if (title.isEmpty()) continue
            deadlines += DeadlineEntity(
                title = title,
                courseName = obj.optString("courseName", "Общее").ifBlank { "Общее" },
                dueAtEpochMs = obj.optLong("dueAtEpochMs", System.currentTimeMillis()),
                status = runCatching { TaskStatus.valueOf(obj.optString("status")) }.getOrDefault(TaskStatus.NOT_STARTED),
                importance = obj.optInt("importance", 2).coerceIn(1, 3),
                taskType = runCatching { TaskType.valueOf(obj.optString("taskType")) }.getOrDefault(TaskType.LAB),
                notes = obj.optString("notes", ""),
                completedAtEpochMs = if (obj.isNull("completedAtEpochMs")) null else obj.optLong("completedAtEpochMs"),
                externalUid = if (obj.isNull("externalUid")) null else obj.optString("externalUid"),
                source = runCatching { DeadlineSource.valueOf(obj.optString("source")) }.getOrDefault(DeadlineSource.MANUAL)
            )
        }

        val scheduleItems = mutableListOf<ScheduleItemEntity>()
        val scheduleArr = root.optJSONArray("scheduleItems") ?: JSONArray()
        for (i in 0 until scheduleArr.length()) {
            val obj = scheduleArr.optJSONObject(i) ?: continue
            val title = obj.optString("title", "").trim()
            if (title.isEmpty()) continue
            val parityStr = if (obj.isNull("weekParity")) null else obj.optString("weekParity", "")
            val parity = parityStr?.takeIf { it.isNotBlank() }?.let {
                runCatching { WeekParity.valueOf(it) }.getOrNull()
            }
            scheduleItems += ScheduleItemEntity(
                title = title,
                courseName = obj.optString("courseName", "Общее").ifBlank { "Общее" },
                dayOfWeek = obj.optInt("dayOfWeek", 1).coerceIn(1, 7),
                startMinutes = obj.optInt("startMinutes", 540),
                endMinutes = obj.optInt("endMinutes", 630),
                weekParity = parity,
                location = obj.optString("location", ""),
                courseCode = obj.optString("courseCode", ""),
                teacher = obj.optString("teacher", ""),
                weeks = obj.optString("weeks", "")
            )
        }

        return BackupBundle(
            settings = settings,
            deadlines = deadlines,
            scheduleItems = scheduleItems
        )
    }
}
