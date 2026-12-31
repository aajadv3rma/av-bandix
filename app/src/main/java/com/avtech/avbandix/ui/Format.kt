package com.avtech.avbandix.ui

import android.content.Context
import android.content.Intent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun Double?.num(unit: String): String =
    if (this == null) "—" else (if (this % 1.0 == 0.0) toLong().toString() else "%.1f".format(Locale.US, this)) + " $unit"

fun clock(time: Long): String = SimpleDateFormat("MMM d, HH:mm:ss", Locale.US).format(Date(time))

/** 3GPP-style RSRP bands. */
fun quality(rsrp: Double?): String = when {
    rsrp == null -> "No reading"
    rsrp >= -80 -> "Excellent"
    rsrp >= -90 -> "Good"
    rsrp >= -100 -> "Fair"
    else -> "Weak"
}

fun shareText(context: Context, subject: String, text: String) {
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_SUBJECT, subject)
        .putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(send, subject))
}
