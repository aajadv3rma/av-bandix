package com.avtech.avbandix.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.BufferedReader
import java.io.IOException
import java.io.Writer

/** Band families the modem accepts a mask for. */
enum class Tech(val title: String, val prefix: String) {
    GSM("GSM", ""),
    WCDMA("WCDMA", "B"),
    LTE("LTE", "B"),
    NR("5G NR", "n"),
    NR_SA("5G NR · Standalone", "n"),
    NR_NSA("5G NR · Non-standalone", "n");

    fun label(band: Int) = if (this == GSM) "$band" else "$prefix$band"

    val command: String
        get() = when (this) {
            GSM -> "gsm_set"; WCDMA -> "wcdma_set"; LTE -> "lte_set"
            NR -> "nr_set"; NR_SA -> "nr_sa_set"; NR_NSA -> "nr_nsa_set"
        }
}

val RAT_KEYS = listOf("gsm", "wcdma", "lte", "nr")

fun ratLabel(key: String) = when (key) {
    "gsm" -> "GSM"; "wcdma" -> "WCDMA"; "lte" -> "LTE"; "nr" -> "5G NR"; else -> key
}

fun nrModeLabel(mode: String?) = when (mode) {
    "both" -> "SA + NSA"; "sa" -> "SA only"; "nsa" -> "NSA only"; else -> "Not reported"
}

/** A forcing configuration: what a profile stores and what rollback restores. */
@Serializable
data class Forcing(
    val rats: Set<String>,
    val gsm: List<Int>,
    val wcdma: List<Int>,
    val lte: List<Int>,
    val nrSa: List<Int>,
    val nrNsa: List<Int>,
    val nrMode: String? = null,
)

data class Bands(val gsm: List<Int>, val wcdma: List<Int>, val lte: List<Int>, val nr: List<Int>) {
    fun of(t: Tech) = when (t) {
        Tech.GSM -> gsm; Tech.WCDMA -> wcdma; Tech.LTE -> lte; else -> nr
    }
}

data class LteLock(val pci: Int, val earfcn: Int)

data class NrLock(
    val valid: Boolean,
    /** none, pci, arfcn, multi_pci, gnb_allowlist or unknown. */
    val type: String,
    val description: String,
) {
    val active get() = valid && type != "none" && type != "unknown"
}

data class ModemState(
    val valid: Boolean,
    val sim: Int,
    val rats: Set<String>,
    val ratRaw: Int,
    val gsm: List<Int>,
    val wcdma: List<Int>,
    val lte: List<Int>,
    val nrSa: List<Int>,
    val nrNsa: List<Int>,
    val nrMode: String?,
    val hardware: Bands?,
    /** true/false once the daemon's probe answered; null = inconclusive. */
    val independentNr: Boolean?,
    val lteLockValid: Boolean,
    val lteLocks: List<LteLock>,
    val nrLock: NrLock,
    /** "302-720" when the modem reports a manual PLMN selection. */
    val manualPlmn: String?,
    val usage: String?,
) {
    fun current(t: Tech): List<Int> = when (t) {
        Tech.GSM -> gsm
        Tech.WCDMA -> wcdma
        Tech.LTE -> lte
        Tech.NR -> (nrSa + nrNsa).distinct().sorted()
        Tech.NR_SA -> nrSa
        Tech.NR_NSA -> nrNsa
    }

    fun forcing() = Forcing(rats, gsm, wcdma, lte, nrSa, nrNsa, nrMode)
}

data class NasReadRaw(val msg: Int, val status: String, val rx: String?)

data class Response(
    val ok: Boolean,
    val version: String,
    val message: String,
    val stage: String?,
    val state: ModemState?,
    val reads: List<NasReadRaw>?,
    val uimRx: String?,
)

private fun JsonElement?.obj() = this as? JsonObject
private fun JsonElement?.arr() = this as? JsonArray
private fun JsonElement?.str() = (this as? JsonPrimitive)?.contentOrNull
private fun JsonElement?.int() = (this as? JsonPrimitive)?.intOrNull
private fun JsonElement?.bool() = (this as? JsonPrimitive)?.booleanOrNull
private fun JsonElement?.ints(): List<Int> = arr()?.mapNotNull { it.int() } ?: emptyList()

object ResponseParser {
    fun parse(root: JsonObject): Response {
        val error = root["error"].obj()
        val st = root["state"].obj()
        val ok = root["ok"].bool() == true
        val stage = error?.get("stage").str()
        var message = error?.get("message").str() ?: st?.get("status").str().orEmpty()
        if (stage == "modem_rejected") {
            message += " (modem result ${error?.get("result").int()}, code ${error?.get("code").int()})"
        }
        if (stage == "validation") {
            message += " Unsupported by this modem: ${error?.get("rejected_bands").ints().joinToString()}."
        }
        if (stage == "transport") message = "No reply from the modem. $message"
        return Response(
            ok = ok,
            version = root["version"].str().orEmpty(),
            message = message.trim(),
            stage = stage,
            state = st?.let(::state),
            reads = root["nas_read"].obj()?.get("reads").arr()?.mapNotNull { e ->
                e.obj()?.let { NasReadRaw(it["msg"].int() ?: 0, it["status"].str().orEmpty(), it["rx"].str()) }
            },
            uimRx = root["uim_card_status"].obj()?.takeIf { it["status"].str() == "ok" }?.get("rx").str(),
        )
    }

