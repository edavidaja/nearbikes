package com.nearbikes.tile

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Capital Bikeshare's public GBFS feed, the same one the phone widget reads. */
object Feed {
    private const val BASE = "https://gbfs.lyft.com/gbfs/2.3/dca-cabi/en/"

    fun stations(file: String): List<JSONObject> {
        val c = URL("$BASE$file.json").openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 15_000
        try {
            if (c.responseCode != 200) throw IllegalStateException("HTTP ${c.responseCode}")
            val a = JSONObject(c.inputStream.bufferedReader().readText()).getJSONObject("data").getJSONArray("stations")
            return (0 until a.length()).map { a.getJSONObject(it) }
        } finally { c.disconnect() }
    }

    /** "Main St Metro / 1st & Oak St" -> "Main St Metro" */
    fun short(name: String) = name.split(" / ")[0].trim()
}

/** The starred stations, in the order they were starred. Stored only on the watch. */
object Favorites {
    const val MAX = 5
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("favs", Context.MODE_PRIVATE)

    fun load(ctx: Context): List<Fav> {
        val a = JSONArray(prefs(ctx).getString("list", "[]"))
        return (0 until a.length()).map { a.getJSONObject(it).let { o -> Fav(o.getString("id"), o.getString("name")) } }
    }

    fun save(ctx: Context, favs: List<Fav>) {
        val a = JSONArray(); favs.forEach { a.put(JSONObject().put("id", it.id).put("name", it.name)) }
        prefs(ctx).edit().putString("list", a.toString()).apply()
    }
}
