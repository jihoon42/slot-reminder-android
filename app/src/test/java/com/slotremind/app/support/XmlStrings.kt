package com.slotremind.app.support

import com.slotremind.app.R
import com.slotremind.app.text.Strings
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element

/**
 * The app's words for a JVM test (docs/app-android.md §10): `strings_shared.xml` and `strings.xml` of one `values`
 * folder, read from the source tree and formatted like `Resources.getString` — so the tests compare whole English
 * sentences without Robolectric. The resource id is turned back into its name through the `R` class.
 */
class XmlStrings(private val folder: String = "values", private val locale: Locale = Locale.US) : Strings {
    private val strings: Map<String, String>
    private val plurals: Map<String, Map<String, String>>

    init {
        val values = mutableMapOf<String, String>()
        val quantities = mutableMapOf<String, Map<String, String>>()
        for (file in listOf("strings_shared.xml", "strings.xml")) {
            val path = resourceFile(folder, file) ?: continue
            val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(path).documentElement
            root.children().forEach { element ->
                when (element.tagName) {
                    "string" -> values[element.getAttribute("name")] = unescape(element.textContent)
                    "plurals" -> quantities[element.getAttribute("name")] = element.children()
                        .filter { it.tagName == "item" }
                        .associate { it.getAttribute("quantity") to unescape(it.textContent) }
                }
            }
        }
        strings = values
        plurals = quantities
    }

    override fun get(id: Int, vararg args: Any): String {
        val name = stringNames[id] ?: error("no R.string with id $id")
        val template = strings[name] ?: error("R.string.$name is not in $folder")
        return format(template, args)
    }

    override fun plural(id: Int, quantity: Int, vararg args: Any): String {
        val name = pluralNames[id] ?: error("no R.plurals with id $id")
        val forms = plurals[name] ?: error("R.plurals.$name is not in $folder")
        // English: one for exactly 1, other for the rest. The test locale is en-US.
        val form = (if (quantity == 1) forms["one"] else null) ?: forms["other"] ?: error("R.plurals.$name has no 'other'")
        return format(form, args)
    }

    private fun format(template: String, args: Array<out Any>): String =
        if (args.isEmpty()) template else String.format(locale, template, *args)

    companion object {
        /** `strings_shared.xml` and `strings.xml` of `values/`, in English. */
        val en: XmlStrings by lazy { XmlStrings() }

        private val stringNames: Map<Int, String> by lazy { names(R.string::class.java) }
        private val pluralNames: Map<Int, String> by lazy { names(R.plurals::class.java) }

        private fun names(type: Class<*>): Map<Int, String> =
            type.fields.filter { it.type == Int::class.javaPrimitiveType }.associate { it.getInt(null) to it.name }

        /** Gradle runs the tests in `app/`; an IDE may run them from the repository root. */
        private fun resourceFile(folder: String, file: String): File? =
            listOf("src/main/res", "app/src/main/res").map { File(it, "$folder/$file") }.firstOrNull { it.isFile }

        private fun Element.children(): List<Element> =
            (0 until childNodes.length).mapNotNull { childNodes.item(it) as? Element }

        /** What aapt does to a string's text: quotes and backslash escapes. */
        private fun unescape(raw: String): String {
            var text = raw.trim()
            if (text.length >= 2 && text.startsWith('"') && text.endsWith('"')) text = text.substring(1, text.length - 1)
            return buildString {
                var index = 0
                while (index < text.length) {
                    val char = text[index]
                    if (char == '\\' && index + 1 < text.length) {
                        when (val next = text[index + 1]) {
                            'n' -> append('\n')
                            't' -> append('\t')
                            else -> append(next)
                        }
                        index += 2
                    } else {
                        append(char)
                        index += 1
                    }
                }
            }
        }
    }
}
