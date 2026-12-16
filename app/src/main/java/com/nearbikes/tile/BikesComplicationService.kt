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
 * Complication: e-bikes at your nearest favorite station that has any, and the walk to it.
 * Short: ⚡ 3 / "4m". Long: "⚡3 · Station name" / "4 min walk · 5 classic".
 */
class BikesComplicationService : SuspendingComplicationDataSourceService() {

    companion object {
        fun requestUpdate(ctx: Context) = ComplicationDataSourceUpdateRequester
            .create(ctx, ComponentName(ctx, BikesComplicationService::class.java)).requestUpdateAll()
    }

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        val list = withContext(Dispatchers.IO) { try { Live.favorites(this@BikesComplicationService, Here.get(this@BikesComplicationService)) } catch (e: Exception) { null } }
        val pick = list?.firstOrNull { it.open && it.e > 0 } ?: list?.firstOrNull()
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
        val bolt = MonochromaticImage.Builder(Icon.createWithResource(this, R.drawable.ic_bolt)).build()
        val count = s?.let { if (it.open) it.e.toString() else "–" } ?: "–"
        val walk = s?.walkMin
        val says = if (s == null) "No favorite stations" else "${s.e} e-bikes at ${s.name}" + (walk?.let { ", $it minute walk" } ?: "")
        return when (type) {
            ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(t(count), t(says))
                .setMonochromaticImage(bolt)
                .apply { walk?.let { setTitle(t("${it}m")) } }
                .setTapAction(tap).build()
            ComplicationType.LONG_TEXT -> LongTextComplicationData.Builder(t(if (s == null) "Pick favorites" else "⚡$count · ${s.name}"), t(says))
                .setMonochromaticImage(bolt)
                .apply { if (s != null) setTitle(t((walk?.let { "$it min walk · " } ?: "") + "${s.c} classic")) }
                .setTapAction(tap).build()
            else -> null
        }
    }
}
