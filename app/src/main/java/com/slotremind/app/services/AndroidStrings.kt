package com.slotremind.app.services

import android.content.res.Resources
import com.slotremind.app.text.Strings

/** [Strings] over the app's resources (docs/app-android.md §8): the configuration's locale decides the language. */
class AndroidStrings(private val resources: Resources) : Strings {
    override fun get(id: Int, vararg args: Any): String =
        if (args.isEmpty()) resources.getString(id) else resources.getString(id, *args)

    override fun plural(id: Int, quantity: Int, vararg args: Any): String =
        if (args.isEmpty()) resources.getQuantityString(id, quantity) else resources.getQuantityString(id, quantity, *args)
}
