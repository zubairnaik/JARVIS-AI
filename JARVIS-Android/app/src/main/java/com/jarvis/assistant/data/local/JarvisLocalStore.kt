package com.jarvis.assistant.data.local

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.jarvis.assistant.data.model.ActionStatus
import com.jarvis.assistant.data.model.AiProvider
import com.jarvis.assistant.data.model.CommandHistoryEntry
import com.jarvis.assistant.data.model.MemoryItem
import com.jarvis.assistant.data.model.ReminderItem
import com.jarvis.assistant.data.model.TaskItem
import com.jarvis.assistant.data.model.TaskPriority
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

private val Context.assistantDataStore by preferencesDataStore(name = "jarvis_assistant_data")

class JarvisLocalStore(private val context: Context) {

    private object Keys {
        val TASKS = stringPreferencesKey("tasks_json")
        val REMINDERS = stringPreferencesKey("reminders_json")
        val MEMORIES = stringPreferencesKey("memories_json")
        val COMMAND_HISTORY = stringPreferencesKey("command_history_json")
    }

    val tasksFlow: Flow<List<TaskItem>> = context.assistantDataStore.data.map { prefs ->
        parseTasks(prefs[Keys.TASKS] ?: "[]")
    }

    val remindersFlow: Flow<List<ReminderItem>> = context.assistantDataStore.data.map { prefs ->
        parseReminders(prefs[Keys.REMINDERS] ?: "[]")
    }

    val memoriesFlow: Flow<List<MemoryItem>> = context.assistantDataStore.data.map { prefs ->
        parseMemories(prefs[Keys.MEMORIES] ?: "[]")
    }

    val commandHistoryFlow: Flow<List<CommandHistoryEntry>> = context.assistantDataStore.data.map { prefs ->
        parseCommandHistory(prefs[Keys.COMMAND_HISTORY] ?: "[]")
    }

    suspend fun getTasks(): List<TaskItem> = tasksFlow.first()
    suspend fun getReminders(): List<ReminderItem> = remindersFlow.first()
    suspend fun getMemories(): List<MemoryItem> = memoriesFlow.first()

    suspend fun addTask(
        title: String,
        notes: String = "",
        priority: TaskPriority = TaskPriority.NORMAL,
        dueAtMillis: Long? = null
    ): TaskItem {
        val item = TaskItem(
            id = UUID.randomUUID().toString(),
            title = title.trim(),
            notes = notes.trim(),
            priority = priority,
            dueAtMillis = dueAtMillis
        )
        mutateTasks { it + item }
        return item
    }

    suspend fun toggleTask(taskId: String): TaskItem? {
        var updated: TaskItem? = null
        mutateTasks { list ->
            list.map { item ->
                if (item.id == taskId) {
                    val next = item.copy(isCompleted = !item.isCompleted)
                    updated = next
                    next
                } else {
                    item
                }
            }
        }
        return updated
    }

    suspend fun deleteTask(taskId: String): Boolean {
        var removed = false
        mutateTasks { list ->
            val filtered = list.filterNot { it.id == taskId }
            removed = filtered.size != list.size
            filtered
        }
        return removed
    }

    suspend fun addReminder(title: String, note: String = "", triggerAtMillis: Long): ReminderItem {
        val item = ReminderItem(
            id = UUID.randomUUID().toString(),
            title = title.trim(),
            note = note.trim(),
            triggerAtMillis = triggerAtMillis
        )
        mutateReminders { (it + item).sortedBy { r -> r.triggerAtMillis } }
        return item
    }

    suspend fun markReminderDone(reminderId: String): ReminderItem? {
        var updated: ReminderItem? = null
        mutateReminders { list ->
            list.map { r ->
                if (r.id == reminderId) {
                    val next = r.copy(isDone = true)
                    updated = next
                    next
                } else {
                    r
                }
            }
        }
        return updated
    }

    suspend fun updateReminderTime(reminderId: String, newTriggerAtMillis: Long): ReminderItem? {
        var updated: ReminderItem? = null
        mutateReminders { list ->
            list.map { r ->
                if (r.id == reminderId) {
                    val next = r.copy(triggerAtMillis = newTriggerAtMillis, isDone = false)
                    updated = next
                    next
                } else {
                    r
                }
            }.sortedBy { it.triggerAtMillis }
        }
        return updated
    }

    suspend fun deleteReminder(reminderId: String): Boolean {
        var removed = false
        mutateReminders { list ->
            val filtered = list.filterNot { it.id == reminderId }
            removed = filtered.size != list.size
            filtered
        }
        return removed
    }

    suspend fun saveMemory(key: String, value: String, category: String = "Preference"): MemoryItem {
        val cleanKey = key.trim()
        val cleanValue = value.trim()
        val cleanCategory = category.trim().ifBlank { "Preference" }
        val existingId = getMemories()
            .firstOrNull { it.key.equals(cleanKey, ignoreCase = true) }
            ?.id ?: UUID.randomUUID().toString()
        val item = MemoryItem(
            id = existingId,
            key = cleanKey,
            value = cleanValue,
            category = cleanCategory,
            consentedAtMillis = System.currentTimeMillis()
        )
        mutateMemories { list ->
            list.filterNot { it.id == existingId } + item
        }
        return item
    }

    suspend fun deleteMemory(memoryId: String): Boolean {
        var removed = false
        mutateMemories { list ->
            val filtered = list.filterNot { it.id == memoryId }
            removed = filtered.size != list.size
            filtered
        }
        return removed
    }

    suspend fun clearAllMemories() {
        context.assistantDataStore.edit { it[Keys.MEMORIES] = "[]" }
    }

