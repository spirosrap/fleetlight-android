package app.fleetlight.mobile.data

import java.time.Instant

/** A timer or scheduled agent observed on one host. Separate from update operations in progress. */
data class ScheduledJob(
    val id: String,
    val name: String,
    val state: String = "unknown",
    val lastResult: String? = null,
    val custom: Boolean? = null,
    val scheduled: Boolean? = null,
    val alerting: Boolean = false,
    val quiet: Boolean = false,
    val runningLong: Boolean = false,
    val schedule: String? = null,
    val detail: String? = null,
    val reason: String? = null,
    val lastRunAt: Instant? = null,
    val nextRunAt: Instant? = null,
    val lastSuccessAt: Instant? = null,
    val failuresInARow: Int? = null,
)

/**
 * What an observer shows beyond a machine's state: who is using it, what it is busy with, what is installed.
 * Every part is optional in the feed, so an older observer simply leaves these empty.
 */
data class HostPresence(
    val summary: String? = null,
    val inUse: Boolean = false,
    val rows: List<PresenceRow> = emptyList(),
)

data class PresenceRow(
    val title: String,
    val detail: String? = null,
    val active: Boolean = false,
)

/** How long tasks waited for a resource. [level] is "ok", "warning" or "bad". */
data class PressureRow(
    val name: String,
    val percent: Double? = null,
    val detail: String? = null,
    val level: String = "ok",
)

data class StorageVolume(
    val mount: String,
    val percent: Double,
    val freeBytes: Long? = null,
    val totalBytes: Long? = null,
    val memory: Boolean = false,
)

/** A program among the busiest ([percent] of one core) or the largest ([bytes] of memory). */
data class ProgramUse(
    val name: String,
    val percent: Double? = null,
    val bytes: Long? = null,
    val count: Int = 1,
)

/**
 * A program that crashed since boot. A newer observer also says what it was running ([command]), where it was
 * started ([origin]) and how it ended ([reason]).
 */
data class CrashedProgram(
    val name: String,
    val count: Int = 1,
    val lastAt: Instant? = null,
    val command: String? = null,
    val origin: String? = null,
    val reason: String? = null,
)

data class HostStability(
    val since: Instant? = null,
    val crashCount: Int? = null,
    val crashes: List<CrashedProgram> = emptyList(),
    val crashAlert: Boolean = false,
    val crashesDismissedAt: Instant? = null,
    val oomKills: Int? = null,
    val oomLastAt: Instant? = null,
    val loggedErrors: Int? = null,
    val loggedErrorsCapped: Boolean = false,
    val loggedErrorSources: String? = null,
)

/**
 * One program on one machine. [tone] is the observer's verdict: "current", "ready" (an update is on its way),
 * "waiting" (released, but not yet offered to this machine), "stuck" (nothing is going to install it),
 * "absent" or "unknown".
 */
data class HostApplication(
    val kind: String,
    val name: String,
    val installed: String? = null,
    val latest: String? = null,
    val tone: String = "unknown",
    val detail: String? = null,
    val method: String? = null,
    val since: Instant? = null,
)

data class QuotaWindow(
    val label: String,
    val remainingPercent: Int,
    val resetAt: Instant? = null,
)

/** Remaining allowance of a coding agent signed in on the observer. */
data class AgentQuota(
    val id: String,
    val name: String,
    val state: String = "unknown",
    val plan: String? = null,
    val remainingPercent: Int? = null,
    val detail: String? = null,
    val stale: String? = null,
    val windows: List<QuotaWindow> = emptyList(),
    val renewalAt: Instant? = null,
    val renewalEnds: Boolean = false,
    val checkedAt: Instant? = null,
)

data class WatchedSite(
    val id: String,
    val name: String,
    val state: String = "unknown",
    val detail: String? = null,
    val issues: List<String> = emptyList(),
    val checkedAt: Instant? = null,
    val generatedAt: Instant? = null,
    val productCount: Int? = null,
    val collectionMethod: String? = null,
)

data class SoftwareGroup(
    val name: String,
    val latest: String? = null,
    val detail: String? = null,
    val reason: String? = null,
    val hosts: List<String> = emptyList(),
    val installed: List<String> = emptyList(),
    val since: Instant? = null,
)

data class RecentInstall(
    val title: String,
    val hosts: List<String> = emptyList(),
    val at: Instant? = null,
    val packages: Int? = null,
)

/** The observer's software table in brief. [tone] is "ok", "attention" or "offline". */
data class SoftwareSummary(
    val headline: String,
    val tone: String = "ok",
    val summary: String? = null,
    val current: Int = 0,
    val ready: Int = 0,
    val waiting: Int = 0,
    val stuck: Int = 0,
    val stuckGroups: List<SoftwareGroup> = emptyList(),
    val readyGroups: List<SoftwareGroup> = emptyList(),
    val waitingGroups: List<SoftwareGroup> = emptyList(),
    val recent: List<RecentInstall> = emptyList(),
)

/** An update or restart the observer is carrying out right now. */
data class RunningJob(
    val hostId: String,
    val hostName: String,
    val kind: String = "",
    val name: String = "software",
    val phase: String? = null,
    val startedAt: Instant? = null,
)

data class HeldPackage(
    val change: String,
    val reason: String? = null,
)
