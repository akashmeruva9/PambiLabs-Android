package com.pambilabs.feature.chat.browser

/** What the in-app browser does with a link a page wants to open, the way Chrome on Android does it. */
internal enum class LinkAction {
    /** A web page (or an in-page resource): the browser loads it. */
    Load,

    /** A UPI or wallet link: the user's own payment app opens, and they enter their PIN there. */
    PaymentApp,

    /** An Android intent link (`intent://…`): the app it names opens, or the page's web fallback loads. */
    AndroidIntent,

    /** Phone, mail, SMS, maps, the Play Store or another app's own link: the app for it opens. */
    OtherApp,

    /** Never opened from a page: local files, app content, scripts and browser internals. */
    Block,
}

/** Payment apps' link schemes. They open without asking when the user tapped, like any app link. */
internal val PAYMENT_SCHEMES =
    setOf("upi", "tez", "gpay", "phonepe", "paytmmp", "paytm", "bhim", "credpay", "mobikwik", "amazonpay")

private val WEB_SCHEMES = setOf("https", "http", "about", "data", "blob")

private val BLOCKED_SCHEMES =
    setOf("file", "content", "javascript", "vbscript", "chrome", "chrome-extension", "android-app", "jar", "ws", "wss")

// RFC 3986: a scheme is a letter followed by letters, digits, "+", "-" or ".".
private val SCHEME = Regex("^[A-Za-z][A-Za-z0-9+.-]*$")

/** Decides what to do with [url], by its scheme. */
internal fun linkAction(url: String): LinkAction {
    val scheme = url.trim().substringBefore(':', missingDelimiterValue = "")
    if (!SCHEME.matches(scheme)) return LinkAction.Block
    return when (val s = scheme.lowercase()) {
        in WEB_SCHEMES -> LinkAction.Load
        in PAYMENT_SCHEMES -> LinkAction.PaymentApp
        "intent" -> LinkAction.AndroidIntent
        in BLOCKED_SCHEMES -> LinkAction.Block
        else -> if (s.isEmpty()) LinkAction.Block else LinkAction.OtherApp
    }
}

/**
 * Whether opening [action] needs the user to say yes first. Like Chrome, a page may open another app straight away
 * only when the user just tapped; a page that tries it on its own (a redirect, a timer) has to ask.
 */
internal fun needsConfirmation(
    action: LinkAction,
    userTapped: Boolean,
): Boolean = action in setOf(LinkAction.PaymentApp, LinkAction.AndroidIntent, LinkAction.OtherApp) && !userTapped
