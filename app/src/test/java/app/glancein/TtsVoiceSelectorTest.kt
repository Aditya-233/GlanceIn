package app.glancein

import android.app.Application
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import app.glancein.kiosk.TtsVoiceSelector
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class TtsVoiceSelectorTest {
    private fun fakeVoice(
        name: String,
        locale: Locale,
        network: Boolean = false,
        features: Set<String> = emptySet(),
    ): Voice = Voice(name, locale, Voice.QUALITY_HIGH, Voice.LATENCY_NORMAL, network, features)

    @Test
    fun prefersLocalHindiMaleVoiceOverEnglishIndiaAndUs() {
        val usFemale = fakeVoice("en-us-x-sfg-local", Locale.US)
        val enInMale = fakeVoice("en-in-x-end-local", Locale.forLanguageTag("en-IN"))
        val hiInHid = fakeVoice("hi-in-x-hid-local", Locale.forLanguageTag("hi-IN"))
        val hiInHie = fakeVoice("hi-in-x-hie-local", Locale.forLanguageTag("hi-IN"))

        val picked = TtsVoiceSelector.pickPreferredVoice(setOf(usFemale, enInMale, hiInHid, hiInHie))
        assertEquals("hi-in-x-hie-local", picked?.name)
        assertEquals("hi", picked?.locale?.language)
    }

    @Test
    fun fallsBackToOfflineMaleHindiThenEnInInsteadOfUs() {
        val hiFemale = fakeVoice("hi-in-x-hia-local", Locale.forLanguageTag("hi-IN"), features = setOf("female"))
        val hiMale = fakeVoice("hi-in-x-cfn#male_3-local", Locale.forLanguageTag("hi-IN"))
        assertEquals(
            "hi-in-x-cfn#male_3-local",
            TtsVoiceSelector.pickPreferredVoice(setOf(hiFemale, hiMale))?.name,
        )

        val enInMale = fakeVoice("en-in-x-end-local", Locale.forLanguageTag("en-IN"))
        val usVoice = fakeVoice("en-us-x-sfg-local", Locale.US)
        assertEquals(
            "en-in-x-end-local",
            TtsVoiceSelector.pickPreferredVoice(setOf(enInMale, usVoice))?.name,
        )
        assertNull(TtsVoiceSelector.pickPreferredVoice(setOf(usVoice)))
    }

    @Test
    fun skipsUninstalledHindiVoiceInFavorOfInstalledEnglishIndiaVoice() {
        val uninstalledHi = fakeVoice(
            "hi-in-x-hie-local",
            Locale.forLanguageTag("hi-IN"),
            features = setOf(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED),
        )
        val installedEnIn = fakeVoice("en-in-x-end-local", Locale.forLanguageTag("en-IN"))
        assertEquals(
            "en-in-x-end-local",
            TtsVoiceSelector.pickPreferredVoice(setOf(uninstalledHi, installedEnIn))?.name,
        )
    }
}
