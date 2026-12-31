package com.avtech.avbandix.data

import com.avtech.avbandix.data.qmi.ArfcnList
import com.avtech.avbandix.data.qmi.CellLocation
import com.avtech.avbandix.data.qmi.LteCaInfo
import com.avtech.avbandix.data.qmi.LteMeas
import com.avtech.avbandix.data.qmi.NasBands
import com.avtech.avbandix.data.qmi.NasMsg
import com.avtech.avbandix.data.qmi.NasRadioIf
import com.avtech.avbandix.data.qmi.NasServiceStatus
import com.avtech.avbandix.data.qmi.Plmn
import com.avtech.avbandix.data.qmi.QmiFrame
import com.avtech.avbandix.data.qmi.Rat
import com.avtech.avbandix.data.qmi.RfBand
import com.avtech.avbandix.data.qmi.ScellState
import com.avtech.avbandix.data.qmi.SigInfo
import com.avtech.avbandix.data.qmi.SysInfo
import com.avtech.avbandix.data.qmi.decodeArfcnList
import com.avtech.avbandix.data.qmi.decodeCellLocation
import com.avtech.avbandix.data.qmi.decodeHomeNetwork
import com.avtech.avbandix.data.qmi.decodeLteCaInfo
import com.avtech.avbandix.data.qmi.decodeRfBandInfo
import com.avtech.avbandix.data.qmi.decodeSigInfo
import com.avtech.avbandix.data.qmi.decodeSysInfo

data class Cell(
    val role: String,
    val rat: Rat,
    val band: String?,
    val channel: Long?,
    val pci: Int?,
    val bandwidthMhz: Double?,
    val rsrp: Double?,
    val rsrq: Double?,
    val snr: Double?,
)

data class Neighbor(val rat: Rat, val channel: Long, val pci: Int?, val rsrp: Double?, val rsrq: Double?)

data class LiveSnapshot(
    val sim: Int,
    val takenAt: Long,
    /** null when the service-information read itself failed. */
    val inService: Boolean?,
    val technology: String,
    val operator: String?,
    val plmn: String?,
    val roaming: Boolean?,
    val tac: Int?,
    val cellId: Long?,
    val lteRssi: Int?,
    val cells: List<Cell>,
    val neighbors: List<Neighbor>,
    /** NR-ARFCNs the modem lists as neighbours or serving. */
    val nrArfcns: List<Long>,
    val nrScsKhz: Int?,
    val failedReads: List<String>,
) {
    val primary: Cell? get() = cells.firstOrNull()
}

object LiveReads {
    val ROUND = listOf("004d", "004f", "0043", "0031", "00d2", "00ac", "0025")
}

