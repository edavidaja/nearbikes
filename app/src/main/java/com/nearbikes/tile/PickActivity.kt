package com.nearbikes.tile

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.wear.tiles.TileService
import java.util.concurrent.Executors

/**
 * Pick favorite stations (as many as you like; the tile shows the 4 nearest). Search by name across every station, or browse the
 * ones nearest to you. Tap a station to star or unstar it. Starred ones come first,
 * in the order you starred them, which is the order the tile shows.
 */
class PickActivity : Activity() {
    private class St(val fav: Fav, val full: String, val lat: Double, val lon: Double) { var metres: Float? = null }

    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private lateinit var rows: LinearLayout
    private lateinit var search: EditText
    private var all: List<St> = emptyList()
    private var located = false
    private var status = "Loading stations"
    private val favs = mutableListOf<Fav>()

    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved)
        favs += Favorites.load(this)
        search = EditText(this).apply {
            hint = "Search by name"; setHintTextColor(0xFF8F807C.toInt()); setTextColor(Color.WHITE); textSize = 15f
            setSingleLine(); imeOptions = EditorInfo.IME_ACTION_SEARCH
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable?) = draw()
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            })
        }
        rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(px(24), px(28), px(24), px(48))
            addView(search); addView(rows)
        }
        val scroll = ScrollView(this).apply { setBackgroundColor(Color.BLACK); addView(page); isFocusableInTouchMode = true }
        setContentView(scroll)
        scroll.requestFocus()   // so the crown scrolls the list, and the keyboard doesn't pop up on its own
        draw()
        loadStations()
        val perms = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        if (perms.any { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }) requestPermissions(perms, 1) else locate()
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<String>, res: IntArray) { if (code == 1) locate(); draw() }

    private fun loadStations() = io.execute {
        try {
            val st = Feed.stations("station_information").map { o ->
                val name = o.optString("name")
                St(Fav(o.optString("station_id"), Feed.short(name), o.optDouble("lat"), o.optDouble("lon")), name, o.optDouble("lat"), o.optDouble("lon"))
            }.sortedBy { it.fav.name.lowercase() }
            main.post { all = st; status = ""; applyDistances(); draw() }
        } catch (e: Exception) {
            main.post { status = "Couldn't load stations. Check the connection and reopen."; draw() }
        }
    }

    // ---------- location: ask for a fresh fix, not a cached one ----------

    private var here: Location? = null

    private fun locate() {
        val lm = getSystemService(LocationManager::class.java)
        val granted = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!granted) return
        try {
            // A recent cached fix (under 2 minutes old) shows something right away.
            lm.getProviders(true).mapNotNull { lm.getLastKnownLocation(it) }
                .filter { System.currentTimeMillis() - it.time < 120_000 }.minByOrNull { it.accuracy }?.let(::useFix)
            val provider = when {
                Build.VERSION.SDK_INT >= 31 && lm.isProviderEnabled(LocationManager.FUSED_PROVIDER) -> LocationManager.FUSED_PROVIDER
                lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
                lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
                else -> null
            } ?: return
            lm.getCurrentLocation(provider, CancellationSignal(), mainExecutor) { it?.let(::useFix) }
        } catch (e: SecurityException) { }
    }

    private fun useFix(l: Location) {
        if (here != null && l.accuracy > here!!.accuracy && l.time <= here!!.time) return
        here = l; Here.save(this, l); applyDistances(); draw()
    }

    private fun applyDistances() {
        val me = here ?: return
        val r = FloatArray(1)
        all.forEach { Location.distanceBetween(me.latitude, me.longitude, it.lat, it.lon, r); it.metres = r[0] }
        located = all.isNotEmpty()
    }

    // ---------- list ----------

    private fun words(t: String) = t.lowercase().replace("&", " ").split(Regex("[^a-z0-9]+")).filter { it.isNotBlank() }

    private fun draw() {
        rows.removeAllViews()
        if (status.isNotEmpty()) { rows.addView(label(status, 14f, Color.WHITE, center = true)); return }
        rows.addView(heading("Favorites (${favs.size})"))
        if (needsBackground()) rows.addView(label("Tile shows the 4 nearest only with location allowed all the time. Tap to allow.", 13f, 0xFFFFB59A.toInt(), center = true).apply {
            setPadding(0, px(4), 0, px(8))
            setOnClickListener { requestPermissions(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION), 2) }
        })
        if (favs.isEmpty()) rows.addView(label("Tap ☆ stations below to add", 13f, 0xFF8F807C.toInt(), center = true))
        favs.forEach { f -> rows.addView(rowFor(f, all.firstOrNull { it.fav.id == f.id }?.metres)) }

        val q = words(search.text.toString())
        val rest = all.filter { s -> favs.none { it.id == s.fav.id } }
        val shown = when {
            q.isNotEmpty() -> rest.filter { s -> val w = words(s.full); q.all { t -> w.any { it.startsWith(t) } } }
                .let { m -> if (located) m.sortedBy { it.metres } else m }.take(50)
            located -> rest.sortedBy { it.metres }.take(40)
            else -> rest
        }
        rows.addView(heading(when {
            q.isNotEmpty() -> if (shown.isEmpty()) "No matches" else "Matches"
            located -> "Nearest to you"
            else -> "All stations, A to Z"
        }))
        shown.forEach { rows.addView(rowFor(it.fav, it.metres)) }
    }

    private fun rowFor(f: Fav, metres: Float?): View {
        val on = favs.any { it.id == f.id }
        val dist = metres?.let { if (it < 1000) "  ·  ${(it / 10).toInt() * 10} m" else "  ·  %.1f km".format(it / 1000) } ?: ""
        return label((if (on) "★ " else "☆ ") + f.name + dist, 15f, if (on) 0xFFFFB59A.toInt() else Color.WHITE).apply {
            setPadding(0, px(8), 0, px(8))
            setOnClickListener { toggle(f) }
        }
    }

    private fun toggle(f: Fav) {
        if (!favs.removeAll { it.id == f.id }) {
            favs += f
        }
        Favorites.save(this, favs)
        TileService.getUpdater(this).requestUpdate(BikesTileService::class.java)
        BikesComplicationService.requestUpdate(this)
        draw()
    }

    private fun needsBackground() =
        checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED &&
        checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) != PackageManager.PERMISSION_GRANTED

    override fun onResume() { super.onResume(); if (::rows.isInitialized) { TileService.getUpdater(this).requestUpdate(BikesTileService::class.java); draw() } }

    private fun heading(s: String) = label(s, 13f, 0xFFDCCFCC.toInt(), center = true).apply { setPadding(0, px(12), 0, px(4)) }

    private fun label(s: String, size: Float, color: Int, center: Boolean = false) = TextView(this).apply {
        text = s; textSize = size; setTextColor(color); typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        if (center) gravity = Gravity.CENTER_HORIZONTAL
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
    }

    private fun px(dp: Int) = (dp * resources.displayMetrics.density).toInt()

    override fun onDestroy() { io.shutdown(); super.onDestroy() }
}
