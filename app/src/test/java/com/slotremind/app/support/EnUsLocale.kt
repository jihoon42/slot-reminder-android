package com.slotremind.app.support

import java.util.Locale
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

/** The tests run in en-US (docs/app-android.md §10), whatever the machine's locale. */
class EnUsLocale : TestRule {
    override fun apply(base: Statement, description: Description): Statement = object : Statement() {
        override fun evaluate() {
            val saved = Locale.getDefault()
            Locale.setDefault(Locale.US)
            try {
                base.evaluate()
            } finally {
                Locale.setDefault(saved)
            }
        }
    }
}
