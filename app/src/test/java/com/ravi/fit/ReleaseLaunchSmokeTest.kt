package com.ravi.fit

import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Smoke test verifying that [MainActivity] cold-launches through [AppContainer], ViewModel wiring,
 * and root Compose mounting without throwing on both `debug` and `release` unit-test variants.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReleaseLaunchSmokeTest {

    /**
     * Launches [MainActivity] into the resumed lifecycle state and asserts that no uncaught
     * startup exception occurs during `onCreate` or initial composition.
     */
    @Test
    fun mainActivity_coldLaunchesToResumedWithoutCrashing() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertEquals(Lifecycle.State.RESUMED, activity.lifecycle.currentState)
            }
        }
    }
}
