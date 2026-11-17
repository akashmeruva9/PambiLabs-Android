package com.pambilabs.feature.task

/**
 * Only a plain UPI payment link may be handed to another app. The link comes from the backend, but anything
 * that is not exactly a upi://pay request is refused rather than opened.
 */
internal fun isSafeUpiLink(link: String): Boolean = link.startsWith("upi://pay?") && link.none { it.isWhitespace() }
