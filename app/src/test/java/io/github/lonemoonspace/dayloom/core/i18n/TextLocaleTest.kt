package io.github.lonemoonspace.dayloom.core.i18n

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class TextLocaleTest {
    private fun locales(vararg tags: String) = tags.map(Locale::forLanguageTag)

    @Test
    fun `dates keep the user's own locale when the texts are in its language`() {
        assertEquals("en-GB", textLocale("en", locales("en-GB", "nb-NO")).toLanguageTag())
        assertEquals("zh-Hans-CN", textLocale("zh", locales("zh-Hans-CN")).toLanguageTag())
        // Android puts the first language the app has in front, but only when there are several. / 有多种首选语言时，Android 才会把 App 支持的那种排到最前。
        assertEquals("en-GB", textLocale("en", locales("nb-NO", "en-GB")).toLanguageTag())
    }

    @Test
    fun `a phone in a language without texts gets dates in the language shown`() {
        assertEquals("en-NO", textLocale("en", locales("nb-NO")).toLanguageTag())
        assertEquals("en-AT", textLocale("en", locales("de-AT")).toLanguageTag())
        // Traditional Chinese gets the English texts, so its dates are English too. / 繁体中文的手机显示英文界面，日期也用英文。
        assertEquals("en-TW", textLocale("en", locales("zh-Hant-TW")).toLanguageTag())
        assertEquals("en", textLocale("en", locales("eo")).toLanguageTag())
        assertEquals("en", textLocale("en", emptyList()).toLanguageTag())
    }
}
