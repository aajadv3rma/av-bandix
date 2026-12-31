package com.avtech.avbandix

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.avtech.avbandix.data.ConnectResult
import com.avtech.avbandix.data.DaemonClient
import com.avtech.avbandix.data.Failure
import com.avtech.avbandix.data.Forcing
import com.avtech.avbandix.data.LiveReads
import com.avtech.avbandix.data.LiveSnapshot
import com.avtech.avbandix.data.LogEntry
import com.avtech.avbandix.data.ModemState
import com.avtech.avbandix.data.Plan
import com.avtech.avbandix.data.Profile
import com.avtech.avbandix.data.RAT_KEYS
import com.avtech.avbandix.data.RootSession
import com.avtech.avbandix.data.Settings
import com.avtech.avbandix.data.Step
import com.avtech.avbandix.data.Store
import com.avtech.avbandix.data.Tech
import com.avtech.avbandix.data.bandStep
import com.avtech.avbandix.data.buildSnapshot
import com.avtech.avbandix.data.planForcing
import com.avtech.avbandix.data.qmi.QmiFrame
import com.avtech.avbandix.data.qmi.SimSlotStatus
import com.avtech.avbandix.data.qmi.decodeCardStatus
import com.avtech.avbandix.data.ratStep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException

enum class Link { OFFLINE, CONNECTING, ONLINE, FAILED }

data class Sample(val time: Long, val rsrp: Double?, val snr: Double?, val technology: String, val band: String?)

/** A change being watched by the safety guard. */
data class Guard(val sim: Int, val label: String, val secondsLeft: Int, val undo: List<Step>)

