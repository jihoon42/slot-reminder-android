package com.slotremind.app.api

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `SlotRemindApi` against `api/openapi.yaml` (docs/app-android.md §2): every operation of the spec is a function of
 * that name, and the functions sent without a token (`@NoAuth`) are exactly the operations the spec marks
 * `security: []` (iOS `AuthMiddleware.publicOperations`).
 */
class SpecOperationsTest {
    /** `operationId` → whether the operation has `security: []`, read from the spec's `paths`. */
    private val spec: Map<String, Boolean> by lazy { readOperations(specFile()) }

    @Test
    fun theSpecHasThirtySevenOperations() {
        assertEquals(37, spec.size)
    }

    @Test
    fun everyOperationOfTheSpecIsAFunctionOfTheInterfaceAndNothingElse() {
        val functions = SlotRemindApi::class.java.declaredMethods.filter { !it.isSynthetic }.map { it.name }.toSet()
        assertEquals(spec.keys.sorted(), functions.sorted())
    }

    @Test
    fun theFunctionsSentWithoutATokenAreTheSpecsPublicOperations() {
        val public = SlotRemindApi::class.java.declaredMethods
            .filter { !it.isSynthetic && it.isAnnotationPresent(NoAuth::class.java) }
            .map { it.name }
            .toSet()
        val expected = spec.filterValues { it }.keys
        assertEquals(expected.sorted(), public.sorted())
        assertEquals(
            setOf("getHealth", "startLogin", "finishLogin", "exchangeLoginCode", "demoLogin", "getFeedCalendar"),
            public,
        )
    }

    companion object {
        /** Gradle runs the tests in `app/`; an IDE may run them from the repository root. */
        fun specFile(): File {
            val candidates = listOf("../api/openapi.yaml", "api/openapi.yaml").map(::File)
            return candidates.firstOrNull { it.isFile } ?: error("api/openapi.yaml not found — run scripts/sync-spec.sh")
        }

        /**
         * The operations under `paths:`: a method line at four spaces starts one, its `operationId` and
         * `security: []` are at six. The spec is written regularly enough for this; a YAML parser is not a dependency
         * this app has.
         */
        fun readOperations(file: File): Map<String, Boolean> {
            val operations = linkedMapOf<String, Boolean>()
            var inPaths = false
            var operationId: String? = null
            var isPublic = false
            fun close() {
                operationId?.let { operations[it] = isPublic }
                operationId = null
                isPublic = false
            }
            for (line in file.readLines()) {
                if (line == "paths:") {
                    inPaths = true
                    continue
                }
                if (inPaths && line.isNotEmpty() && !line.startsWith(" ") && !line.startsWith("#")) {
                    close()
                    inPaths = false
                }
                if (!inPaths) continue
                val method = Regex("^ {4}(get|post|put|patch|delete):").find(line)
                if (method != null) {
                    close()
                    continue
                }
                if (line.startsWith("  /") || line.startsWith("    parameters:")) {
                    close()
                    continue
                }
                Regex("^ {6}operationId: (\\w+)").find(line)?.let { operationId = it.groupValues[1] }
                if (line.trim() == "security: []" && line.startsWith("      ")) isPublic = true
            }
            close()
            assertTrue("no operations read from ${file.path}", operations.isNotEmpty())
            return operations
        }
    }
}
