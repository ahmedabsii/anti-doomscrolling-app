package app.sip.sessions.session

private const val WARNING_LEAD_MS = 120_000L

/** How long an emergency token opens a cooling group. */
const val EMERGENCY_MS = 120_000L

private data class RunningUse(val groupId: Long, val packageName: String, val since: Long)

/**
 * The session rules, with no Android code. Callers report what happened and carry out the
 * returned actions, then wake it at [nextDeadline].
 */
class SessionEngine(
    groups: List<GroupRules>,
    states: Map<Long, GroupState> = emptyMap(),
) {
    private val groups = groups.associateBy(GroupRules::id)
    private val states = states.toMutableMap()

    private var foregroundPackage: String? = null
    private var foregroundExempt = false

    /** An app was opened, or its free screen left, and the rules haven't met it yet. Kept while the phone is locked. */
    private var justOpened = false
    private var screenOn = true
    private var inCall = false

    /** The last group app open during a call. Coming back from behind the call screen isn't reaching for it. */
    private var openInCall: String? = null
    private var running: RunningUse? = null

    val isRunning: Boolean get() = running != null

    /** The group whose timer is running now, if any. */
    val runningGroupId: Long? get() = running?.groupId

    fun onForeground(packageName: String?, exempt: Boolean = false, now: Long): List<SessionAction> =
        update(now) {
            if (packageName != foregroundPackage) {
                // The first app heard of after a start was already open, so nobody has just reached for it.
                justOpened = foregroundPackage != null && !inCall && packageName != openInCall
                // Only the first app to come forward after a call can have been behind its screen.
                if (!inCall) openInCall = null
            } else if (foregroundExempt && !exempt) {
                justOpened = true
            }
            foregroundPackage = packageName
            foregroundExempt = exempt
        }

    fun onScreen(on: Boolean, now: Long): List<SessionAction> = update(now) { screenOn = on }

    fun onCall(active: Boolean, now: Long): List<SessionAction> = update(now) { inCall = active }

    fun onTimerDue(now: Long): List<SessionAction> = update(now, coverBlocked = false) {}

    /** Whether an emergency token could open this group right now. */
    fun canOpenForEmergency(groupId: Long, now: Long): Boolean {
        val state = state(groupId)
        return (state.cooldownEndsAt ?: 0) > now && state.emergencyEndsAt == null
    }

    /** Opens a cooling group for [EMERGENCY_MS]. The cooldown keeps its end time. */
    fun onEmergency(groupId: Long, now: Long): List<SessionAction> = update(now) {
        if (canOpenForEmergency(groupId, now)) states[groupId] = state(groupId).copy(emergencyEndsAt = now + EMERGENCY_MS)
    }

    fun isOpenForEmergency(groupId: Long, now: Long): Boolean = (state(groupId).emergencyEndsAt ?: 0) > now

    fun state(groupId: Long): GroupState = states[groupId] ?: GroupState()

    fun states(): Map<Long, GroupState> = states.toMap()

    fun remainingMs(groupId: Long, now: Long): Long {
        val rules = groups.getValue(groupId)
        val runningMs = running?.takeIf { it.groupId == groupId }?.let { now - it.since } ?: 0
        return (rules.sessionMs - state(groupId).usedMs - runningMs).coerceAtLeast(0)
    }

    fun canEdit(groupId: Long, now: Long): Boolean {
        val endsAt = state(groupId).cooldownEndsAt
        return endsAt == null || now >= endsAt
    }

    fun nextDeadline(): Long? = groups.values.mapNotNull(::deadlineFor).minOrNull()

    private fun update(
        now: Long,
        coverBlocked: Boolean = true,
        change: () -> Unit,
    ): List<SessionAction> = buildList {
        recordRunningUse(now)
        endCooldowns(now)
        val reclosed = endEmergencies(now)
        refillRestedGroups(now)
        change()
        if (inCall && groupOnScreen() != null) openInCall = foregroundPackage
        warnNearTheEnd()
        val kicked = startDueCooldowns(now)
        applyForeground(now, coverBlocked && kicked.isEmpty(), reclosed)
        if (screenOn) justOpened = false
    }

    private fun MutableList<SessionAction>.recordRunningUse(now: Long) {
        val use = running ?: return
        val rules = groups.getValue(use.groupId)
        val state = state(use.groupId)
        val ms = (now - use.since).coerceAtMost(rules.sessionMs - state.usedMs)
        if (ms > 0) add(SessionAction.RecordUsage(use.groupId, use.packageName, ms))
        states[use.groupId] = state.copy(usedMs = state.usedMs + ms, lastActiveAt = now)
        running = use.copy(since = now)
    }

    private fun MutableList<SessionAction>.endCooldowns(now: Long) {
        states.filterValues { it.cooldownEndsAt != null && now >= it.cooldownEndsAt }.keys.forEach { id ->
            states[id] = GroupState()
            add(SessionAction.CooldownEnded(id))
        }
    }

    private fun endEmergencies(now: Long): Set<Long> {
        val over = states.filterValues { it.emergencyEndsAt != null && now >= it.emergencyEndsAt }.keys
        over.forEach { id -> states[id] = state(id).copy(emergencyEndsAt = null) }
        return over
    }

    private fun refillRestedGroups(now: Long) {
        groups.values
            .filter { it.id != running?.groupId && hasRested(it, now) }
            .forEach { states[it.id] = GroupState() }
    }

    private fun hasRested(rules: GroupRules, now: Long): Boolean {
        val state = state(rules.id)
        val lastActiveAt = state.lastActiveAt ?: return false
        return state.cooldownEndsAt == null && now - lastActiveAt >= rules.resetBreakMs
    }

    private fun MutableList<SessionAction>.warnNearTheEnd() {
        val rules = groups[running?.groupId] ?: return
        val state = state(rules.id)
        val warnAt = rules.sessionMs - WARNING_LEAD_MS
        if (state.warned || warnAt <= 0 || state.usedMs < warnAt || state.usedMs >= rules.sessionMs) return
        states[rules.id] = state.copy(warned = true)
        add(SessionAction.WarnTwoMinutes(rules.id))
    }

    private fun MutableList<SessionAction>.startDueCooldowns(now: Long): List<GroupRules> {
        if (inCall) return emptyList()
        val due = groups.values.filter {
            val state = state(it.id)
            state.cooldownEndsAt == null && state.usedMs >= it.sessionMs
        }
        due.forEach { rules ->
            val endsAt = now + rules.cooldownMs
            states[rules.id] = state(rules.id).copy(cooldownEndsAt = endsAt)
            add(SessionAction.StartCooldown(rules.id, endsAt, showSoothing = groupOnScreen() == rules))
        }
        return due
    }

    private fun MutableList<SessionAction>.applyForeground(now: Long, coverBlocked: Boolean, reclosed: Set<Long>) {
        val rules = groupOnScreen()
        val packageName = foregroundPackage
        if (rules == null || packageName == null) {
            running = null
            return
        }
        val state = state(rules.id)
        if (state.cooldownEndsAt != null) {
            running = null
            if (state.emergencyEndsAt != null) return
            // When an emergency token runs out, the block comes back at once.
            if ((coverBlocked || rules.id in reclosed) && !inCall) {
                add(SessionAction.ShowBlocked(rules.id, packageName, state.cooldownEndsAt, attempt = justOpened))
            }
            return
        }
        val alreadyRunning = running?.groupId == rules.id
        if (!alreadyRunning && state.usedMs == 0L) add(SessionAction.SessionStarted(rules.id))
        running = RunningUse(rules.id, packageName, running?.since?.takeIf { alreadyRunning } ?: now)
    }

    private fun groupOnScreen(): GroupRules? {
        val packageName = foregroundPackage ?: return null
        if (!screenOn || foregroundExempt) return null
        return groups.values.firstOrNull { packageName in it.packages }
    }

    private fun deadlineFor(rules: GroupRules): Long? {
        val state = state(rules.id)
        val use = running?.takeIf { it.groupId == rules.id }
        return when {
            state.cooldownEndsAt != null -> minOf(state.cooldownEndsAt, state.emergencyEndsAt ?: Long.MAX_VALUE)
            use != null -> runningDeadline(rules, state, use)
            state.usedMs > 0 -> state.lastActiveAt?.plus(rules.resetBreakMs)
            else -> null
        }
    }

    private fun runningDeadline(rules: GroupRules, state: GroupState, use: RunningUse): Long? {
        if (inCall && state.usedMs >= rules.sessionMs) return null
        val startedAt = use.since - state.usedMs
        val warnAt = rules.sessionMs - WARNING_LEAD_MS
        return startedAt + if (!state.warned && warnAt > 0) warnAt else rules.sessionMs
    }
}
