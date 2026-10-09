package com.slotremind.app.services

import com.slotremind.app.model.ServerLocale
import com.slotremind.app.model.User

/**
 * Which of the server's languages this device speaks (docs/app-ios.md §8): the server renders notifications, the
 * daily summary and the ICS titles in `user.locale`, and the app keeps that in step with the device's first
 * preferred language at login and on every return to the foreground (`SessionStore.syncLocale`, step 3). The
 * Settings tab only shows the result; there is no language picker in the app.
 */
object LocaleSync {
    /**
     * The server locale for the device's language list (`LocaleList.getDefault()` as tags): its first entry decides —
     * `ko-KR` is `ko`, `fr-CA` is `fr` — and a language the server does not have (`de`, `ja`) is null: the server's
     * value is left alone then.
     */
    fun serverLocale(preferredLanguages: List<String>): ServerLocale? = preferredLanguages.firstOrNull()?.let(::serverLocale)

    /** `ko`, `ko-KR`, `ko_KR`, `zh-Hans-CN`: the language is what comes before the first separator, as the server's own `i18n.Match` reads it. */
    fun serverLocale(tag: String): ServerLocale? {
        val language = tag.trim().lowercase().split('-', '_').firstOrNull { it.isNotEmpty() } ?: return null
        return ServerLocale.fromCode(language)
    }

    /** Whether `updateMe` is called: the device's language is one the server has, and not the one it uses. */
    fun wanted(user: User, preferredLanguages: List<String>): ServerLocale? {
        val wanted = serverLocale(preferredLanguages) ?: return null
        return if (wanted == user.locale) null else wanted
    }
}
