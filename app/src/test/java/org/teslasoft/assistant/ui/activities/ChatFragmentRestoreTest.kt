package org.teslasoft.assistant.ui.activities

import android.app.Application
import android.os.Bundle
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [28])
@ConscryptMode(ConscryptMode.Mode.OFF)
class ChatFragmentRestoreTest {
    class OldPanel : Fragment()

    @Test fun resumingOrdinaryChatAfterUpdateDropsMissingPanelAndKeepsOtherState() {
        val before = Robolectric.buildActivity(FragmentActivity::class.java).setup()
        val other = Fragment().apply {
            arguments = Bundle().apply { putString("draft", "still here") }
        }
        before.get().supportFragmentManager.beginTransaction()
            .add(OldPanel(), "old")
            .add(other, "other")
            .commitNow()
        val state = Bundle()
        before.pause().saveInstanceState(state).stop().destroy()

        val after = Robolectric.buildActivity(FragmentActivity::class.java)
        val manager = after.get().supportFragmentManager
        // Model an APK where the old class no longer exists. Let AndroidX
        // perform the actual class lookup and produce its normal exception.
        val factory = object : FragmentFactory() {
            override fun instantiate(classLoader: ClassLoader, className: String): Fragment =
                super.instantiate(classLoader, if (className == OldPanel::class.java.name)
                    "org.teslasoft.assistant.ui.fragments.RemovedPanel" else className)
        }
        manager.fragmentFactory = factory
        manager.restoreChatScreen { after.create(state) }
        after.start().resume().visible()
        try {
            assertSame(factory, manager.fragmentFactory)
            assertNull(manager.findFragmentByTag("old"))
            assertEquals("still here", manager.fragments.single().requireArguments().getString("draft"))
        } finally {
            after.pause().stop().destroy()
        }
    }

    @Test fun existingFragmentFailuresAreStillReportedAndFactoryIsRestored() {
        val activity = Robolectric.buildActivity(FragmentActivity::class.java).setup()
        try {
            val manager = activity.get().supportFragmentManager
            val failure = Fragment.InstantiationException("broken constructor", IllegalStateException())
            val factory = object : FragmentFactory() {
                override fun instantiate(classLoader: ClassLoader, className: String): Fragment = throw failure
            }
            manager.fragmentFactory = factory
            val thrown = assertThrows(Fragment.InstantiationException::class.java) {
                manager.restoreChatScreen {
                    manager.fragmentFactory.instantiate(activity.get().classLoader, Fragment::class.java.name)
                }
            }
            assertSame(failure, thrown)
            assertSame(factory, manager.fragmentFactory)
        } finally {
            activity.pause().stop().destroy()
        }
    }
}
