package com.nearbikes.tile

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.concurrent.Executors

/**
 * One station: live counts, about how long the walk is, a "Walk there" button that hands off
 * to Google Maps, and, when it has no e-bikes, the closest other stations that do.
 */
class DetailActivity : Activity() {
    companion object { const val EXTRA_ID = "station_id" }

    private val io = Executors.newSingleThreadExecutor()
    private lateinit var body: LinearLayout
    private var me: Location? = null
    private var id = ""

    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved)
        id = intent.getStringExtra(EXTRA_ID) ?: run { finish(); return }
        body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(px(22), px(30), px(22), px(48)) }
        val scroll = ScrollView(this).apply { setBackgroundColor(Color.BLACK); addView(body); isFocusableInTouchMode = true }
        setContentView(scroll); scroll.requestFocus()
        body.addView(label("Loading", 15f, Color.WHITE))
        me = Here.get(this)
        load()
        refineLocation()
    }

    private fun load() = io.execute {
        val r = try { Live.detail(id, me) } catch (e: Exception) { null }
        runOnUiThread { if (r?.first == null) error() else draw(r.first!!, r.second) }
    }

    /** Ask for a fresh fix; if it moves us, recompute walk times. */
    private fun refineLocation() {
        if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) return
        try {
            val lm = getSystemService(LocationManager::class.java)
            val p = when {
                Build.VERSION.SDK_INT >= 31 && lm.isProviderEnabled(LocationManager.FUSED_PROVIDER) -> LocationManager.FUSED_PROVIDER
                lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
                lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
                else -> return
            }
            lm.getCurrentLocation(p, CancellationSignal(), mainExecutor) { l ->
                if (l == null) return@getCurrentLocation
                val moved = me?.distanceTo(l)?.let { it > 50 } ?: true
                me = l; Here.save(this, l)
                if (moved) load()
            }
        } catch (e: SecurityException) { }
    }

    private fun error() {
        body.removeAllViews()
        body.addView(label("Couldn't load this station", 15f, Color.WHITE))
        body.addView(label("Tap to try again", 13f, SOFT).apply { setOnClickListener { load() } })
    }

    private fun draw(s: Station, near: List<Station>) {
        body.removeAllViews()
        body.addView(label(s.name, 18f, Color.WHITE, bold = true).apply { maxLines = 3 })
        if (!s.open) body.addView(label("Closed for rentals", 14f, ACCENT))
        else {
            body.addView(label("⚡ ${s.e} e-bike${if (s.e == 1) "" else "s"}", 16f, if (s.e > 0) ACCENT else TRACK, bold = true).apply { setPadding(0, px(6), 0, 0) })
            body.addView(label("${s.c} classic · ${s.docks} open dock${if (s.docks == 1) "" else "s"}", 14f, SOFT))
        }
        body.addView(label(walk(s) ?: "Allow location for walk time", 15f, Color.WHITE).apply { setPadding(0, px(8), 0, px(10)) })
        body.addView(pill("Walk there") { walkThere(s) })

        if (!s.open || s.e == 0) {
            body.addView(label(if (near.isEmpty()) "No e-bikes within 800 m of it" else "E-bikes near this station", 13f, SOFT).apply { setPadding(0, px(18), 0, px(6)) })
            near.forEach { n ->
                body.addView(row(n).apply {
                    setOnClickListener { startActivity(Intent(this@DetailActivity, DetailActivity::class.java).putExtra(EXTRA_ID, n.id)) }
                })
            }
        }
    }

    private fun walk(s: Station): String? {
        val m = s.metres ?: return null
        val dist = if (m < 1000) "${(m / 10).toInt() * 10} m" else "%.1f km".format(m / 1000)
        return if ((s.walkMin ?: 0) > 45) "$dist away" else "About ${s.walkMin} min walk · $dist"
    }

    private fun row(n: Station): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(px(14), px(8), px(14), px(8))
        background = GradientDrawable().apply { setColor(CHIP); cornerRadius = px(22).toFloat() }
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = px(4) }
        addView(label(n.name, 14f, Color.WHITE, center = false).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
        addView(label("⚡ ${n.e}  ·  ${n.c} classic" + (n.walkMin?.takeIf { it <= 45 }?.let { "  ·  $it min" } ?: ""), 13f, ACCENT, center = false))
    }

    private fun walkThere(s: Station) {
        val nav = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=${s.lat},${s.lon}&mode=w")).setPackage("com.google.android.apps.maps")
        try { startActivity(nav) } catch (e: ActivityNotFoundException) {
            try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:${s.lat},${s.lon}?q=${s.lat},${s.lon}(${Uri.encode(s.name)})"))) }
            catch (e2: ActivityNotFoundException) { body.addView(label("Google Maps isn't installed", 13f, SOFT)) }
        }
    }

    private fun pill(text: String, onTap: () -> Unit) = TextView(this).apply {
        this.text = text; textSize = 15f; setTextColor(0xFF3A1206.toInt()); typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        gravity = Gravity.CENTER; setPadding(px(18), px(10), px(18), px(10))
        background = GradientDrawable().apply { setColor(ACCENT); cornerRadius = px(24).toFloat() }
        setOnClickListener { onTap() }
    }

    private fun label(s: String, size: Float, color: Int, bold: Boolean = false, center: Boolean = true) = TextView(this).apply {
        text = s; textSize = size; setTextColor(color)
        typeface = Typeface.create("sans-serif-medium", if (bold) Typeface.BOLD else Typeface.NORMAL)
        if (center) gravity = Gravity.CENTER_HORIZONTAL
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
    }

    private fun px(dp: Int) = (dp * resources.displayMetrics.density).toInt()

    override fun onDestroy() { io.shutdown(); super.onDestroy() }
}
