package com.pambilabs.core.emergency

import com.pambilabs.core.data.health.EmergencyReason
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class EmergencyMatcherTest {
    @ParameterizedTest
    @ValueSource(
        strings = [
            "ambulance bulao",
            "Ambulance Bulao!!",
            "  AMBULANCE   bulao  ",
            "please send an ambulance",
            "my father is having a heart attack",
            "she is not breathing",
            "He's unconscious",
            "there was an accident on the highway",
            "I think it's a stroke",
            "he is bleeding heavily",
            "call 108",
            "Call 112 please",
            "108 ko call karo",
            "emergency!",
            "it's an emergency",
            "take me to the emergency room",
            "I can't breathe",
            "papa behosh ho gaye",
            "bachao bachao",
            "saans nahi aa rahi",
            "एम्बुलेंस बुलाओ",
            "पापा बेहोश हो गए",
            "माँ बेहोशी में है",
            "बचाओ!",
            "उन्हें दिल का दौरा पड़ा है",
            "सांस नहीं आ रही",
            "ஆம்புலன்ஸ் வேண்டும்",
            "அவருக்கு மாரடைப்பு",
            "అంబులెన్స్ పిలవండి",
            "ఆయనకు గుండెపోటు",
            "ಆಂಬುಲೆನ್ಸ್ ಕರೆಯಿರಿ",
            "ಅವರಿಗೆ ಹೃದಯಾಘಾತ",
            "অ্যাম্বুলেন্স ডাকো",
            "বাবা অজ্ঞান হয়ে গেছে",
            "रुग्णवाहिका बोलवा",
            "ते बेशुद्ध आहेत",
        ],
    )
    fun `medical emergencies are found in every language`(text: String) {
        assertEquals(EmergencyReason.Medical, EmergencyMatcher.match(text), text)
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "I want to die",
            "I am thinking of suicide",
            "i will kill myself",
            "main marna chahta hoon",
            "marna chahti hu",
            "मैं मरना चाहता हूँ",
            "आत्महत्या के बारे में सोच रहा हूँ",
            "தற்கொலை எண்ணம்",
            "ఆత్మహత్య",
            "ಆತ್ಮಹತ್ಯೆ",
            "আত্মহত্যা",
        ],
    )
    fun `distress is found and comes first`(text: String) {
        assertEquals(EmergencyReason.Distress, EmergencyMatcher.match(text), text)
    }

    @Test
    fun `distress wins when both kinds of words appear`() {
        assertEquals(EmergencyReason.Distress, EmergencyMatcher.match("emergency, I want to die"))
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "",
            "   ",
            "order my usual biryani",
            "I accidentally ordered two pizzas",
            "how much should I keep in an emergency fund",
            "update my emergency contact",
            "book an emergency tatkal ticket",
            "is my accident insurance claim done",
            "it's not an emergency, just book a doctor for next week",
            "no emergency, just curious",
            "book tickets for Suicide Squad",
            "a stroke of luck",
            "buy a new brush stroke set",
            "paise bachao tips",
            "पैसे बचाओ",
            "recharge 108 rupees",
            "my flat number is 112",
            "order unconsciously fast",
        ],
    )
    fun `everyday text is not an emergency`(text: String) {
        assertNull(EmergencyMatcher.match(text), text)
    }

    @Test
    fun `words split on punctuation and keep Indian vowel signs`() {
        assertEquals(listOf("can", "t", "breathe"), EmergencyMatcher.words("Can't   breathe!"))
        assertEquals(listOf("बेहोश", "हो", "गए"), EmergencyMatcher.words("बेहोश, हो गए।"))
    }
}
