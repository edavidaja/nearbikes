package com.nearbikes.tile

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.location.Location
import android.location.LocationManager
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.wear.tiles.TileService
import java.util.concurrent.Executors

/**
 * Pick up to 5 favorite stations. Lists the stations nearest to you (or all of them,
 * A to Z, without location); tap one to star or unstar it. Starred ones come first,
 * in the order you starred them, which is the order the tile shows.
 */
class PickActivity : Activity() {
    private val io = Executors.newSingleThreadExecutor()
    private lateinit var list: LinearLayout
    private var all: List<Pair<Fav, Float?>> = emptyList()   // station, metres away
    private val favs = mutableListOf<Fav>()

    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved)
        favs += Favorites.load(this)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(24), px(28), px(24), px(40)) }
        val scroll = ScrollView(this).apply { setBackgroundColor(Color.BLACK); addView(list); isFocusableInTouchMode = true }
        setContentView(scroll)
        scroll.requestFocus()   // so the crown scrolls the list
        message("Loading stations")
        if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION), 1)
        else load()
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<String>, res: IntArray) = load()

    private fun here(): Location? = try {
        val lm = getSystemService(LocationManager::class.java)
        lm.getProviders(true).mapNotNull { lm.getLastKnownLocation(it) }.maxByOrNull { it.time }
    } catch (e: SecurityException) { null }

    private fun load() = io.execute {
        try {
            val me = here()
            val st = Feed.stations("station_information").map { o ->
                val f = Fav(o.optString("station_id"), Feed.short(o.optString("name")))
                val d = me?.let { val r = FloatArray(1); Location.distanceBetween(it.latitude, it.longitude, o.optDouble("lat"), o.optDouble("lon"), r); r[0] }
                f to d
            }
            all = if (me != null) st.sortedBy { it.second }.take(60) else st.sortedBy { it.first.name }
            runOnUiThread { draw(me != null) }
        } catch (e: Exception) {
            runOnUiThread { message("Couldn't load stations. Check the connection and reopen.") }
        }
    }

    private fun draw(near: Boolean) {
        list.removeAllViews()
        list.addView(label("Favorites (${favs.size}/${Favorites.MAX})", 14f, 0xFFDCCFCC.toInt(), center = true))
        favs.forEach { f -> list.addView(rowFor(f, all.firstOrNull { it.first.id == f.id }?.second)) }
        list.addView(label(if (near) "Nearby" else "All stations", 14f, 0xFFDCCFCC.toInt(), center = true).apply { setPadding(0, px(14), 0, px(4)) })
        all.filter { (f, _) -> favs.none { it.id == f.id } }.forEach { (f, d) -> list.addView(rowFor(f, d)) }
    }

    private fun rowFor(f: Fav, metres: Float?): View {
        val on = favs.any { it.id == f.id }
        val dist = metres?.let { if (it < 1000) "  ${it.toInt()} m" else "  %.1f km".format(it / 1000) } ?: ""
        return label((if (on) "★ " else "☆ ") + f.name + dist, 15f, if (on) 0xFFFFB59A.toInt() else Color.WHITE).apply {
            setPadding(0, px(8), 0, px(8))
            setOnClickListener { toggle(f) }
        }
    }

    private fun toggle(f: Fav) {
        if (favs.removeAll { it.id == f.id }.not()) {
            if (favs.size >= Favorites.MAX) { android.widget.Toast.makeText(this, "Unstar one first (max ${Favorites.MAX})", android.widget.Toast.LENGTH_SHORT).show(); return }
            favs += f
        }
        Favorites.save(this, favs)
        TileService.getUpdater(this).requestUpdate(BikesTileService::class.java)
        draw(all.any { it.second != null })
    }

    private fun message(s: String) { list.removeAllViews(); list.addView(label(s, 15f, Color.WHITE, center = true)) }

    private fun label(s: String, size: Float, color: Int, center: Boolean = false) = TextView(this).apply {
        text = s; textSize = size; setTextColor(color); typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        if (center) gravity = Gravity.CENTER_HORIZONTAL
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
    }

    private fun px(dp: Int) = (dp * resources.displayMetrics.density).toInt()

    override fun onDestroy() { io.shutdown(); super.onDestroy() }
}
