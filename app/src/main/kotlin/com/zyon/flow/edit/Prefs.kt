/**
 * Flow — first-run flag.
 *
 * Kept in SharedPreferences so onboarding survives a restart but does not come
 * back on every launch. Cleared by "clear data", which is the right behaviour.
 */

package com.zyon.flow.edit

import android.content.Context

object Prefs {
    private const val NAME = "flow_prefs"
    private const val KEY_ONBOARDED = "onboarded"
    private const val KEY_LAUNCHES = "launches"
    private const val KEY_SHARE_HINTED = "share_hinted"
    private const val KEY_FAV_CUBES = "fav_cubes"
    private const val KEY_LANGUAGE = "app_language"

    private fun sp(context: Context) =
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    fun hasOnboarded(context: Context): Boolean =
        sp(context).getBoolean(KEY_ONBOARDED, false)

    fun setOnboarded(context: Context) {
        sp(context).edit().putBoolean(KEY_ONBOARDED, true).apply()
    }

    fun launches(context: Context): Int = sp(context).getInt(KEY_LAUNCHES, 0)

    fun bumpLaunch(context: Context) {
        sp(context).edit().putInt(KEY_LAUNCHES, launches(context) + 1).apply()
    }

    fun hasShareHinted(context: Context): Boolean =
        sp(context).getBoolean(KEY_SHARE_HINTED, false)

    fun setShareHinted(context: Context) {
        sp(context).edit().putBoolean(KEY_SHARE_HINTED, true).apply()
    }

    fun favoriteCubes(context: Context): Set<String> =
        sp(context).getStringSet(KEY_FAV_CUBES, emptySet())?.toSet() ?: emptySet()

    fun toggleFavoriteCube(context: Context, key: String): Set<String> {
        val current = favoriteCubes(context)
        val updated = if (key in current) current - key else current + key
        sp(context).edit().putStringSet(KEY_FAV_CUBES, HashSet(updated)).apply()
        return updated
    }

    /** Saved BCP-47 language tag (e.g. "en", "pt", "es"), or "" for system default. */
    fun language(context: Context): String =
        sp(context).getString(KEY_LANGUAGE, "") ?: ""

    fun setLanguage(context: Context, tag: String) {
        // commit() guarantees attachBaseContext reads the updated tag immediately on recreate().
        sp(context).edit().putString(KEY_LANGUAGE, tag).commit()
    }
}
