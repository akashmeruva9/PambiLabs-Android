package com.pambilabs.core.designsystem

import kotlin.math.abs

private const val MINOR_UNITS_PER_RUPEE = 100L
private const val FIRST_GROUP = 3
private const val NEXT_GROUPS = 2

/**
 * Formats paise as rupees with Indian digit grouping, whatever language the app is in: 12345600 → "₹1,23,456".
 * Whole rupees show no decimals; anything else shows two ("₹349.50").
 *
 * The grouping is done by hand because `java.text.NumberFormat` only supports Indian grouping on some
 * platforms, and the amount on an approval must read identically everywhere.
 */
fun formatRupees(amountMinor: Long): String {
    val sign = if (amountMinor < 0) "-" else ""
    val absolute = abs(amountMinor)
    val rupees = (absolute / MINOR_UNITS_PER_RUPEE).toString()
    val paise = absolute % MINOR_UNITS_PER_RUPEE
    val fraction = if (paise == 0L) "" else ".%02d".format(paise)
    return "$sign₹${groupIndian(rupees)}$fraction"
}

private fun groupIndian(digits: String): String {
    if (digits.length <= FIRST_GROUP) return digits
    val head = digits.dropLast(FIRST_GROUP)
    val tail = digits.takeLast(FIRST_GROUP)
    val groupedHead =
        head
            .reversed()
            .chunked(NEXT_GROUPS)
            .joinToString(",")
            .reversed()
    return "$groupedHead,$tail"
}
