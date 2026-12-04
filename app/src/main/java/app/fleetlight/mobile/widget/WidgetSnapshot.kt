package app.fleetlight.mobile.widget

import app.fleetlight.mobile.alerts.currentProblems
import app.fleetlight.mobile.data.HostState
import app.fleetlight.mobile.data.MobileFeed
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** How one machine is drawn in the widget's ring. */
enum class WidgetTone { GOOD, ATTENTION, AWAY, UNKNOWN }

/** Everything the home-screen widget shows, worked out from the last feed the phone has. */
data class WidgetSnapshot(
    val title: String,
    val headline: String,
    val attention: Boolean,
    val lines: List<String> = emptyList(),
    val footer: String,
    val outdated: Boolean = false,
    val ring: List<WidgetTone> = emptyList(),
    val ringLabel: String = "",
)

/** A snapshot older than this is shown as out of date rather than as the fleet's state now. */
val WIDGET_MAX_AGE: Duration = Duration.ofMinutes(30)

private const val MAX_WIDGET_LINES = 3

fun emptyWidgetSnapshot(): WidgetSnapshot = WidgetSnapshot(
    title = "Fleetlight",
    headline = "No feed yet",
    attention = false,
    footer = "Open Fleetlight to connect a feed",
    outdated = true,
)

fun widgetSnapshot(feed: MobileFeed, now: Instant, zone: ZoneId = ZoneId.systemDefault()): WidgetSnapshot {
    val total = feed.summary.total.takeIf { it > 0 } ?: feed.hosts.size
    val online = if (feed.summary.total > 0) feed.summary.online else feed.hosts.count { it.state in REACHABLE }
    val problems = currentProblems(feed)
    val troubled = problems.mapTo(hashSetOf()) { it.hostId }
    val age = Duration.between(feed.generatedAt, now)
    val outdated = age > WIDGET_MAX_AGE
    val time = DateTimeFormatter.ofPattern(if (age > Duration.ofHours(20)) "EEE HH:mm" else "HH:mm").withZone(zone)
        .format(feed.generatedAt)
    return WidgetSnapshot(
        title = "$online/$total online",
        headline = when {
            problems.isEmpty() -> "All healthy"
            problems.size == 1 -> "1 needs attention"
            else -> "${problems.size} need attention"
        },
        attention = problems.isNotEmpty(),
        lines = (problems.map { "${it.hostName} · ${it.lines.first()}" } + widgetNotes(feed)).take(MAX_WIDGET_LINES),
        footer = if (outdated) "Out of date · last update $time" else "Updated $time · ${feed.observer.name}",
        outdated = outdated,
        ring = feed.hosts.map { host ->
            when {
                host.id in troubled -> WidgetTone.ATTENTION
                host.state in REACHABLE -> WidgetTone.GOOD
                host.state == HostState.UNKNOWN -> WidgetTone.UNKNOWN
                else -> WidgetTone.AWAY
            }
        },
        ringLabel = "$online/$total",
    )
}

/** What is worth knowing when nothing is wrong, shown where there is room under the problems. */
internal fun widgetNotes(feed: MobileFeed): List<String> = buildList {
    feed.summary.updatesAvailable.takeIf { it > 0 }?.let { add(if (it == 1) "1 computer has updates ready" else "$it computers have updates ready") }
    feed.summary.restartRequired.takeIf { it > 0 }?.let { add(if (it == 1) "1 computer needs a restart" else "$it computers need a restart") }
    feed.agents
        .filter { agent -> agent.remainingPercent?.let { it <= LOW_QUOTA_PERCENT } == true }
        .minByOrNull { it.remainingPercent ?: 100 }
        ?.let { add("${it.name} quota: ${it.remainingPercent}% left") }
}

private const val LOW_QUOTA_PERCENT = 20

private val REACHABLE = setOf(HostState.ONLINE, HostState.SLOW, HostState.ATTENTION)
