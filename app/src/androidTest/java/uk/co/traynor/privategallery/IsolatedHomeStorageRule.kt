package uk.co.traynor.privategallery

import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

/** Each injected key gets private ciphertext for the full lifetime of its Activity. */
internal class IsolatedHomeStorageRule(private val includeHiddenMedia: Boolean = false) : TestRule {
    override fun apply(base: Statement, description: Description): Statement = object : Statement() {
        override fun evaluate() {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            check(context.packageName.endsWith(".hiddenprototype"))
            val isolated = mutableListOf<Pair<File, File?>>()
            try {
                val roots = mutableListOf(
                    File(context.filesDir, "evidence-state"),
                    File(context.noBackupFilesDir, "evidence-state"),
                )
                // The injected Hidden key must never decrypt ciphertext left by a different
                // synthetic fixture. Preserve (do not overwrite) any previous fixture tree.
                if (includeHiddenMedia) roots.add(File(context.noBackupFilesDir, "hidden-media-v1"))
                for (root in roots) {
                    val parent = checkNotNull(root.parentFile)
                    val saved = if (root.exists()) {
                        File(parent, "saved-home-fixture-" + UUID.randomUUID()).also {
                            check(root.renameTo(it)) { "Could not preserve prior encrypted fixture" }
                        }
                    } else null
                    isolated.add(root to saved)
                }
                base.evaluate()
            } finally {
                for ((root, saved) in isolated.asReversed()) {
                    check(!root.exists() || root.deleteRecursively())
                    if (saved != null) check(saved.renameTo(root))
                }
            }
        }
    }
}
