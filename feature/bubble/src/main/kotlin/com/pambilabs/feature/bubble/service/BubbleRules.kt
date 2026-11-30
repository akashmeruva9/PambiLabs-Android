package com.pambilabs.feature.bubble.service

import com.pambilabs.core.data.app.WhoSpeaks
import com.pambilabs.feature.bubble.live.SpeechLanguage

/** When the bubble shows itself and when it speaks. Kept apart from Android so it can be tested. */
internal object BubbleRules {
    /**
     * The bubble, its options, the live card and the guide are out of sight while Android's share dialog is up and
     * while Pambi's own app is in front (the app is the same Pambi; the bubble would only be in the way). Nothing is
     * stopped: a screen share or a guide goes on, and everything comes back in place when the user leaves the app.
     */
    fun overlayHidden(
        shareDialog: Boolean,
        appInFront: Boolean,
    ): Boolean = shareDialog || appInFront

    /**
     * The bubble says "I need your OK" only when a wait has just begun, Pambi's app is not in front (the app tells
     * the user itself there), and Pambi is not already listening or speaking in the bubble.
     */
    fun saysNeedsYou(
        freshWait: Boolean,
        appInFront: Boolean,
        busyWithVoice: Boolean,
    ): Boolean = freshWait && WhoSpeaks.bubble(appInFront) && !busyWithVoice

    /**
     * The language to say a waiting task's line in: the task's own (what the user asked, else Pambi's last words in
     * that chat), else the bubble conversation's last language. Null leaves it to the app's language, then the phone's.
     */
    fun needsYouLanguage(
        taskTitle: String?,
        taskLastText: String?,
        conversation: String?,
        appLanguage: String?,
    ): String? =
        SpeechLanguage.ofText(taskTitle, devanagariAs = appLanguage)
            ?: SpeechLanguage.ofText(taskLastText, devanagariAs = appLanguage)
            ?: SpeechLanguage.pick(conversation)
}
