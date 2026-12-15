package com.yadone.app

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** A character who gives you tasks: a name and a badge colour. */
data class Giver(
    val id: Long,
    val name: String,
    val color: Long,
) {
    val initials: String get() {
        val w = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        return when {
            w.isEmpty() -> "?"
            w.size == 1 -> w[0].take(2).uppercase()
            else -> (w[0].take(1) + w[1].take(1)).uppercase()
        }
    }

    fun toJson(): JSONObject = JSONObject().put("id", id).put("name", name).put("color", color)

    companion object {
        fun fromJson(o: JSONObject) = Giver(o.getLong("id"), o.optString("name", "Someone"), o.optLong("color", 0xFFFF4F9A))
    }
}

/** Colours offered for a character's badge. */
/** Vice-City style palette: sunset, neon and ocean colours the user can pick for characters and categories. */
val VICE_COLORS: List<Pair<String, Long>> = listOf(
    "Sunset Pink" to 0xFFFF4F9A, "Hot Magenta" to 0xFFE0338F, "Flamingo" to 0xFFFF8FB8, "Neon Coral" to 0xFFFF6B6B,
    "Sunset Orange" to 0xFFFF8A3D, "Mango" to 0xFFFFB238, "Gold" to 0xFFF6C945, "Lime Neon" to 0xFFB5E550,
    "Palm Green" to 0xFF3DBE6E, "Mint" to 0xFF5FE3B0, "Lagoon Teal" to 0xFF2EC4B6, "Ocean Aqua" to 0xFF3FD0F0,
    "Sky Blue" to 0xFF4DA3FF, "Deep Ocean" to 0xFF3A57E8, "Violet" to 0xFF8A5CF6, "Lavender" to 0xFFB48CF2,
    "Purple Haze" to 0xFFC04DE0, "Moonlight" to 0xFFC9CAD6,
)
val GIVER_COLORS: List<Long> = listOf(0xFFFF4F9A, 0xFFF6C945, 0xFF4DA3FF, 0xFF2EC4B6, 0xFF8A5CF6, 0xFFFF8A3D, 0xFF3DBE6E, 0xFFFF6B6B)

object GiverStore {
    val flow = MutableStateFlow<List<Giver>>(emptyList())
    private var loaded = false
    private fun file(c: Context) = File(c.filesDir, "characters.json")

    @Synchronized
    fun all(c: Context): List<Giver> {
        if (!loaded) {
            flow.value = runCatching {
                val a = JSONArray(file(c).readText())
                // ids 1-4 were the old built-in characters; they are gone now
                (0 until a.length()).map { Giver.fromJson(a.getJSONObject(it)) }.filter { it.id > 4 }
            }.getOrDefault(emptyList())
            loaded = true
        }
        return flow.value
    }

    fun get(c: Context, id: Long): Giver? = all(c).find { it.id == id }

    /** Saves a character and refreshes every task it gave (name and colour). */
    @Synchronized
    fun save(c: Context, g: Giver) {
        val list = all(c).let { old -> if (old.any { it.id == g.id }) old.map { if (it.id == g.id) g else it } else old + g }
        write(c, list)
        ReminderStore.all(c).filter { it.giverId == g.id }.forEach { ReminderStore.save(c, it.withGiver(g)) }
    }

    /** Deletes a character; their tasks become your own. */
    @Synchronized
    fun delete(c: Context, id: Long) {
        write(c, all(c).filter { it.id != id })
        ReminderStore.all(c).filter { it.giverId == id }.forEach { ReminderStore.save(c, it.mine()) }
    }

    /** Old builds gave tasks to the removed built-in characters (ids 1-4): make those tasks your own. */
    fun migrate(c: Context) {
        ReminderStore.all(c).filter { it.giverId in 1L..4L }.forEach { ReminderStore.save(c, it.mine()) }
    }

    private fun write(c: Context, list: List<Giver>) {
        val a = JSONArray()
        list.forEach { a.put(it.toJson()) }
        file(c).writeText(a.toString())
        flow.value = list
        Widgets.refresh(c)
    }
}

/** Copies a character onto a task. */
fun Reminder.withGiver(g: Giver) = copy(giverId = g.id, giverName = g.name, giverColor = g.color)

/** Marks a task as your own (nobody gave it). */
fun Reminder.mine() = copy(giverId = 0L, giverName = "", giverColor = 0xFFFF4F9A)
