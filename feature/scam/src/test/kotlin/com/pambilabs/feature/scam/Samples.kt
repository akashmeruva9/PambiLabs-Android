@file:Suppress("ktlint:standard:max-line-length", "MaxLineLength")

package com.pambilabs.feature.scam

import com.pambilabs.core.data.scam.ScamAction
import com.pambilabs.core.data.scam.ScamActionKind
import com.pambilabs.core.data.scam.ScamCheck
import com.pambilabs.core.data.scam.ScamReason
import com.pambilabs.core.data.scam.ScamVerdict

/** Answers as the backend gives them (docs/app-api.md), for tests and screenshots. */
internal object Samples {
    private val report =
        listOf(
            ScamAction(
                "report_chakshu",
                ScamActionKind.OpenUrl,
                "Report it on Sanchar Saathi (Chakshu)",
                "https://sancharsaathi.gov.in/sfc/",
            ),
            ScamAction(
                "report_cybercrime",
                ScamActionKind.OpenUrl,
                "Report at cybercrime.gov.in",
                "https://cybercrime.gov.in/",
            ),
            ScamAction("block_sender", ScamActionKind.Guide, "How to block this number", null),
        )
    private val call = ScamAction("lost_money_1930", ScamActionKind.Call, "Lost money? Call 1930 now", "tel:1930")
    private const val DISCLAIMER =
        "Pambi can be wrong. Banks, police and government never ask for OTP, PIN or money on a call."

    val likely =
        ScamCheck(
            checkId = "scm-1",
            verdict = ScamVerdict.LikelyScam,
            scamType = "kyc_bank_update",
            reasons =
                listOf(
                    ScamReason(
                        "bank_not_bank_in",
                        "The link uses a bank's name, but it is not the bank's real website.",
                    ),
                    ScamReason(
                        "urgency_deadline",
                        "It threatens a block or cut-off within hours. Rushing you is a common trick.",
                    ),
                ),
            actions =
                listOf(
                    ScamAction(
                        "dont_click",
                        ScamActionKind.Advice,
                        "Do not open the link. Never share an OTP or PIN",
                        null,
                    ),
                    ScamAction(
                        "call_bank_official",
                        ScamActionKind.Advice,
                        "Call your bank on the number on your card or passbook",
                        null,
                    ),
                    call,
                ) + report,
            spokenSummary =
                "This matches a known fake bank KYC update scam. Do not open the link. If you have lost money, call 1930 now.",
            language = "en",
            foundLinks = listOf("hxxps://sbi-kyc-update[.]in"),
            foundNumbers = emptyList(),
            foundUpiIds = emptyList(),
            degraded = false,
            disclaimer = DISCLAIMER,
            audioId = "spk-1",
        )

    val likelyHindiPaid =
        likely.copy(
            scamType = "digital_arrest",
            reasons =
                listOf(
                    ScamReason(
                        "threat_arrest_or_legal",
                        "इसमें गिरफ़्तारी या केस की धमकी है। असली पुलिस फ़ोन या वीडियो कॉल पर किसी को गिरफ़्तार नहीं करती।",
                    ),
                    ScamReason(
                        "secrecy_demand",
                        "इसमें बात छुपाने या कॉल पर बने रहने को कहा गया है, ताकि कोई आपको सावधान न कर सके।",
                    ),
                ),
            actions =
                listOf(
                    ScamAction(
                        "lost_money_1930",
                        ScamActionKind.Call,
                        "पैसे कट गए? तुरंत 1930 पर कॉल करें",
                        "tel:1930",
                    ),
                    ScamAction(
                        "hang_up",
                        ScamActionKind.Advice,
                        "फ़ोन काट दें। पुलिस कॉल पर किसी को गिरफ़्तार नहीं करती",
                        null,
                    ),
                ) + report,
            spokenSummary = "यह एक जाने-पहचाने नकली पुलिस या 'डिजिटल अरेस्ट' धोखे जैसा लगता है। फ़ोन काट दें। पैसे कट गए हों तो तुरंत 1930 पर कॉल करें।",
            language = "hi",
            foundLinks = emptyList(),
            foundNumbers = listOf("xxxxxx1234"),
        )

    val suspicious =
        likely.copy(
            verdict = ScamVerdict.Suspicious,
            scamType = "utility_disconnection",
            reasons =
                listOf(
                    ScamReason(
                        "personal_number_for_business",
                        "A bank, office or company is using an ordinary mobile number.",
                    ),
                    ScamReason(
                        "urgency_deadline",
                        "It threatens a block or cut-off within hours. Rushing you is a common trick.",
                    ),
                    ScamReason(
                        "could_not_check_fully",
                        "I could not check this fully right now, so treat it with care.",
                    ),
                ),
            actions =
                listOf(
                    ScamAction(
                        "dont_click",
                        ScamActionKind.Advice,
                        "Do not open the link. Never share an OTP or PIN",
                        null,
                    ),
                    ScamAction(
                        "check_official",
                        ScamActionKind.Advice,
                        "If in doubt, call the official number yourself",
                        null,
                    ),
                    call,
                ) + report,
            spokenSummary =
                "This has warning signs. Do not click links or share any code. Check with the official number yourself.",
            foundLinks = emptyList(),
            foundNumbers = listOf("xxxxxx0124"),
            degraded = true,
            audioId = null,
        )

    val noSigns =
        likely.copy(
            verdict = ScamVerdict.NoSigns,
            scamType = "none",
            reasons =
                listOf(
                    ScamReason("no_known_signs", "I found no known scam signs. That does not mean it is safe."),
                ),
            actions =
                listOf(
                    ScamAction(
                        "general_rule",
                        ScamActionKind.Advice,
                        "Banks, police and government never ask for OTP, PIN or money on a call",
                        null,
                    ),
                    ScamAction(
                        "check_official",
                        ScamActionKind.Advice,
                        "If in doubt, call the official number yourself",
                        null,
                    ),
                ),
            spokenSummary =
                "I found no known scam signs, but that does not mean it is safe. Never share an OTP or PIN with anyone.",
            foundLinks = listOf("hxxps://www[.]icici[.]bank[.]in/cards"),
        )
}
