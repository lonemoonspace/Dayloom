package io.github.lonemoonspace.dayloom.core.i18n

import android.content.res.Resources
import io.github.lonemoonspace.dayloom.R
import java.util.Locale

/**
 * The locale for dates, times and names of days in the app's texts. It follows the texts actually shown, not the phone's
 * first language: on a Norwegian phone the texts are English, and "man. 21. des." would stand out in them.
 * App 文字里的日期、时间和星期用的 Locale。跟着实际显示的文字走，而不是手机的首选语言：挪威语手机上显示的是英文界面，里面夹一个
 * 「man. 21. des.」就很突兀。
 */
fun Resources.textLocale(): Locale {
    val locales = configuration.locales
    return textLocale(getString(R.string.ui_language), List(locales.size()) { locales[it] })
}

/**
 * The first of the [preferred] locales that speaks [language], which keeps the user's own way of writing dates; without
 * one, [language] with the region of the first.
 * [preferred] 里第一个使用 [language] 的 Locale，这样保留用户自己的日期写法；没有的话，用 [language] 加上首选项的地区。
 */
internal fun textLocale(language: String, preferred: List<Locale>): Locale =
    preferred.firstOrNull { it.language == language }
        ?: Locale.Builder().setLanguage(language).setRegion(preferred.firstOrNull()?.country.orEmpty()).build()
