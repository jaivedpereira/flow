/**
 * Flow — in-app language selection (API 26–36, zero extra dependencies).
 *
 * Uses Android's native [LocaleManager] on Android 13+ (staying in sync with
 * system Per-App Languages) and wraps the base context via [attachBaseContext]
 * on Android 8–12.
 */

package com.zyon.flow.edit

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import java.util.Locale

enum class AppLanguage(val tag: String, val nativeName: String) {
    SYSTEM("", ""),
    ENGLISH("en", "English"),
    PORTUGUESE("pt", "Português"),
    SPANISH("es", "Español"),
    FRENCH("fr", "Français"),
    GERMAN("de", "Deutsch"),
    ;

    companion object {
        fun fromTag(raw: String?): AppLanguage {
            val clean = raw?.trim()?.lowercase(Locale.ROOT).orEmpty()
            if (clean.isEmpty()) return SYSTEM
            val primary = clean.substringBefore('-').substringBefore('_')
            return entries.firstOrNull { it.tag.isNotEmpty() && it.tag == primary } ?: SYSTEM
        }
    }
}

object AppLocale {

    /** Returns the currently active in-app language choice. */
    fun current(context: Context): AppLanguage {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val mgr = context.getSystemService(LocaleManager::class.java)
            val locales = mgr?.applicationLocales
            if (locales != null && !locales.isEmpty) {
                return AppLanguage.fromTag(locales[0]?.toLanguageTag())
            }
            return AppLanguage.SYSTEM
        }
        return AppLanguage.fromTag(Prefs.language(context))
    }

    /** Wrap [base] in [Activity.attachBaseContext] on Android 8–12. */
    fun wrap(base: Context): Context {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return base
        val lang = AppLanguage.fromTag(Prefs.language(base))
        if (lang == AppLanguage.SYSTEM) return base
        val locale = Locale.forLanguageTag(lang.tag)
        Locale.setDefault(locale)
        val cfg = Configuration(base.resources.configuration)
        cfg.setLocale(locale)
        cfg.setLayoutDirection(locale)
        return base.createConfigurationContext(cfg)
    }

    /** Persist [language] and immediately apply it to [activity]. */
    fun apply(activity: Activity, language: AppLanguage) {
        if (current(activity) == language) return
        Prefs.setLanguage(activity, language.tag)
        if (language != AppLanguage.SYSTEM) {
            Locale.setDefault(Locale.forLanguageTag(language.tag))
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val mgr = activity.getSystemService(LocaleManager::class.java)
            if (mgr != null) {
                mgr.applicationLocales = if (language == AppLanguage.SYSTEM) {
                    LocaleList.getEmptyLocaleList()
                } else {
                    LocaleList.forLanguageTags(language.tag)
                }
                return
            }
        }
        activity.recreate()
    }
}
