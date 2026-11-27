package moe.kmou424.taildroid.ui.theme

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import moe.kmou424.taildroid.R

enum class AppLanguage(
    val tag: String,
    val label: Int,
) {
    System("", R.string.follow_system),
    Chinese("zh", R.string.language_chinese),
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
            val tag =
                if (Build.VERSION.SDK_INT >= 33) {
                    context
                        .getSystemService(LocaleManager::class.java)
                        .applicationLocales
                        .get(0)
                        ?.language
                } else {
                    preferences(context).getString(KEY, "")
                }
            return entries.firstOrNull { it.tag == tag } ?: System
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
