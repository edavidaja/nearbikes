package com.nearbikes.tile

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.LongTextComplicationData
import androidx.wear.watchface.complications.data.MonochromaticImage
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Complication: e-bikes and classic bikes at your nearest favorite station.
 * Short: "⚡0 🚲5". Long: "⚡0 🚲5 · Station name", with the walk as its title.
 */
class BikesComplicationService : SuspendingComplicationDataSourceService() {

    companion object {
        fun requestUpdate(ctx: Context) = ComplicationDataSourceUpdateRequester
            .create(ctx, ComponentName(ctx, BikesComplicationService::class.java)).requestUpdateAll()
    }

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        val list = withContext(Dispatchers.IO) { try { Live.favorites(this@BikesComplicationService, Here.get(this@BikesComplicationService)) } catch (e: Exception) { null } }
        val pick = list?.firstOrNull()   // nearest favorite (list is sorted by distance when there's a location)
        return build(request.complicationType, pick, tap(pick))
    }

    override fun getPreviewData(type: ComplicationType): ComplicationData? =
        build(type, Station("p", "Main St Metro", 0.0, 0.0, 3, 5, 9, true, 300f), null)

    private fun tap(s: Station?): PendingIntent {
        val i = if (s == null) Intent(this, PickActivity::class.java)
                else Intent(this, DetailActivity::class.java).putExtra(DetailActivity.EXTRA_ID, s.id)
        return PendingIntent.getActivity(this, s?.id?.hashCode() ?: 0, i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun t(s: String) = PlainComplicationText.Builder(s).build()

    private fun build(type: ComplicationType, s: Station?, tap: PendingIntent?): ComplicationData? {
        // Emoji sit high and large next to digits, so the bolt is a real icon the watch face places
        // like its own (globe, sun). Text: e-bikes · classic bikes.
        val bolt = MonochromaticImage.Builder(Icon.createWithResource(this, R.drawable.ic_bolt)).build()
        val counts = when { s == null -> "–"; !s.open -> "Closed"; else -> "${s.e} · ${s.c}" }
        val walk = s?.walkMin?.takeIf { it <= 45 }
        val says = if (s == null) "No favorite stations" else "${s.name}: ${s.e} e-bikes, ${s.c} classic bikes" + (walk?.let { ", $it minute walk" } ?: "")
        return when (type) {
            ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(t(counts), t(says))
                .setMonochromaticImage(bolt)
                .setTapAction(tap).build()
            ComplicationType.LONG_TEXT -> LongTextComplicationData.Builder(t(if (s == null) "Pick favorites" else "$counts · ${s.name}"), t(says))
                .setMonochromaticImage(bolt)
                .apply { walk?.let { setTitle(t("$it min walk")) } }
                .setTapAction(tap).build()
            else -> null
        }
    }
}