    private fun state(s: JsonObject): ModemState {
        val rat = s["rat"].obj()
        val hw = s["hardware"].obj()
        val lteLock = s["lte_cell_lock"].obj()
        val plmn = s["plmn_lock"].obj()
        val locked = plmn?.get("locked_plmn").obj()
        val manualPlmn = when {
            plmn?.get("mode").str() == "automatic" -> null
            plmn?.get("mode").str() == "manual" ->
                "${plmn?.get("mcc").int()}-${locked?.get("mnc_display").str() ?: plmn?.get("mnc").int()}"
            locked != null -> "${locked["mcc"].int()}-${locked["mnc_display"].str()}"
            else -> null
        }
        return ModemState(
            valid = s["valid"].bool() == true,
            sim = s["sim"].int() ?: 1,
            rats = RAT_KEYS.filter { rat?.get(it).bool() == true }.toSet(),
            ratRaw = rat?.get("raw").int() ?: 0,
            gsm = s["gsm"].ints(),
            wcdma = s["wcdma"].ints(),
            lte = s["lte"].ints(),
            nrSa = s["nr_sa"].ints(),
            nrNsa = s["nr_nsa"].ints(),
            nrMode = s["nr_mode"].str()?.takeIf { it != "unknown" },
            hardware = hw?.let { Bands(it["gsm"].ints(), it["wcdma"].ints(), it["lte"].ints(), it["nr"].ints()) },
            independentNr = s["nr_independent_capability"].obj()?.get("independent_lock_supported").bool(),
            lteLockValid = lteLock?.get("valid").bool() == true,
            lteLocks = lteLock?.get("locks").arr()?.mapNotNull { e ->
                e.obj()?.let { LteLock(it["pci"].int() ?: return@let null, it["earfcn"].int() ?: return@let null) }
            } ?: emptyList(),
            nrLock = nrLock(s["nr_cell_lock"].obj()),
            manualPlmn = manualPlmn,
            usage = s["usage_pref"].obj()?.get("mode").str(),
        )
    }

    private fun nrLock(o: JsonObject?): NrLock {
        if (o == null || o["valid"].bool() != true) return NrLock(false, "unknown", "Not reported")
        val type = o["type"].str() ?: "unknown"
        val text = when (type) {
            "none" -> "No NR cell lock"
            "pci" -> o["pci_lock"].obj()?.let {
                "PCI ${it["pci"].int()} · ARFCN ${it["arfcn"].int()} · ${it["scs_khz"].int()} kHz · n${it["bands"].ints().joinToString("/n")}"
            } ?: "PCI lock"
            "arfcn" -> o["arfcn_lock"].arr()?.mapNotNull { e ->
                e.obj()?.let { "ARFCN ${it["arfcn"].int()} · ${it["scs_khz"].int()} kHz" }
            }?.joinToString() ?: "ARFCN lock"
            "multi_pci" -> "Multi-PCI lock (members not reported)"
            "gnb_allowlist" -> o["gnb_allowlist"].obj()?.let { g ->
                "gNB " + (g["gnb_ids"].arr()?.mapNotNull { (it as? JsonPrimitive)?.longOrNull }?.joinToString() ?: "")
            } ?: "gNB allow-list"
            else -> "Unrecognised lock type"
        }
        return NrLock(true, type, text)
    }
}

/** NDJSON request/response over the daemon's stream. One request at a time. */
class DaemonClient(
    private val input: BufferedReader,
    private val output: Writer,
    private val token: String,
) {
    private var nextId = 0

    @Synchronized
    fun request(cmd: String, params: Map<String, Any> = emptyMap()): Response {
        val id = ++nextId
        val req = buildJsonObject {
            put("cmd", cmd)
            put("id", id)
            put("token", token)
            params.forEach { (k, v) -> put(k, toJson(v)) }
        }
        output.write(req.toString())
        output.write("\n")
        output.flush()
        val line = input.readLine() ?: throw IOException("The root helper closed the connection.")
        val root = Json.parseToJsonElement(line) as? JsonObject ?: throw IOException("Malformed helper reply.")
        if (root["auth"].str() != token) throw IOException("Helper failed authentication.")
        if (root["id"].int() != id) throw IOException("Out-of-order helper reply.")
        return ResponseParser.parse(root)
    }

    private fun toJson(v: Any): JsonElement = when (v) {
        is Number -> JsonPrimitive(v)
        is Boolean -> JsonPrimitive(v)
        is Iterable<*> -> JsonArray(v.map { toJson(it!!) })
        else -> JsonPrimitive(v.toString())
    }
}
