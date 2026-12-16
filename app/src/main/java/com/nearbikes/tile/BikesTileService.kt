package com.nearbikes.tile

import android.content.Context
import androidx.concurrent.futures.SuspendToFutureAdapter
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.DimensionBuilders.sp
import androidx.wear.protolayout.DimensionBuilders.weight
import androidx.wear.protolayout.DimensionBuilders.wrap
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.LayoutElementBuilders.Box
import androidx.wear.protolayout.LayoutElementBuilders.Column
import androidx.wear.protolayout.LayoutElementBuilders.FontStyle
import androidx.wear.protolayout.LayoutElementBuilders.LayoutElement
import androidx.wear.protolayout.LayoutElementBuilders.Row
import androidx.wear.protolayout.LayoutElementBuilders.Spacer
import androidx.wear.protolayout.LayoutElementBuilders.Text
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

// Favorites are picked on the watch (PickActivity) and kept only on the watch, never in this code.
private const val REFRESH_MS = 10 * 60_000L
private const val RES_VERSION = "2"

private const val INK = 0xFFFFFFFF.toInt()
private const val SOFT = 0xFFDCCFCC.toInt()
private const val ACCENT = 0xFFFFB59A.toInt()   // brick accent, dark-mode tone
private const val TRACK = 0xFF6E5A55.toInt()
private const val SHOW = 4   // chips on the tile
private const val CHIP = 0xFF2B2624.toInt()   // warm dark surface, like the system tiles

data class Fav(val id: String, val name: String, val lat: Double = Double.NaN, val lon: Double = Double.NaN)
data class Station(val name: String, val e: Int, val c: Int, val open: Boolean)

class BikesTileService : TileService() {
    @Volatile private var nearMe = false

    override fun onTileRequest(req: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> =
        SuspendToFutureAdapter.launchFuture {
            val now = System.currentTimeMillis()
            val stations = try { load(applicationContext) } catch (e: Exception) { null }
            TileBuilders.Tile.Builder()
                .setResourcesVersion(RES_VERSION)
                .setFreshnessIntervalMillis(REFRESH_MS)
                .setTileTimeline(TimelineBuilders.Timeline.fromLayoutElement(layout(stations, now, req.deviceConfiguration.screenWidthDp)))
                .build()
        }

    override fun onTileResourcesRequest(req: RequestBuilders.ResourcesRequest): ListenableFuture<ResourceBuilders.Resources> =
        SuspendToFutureAdapter.launchFuture {
            fun res(id: Int) = ResourceBuilders.ImageResource.Builder().setAndroidResourceByResId(
                ResourceBuilders.AndroidImageResourceByResId.Builder().setResourceId(id).build()).build()
            ResourceBuilders.Resources.Builder().setVersion(RES_VERSION)
                .addIdToImageMapping("bolt", res(R.drawable.ic_bolt))
                .addIdToImageMapping("bike", res(R.drawable.ic_bike_line))
                .build()
        }

    // ---------- data ----------

    private suspend fun load(ctx: Context): List<Station> = withContext(Dispatchers.IO) {
        val all = favorites(ctx)
        if (all.isEmpty()) return@withContext emptyList()
        // The starred stations closest to you; without a location, the first ones in your order.
        val me = Here.get(ctx)
        nearMe = me != null
        val favs = if (me == null) all.take(SHOW) else all.sortedBy { f ->
            if (f.lat.isNaN()) Float.MAX_VALUE else FloatArray(1).also { android.location.Location.distanceBetween(me.latitude, me.longitude, f.lat, f.lon, it) }[0]
        }.take(SHOW)
        val live = HashMap<String, JSONObject>()
        stations("station_status").forEach { live[it.optString("station_id")] = it }
        favs.mapNotNull { f ->
            val v = live[f.id] ?: return@mapNotNull null
            val open = v.optInt("is_renting", 1) != 0
            val e = if (open) v.optInt("num_ebikes_available", 0) else 0
            val all = if (open) v.optInt("num_bikes_available", 0) else 0
            Station(f.name, e, maxOf(0, all - e), open)
        }
    }

    /** Starred stations, in the order they were starred. */
    private fun favorites(ctx: Context): List<Fav> = Favorites.load(ctx)

    private fun stations(file: String) = Feed.stations(file)

    // ---------- layout ----------

    private fun text(s: String, size: Float, color: Int, bold: Boolean = false) =
        Text.Builder().setText(s).setMaxLines(1)
            .setOverflow(LayoutElementBuilders.TEXT_OVERFLOW_ELLIPSIZE_END)
            .setFontStyle(FontStyle.Builder().setSize(sp(size)).setColor(argb(color))
                .setWeight(if (bold) LayoutElementBuilders.FONT_WEIGHT_BOLD else LayoutElementBuilders.FONT_WEIGHT_MEDIUM).build())
            .build()

    // ---------- chips, in the style of Google's own tiles ----------

    private fun icon(id: String, size: Float, color: Int) =
        LayoutElementBuilders.Image.Builder().setResourceId(id).setWidth(dp(size)).setHeight(dp(size))
            .setColorFilter(LayoutElementBuilders.ColorFilter.Builder().setTint(argb(color)).build()).build()

    private fun gap(w: Float) = Spacer.Builder().setWidth(dp(w)).build()

    /** One station: a rounded pill with the name, then ⚡ e-bikes and 🚲 classic bikes. */
    private fun chip(s: Station, width: Float, height: Float): LayoutElement {
        val r = Row.Builder().setWidth(expand()).setHeight(expand()).setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
            .addContent(Box.Builder().setWidth(weight(1f)).setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_START)
                .addContent(text(s.name, 14f, INK)).build())
        if (!s.open) r.addContent(text("Closed", 13f, SOFT))
        else r.addContent(icon("bolt", 13f, if (s.e > 0) ACCENT else TRACK)).addContent(gap(2f))
              .addContent(text(s.e.toString(), 16f, if (s.e > 0) ACCENT else TRACK, true)).addContent(gap(8f))
              .addContent(icon("bike", 15f, if (s.c > 0) INK else TRACK)).addContent(gap(3f))
              .addContent(text(s.c.toString(), 16f, if (s.c > 0) INK else TRACK, true))
        return Box.Builder().setWidth(dp(width)).setHeight(dp(height))
            .setModifiers(ModifiersBuilders.Modifiers.Builder()
                .setBackground(ModifiersBuilders.Background.Builder().setColor(argb(CHIP))
                    .setCorner(ModifiersBuilders.Corner.Builder().setRadius(dp(height / 2)).build()).build())
                .setPadding(ModifiersBuilders.Padding.Builder().setStart(dp(height * 0.42f)).setEnd(dp(height * 0.38f)).build())
                .build())
            .addContent(r.build()).build()
    }

