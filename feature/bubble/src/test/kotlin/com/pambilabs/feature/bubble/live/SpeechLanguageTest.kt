package com.pambilabs.feature.bubble.live

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class SpeechLanguageTest {
    @Test
    fun `the answer's language wins, then the conversation's, then the app's, then the phone's`() {
        assertEquals("te-IN", SpeechLanguage.pick("te-IN", "hi-IN", "kn", "en-US"))
        assertEquals("hi-IN", SpeechLanguage.pick(null, "hi-IN", "kn", "en-US"))
        assertEquals("kn-IN", SpeechLanguage.pick("", " ", "kn", "en-US"))
        assertEquals("en-US", SpeechLanguage.pick(null, null, null, "en-US"))
        assertNull(SpeechLanguage.pick(null, ""))
    }

    @Test
    fun `codes are made the backend's, and Odia is or on the phone`() {
        assertEquals("hi-IN", SpeechLanguage.normalize("hi"))
        assertEquals("od-IN", SpeechLanguage.normalize("or"))
        assertEquals("en-US", SpeechLanguage.normalize("en_us"))
        assertEquals("hi-IN", SpeechLanguage.normalize("hi-Latn-IN"))
        assertNull(SpeechLanguage.normalize("123"))
        assertEquals("or", SpeechLanguage.locale("od-IN").language)
        assertEquals("te", SpeechLanguage.locale("te-IN").language)
        assertEquals("IN", SpeechLanguage.locale("te-IN").country)
    }

    @Test
    fun `a task's language is told by its script`() {
        assertEquals("hi-IN", SpeechLanguage.ofText("कल हैदराबाद की बस बुक करो"))
        assertEquals("mr-IN", SpeechLanguage.ofText("उद्या पुण्याची बस", devanagariAs = "mr-IN"))
        assertEquals("te-IN", SpeechLanguage.ofText("రేపు బస్ టికెట్ బుక్ చేయి please"))
        assertEquals("ta-IN", SpeechLanguage.ofText("நாளை பஸ்"))
        assertEquals("od-IN", SpeechLanguage.ofText("ଆସନ୍ତାକାଲି"))
        assertNull(SpeechLanguage.ofText("kal ki bus book karo"))
        assertNull(SpeechLanguage.ofText(null))
    }

    @Test
    fun `a line with no translation is said in English, not in another language's voice`() {
        assertEquals("te-IN", SpeechLanguage.voiceFor("te-IN", "నాకు మీ అనుమతి కావాలి", "I need your OK"))
        assertEquals("en-IN", SpeechLanguage.voiceFor("ta-IN", "I need your OK", "I need your OK"))
        assertEquals("en-US", SpeechLanguage.voiceFor("en-US", "I need your OK", "I need your OK"))
    }
}