/** Builds a snapshot from real response frames. Anything absent stays null. */
fun buildSnapshot(sim: Int, reads: List<NasReadRaw>, time: Long): LiveSnapshot {
    val failed = mutableListOf<String>()
    fun <T> decode(msg: Int, name: String, block: (QmiFrame) -> T): T? {
        val r = reads.firstOrNull { it.msg == msg } ?: return null
        val value = if (r.status == "ok" && r.rx != null) {
            runCatching { QmiFrame.parseHex(r.rx).takeIf { it.ok }?.let { block(it) } }.getOrNull()
        } else null
        if (value == null) failed += name
        return value
    }

    val sys: SysInfo? = decode(NasMsg.SYS_INFO, "Service", ::decodeSysInfo)
    val sig: SigInfo? = decode(NasMsg.SIG_INFO, "Signal", ::decodeSigInfo)
    val loc: CellLocation? = decode(NasMsg.CELL_LOCATION, "Cell location", ::decodeCellLocation)
    val rf: List<RfBand> = decode(NasMsg.RF_BAND_INFO, "RF band", ::decodeRfBandInfo).orEmpty()
    val arfcn: ArfcnList? = decode(NasMsg.ARFCN_LIST, "Frequencies", ::decodeArfcnList)
    val ca: LteCaInfo? = decode(NasMsg.LTE_CA_INFO, "Carrier aggregation", ::decodeLteCaInfo)
    val home = decode(NasMsg.HOME_NETWORK, "Home network") { decodeHomeNetwork(it) }

    val lteOn = sys?.inService(Rat.LTE) == true
    val nrSa = sys?.inService(Rat.NR) == true && !lteOn
    val nrNsa = lteOn && (sig?.nrRsrp != null || sys?.inService(Rat.NR) == true)
    val inService = sys?.let { s -> s.status.values.any { it.status == NasServiceStatus.SERVICE } }
    val technology = when {
        sys == null -> "Unknown"
        nrSa -> "5G SA"
        nrNsa -> "5G NSA"
        lteOn -> "LTE"
        sys.inService(Rat.WCDMA) -> "3G"
        sys.inService(Rat.GSM) -> "2G"
        else -> "No service"
    }

    val servingRat = when {
        lteOn -> Rat.LTE
        nrSa -> Rat.NR
        sys?.inService(Rat.WCDMA) == true -> Rat.WCDMA
        else -> Rat.GSM
    }
    val common = sys?.common?.get(servingRat)
    val plmn: Plmn? = common?.plmn ?: sys?.primaryPlmn
    val isHome = plmn != null && home != null && plmn.mcc.toInt() == home.mcc && plmn.mnc.toInt() == home.mnc

    fun rfFor(radio: Int) = rf.firstOrNull { it.radioIf == radio }
    val cells = mutableListOf<Cell>()
    val neighbors = mutableListOf<Neighbor>()

    if (lteOn) {
        val s = loc?.lte
        val meas = s?.intraFreq?.firstOrNull { it.pci == s.pci }
        val band = ca?.pcell?.bandEnum ?: rfFor(NasRadioIf.LTE)?.bandEnum
        cells += Cell(
            "PCell", Rat.LTE, band?.let(NasBands::label),
            ca?.pcell?.earfcn ?: s?.earfcn, ca?.pcell?.pci ?: s?.pci,
            ca?.pcell?.bandwidthMhz ?: rfFor(NasRadioIf.LTE)?.bandwidthMhz,
            sig?.lteRsrp?.toDouble() ?: meas?.rsrp, sig?.lteRsrq?.toDouble() ?: meas?.rsrq, sig?.lteSnr,
        )
        ca?.scells?.filter { it.state != ScellState.DECONFIGURED }?.forEach {
            cells += Cell(
                if (it.state == ScellState.ACTIVATED) "SCell · active" else "SCell · configured",
                Rat.LTE, NasBands.label(it.bandEnum), it.earfcn, it.pci, it.bandwidthMhz, null, null, null,
            )
        }
        fun add(channel: Long, m: LteMeas) {
            neighbors += Neighbor(Rat.LTE, channel, m.pci, m.rsrp, m.rsrq)
        }
        s?.intraFreq?.filter { it.pci != s.pci }?.forEach { add(s.earfcn, it) }
        loc?.lteInterFreq?.forEach { g -> g.cells.forEach { add(g.earfcn, it) } }
    }
    if (nrSa || nrNsa) {
        val n = loc?.nr
        val info = rfFor(NasRadioIf.NR5G)
        cells.add(
            if (nrSa) 0 else cells.size,
            Cell(
                if (nrSa) "PCell" else "NSA carrier", Rat.NR, info?.let { NasBands.label(it.bandEnum) },
                loc?.nrArfcn ?: arfcn?.nrServing?.firstOrNull() ?: sys?.nrArfcn,
                n?.pci ?: sys?.nrPci, info?.bandwidthMhz,
                sig?.nrRsrp?.toDouble() ?: n?.rsrp, sig?.nrRsrq?.toDouble() ?: n?.rsrq, sig?.nrSnr ?: n?.snr,
            ),
        )
    }
    loc?.wcdma?.let { w ->
        if (servingRat == Rat.WCDMA) {
            cells += Cell("Serving", Rat.WCDMA, rfFor(NasRadioIf.UMTS)?.let { NasBands.label(it.bandEnum) },
                w.uarfcn.toLong(), w.psc, null, w.rscp.toDouble(), null, null)
        }
    }
    loc?.gsm?.let { g ->
        if (servingRat == Rat.GSM && sys?.inService(Rat.GSM) == true) {
            cells += Cell("Serving", Rat.GSM, rfFor(NasRadioIf.GSM)?.let { NasBands.label(it.bandEnum) },
                g.cell.arfcn.toLong(), null, null, sig?.gsmRssi?.toDouble(), null, null)
        }
    }

    return LiveSnapshot(
        sim = sim,
        takenAt = time,
        inService = inService,
        technology = technology,
        operator = home?.description?.takeIf { isHome },
        plmn = plmn?.toString(),
        roaming = common?.roaming,
        tac = if (nrSa) sys?.nrTac else common?.tac ?: common?.lac,
        cellId = if (nrSa) sys?.nrNci else common?.cellId,
        lteRssi = sig?.lteRssi,
        cells = cells,
        neighbors = neighbors.distinctBy { it.channel to it.pci }.sortedByDescending { it.rsrp ?: -999.0 },
        nrArfcns = (arfcn?.nrServing.orEmpty() + arfcn?.nrNeighbor.orEmpty()).distinct(),
        nrScsKhz = sys?.nrScsKhz,
        failedReads = failed,
    )
}
