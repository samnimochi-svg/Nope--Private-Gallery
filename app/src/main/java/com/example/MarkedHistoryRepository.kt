package com.example

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class SavedMarkedSession(
    val id: String = UUID.randomUUID().toString(),
    val createdAtMillis: Long = System.currentTimeMillis(),
    val mediaIds: List<String>
)

/**
 * Persists both the active recipient check marks and a history of saved check sessions
 * using private SharedPreferences (no external storage or extra permissions).
 */
class MarkedHistoryRepository(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadActiveMarks(): List<String> {
        val raw = prefs.getString(KEY_ACTIVE_MARKS, null) ?: return emptyList()
        return parseStringList(raw)
    }

    fun saveActiveMarks(ids: List<String>) {
        val arr = JSONArray()
        ids.distinct().forEach { arr.put(it) }
        prefs.edit().putString(KEY_ACTIVE_MARKS, arr.toString()).commit()
    }

    fun loadSavedSessions(): List<SavedMarkedSession> {
        val raw = prefs.getString(KEY_SAVED_SESSIONS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").ifBlank { continue }
                    val ts = obj.optLong("ts", System.currentTimeMillis())
                    val idsArr = obj.optJSONArray("ids") ?: continue
                    val ids = buildList {
                        for (j in 0 until idsArr.length()) {
                            val item = idsArr.optString(j)
                            if (item.isNotBlank()) add(item)
                        }
                    }.distinct()
                    if (ids.isNotEmpty()) {
                        add(SavedMarkedSession(id = id, createdAtMillis = ts, mediaIds = ids))
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveSessions(sessions: List<SavedMarkedSession>) {
        val arr = JSONArray()
        sessions.take(MAX_SAVED_SESSIONS).forEach { session ->
            val idsArr = JSONArray()
            session.mediaIds.distinct().forEach { idsArr.put(it) }
            val obj = JSONObject()
                .put("id", session.id)
                .put("ts", session.createdAtMillis)
                .put("ids", idsArr)
            arr.put(obj)
        }
        prefs.edit().putString(KEY_SAVED_SESSIONS, arr.toString()).commit()
    }

    /**
     * Adds or updates a saved session containing the given media IDs.
     * Passing a stable sessionId ensures repeated saves during one viewing session
     * (e.g. on power-off exit + onStop) update a single entry instead of duplicating it.
     */
    fun recordSession(
        mediaIds: List<String>,
        existing: List<SavedMarkedSession>,
        sessionId: String? = null
    ): Pair<String?, List<SavedMarkedSession>> {
        val uniqueIds = mediaIds.distinct()
        if (uniqueIds.isEmpty()) return sessionId to existing

        val targetId = sessionId ?: UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val updatedEntry = SavedMarkedSession(id = targetId, createdAtMillis = now, mediaIds = uniqueIds)

        val remaining = existing.filterNot { it.id == targetId }
        val next = (listOf(updatedEntry) + remaining).take(MAX_SAVED_SESSIONS)
        saveSessions(next)
        return targetId to next
    }

    fun pruneMissing(validMediaIds: Set<String>, sessions: List<SavedMarkedSession>): List<SavedMarkedSession> {
        val pruned = sessions.mapNotNull { session ->
            val remaining = session.mediaIds.filter { it in validMediaIds }
            if (remaining.isEmpty()) null else session.copy(mediaIds = remaining)
        }
        if (pruned != sessions) {
            saveSessions(pruned)
        }
        return pruned
    }

    private fun parseStringList(raw: String): List<String> {
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val item = arr.optString(i)
                    if (item.isNotBlank()) add(item)
                }
            }.distinct()
        }.getOrDefault(emptyList())
    }

    companion object {
        private const val PREFS_NAME = "marked_history"
        private const val KEY_ACTIVE_MARKS = "active_marks"
        private const val KEY_SAVED_SESSIONS = "saved_sessions"
        private const val MAX_SAVED_SESSIONS = 30
    }
}