    suspend fun recordCommandHistory(entry: CommandHistoryEntry) {
        context.assistantDataStore.edit { prefs ->
            val current = parseCommandHistory(prefs[Keys.COMMAND_HISTORY] ?: "[]")
            val next = (listOf(entry) + current).take(100)
            prefs[Keys.COMMAND_HISTORY] = encodeCommandHistory(next)
        }
    }

    suspend fun clearCommandHistory() {
        context.assistantDataStore.edit { it[Keys.COMMAND_HISTORY] = "[]" }
    }

    private suspend fun mutateTasks(transform: (List<TaskItem>) -> List<TaskItem>) {
        context.assistantDataStore.edit { prefs ->
            val next = transform(parseTasks(prefs[Keys.TASKS] ?: "[]"))
            prefs[Keys.TASKS] = encodeTasks(next)
        }
    }

    private suspend fun mutateReminders(transform: (List<ReminderItem>) -> List<ReminderItem>) {
        context.assistantDataStore.edit { prefs ->
            val next = transform(parseReminders(prefs[Keys.REMINDERS] ?: "[]"))
            prefs[Keys.REMINDERS] = encodeReminders(next)
        }
    }

    private suspend fun mutateMemories(transform: (List<MemoryItem>) -> List<MemoryItem>) {
        context.assistantDataStore.edit { prefs ->
            val next = transform(parseMemories(prefs[Keys.MEMORIES] ?: "[]"))
            prefs[Keys.MEMORIES] = encodeMemories(next)
        }
    }

    private fun encodeTasks(items: List<TaskItem>): String = JSONArray().apply {
        items.forEach { t ->
            put(JSONObject().apply {
                put("id", t.id)
                put("title", t.title)
                put("notes", t.notes)
                put("priority", t.priority.name)
                if (t.dueAtMillis != null) put("dueAtMillis", t.dueAtMillis)
                put("isCompleted", t.isCompleted)
                put("createdAtMillis", t.createdAtMillis)
            })
        }
    }.toString()

    private fun parseTasks(raw: String): List<TaskItem> = try {
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                add(
                    TaskItem(
                        id = o.getString("id"),
                        title = o.getString("title"),
                        notes = o.optString("notes", ""),
                        priority = runCatching {
                            TaskPriority.valueOf(o.optString("priority", TaskPriority.NORMAL.name))
                        }.getOrDefault(TaskPriority.NORMAL),
                        dueAtMillis = if (o.has("dueAtMillis") && !o.isNull("dueAtMillis")) {
                            o.getLong("dueAtMillis")
                        } else null,
                        isCompleted = o.optBoolean("isCompleted", false),
                        createdAtMillis = o.optLong("createdAtMillis", 0L)
                    )
                )
            }
        }
    } catch (_: Exception) {
        emptyList()
    }

    private fun encodeReminders(items: List<ReminderItem>): String = JSONArray().apply {
        items.forEach { r ->
            put(JSONObject().apply {
                put("id", r.id)
                put("title", r.title)
                put("note", r.note)
                put("triggerAtMillis", r.triggerAtMillis)
                put("isDone", r.isDone)
                put("createdAtMillis", r.createdAtMillis)
            })
        }
    }.toString()

    private fun parseReminders(raw: String): List<ReminderItem> = try {
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                add(
                    ReminderItem(
                        id = o.getString("id"),
                        title = o.getString("title"),
                        note = o.optString("note", ""),
                        triggerAtMillis = o.getLong("triggerAtMillis"),
                        isDone = o.optBoolean("isDone", false),
                        createdAtMillis = o.optLong("createdAtMillis", 0L)
                    )
                )
            }
        }
    } catch (_: Exception) {
        emptyList()
    }

    private fun encodeMemories(items: List<MemoryItem>): String = JSONArray().apply {
        items.forEach { m ->
            put(JSONObject().apply {
                put("id", m.id)
                put("key", m.key)
                put("value", m.value)
                put("category", m.category)
                put("consentedAtMillis", m.consentedAtMillis)
            })
        }
    }.toString()

    private fun parseMemories(raw: String): List<MemoryItem> = try {
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                add(
                    MemoryItem(
                        id = o.getString("id"),
                        key = o.getString("key"),
                        value = o.getString("value"),
                        category = o.optString("category", "Preference"),
                        consentedAtMillis = o.optLong("consentedAtMillis", 0L)
                    )
                )
            }
        }
    } catch (_: Exception) {
        emptyList()
    }

    private fun encodeCommandHistory(items: List<CommandHistoryEntry>): String = JSONArray().apply {
        items.forEach { c ->
            put(JSONObject().apply {
                put("id", c.id)
                put("timestampMillis", c.timestampMillis)
                put("prompt", c.prompt)
                put("provider", c.provider.name)
                put("toolName", c.toolName)
                put("label", c.label)
                put("status", c.status.name)
                put("summary", c.summary)
            })
        }
    }.toString()

    private fun parseCommandHistory(raw: String): List<CommandHistoryEntry> = try {
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                add(
                    CommandHistoryEntry(
                        id = o.getString("id"),
                        timestampMillis = o.optLong("timestampMillis", 0L),
                        prompt = o.optString("prompt", ""),
                        provider = runCatching {
                            AiProvider.valueOf(o.optString("provider", AiProvider.GEMINI.name))
                        }.getOrDefault(AiProvider.GEMINI),
                        toolName = o.optString("toolName", ""),
                        label = o.optString("label", ""),
                        status = runCatching {
                            ActionStatus.valueOf(o.optString("status", ActionStatus.FAILED.name))
                        }.getOrDefault(ActionStatus.FAILED),
                        summary = o.optString("summary", "")
                    )
                )
            }
        }
    } catch (_: Exception) {
        emptyList()
    }
}
