package com.nearbikes.tile

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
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
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("favs", Context.MODE_PRIVATE)

    fun load(ctx: Context): List<Fav> {
        val a = JSONArray(prefs(ctx).getString("list", "[]"))
        return (0 until a.length()).map { a.getJSONObject(it).let { o -> Fav(o.getString("id"), o.getString("name"), o.optDouble("lat", Double.NaN), o.optDouble("lon", Double.NaN)) } }
    }

    fun save(ctx: Context, favs: List<Fav>) {
        val a = JSONArray(); favs.forEach { a.put(JSONObject().put("id", it.id).put("name", it.name).put("lat", it.lat).put("lon", it.lon)) }
        prefs(ctx).edit().putString("list", a.toString()).apply()
    }
}

/** Where you are, for the tile. Needs location "allowed all the time", since tiles run in the background. */
object Here {
    private const val MAX_AGE = 30 * 60_000L

    fun get(ctx: Context): Location? {
        val prefs = ctx.getSharedPreferences("here", Context.MODE_PRIVATE)
        val fresh = mutableListOf<Location>()
        if (ctx.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) try {
            val lm = ctx.getSystemService(LocationManager::class.java)
            lm.getProviders(true).mapNotNullTo(fresh) { lm.getLastKnownLocation(it) }
        } catch (e: SecurityException) { }
        // Also the last fix the picker saw, in case the system has nothing cached.
        if (prefs.contains("lat")) fresh += Location("saved").apply {
            latitude = prefs.getFloat("lat", 0f).toDouble(); longitude = prefs.getFloat("lon", 0f).toDouble(); time = prefs.getLong("at", 0)
        }
        return fresh.filter { System.currentTimeMillis() - it.time < MAX_AGE }.maxByOrNull { it.time }
    }

    fun save(ctx: Context, l: Location) = ctx.getSharedPreferences("here", Context.MODE_PRIVATE).edit()
        .putFloat("lat", l.latitude.toFloat()).putFloat("lon", l.longitude.toFloat()).putLong("at", l.time).apply()
}
