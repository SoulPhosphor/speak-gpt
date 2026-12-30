package org.teslasoft.assistant.ui.activities

import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentFactory
import androidx.fragment.app.FragmentManager

/**
 * Android can resume an ordinary chat from the previous APK. A removed panel's
 * class can still be listed in the task, even if the panel was never visible.
 * Discard only missing fragments, preserving the rest of the saved state.
 */
internal fun FragmentManager.restoreChatScreen(create: () -> Unit) {
    val original = fragmentFactory
    val missing = mutableListOf<Fragment>()
    fragmentFactory = object : FragmentFactory() {
        override fun instantiate(classLoader: ClassLoader, className: String): Fragment = try {
            original.instantiate(classLoader, className)
        } catch (error: Fragment.InstantiationException) {
            if (error.cause !is ClassNotFoundException) throw error
            Fragment().also { missing.add(it) }
        }
    }
    try {
        create()
    } finally {
        fragmentFactory = original
    }
    // Remove the viewless placeholders before Android creates fragment views.
    if (missing.isNotEmpty()) {
        val transaction = beginTransaction()
        for (fragment in missing) transaction.remove(fragment)
        transaction.commitNow()
    }
}
