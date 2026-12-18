package moe.kmou424.taildroid.ui.theme

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.icu.util.ULocale
import android.os.Build
import android.os.LocaleList
import moe.kmou424.taildroid.R
import java.util.Locale

enum class AppLanguage(
    val tag: String,
    val label: Int,
) {
    System("", R.string.follow_system),
    Chinese("zh-Hans", R.string.language_chinese),
    TraditionalChinese("zh-Hant", R.string.language_traditional_chinese),
    English("en", R.string.language_english),
    ;

    fun apply(activity: Activity) {
        if (current(activity) == this) return
        if (Build.VERSION.SDK_INT >= 33) {
            activity.getSystemService(LocaleManager::class.java).applicationLocales = LocaleList.forLanguageTags(tag)
        } else {
            preferences(activity).edit().putString(KEY, tag).apply()
            activity.recreate()
        }
    }

    companion object {
        private const val KEY = "language"

        fun current(context: Context): AppLanguage {
            val locale =
                if (Build.VERSION.SDK_INT >= 33) {
                    context
                        .getSystemService(LocaleManager::class.java)
                        .applicationLocales
                        .get(0)
                } else {
                    Locale.forLanguageTag(preferences(context).getString(KEY, "").orEmpty())
                }
            return fromLocale(locale)
        }

        internal fun fromLocale(locale: Locale?): AppLanguage =
            when (locale?.language) {
                "en" -> English
                "zh" -> {
                    val script =
                        locale.script.ifEmpty {
                            if (locale.country.isEmpty()) "Hans" else ULocale.addLikelySubtags(ULocale.forLocale(locale)).script
                        }
                    when (script) {
                        "Hans" -> Chinese
                        "Hant" -> TraditionalChinese
                        else -> System
                    }
                }
                else -> System
            }

        fun wrap(context: Context): Context {
            if (Build.VERSION.SDK_INT >= 33) return context
            val tag = current(context).tag
            if (tag.isEmpty()) return context
            val configuration = Configuration(context.resources.configuration)
            configuration.setLocales(LocaleList.forLanguageTags(tag))
            return context.createConfigurationContext(configuration)
        }

        private fun preferences(context: Context) = context.getSharedPreferences("taildroid_locale", Context.MODE_PRIVATE)
    }
}
