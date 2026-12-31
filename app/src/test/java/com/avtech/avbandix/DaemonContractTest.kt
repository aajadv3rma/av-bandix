package com.avtech.avbandix

import com.avtech.avbandix.data.DaemonClient
import com.avtech.avbandix.data.LiveReads
import com.avtech.avbandix.data.LockInput
import com.avtech.avbandix.data.LockKind
import com.avtech.avbandix.data.LockResult
import com.avtech.avbandix.data.Tech
import com.avtech.avbandix.data.buildLock
import com.avtech.avbandix.data.buildSnapshot
import com.avtech.avbandix.data.planForcing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** The app's client against the daemon's real C code, over a fake modem. */
class DaemonContractTest {
    private val token = "0123456789abcdef0123456789abcdef"

    private fun session(rejectIndependent: Boolean = false, block: (DaemonClient) -> Unit) {
        val script = File("../daemon/test/build-host.sh").absoluteFile
        val bin = File.createTempFile("fakedaemon", "")
        val built = runCatching {
            ProcessBuilder("sh", script.path, bin.path).inheritIO().start().waitFor() == 0
        }.getOrDefault(false)
        assumeTrue("needs a Linux host with gcc", built)
        val tokenFile = File.createTempFile("token", "").apply { writeText(token) }
        val pb = ProcessBuilder(bin.path, "-uid", "0", "-tokenfile", tokenFile.path)
        if (rejectIndependent) pb.environment()["FAKE_REJECT_INDEPENDENT"] = "1"
        val p = pb.start()
        try {
            block(DaemonClient(p.inputStream.bufferedReader(), p.outputStream.bufferedWriter(), token))
        } finally {
            p.destroy()
            bin.delete(); File(bin.path + ".c").delete(); tokenFile.delete()
        }
    }

    @Test
    fun readsStateAndAppliesAPlan() = session { c ->
        val first = c.request("sim_set", mapOf("sim" to 1))
        assertTrue(first.message, first.ok)
        val m = first.state!!
        assertEquals(setOf("wcdma", "lte", "nr"), m.rats)
        assertEquals(listOf(1, 3, 7, 28), m.hardware!!.lte)
        assertEquals(listOf(41, 77, 78), m.hardware!!.nr)
        assertEquals(listOf(850, 900, 1800), m.gsm)
        assertEquals(listOf(1, 5), m.wcdma)
        assertEquals(true, m.independentNr)
        assertEquals("both", m.nrMode)

        val target = m.forcing().copy(rats = setOf("lte", "nr"), lte = listOf(3, 28, 99), nrSa = listOf(78), nrMode = "sa")
        val plan = planForcing(target, m)
        assertTrue(plan.notes.any { "B99" in it })
        plan.steps.forEach { val r = c.request(it.cmd, it.params); assertTrue(it.label + r.message, r.ok) }
        val after = c.request("query").state!!
        assertEquals(listOf(3, 28), after.lte)
        assertEquals(listOf(78), after.nrSa)
        assertEquals(listOf(41, 77, 78), after.nrNsa)
        assertEquals(setOf("lte", "nr"), after.rats)
        assertEquals("sa", after.nrMode)

        // SIM 2 keeps its own configuration.
        assertEquals(listOf(1, 3, 7, 28), c.request("sim_set", mapOf("sim" to 2)).state!!.lte)
        c.request("sim_set", mapOf("sim" to 1))
        assertTrue(c.request("reset").ok)
        assertEquals(listOf(1, 3, 7, 28), c.request("query").state!!.lte)
    }

    @Test
    fun unsupportedBandsAreRejectedByTheHelper() = session { c ->
        val r = c.request(Tech.LTE.command, mapOf("bands" to listOf(3, 66)))
        assertFalse(r.ok)
        assertEquals("validation", r.stage)
        assertTrue(r.message, "66" in r.message)
    }

    @Test
    fun combinedNrIsUsedWhenIndependentMasksAreRejected() = session(rejectIndependent = true) { c ->
        val m = c.request("query").state!!
        assertEquals(false, m.independentNr)
        val plan = planForcing(m.forcing().copy(nrSa = listOf(78), nrNsa = listOf(78)), m)
        assertEquals(listOf("nr_set"), plan.steps.map { it.cmd })
        val direct = c.request("nr_sa_set", mapOf("bands" to listOf(78)))
        assertEquals("modem_rejected", direct.stage)
    }

    @Test
    fun cellLocksRoundTrip() = session { c ->
        fun send(kind: LockKind, input: LockInput) =
            (buildLock(kind, input) as LockResult.Ok).step.let { c.request(it.cmd, it.params) }

        assertTrue(send(LockKind.LTE, LockInput(channel = "1300", pcis = "12, 40")).ok)
        val lte = c.request("query_lte_cell_lock").state!!
        assertEquals(listOf(12 to 1300, 40 to 1300), lte.lteLocks.map { it.pci to it.earfcn })
        assertTrue(c.request("lte_cell_lock_clear").ok)
        assertTrue(c.request("query_lte_cell_lock").state!!.lteLocks.isEmpty())

        assertTrue(send(LockKind.NR_PCI, LockInput("632628", "321", "30", "78")).ok)
        val nr = c.request("query_nr_cell_lock").state!!.nrLock
        assertTrue(nr.active)
        assertTrue(nr.description, "PCI 321" in nr.description && "n78" in nr.description)
        assertTrue(c.request("nr_cell_lock_clear").ok)
        assertFalse(c.request("query_nr_cell_lock").state!!.nrLock.active)
    }

    @Test
    fun plmnUsageAndAttach() = session { c ->
        assertTrue(c.request("plmn_lock_set", mapOf("mcc" to 302, "mnc" to 720)).ok)
        assertEquals("302-720", c.request("query").state!!.manualPlmn)
        assertTrue(c.request("plmn_lock_clear").ok)
        assertEquals(null, c.request("query").state!!.manualPlmn)
        assertTrue(c.request("usage_pref_set", mapOf("mode" to "data")).ok)
        assertEquals("data", c.request("query").state!!.usage)
        assertTrue(c.request("reattach").ok)
    }

    @Test
    fun liveReadsDecode() = session { c ->
        val r = c.request("nas_read", mapOf("sim" to 1, "reads" to LiveReads.ROUND))
        assertTrue(r.message, r.ok)
        val snap = buildSnapshot(1, r.reads!!, 0)
        assertEquals("LTE", snap.technology)
        assertEquals(true, snap.inService)
        assertEquals(-97.0, snap.primary!!.rsrp!!, 0.0)
        assertEquals(8.5, snap.primary!!.snr!!, 1e-9)
        assertEquals(null, snap.primary!!.band) // not reported, so not invented
    }

    @Test
    fun manualLockInputIsValidated() {
        assertTrue(buildLock(LockKind.LTE, LockInput(channel = "1300", pcis = "504")) is LockResult.Error)
        assertTrue(buildLock(LockKind.LTE, LockInput(channel = "", pcis = "1")) is LockResult.Error)
        assertTrue(buildLock(LockKind.LTE, LockInput(channel = "1", pcis = "1,x")) is LockResult.Error)
        assertTrue(buildLock(LockKind.NR_GNB, LockInput(gnbs = "16777216", idBits = "24")) is LockResult.Error)
        assertTrue(buildLock(LockKind.NR_GNB, LockInput(gnbs = "1234", idBits = "24")) is LockResult.Ok)
    }
}
