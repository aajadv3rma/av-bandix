package com.avtech.avbandix.data

/** One daemon command with a human label for the log. */
data class Step(val label: String, val cmd: String, val params: Map<String, Any> = emptyMap())

data class Plan(val steps: List<Step>, val notes: List<String>)

fun ratStep(rats: Set<String>, label: String = "RAT preference"): Step =
    Step(label, "rat_set", mapOf("rat" to RAT_KEYS.filter { it in rats }.joinToString(",")))

fun bandStep(tech: Tech, bands: List<Int>) =
    Step("${tech.title} bands", tech.command, mapOf("bands" to bands.sorted()))

/**
 * Turns a saved configuration into commands for [now]'s modem. Bands the
 * hardware lacks are dropped, and an empty selection is never sent because it
 * could leave the phone without service.
 */
fun planForcing(target: Forcing, now: ModemState): Plan {
    val hw = now.hardware ?: return Plan(emptyList(), listOf("Hardware band list unavailable, nothing applied."))
    val steps = mutableListOf<Step>()
    val notes = mutableListOf<String>()

    fun bands(tech: Tech, wanted: List<Int>) {
        if (wanted.toSet() == now.current(tech).toSet()) return
        val usable = wanted.filter { it in hw.of(tech) }
        if (usable.size < wanted.size) {
            notes += "${tech.title}: skipped unsupported ${(wanted - usable.toSet()).joinToString { tech.label(it) }}"
        }
        if (usable.isEmpty()) {
            if (wanted.isNotEmpty()) notes += "${tech.title}: left unchanged (no supported bands)"
            return
        }
        steps += bandStep(tech, usable)
    }

    bands(Tech.GSM, target.gsm)
    bands(Tech.WCDMA, target.wcdma)
    bands(Tech.LTE, target.lte)
    if (now.independentNr == true) {
        bands(Tech.NR_SA, target.nrSa)
        bands(Tech.NR_NSA, target.nrNsa)
    } else {
        val union = (target.nrSa + target.nrNsa).distinct().sorted()
        if (target.nrSa.toSet() != target.nrNsa.toSet() && union.isNotEmpty()) {
            notes += "Separate SA/NSA masks aren't supported here; the combined NR mask uses both lists."
        }
        if (target.nrSa.toSet() != now.nrSa.toSet() || target.nrNsa.toSet() != now.nrNsa.toSet()) {
            val usable = union.filter { it in hw.nr }
            if (usable.isNotEmpty()) steps += bandStep(Tech.NR, usable)
        }
    }
    if (target.nrMode != null && target.nrMode != now.nrMode) {
        steps += Step("NR mode ${nrModeLabel(target.nrMode)}", "mode_set", mapOf("mode" to target.nrMode))
    }
    // RAT last, so the masks are already in place when the modem rescans.
    if (target.rats.isNotEmpty() && target.rats != now.rats) steps += ratStep(target.rats)
    return Plan(steps, notes)
}
