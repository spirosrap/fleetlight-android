package app.fleetlight.mobile.widget

import app.fleetlight.mobile.data.AgentQuota
import app.fleetlight.mobile.data.FeedObserver
import app.fleetlight.mobile.data.FleetHost
import app.fleetlight.mobile.data.FleetSummary
import app.fleetlight.mobile.data.HostState
import app.fleetlight.mobile.data.HostWarning
import app.fleetlight.mobile.data.MobileFeed
import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetSnapshotTest {
    private val now = Instant.parse("2026-12-04T10:00:00Z")

    private fun feed(hosts: List<FleetHost>, generatedAt: Instant = now.minusSeconds(40), online: Int = hosts.size) = MobileFeed(
        schemaVersion = 1,
        generatedAt = generatedAt,
        observer = FeedObserver(name = "Desk"),
        summary = FleetSummary(total = hosts.size, online = online),
        hosts = hosts,
        linuxUpdates = emptyList(),
        incidents = emptyList(),
        metrics = emptyList(),
    )

    private fun troubled(id: String, vararg lines: String) = FleetHost(
        id, id.replaceFirstChar(Char::uppercase), state = HostState.ATTENTION,
        warnings = lines.map { HostWarning(title = it) },
    )

    @Test
    fun `a healthy fleet says so`() {
        val hosts = listOf(
            FleetHost("a", "A", state = HostState.ONLINE),
            FleetHost("b", "B", state = HostState.ONLINE),
            FleetHost("c", "C", state = HostState.OFFLINE),
        )
        val snapshot = widgetSnapshot(feed(hosts, online = 2), now, ZoneOffset.UTC)
        assertEquals("2/3 online", snapshot.title)
        assertEquals("All healthy", snapshot.headline)
        assertFalse(snapshot.attention)
        assertTrue(snapshot.lines.isEmpty())
        assertEquals("Updated 09:59 · Desk", snapshot.footer)
        assertFalse(snapshot.outdated)
        assertEquals(listOf(WidgetTone.GOOD, WidgetTone.GOOD, WidgetTone.AWAY), snapshot.ring)
    }

    @Test
    fun `machines needing attention are counted and named with their first problem`() {
        val hosts = listOf(
            troubled("dell", "quickshell crashed at 04:53", "Memory usage is high"),
            FleetHost("ok", "Ok", state = HostState.ONLINE),
            troubled("pop", "chromium crashed at 03:44"),
            troubled("three", "Root disk is nearly full"),
            troubled("four", "Memory usage is high"),
            FleetHost("server", "Server", state = HostState.OFFLINE, usuallyOnline = true),
        )
        val snapshot = widgetSnapshot(feed(hosts, online = 5), now, ZoneOffset.UTC)
        assertEquals("5/6 online", snapshot.title)
        assertEquals("5 need attention", snapshot.headline)
        assertTrue(snapshot.attention)
        assertEquals(
            listOf("Dell · quickshell crashed at 04:53", "Pop · chromium crashed at 03:44", "Three · Root disk is nearly full"),
            snapshot.lines,
        )
        assertEquals(WidgetTone.ATTENTION, snapshot.ring.last())
        assertEquals("1 needs attention", widgetSnapshot(feed(listOf(hosts[0])), now, ZoneOffset.UTC).headline)
    }

    @Test
    fun `room left under the problems goes to updates restarts and a low quota`() {
        val hosts = listOf(FleetHost("a", "A", state = HostState.ONLINE), troubled("dell", "Memory usage is high"))
        val base = feed(hosts)
        val busy = base.copy(
            summary = base.summary.copy(updatesAvailable = 3, restartRequired = 1),
            agents = listOf(
                AgentQuota("codex", "Codex", remainingPercent = 64),
                AgentQuota("claude", "Claude", remainingPercent = 12),
            ),
        )
        assertEquals(
            listOf("Dell · Memory usage is high", "3 computers have updates ready", "1 computer needs a restart"),
            widgetSnapshot(busy, now, ZoneOffset.UTC).lines,
        )
        assertEquals(
            listOf("3 computers have updates ready", "1 computer needs a restart", "Claude quota: 12% left"),
            widgetNotes(busy),
        )
        assertTrue(widgetNotes(base).isEmpty())
    }

    @Test
    fun `an old snapshot says it is out of date`() {
        val hosts = listOf(FleetHost("a", "A", state = HostState.ONLINE))
        val snapshot = widgetSnapshot(feed(hosts, generatedAt = now.minusSeconds(45 * 60)), now, ZoneOffset.UTC)
        assertTrue(snapshot.outdated)
        assertEquals("Out of date · last update 09:15", snapshot.footer)
        val older = widgetSnapshot(feed(hosts, generatedAt = now.minusSeconds(30 * 3600)), now, ZoneOffset.UTC)
        assertEquals("Out of date · last update Thu 04:00", older.footer)
        assertFalse(widgetSnapshot(feed(hosts, generatedAt = now.minusSeconds(29 * 60)), now, ZoneOffset.UTC).outdated)
    }

    @Test
    fun `without a feed the widget asks for one`() {
        val snapshot = emptyWidgetSnapshot()
        assertEquals("No feed yet", snapshot.headline)
        assertTrue(snapshot.outdated)
    }

    @Test
    fun `a short widget shows fewer problem lines`() {
        assertEquals(0, FleetWidget.linesThatFit(60, 3))
        assertEquals(0, FleetWidget.linesThatFit(100, 3))
        assertEquals(1, FleetWidget.linesThatFit(110, 3))
        assertEquals(2, FleetWidget.linesThatFit(125, 3))
        assertEquals(3, FleetWidget.linesThatFit(200, 3))
        assertEquals(1, FleetWidget.linesThatFit(200, 1))
    }
}