    private fun layout(list: List<Station>?, now: Long, screenDp: Int): LayoutElement {
        val W = (if (screenDp > 0) screenDp else 200).toFloat()
        val noFavs = Favorites.load(applicationContext).isEmpty()
        val pick = ActionBuilders.LaunchAction.Builder().setAndroidActivity(
                ActionBuilders.AndroidActivity.Builder().setPackageName(packageName).setClassName(PickActivity::class.java.name).build()).build()
        fun tap(id: String, a: ActionBuilders.Action) = ModifiersBuilders.Modifiers.Builder().setClickable(
            ModifiersBuilders.Clickable.Builder().setId(id).setOnClick(a).build()).build()
        // Title opens the picker; tapping anywhere else refreshes.
        val title = Box.Builder().setModifiers(tap("pick", pick)).setHeight(dp(W * 0.1f))
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
            .addContent(text(if (nearMe) "Nearest" else "Favorites", 14f, ACCENT, true)).build()
        val col = Column.Builder().setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER).addContent(title)
        if (noFavs || list.isNullOrEmpty()) {
            col.addContent(Spacer.Builder().setHeight(dp(W * 0.04f)).build())
                .addContent(text(if (noFavs) "No favorites yet" else "No data now", 16f, INK, true))
                .addContent(text(if (noFavs) "Tap Favorites to pick" else "Tap to try again", 13f, SOFT))
        } else {
            // Chips sized to the round screen: the ones near the top and bottom edge are narrower.
            val h = W * 0.165f; val g = W * 0.02f; val t = W * 0.1f
            val n = list.size
            val top = (W - (t + g + n * h + (n - 1) * g)) / 2
            val r = W / 2 - 3
            list.forEachIndexed { i, s ->
                val y0 = top + t + g + i * (h + g); val y1 = y0 + h
                val d = maxOf(kotlin.math.abs(y0 - W / 2), kotlin.math.abs(y1 - W / 2))
                val w = minOf(W * 0.86f, 2 * kotlin.math.sqrt(maxOf(0f, r * r - d * d)) + h * 0.55f)
                col.addContent(Spacer.Builder().setHeight(dp(g)).build()).addContent(chip(s, w, h))
            }
        }
        return Box.Builder().setWidth(expand()).setHeight(expand()).setModifiers(tap("refresh", ActionBuilders.LoadAction.Builder().build()))
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .addContent(col.build()).build()
    }
}
