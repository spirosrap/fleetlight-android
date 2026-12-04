package app.fleetlight.mobile.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.core.graphics.createBitmap
import androidx.core.os.BundleCompat
import app.fleetlight.mobile.R
import app.fleetlight.mobile.alerts.AlertNotifier
import app.fleetlight.mobile.alerts.FleetCheckScheduler
import app.fleetlight.mobile.data.FeedParser
import app.fleetlight.mobile.data.FileFeedCache
import app.fleetlight.mobile.data.MobileFeed
import java.time.Instant
import kotlin.math.min
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** The home-screen widget: how many computers are online and which need attention, from the last feed. */
object FleetWidget {
    private val lineIds = intArrayOf(R.id.widget_line1, R.id.widget_line2, R.id.widget_line3)

    fun present(context: Context): Boolean = widgetIds(context).isNotEmpty()

    /** Redraws every widget from the last good feed kept on the phone. */
    suspend fun refresh(context: Context) {
        if (!present(context)) return
        val feed = runCatching {
            FileFeedCache(context.applicationContext).read()?.let { FeedParser().parse(it.raw) }
        }.getOrNull()
        render(context, feed)
    }

    /** Redraws every widget from [feed]; null draws the "no feed yet" state. */
    fun render(context: Context, feed: MobileFeed?) {
        val ids = widgetIds(context)
        if (ids.isEmpty()) return
        val snapshot = feed?.let { widgetSnapshot(it, Instant.now()) } ?: emptyWidgetSnapshot()
        val manager = AppWidgetManager.getInstance(context)
        ids.forEach { id ->
            runCatching { manager.updateAppWidget(id, views(context, snapshot, manager.getAppWidgetOptions(id))) }
        }
    }

    private fun widgetIds(context: Context): IntArray = runCatching {
        AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, FleetWidgetProvider::class.java))
    }.getOrNull() ?: IntArray(0)

    /**
     * The launcher reports the sizes the widget takes (upright and sideways); each gets a drawing with as many
     * lines as it has room for, and the launcher shows the one that fits.
     */
    private fun views(context: Context, snapshot: WidgetSnapshot, options: Bundle?): RemoteViews {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && options != null) {
            val sizes = BundleCompat.getParcelableArrayList(options, AppWidgetManager.OPTION_APPWIDGET_SIZES, SizeF::class.java)
            if (!sizes.isNullOrEmpty()) {
                return RemoteViews(sizes.distinct().associateWith { size -> views(context, snapshot, size.height.toInt()) })
            }
        }
        // Before Android 12 the two bounds describe both orientations: the larger height is the upright one.
        val upright = context.resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE
        val key = if (upright) AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT else AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT
        return views(context, snapshot, options?.getInt(key)?.takeIf { it > 0 } ?: DEFAULT_HEIGHT_DP)
    }

    private fun views(context: Context, snapshot: WidgetSnapshot, height: Int): RemoteViews {
        val visibleLines = linesThatFit(height, snapshot.lines.size)
        val views = RemoteViews(context.packageName, R.layout.widget_fleet)
        views.setTextViewText(R.id.widget_title, snapshot.title)
        views.setTextViewText(R.id.widget_headline, snapshot.headline)
        val tone = when {
            snapshot.outdated -> R.color.widget_muted
            snapshot.attention -> R.color.widget_attention
            else -> R.color.widget_good
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            views.setColor(R.id.widget_headline, "setTextColor", tone)
        } else {
            views.setTextColor(R.id.widget_headline, context.getColor(tone))
        }
        lineIds.forEachIndexed { index, id ->
            val line = snapshot.lines.getOrNull(index)?.takeIf { index < visibleLines }
            views.setViewVisibility(id, if (line == null) View.GONE else View.VISIBLE)
            if (line != null) views.setTextViewText(id, line)
        }
        views.setViewVisibility(R.id.widget_footer, if (height >= FOOTER_FROM_DP) View.VISIBLE else View.GONE)
        views.setTextViewText(R.id.widget_footer, snapshot.footer)
        views.setImageViewBitmap(R.id.widget_ring, ring(context, snapshot))
        views.setOnClickPendingIntent(R.id.widget_root, AlertNotifier.openHost(context, null))
        return views
    }

    /** One arc for each computer round a light, as in the app's icon. */
    private fun ring(context: Context, snapshot: WidgetSnapshot): Bitmap {
        val size = (RING_DP * context.resources.displayMetrics.density).toInt().coerceAtLeast(48)
        val bitmap = createBitmap(size, size)
        val canvas = Canvas(bitmap)
        val stroke = size * 0.13f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = stroke
            strokeCap = Paint.Cap.ROUND
        }
        val box = RectF(stroke / 2 + 1, stroke / 2 + 1, size - stroke / 2 - 1, size - stroke / 2 - 1)
        val tones = snapshot.ring.ifEmpty { listOf(WidgetTone.UNKNOWN) }.take(MAX_RING_SEGMENTS)
        val sweep = 360f / tones.size
        // Round caps reach half a stroke past each end, so the gap leaves room for both.
        val gap = if (tones.size == 1) 0f else min(sweep * 0.55f, Math.toDegrees((stroke * 1.35f / (box.width() / 2)).toDouble()).toFloat())
        tones.forEachIndexed { index, tone ->
            paint.color = context.getColor(colorOf(tone, snapshot.outdated))
            canvas.drawArc(box, -90f + index * sweep + gap / 2, sweep - gap, false, paint)
        }
        val light = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = context.getColor(
                when {
                    snapshot.outdated -> R.color.widget_ring_away
                    snapshot.attention -> R.color.widget_attention
                    else -> R.color.widget_good
                },
            )
        }
        canvas.drawCircle(size / 2f, size / 2f, size * 0.13f, light)
        return bitmap
    }

    private fun colorOf(tone: WidgetTone, outdated: Boolean): Int = when {
        outdated -> R.color.widget_ring_away
        tone == WidgetTone.GOOD -> R.color.widget_good
        tone == WidgetTone.ATTENTION -> R.color.widget_attention
        else -> R.color.widget_ring_away
    }

    /** How many problem lines a widget of this height (in dp) has room for under its heading. */
    internal fun linesThatFit(heightDp: Int, available: Int): Int =
        if (heightDp < LINES_FROM_DP) 0 else ((heightDp - LINES_FROM_DP) / LINE_DP + 1).coerceAtMost(min(available, MAX_LINES))

    private const val MAX_LINES = 3
    private const val RING_DP = 44
    private const val MAX_RING_SEGMENTS = 24
    private const val DEFAULT_HEIGHT_DP = 110
    private const val FOOTER_FROM_DP = 84
    private const val LINES_FROM_DP = 104
    private const val LINE_DP = 19
}

class FleetWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        FleetCheckScheduler.sync(context)
        redraw(context)
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle?) {
        redraw(context)
    }

    override fun onEnabled(context: Context) {
        FleetCheckScheduler.sync(context)
        FleetCheckScheduler.checkNow(context)
    }

    override fun onDisabled(context: Context) {
        FleetCheckScheduler.sync(context)
    }

    private fun redraw(context: Context) {
        val pending = goAsync()
        scope.launch {
            try {
                FleetWidget.refresh(context.applicationContext)
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }
}
