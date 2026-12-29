package com.familywardrobe.app

import androidx.test.core.app.ActivityScenario
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Robolectric smoke test for the real application graph: Application/AppContainer,
 * Room database construction, DataStore, MainViewModel and the initial Compose frame.
 * Hardware-backed camera/Keystore paths are still verified on a real device.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MainActivitySmokeTest {
    @Test
    fun appStartsIntoTheInitialComposeFrameWithoutCrashing() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertFalse("MainActivity should stay alive after startup", activity.isFinishing)
                assertFalse("MainActivity should not be destroyed", activity.isDestroyed)
            }
        }
    }
}