data class UiState(
    val link: Link = Link.OFFLINE,
    val failure: Failure? = null,
    val failureDetail: String = "",
    val daemonVersion: String? = null,
    val sim: Int = 1,
    val simStatus: List<SimSlotStatus> = listOf(SimSlotStatus.UNKNOWN, SimSlotStatus.UNKNOWN),
    val modem: ModemState? = null,
    val live: LiveSnapshot? = null,
    val liveError: String? = null,
    val history: List<Sample> = emptyList(),
    val paused: Boolean = false,
    val busy: String? = null,
    val guard: Guard? = null,
    val message: String? = null,
    val settings: Settings = Settings(),
    val profiles: List<Profile> = emptyList(),
    val log: List<LogEntry> = emptyList(),
    val loaded: Boolean = false,
) {
    val online get() = link == Link.ONLINE
    /** Writes are allowed only with fresh modem state and nothing else running. */
    val canWrite get() = online && modem?.valid == true && modem.sim == sim && busy == null && guard == null
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val store = Store(app)
    private val root = RootSession(app)
    private val lock = Mutex()
    private var client: DaemonClient? = null
    private var poller: Job? = null
    private var guardJob: Job? = null
    private var foreground = false

    private val _ui = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = _ui

    init {
        viewModelScope.launch {
            val (settings, profiles, log) = store.load()
            _ui.update { it.copy(settings = settings, profiles = profiles, log = log, loaded = true) }
            if (settings.autoConnect) connect()
        }
    }

    // ── Connection ──────────────────────────────────────────────────────

    fun connect() {
        if (_ui.value.link == Link.CONNECTING) return
        _ui.update { it.copy(link = Link.CONNECTING, failure = null, modem = null, live = null) }
        viewModelScope.launch {
            lock.withLock {
                when (val r = withContext(Dispatchers.IO) { root.connect() }) {
                    is ConnectResult.Failed -> {
                        client = null
                        _ui.update { it.copy(link = Link.FAILED, failure = r.reason, failureDetail = r.detail) }
                        log("Connect", false, "${r.reason.title}: ${r.detail}")
                    }
                    is ConnectResult.Connected -> {
                        client = r.client
                        _ui.update { it.copy(link = Link.ONLINE, daemonVersion = r.version) }
                        log("Connect", true, "Root helper ${r.version}")
                        saveSettings(_ui.value.settings.copy(autoConnect = true))
                        readCards()
                        loadSim(_ui.value.sim)
                    }
                }
            }
        }
    }

    fun allowSocketRuleAndRetry() {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { root.allowSocketRule() }
            log("SELinux socket rule", ok, if (ok) "Added until reboot" else "No policy tool accepted it")
            if (ok) connect() else toast("No supported policy tool accepted the rule.")
        }
    }

    fun disconnect() {
        guardJob?.cancel()
        viewModelScope.launch {
            lock.withLock {
                client = null
                withContext(Dispatchers.IO) { root.shutdown() }
                _ui.update { it.copy(link = Link.OFFLINE, modem = null, live = null, guard = null, history = emptyList(), busy = null) }
                saveSettings(_ui.value.settings.copy(autoConnect = false))
                log("Disconnect", true, "Root helper stopped")
            }
        }
    }

    /** Runs a blocking exchange; a broken pipe drops the whole session. */
    private suspend fun send(cmd: String, params: Map<String, Any> = emptyMap()) = withContext(Dispatchers.IO) {
        val c = client ?: throw IOException("Not connected.")
        try {
            c.request(cmd, params)
        } catch (e: Exception) {
            client = null
            root.close()
            _ui.update {
                it.copy(link = Link.FAILED, failure = Failure.OTHER, failureDetail = e.message ?: "Connection lost", modem = null, live = null)
            }
            throw IOException(e.message ?: "Connection lost")
        }
    }

    private suspend fun readCards() {
        runCatching {
            val rx = send("uim_card_status").uimRx ?: return
            val status = decodeCardStatus(QmiFrame.parseHex(rx)) ?: return
            _ui.update { it.copy(simStatus = listOf(status.statusOf(1), status.statusOf(2))) }
        }
    }

    /** Caller holds [lock]. */
    private suspend fun loadSim(sim: Int) {
        runCatching {
            val r = send("sim_set", mapOf("sim" to sim))
            if (!r.ok) {
                _ui.update { it.copy(modem = null) }
                toast("SIM $sim: ${r.message}")
                log("Read SIM $sim", false, r.message)
            } else {
                _ui.update { it.copy(modem = r.state) }
            }
        }.onFailure { log("Read SIM $sim", false, it.message.orEmpty()) }
    }

    fun selectSim(sim: Int) {
        val s = _ui.value
        if (sim == s.sim || s.busy != null || s.guard != null) return
        _ui.update { it.copy(sim = sim, modem = null, live = null, history = emptyList(), liveError = null) }
        if (s.online) viewModelScope.launch { lock.withLock { loadSim(sim) } }
    }

    fun refresh() {
        if (!_ui.value.online || _ui.value.busy != null) return
        viewModelScope.launch {
            _ui.update { it.copy(busy = "Reading modem…") }
            lock.withLock {
                readCards()
                loadSim(_ui.value.sim)
                poll()
            }
            _ui.update { it.copy(busy = null) }
        }
    }

    // ── Live monitoring ─────────────────────────────────────────────────

    fun setForeground(v: Boolean) {
        foreground = v
        poller?.cancel()
        if (!v) return
        poller = viewModelScope.launch {
            while (isActive) {
                val s = _ui.value
                if (s.online && !s.paused && s.busy == null) lock.withLock { poll() }
                delay(2000)
            }
        }
    }

    fun togglePaused() = _ui.update { it.copy(paused = !it.paused) }

    /** Caller holds [lock]. */
    private suspend fun poll() {
        val sim = _ui.value.sim
        if (client == null) return
        runCatching {
            val r = send("nas_read", mapOf("sim" to sim, "reads" to LiveReads.ROUND))
            val reads = r.reads
            if (!r.ok || reads == null) {
                _ui.update { it.copy(liveError = r.message, live = null) }
                return
            }
            val snap = buildSnapshot(sim, reads, System.currentTimeMillis())
            _ui.update {
                if (it.sim != sim) it else {
                    val p = snap.primary
                    it.copy(
                        live = snap, liveError = null,
                        history = (it.history + Sample(snap.takenAt, p?.rsrp, p?.snr, snap.technology, p?.band)).takeLast(600),
                    )
                }
            }
        }.onFailure { e -> _ui.update { it.copy(liveError = e.message) } }
    }

    // ── Writes ──────────────────────────────────────────────────────────

    /**
     * Runs [steps] in order, stopping at the first failure, then re-reads the
     * modem. With [undo] non-empty and the guard enabled, watches for loss of
     * service and runs [undo] if it doesn't come back.
     */
    private fun execute(label: String, steps: List<Step>, undo: List<Step> = emptyList(), notes: List<String> = emptyList()) {
        if (!_ui.value.canWrite) return
        if (steps.isEmpty()) {
            toast(notes.firstOrNull() ?: "Already matches the modem. Nothing to change.")
            return
        }
        val sim = _ui.value.sim
        _ui.update { it.copy(busy = label) }
        viewModelScope.launch {
            var applied = 0
            var error: String? = null
            var wasInService = false
            lock.withLock {
                poll()
                wasInService = _ui.value.live?.inService == true
                for (step in steps) {
                    try {
                        val r = send(step.cmd, step.params)
                        log(step.label, r.ok, r.message)
                        r.state?.let { st -> _ui.update { it.copy(modem = st) } }
                        if (!r.ok) {
                            error = "${step.label}: ${r.message}"
                            break
                        }
                        applied++
                    } catch (e: IOException) {
                        error = e.message
                        log(step.label, false, e.message.orEmpty())
                        break
                    }
                }
                if (client != null) {
                    delay(700) // the modem stores some settings asynchronously
                    runCatching {
                        send("query").state?.let { st -> _ui.update { it.copy(modem = st) } }
                        send("query_lte_cell_lock")
                        send("query_nr_cell_lock").state?.let { st -> _ui.update { it.copy(modem = st) } }
                    }
                }
            }
            _ui.update { it.copy(busy = null) }
            val extra = if (notes.isEmpty()) "" else " " + notes.joinToString(" ")
            toast(
                when {
                    error == null -> "$label: accepted by the modem.$extra"
                    applied > 0 -> "Partly applied ($applied of ${steps.size}). $error"
                    else -> error!!
                }
            )
            val s = _ui.value
            if (applied > 0 && undo.isNotEmpty() && s.settings.safetyGuard && s.online) {
                if (wasInService) watch(Guard(sim, label, GUARD_SECONDS, undo))
                else log("Safety guard", true, "Not armed: there was no service before the change")
            }
        }
    }

    private fun watch(guard: Guard) {
        _ui.update { it.copy(guard = guard) }
        guardJob = viewModelScope.launch {
            var good = 0
            val start = SystemClock.elapsedRealtime()
            while (true) {
                delay(1000)
                val elapsed = ((SystemClock.elapsedRealtime() - start) / 1000).toInt()
                _ui.update { it.copy(guard = it.guard?.copy(secondsLeft = (GUARD_SECONDS - elapsed).coerceAtLeast(0))) }
                // Give the modem time to act before believing "in service".
                if (elapsed >= 8 && elapsed % 2 == 0) {
                    lock.withLock { poll() }
                    good = if (_ui.value.live?.inService == true) good + 1 else 0
                    if (good >= 3) {
                        _ui.update { it.copy(guard = null) }
                        log("Safety guard", true, "Service confirmed after ${guard.label}")
                        return@launch
                    }
                }
                if (elapsed >= GUARD_SECONDS) break
                if (!_ui.value.online) {
                    _ui.update { it.copy(guard = null) }
                    return@launch
                }
            }
            revert(guard, "no service within $GUARD_SECONDS s")
        }
    }

    private suspend fun revert(guard: Guard, why: String) {
        _ui.update { it.copy(guard = null, busy = "Restoring previous settings…") }
        var failures = 0
        lock.withLock {
            for (step in guard.undo) {
                val ok = runCatching {
                    val r = send(step.cmd, step.params)
                    log("Revert · ${step.label}", r.ok, r.message)
                    r.state?.let { st -> _ui.update { it.copy(modem = st) } }
                    r.ok
                }.getOrDefault(false)
                if (!ok) failures++
            }
            if (client != null) runCatching { send("query").state?.let { st -> _ui.update { it.copy(modem = st) } } }
        }
        _ui.update { it.copy(busy = null) }
        toast(
            if (failures == 0) "Previous settings restored ($why)."
            else "Restore had $failures failed step(s). Check the activity log."
        )
    }

    fun keepChange() {
        guardJob?.cancel()
        _ui.value.guard?.let { log("Safety guard", true, "Kept ${it.label}") }
        _ui.update { it.copy(guard = null) }
    }

    fun revertNow() {
        val g = _ui.value.guard ?: return
        guardJob?.cancel()
        viewModelScope.launch { revert(g, "requested") }
    }

    /** Commands that put RAT, bands and NR mode back to [f]. */
    private fun undoFor(f: Forcing, m: ModemState): List<Step> = buildList {
        if (f.gsm.isNotEmpty()) add(bandStep(Tech.GSM, f.gsm))
        if (f.wcdma.isNotEmpty()) add(bandStep(Tech.WCDMA, f.wcdma))
        if (f.lte.isNotEmpty()) add(bandStep(Tech.LTE, f.lte))
        if (m.independentNr == true) {
            if (f.nrSa.isNotEmpty()) add(bandStep(Tech.NR_SA, f.nrSa))
            if (f.nrNsa.isNotEmpty()) add(bandStep(Tech.NR_NSA, f.nrNsa))
        } else {
            val union = (f.nrSa + f.nrNsa).distinct()
            if (union.isNotEmpty()) add(bandStep(Tech.NR, union))
        }
        f.nrMode?.let { add(Step("NR mode", "mode_set", mapOf("mode" to it))) }
        if (f.rats.isNotEmpty()) add(ratStep(f.rats))
    }

    /** Applies edited band selections and/or RATs and NR mode in one go. */
    fun applyForcing(target: Forcing, label: String = "Band & RAT change") {
        val m = _ui.value.modem ?: return
        val plan: Plan = planForcing(target, m)
        // Undo only what the plan touches.
        val touched = plan.steps.map { it.cmd }.toSet()
        val undo = undoFor(m.forcing(), m).filter { it.cmd in touched }
        execute(label, plan.steps, undo, plan.notes)
    }

    fun lockCell(step: Step) {
        // Recovery is always "clear": an earlier lock can't be re-created reliably
        // (LTE EARFCNs read back truncated and multi-PCI NR members aren't reported).
        val lte = step.cmd.startsWith("lte")
        val clear = if (lte) Step("Clear LTE cell lock", "lte_cell_lock_clear") else Step("Clear NR cell lock", "nr_cell_lock_clear")
        execute(step.label, listOf(step), listOf(clear))
    }

    fun clearLteLock() = execute("Clear LTE cell lock", listOf(Step("Clear LTE cell lock", "lte_cell_lock_clear")))

    fun clearNrLock() = execute("Clear NR cell lock", listOf(Step("Clear NR cell lock", "nr_cell_lock_clear")))

    fun setPlmn(mcc: Int, mnc: Int) = execute(
        "Manual PLMN $mcc-$mnc",
        listOf(Step("Manual PLMN $mcc-$mnc", "plmn_lock_set", mapOf("mcc" to mcc, "mnc" to mnc))),
        listOf(Step("Automatic network selection", "plmn_lock_clear")),
    )

    fun clearPlmn() = execute("Automatic network selection", listOf(Step("Automatic network selection", "plmn_lock_clear")))

    fun setUsage(mode: String) = execute(
        "Usage preference",
        listOf(Step("${mode.replaceFirstChar { it.uppercase() }}-centric usage", "usage_pref_set", mapOf("mode" to mode))),
    )

    fun reattach() = execute("Network re-attach", listOf(Step("Re-attach", "reattach")))

    fun resetBands() = execute("Restore hardware bands", listOf(Step("Restore hardware bands", "reset")))

    /** Every restriction the app can set, lifted. */
    fun restoreEverything() {
        val m = _ui.value.modem ?: return
        val hw = m.hardware
        val rats = RAT_KEYS.filter {
            hw == null || when (it) {
                "gsm" -> hw.gsm; "wcdma" -> hw.wcdma; "lte" -> hw.lte; else -> hw.nr
            }.isNotEmpty()
        }.toSet()
        execute(
            "Full restore",
            buildList {
                if (m.lteLocks.isNotEmpty()) add(Step("Clear LTE cell lock", "lte_cell_lock_clear"))
                if (m.nrLock.active) add(Step("Clear NR cell lock", "nr_cell_lock_clear"))
                add(Step("Restore hardware bands", "reset"))
                add(ratStep(rats, "Allow all radio technologies"))
                if (m.manualPlmn != null) add(Step("Automatic network selection", "plmn_lock_clear"))
                if (m.nrMode != null && m.nrMode != "both") add(Step("NR mode SA + NSA", "mode_set", mapOf("mode" to "both")))
            },
        )
    }

    // ── Profiles, settings, log ─────────────────────────────────────────

    fun saveProfile(name: String) {
        val m = _ui.value.modem ?: return
        val p = Profile(System.currentTimeMillis(), name.trim(), m.forcing(), m.sim)
        updateProfiles(_ui.value.profiles + p)
        toast("Saved \"${p.name}\".")
    }

    fun deleteProfile(id: Long) = updateProfiles(_ui.value.profiles.filterNot { it.id == id })

    fun applyProfile(p: Profile) = applyForcing(p.forcing, "Profile \"${p.name}\"")

    private fun updateProfiles(list: List<Profile>) {
        _ui.update { it.copy(profiles = list) }
        viewModelScope.launch { store.saveProfiles(list) }
    }

    fun saveSettings(s: Settings) {
        _ui.update { it.copy(settings = s) }
        viewModelScope.launch { store.save(s) }
    }

    fun clearLog() {
        _ui.update { it.copy(log = emptyList()) }
        viewModelScope.launch { store.saveLog(emptyList()) }
    }

    private fun log(action: String, ok: Boolean, detail: String) {
        val e = LogEntry(System.currentTimeMillis(), _ui.value.sim, action, ok, detail)
        _ui.update { it.copy(log = (listOf(e) + it.log).take(200)) }
        viewModelScope.launch { store.saveLog(_ui.value.log) }
    }

    private fun toast(m: String) = _ui.update { it.copy(message = m) }

    fun messageShown() = _ui.update { it.copy(message = null) }

    override fun onCleared() {
        client = null
        Thread { root.shutdown() }.start()
    }

    private companion object {
        const val GUARD_SECONDS = 30
    }
}
