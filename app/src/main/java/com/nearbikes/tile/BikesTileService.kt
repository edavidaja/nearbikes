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
private const val RES_VERSION = "1"

private const val INK = 0xFFFFFFFF.toInt()
private const val SOFT = 0xFFDCCFCC.toInt()
private const val ACCENT = 0xFFFFB59A.toInt()   // brick accent, dark-mode tone
private const val TRACK = 0xFF6E5A55.toInt()

data class Fav(val id: String, val name: String)
data class Station(val name: String, val e: Int, val c: Int, val open: Boolean)

class BikesTileService : TileService() {

    override fun onTileRequest(req: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> =
        SuspendToFutureAdapter.launchFuture {
            val now = System.currentTimeMillis()
            val stations = try { load(applicationContext) } catch (e: Exception) { null }
            TileBuilders.Tile.Builder()
                .setResourcesVersion(RES_VERSION)
                .setFreshnessIntervalMillis(REFRESH_MS)
                .setTileTimeline(TimelineBuilders.Timeline.fromLayoutElement(layout(stations, now)))
                .build()
        }

    override fun onTileResourcesRequest(req: RequestBuilders.ResourcesRequest): ListenableFuture<ResourceBuilders.Resources> =
        SuspendToFutureAdapter.launchFuture {
            ResourceBuilders.Resources.Builder().setVersion(RES_VERSION).build()
        }

    // ---------- data ----------

    private suspend fun load(ctx: Context): List<Station> = withContext(Dispatchers.IO) {
        val favs = favorites(ctx)
        if (favs.isEmpty()) return@withContext emptyList()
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

    private fun cell(child: LayoutElement, w: Float) =
        Box.Builder().setWidth(dp(w)).setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_END).addContent(child).build()

    private fun row(s: Station): LayoutElement {
        val name = Box.Builder().setWidth(weight(1f)).setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_START)
            .addContent(text(s.name, 13f, INK)).build()
        val r = Row.Builder().setWidth(expand()).setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER).addContent(name)
        if (!s.open) r.addContent(cell(text("Closed", 12f, SOFT), 52f))
        else r.addContent(cell(text(s.e.toString(), 15f, if (s.e > 0) ACCENT else TRACK, true), 26f))
              .addContent(cell(text(s.c.toString(), 15f, if (s.c > 0) INK else TRACK, true), 26f))
        return r.build()
    }

    private fun layout(list: List<Station>?, now: Long): LayoutElement {
        val noFavs = Favorites.load(applicationContext).isEmpty()
        val pick = ActionBuilders.LaunchAction.Builder().setAndroidActivity(
                ActionBuilders.AndroidActivity.Builder().setPackageName(packageName).setClassName(PickActivity::class.java.name).build()).build()
        val onTap = if (noFavs) pick else ActionBuilders.LoadAction.Builder().build()
        // Tapping the "Favorites" label opens the picker; tapping anywhere else refreshes.
        val toPicker = ModifiersBuilders.Modifiers.Builder().setClickable(
            ModifiersBuilders.Clickable.Builder().setId("pick").setOnClick(pick).build()).build()
        val refresh = ModifiersBuilders.Modifiers.Builder().setClickable(
            ModifiersBuilders.Clickable.Builder().setId("tap").setOnClick(onTap).build()).build()
        val col = Column.Builder().setWidth(expand()).setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
        // Header: column labels line up with the counts below. ⚡ = e-bikes, 🚲 = classic bikes.
        col.addContent(Row.Builder().setWidth(expand())
            .addContent(Box.Builder().setWidth(weight(1f)).setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_START).setModifiers(toPicker).addContent(text("Favorites ›", 12f, SOFT)).build())
            .addContent(cell(text("⚡", 12f, ACCENT), 26f))
            .addContent(cell(text("🚲", 12f, SOFT), 26f)).build())
        col.addContent(Spacer.Builder().setHeight(dp(4f)).build())
        if (noFavs) {
            col.addContent(text("No favorites yet", 15f, INK, true)).addContent(text("Tap to pick stations", 12f, SOFT))
        } else if (list.isNullOrEmpty()) {
            col.addContent(text("No data now", 15f, INK, true)).addContent(text("Tap to try again", 12f, SOFT))
        } else {
            list.forEachIndexed { i, s ->
                if (i > 0) col.addContent(Spacer.Builder().setHeight(dp(3f)).build())
                col.addContent(row(s))
            }
        }
        // Inset so the corners of a round screen don't clip the rows.
        return Box.Builder().setWidth(expand()).setHeight(expand()).setModifiers(refresh)
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
            .addContent(Box.Builder().setWidth(expand()).setHeight(wrap())
                .setModifiers(ModifiersBuilders.Modifiers.Builder().setPadding(
                    ModifiersBuilders.Padding.Builder().setStart(dp(30f)).setEnd(dp(30f)).build()).build())
                .addContent(col.build()).build())
            .build()
    }
}
