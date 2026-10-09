package com.slotremind.app.text

import androidx.annotation.PluralsRes
import androidx.annotation.StringRes

/**
 * The app's words, by resource id (docs/app-android.md §8, §9): what iOS does with `String(localized:)`. The pure
 * functions that make sentences take one of these, so they run in a JVM test with an implementation that reads the
 * generated `strings_shared.xml`, and in the app with one backed by `Resources` (step 3, `services/`).
 */
interface Strings {
    /** `getString(id, *args)`: the string, formatted with its arguments when it has placeholders. */
    fun get(@StringRes id: Int, vararg args: Any): String

    /** `getQuantityString(id, quantity, *args)`: the plural form for `quantity`, formatted. */
    fun plural(@PluralsRes id: Int, quantity: Int, vararg args: Any): String
}
