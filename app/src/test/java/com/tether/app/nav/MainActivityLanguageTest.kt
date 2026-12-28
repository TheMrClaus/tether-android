package com.tether.app.nav

import android.app.Application
import android.content.Context
import android.os.Looper
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.tether.app.MainActivity
import com.tether.app.ui.ClientLocator
import org.junit.After
import org.junit.Assert.assertNotSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * `tr()` reads no Compose state, so a language switch must build MainActivity again. The manifest
 * leaves `locale` out of its `configChanges`; this fails if it is ever claimed there.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class MainActivityLanguageTest {
    @After
    fun tearDown() = ClientLocator.installForTest(null)

    @Test
    fun aLanguageSwitchRecreatesTheActivity() {
        val resolver = ApplicationProvider.getApplicationContext<Context>().contentResolver
        Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        ClientLocator.installForTest(NavTestClient())
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val before = controller.get()

        RuntimeEnvironment.setQualifiers("+pt-rBR")
        controller.configurationChange()
        repeat(5) { shadowOf(Looper.getMainLooper()).idle() }

        assertNotSame(before, controller.get())
        controller.pause().stop().destroy()
    }
}
