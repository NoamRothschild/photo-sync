package dev.photosync

import android.content.Context
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject

const val DEFAULT_PORT = 8787

data class Computer(val id: String, val name: String, val host: String, val port: Int)

/** The computers the user added, and which one photos go to. */
class Computers(context: Context) {
    private val prefs = context.getSharedPreferences("computers", Context.MODE_PRIVATE)

    var selectedId: String?
        get() = prefs.getString("selected", null)
        set(value) = prefs.edit { putString("selected", value) }

    fun load(): List<Computer> {
        val list = JSONArray(prefs.getString("list", "[]"))
        return List(list.length()) {
            val c = list.getJSONObject(it)
            Computer(c.getString("id"), c.getString("name"), c.getString("host"), c.getInt("port"))
        }
    }

    fun save(computers: List<Computer>) = prefs.edit {
        putString("list", JSONArray(computers.map {
            JSONObject().put("id", it.id).put("name", it.name).put("host", it.host).put("port", it.port)
        }).toString())
    }
}
