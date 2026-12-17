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
    private const val STALE = 10 * 60_000L

    /** The newest known location, however old: if you haven't moved, an old fix is still right. */
    fun get(ctx: Context): Location? {
        val prefs = ctx.getSharedPreferences("here", Context.MODE_PRIVATE)
        val known = mutableListOf<Location>()
        if (granted(ctx)) try {
            val lm = ctx.getSystemService(LocationManager::class.java)
            lm.getProviders(true).mapNotNullTo(known) { lm.getLastKnownLocation(it) }
        } catch (e: SecurityException) { }
        if (prefs.contains("lat")) known += Location("saved").apply {
            latitude = prefs.getFloat("lat", 0f).toDouble(); longitude = prefs.getFloat("lon", 0f).toDouble(); time = prefs.getLong("at", 0)
        }
        return known.maxByOrNull { it.time }
    }

    /** Like get(), but asks for a fresh fix (up to 15 s) when the newest one is over 10 minutes old. */
    suspend fun current(ctx: Context): Location? {
        val last = get(ctx)
        if (last != null && System.currentTimeMillis() - last.time < STALE) return last
        val fresh = kotlinx.coroutines.withTimeoutOrNull(15_000) { fix(ctx) }
        fresh?.let { save(ctx, it) }
        return fresh ?: last
    }

    private suspend fun fix(ctx: Context): Location? = kotlinx.coroutines.suspendCancellableCoroutine { cont ->
        if (!granted(ctx)) { cont.resume(null) {}; return@suspendCancellableCoroutine }
        try {
            val lm = ctx.getSystemService(LocationManager::class.java)
            val p = when {
                android.os.Build.VERSION.SDK_INT >= 31 && lm.isProviderEnabled(LocationManager.FUSED_PROVIDER) -> LocationManager.FUSED_PROVIDER
                lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
                lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
                else -> null
            }
            if (p == null) { cont.resume(null) {}; return@suspendCancellableCoroutine }
            val cancel = android.os.CancellationSignal()
            cont.invokeOnCancellation { cancel.cancel() }
            lm.getCurrentLocation(p, cancel, ctx.mainExecutor) { if (cont.isActive) cont.resume(it) {} }
        } catch (e: SecurityException) { if (cont.isActive) cont.resume(null) {} }
    }

    private fun granted(ctx: Context) =
        ctx.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun save(ctx: Context, l: Location) = ctx.getSharedPreferences("here", Context.MODE_PRIVATE).edit()
        .putFloat("lat", l.latitude.toFloat()).putFloat("lon", l.longitude.toFloat()).putLong("at", l.time).apply()
}

/** A station with live counts and, when we know where you are, how far it is. */
data class Station(
    val id: String, val name: String, val lat: Double, val lon: Double,
    val e: Int, val c: Int, val docks: Int, val open: Boolean, val metres: Float? = null,
) {
    /** Walking minutes: straight line × 1.3 for the street grid, at 80 m a minute. */
    val walkMin: Int? get() = metres?.let { maxOf(1, Math.ceil(it * 1.3 / 80.0).toInt()) }
}

object Live {
    fun metres(me: Location?, lat: Double, lon: Double): Float? {
        if (me == null || lat.isNaN()) return null
        val r = FloatArray(1); Location.distanceBetween(me.latitude, me.longitude, lat, lon, r); return r[0]
    }

    private fun status(): Map<String, JSONObject> = Feed.stations("station_status").associateBy { it.optString("station_id") }

    private fun station(id: String, name: String, lat: Double, lon: Double, v: JSONObject, me: Location?): Station {
        val open = v.optInt("is_renting", 1) != 0
        val e = if (open) v.optInt("num_ebikes_available", 0) else 0
        val all = if (open) v.optInt("num_bikes_available", 0) else 0
        return Station(id, name, lat, lon, e, maxOf(0, all - e), v.optInt("num_docks_available", 0), open, metres(me, lat, lon))
    }

    /** Your favorites with live counts, nearest first when there's a location, else in your order. */
    fun favorites(ctx: Context, me: Location?): List<Station> {
        val favs = Favorites.load(ctx)
        if (favs.isEmpty()) return emptyList()
        val live = status()
        val list = favs.mapNotNull { f -> live[f.id]?.let { station(f.id, f.name, f.lat, f.lon, it, me) } }
        return if (me == null) list else list.sortedBy { it.metres ?: Float.MAX_VALUE }
    }

    /** One station by id, plus the closest other open stations that have e-bikes. */
    fun detail(id: String, me: Location?, alternates: Int = 4): Pair<Station?, List<Station>> {
        val info = Feed.stations("station_information")
        val live = status()
        val all = info.mapNotNull { o ->
            val sid = o.optString("station_id")
            live[sid]?.let { station(sid, Feed.short(o.optString("name")), o.optDouble("lat"), o.optDouble("lon"), it, me) }
        }
        val s = all.firstOrNull { it.id == id } ?: return null to emptyList()
        // Backups are near the station you picked (that's where you were headed), within a short walk of it.
        val at = Location("station").apply { latitude = s.lat; longitude = s.lon }
        val near = all.filter { it.id != id && it.open && it.e > 0 }
            .map { it to metres(at, it.lat, it.lon)!! }
            .filter { it.second < 800 }
            .sortedBy { it.second }.take(alternates).map { it.first }
        return s to near
    }
}
