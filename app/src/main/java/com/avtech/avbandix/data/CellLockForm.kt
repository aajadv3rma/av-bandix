package com.avtech.avbandix.data

enum class LockKind(val title: String) {
    LTE("LTE cells"), NR_PCI("NR cell"), NR_ARFCN("NR ARFCN"), NR_MULTI("NR multi-PCI"), NR_GNB("gNB list")
}

data class LockInput(
    val channel: String = "",
    val pcis: String = "",
    val scs: String = "30",
    val band: String = "",
    val gnbs: String = "",
    val idBits: String = "24",
)

sealed class LockResult {
    data class Ok(val step: Step) : LockResult()
    data class Error(val message: String) : LockResult()
}

private fun numbers(text: String): List<Long>? {
    val parts = text.split(',', ' ', ';').filter { it.isNotBlank() }
    val values = parts.mapNotNull { it.trim().toLongOrNull() }
    return values.takeIf { it.size == parts.size && it.isNotEmpty() }?.distinct()
}

/** Validates manual input with the same ranges the daemon enforces. */
fun buildLock(kind: LockKind, f: LockInput): LockResult {
    fun err(m: String) = LockResult.Error(m)
    val channel = f.channel.trim().toLongOrNull()?.takeIf { it in 0..3_279_165 }
    val pcis = numbers(f.pcis)
    val scs = f.scs.toIntOrNull()?.takeIf { it in listOf(15, 30, 60, 120, 240) }
    val band = f.band.trim().removePrefix("n").toIntOrNull()?.takeIf { it in 1..512 }

    fun pciList(max: Int): List<Int>? = pcis?.takeIf { l -> l.size <= 64 && l.all { it in 0..max.toLong() } }?.map { it.toInt() }

    if (kind != LockKind.NR_GNB && channel == null) return err("Enter a valid channel number.")
    return when (kind) {
        LockKind.LTE -> {
            val list = pciList(503) ?: return err("PCIs must be 0–503, comma separated (max 64).")
            LockResult.Ok(Step("LTE lock · EARFCN $channel · PCI ${list.joinToString()}", "lte_cell_lock_multi_pci_set",
                mapOf("earfcn" to channel!!, "pci_list" to list)))
        }
        LockKind.NR_PCI -> {
            val pci = pciList(1007)?.singleOrNull() ?: return err("Enter one PCI, 0–1007.")
            if (scs == null) return err("Choose a subcarrier spacing.")
            if (band == null) return err("Enter the NR band number.")
            LockResult.Ok(Step("NR lock · ARFCN $channel · PCI $pci", "nr_cell_lock_pci_set",
                mapOf("arfcn" to channel!!, "pci" to pci, "scs_khz" to scs, "band" to band)))
        }
        LockKind.NR_ARFCN -> {
            if (scs == null) return err("Choose a subcarrier spacing.")
            LockResult.Ok(Step("NR lock · ARFCN $channel", "nr_cell_lock_arfcn_set", mapOf("arfcn" to channel!!, "scs_khz" to scs)))
        }
        LockKind.NR_MULTI -> {
            val list = pciList(1007) ?: return err("PCIs must be 0–1007, comma separated (max 64).")
            if (scs == null) return err("Choose a subcarrier spacing.")
            if (band == null) return err("Enter the NR band number.")
            LockResult.Ok(Step("NR multi-PCI lock · ARFCN $channel", "nr_cell_lock_multi_pci_set",
                mapOf("arfcn" to channel!!, "scs_khz" to scs, "band" to band, "pci_list" to list)))
        }
        LockKind.NR_GNB -> {
            val bits = f.idBits.toIntOrNull()?.takeIf { it in 22..32 } ?: return err("gNB ID length must be 22–32 bits.")
            val ids = numbers(f.gnbs)?.takeIf { l -> l.size <= 32 && l.all { it >= 0 && it < (1L shl bits) } }
                ?: return err("Enter up to 32 gNB IDs that fit in $bits bits.")
            LockResult.Ok(Step("gNB allow-list · ${ids.joinToString()}", "nr_cell_lock_gnb_set", mapOf("id_bits" to bits, "gnb_ids" to ids)))
        }
    }
}
