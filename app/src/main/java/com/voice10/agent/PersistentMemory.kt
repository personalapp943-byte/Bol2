package com.voice10.agent

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class PersistentMemory(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(
        "voice10_local_memory", Context.MODE_PRIVATE
    )

    @Synchronized
    fun startTask(goal: String) {
        prefs.edit()
            .putString("active_task", goal.take(500))
            .putLong("active_since", System.currentTimeMillis())
            .apply()
    }

    @Synchronized
    fun finishTask(goal: String, reply: String, completed: Boolean) {
        val history = try {
            JSONArray(prefs.getString("task_history", "[]") ?: "[]")
        } catch (_: Exception) {
            JSONArray()
        }

        val entry = JSONObject()
            .put("goal", goal.take(500))
            .put("reply", reply.take(500))
            .put("completed", completed)
            .put("time", System.currentTimeMillis())

        val updated = JSONArray()
        val start = (history.length() - 9).coerceAtLeast(0)

        for (i in start until history.length()) {
            updated.put(history.optJSONObject(i) ?: JSONObject())
        }

        updated.put(entry)

        prefs.edit()
            .putString("task_history", updated.toString())
            .remove("active_task")
            .remove("active_since")
            .apply()
    }

    @Synchronized
    fun buildContext(currentGoal: String): String {
        val history = try {
            JSONArray(prefs.getString("task_history", "[]") ?: "[]")
        } catch (_: Exception) {
            JSONArray()
        }

        val lines = mutableListOf<String>()
        val active = prefs.getString("active_task", null)

        if (!active.isNullOrBlank() && active != currentGoal) {
            lines.add("Previous interrupted task: $active")
        }

        val from = (history.length() - 5).coerceAtLeast(0)

        for (i in from until history.length()) {
            val item = history.optJSONObject(i) ?: continue
            val goal = item.optString("goal")

            if (goal.isNotBlank() && goal != currentGoal) {
                val state = if (item.optBoolean("completed", false))
                    "completed" else "not confirmed complete"

                lines.add(
                    "Previous task ($state): $goal. Result: ${item.optString("reply")}"
                )
            }
        }

        return if (lines.isEmpty())
            "No previous task history is stored."
        else
            lines.joinToString("\n")
    }

    @Synchronized
    fun clear() {
        prefs.edit().clear().apply()
    }
}
