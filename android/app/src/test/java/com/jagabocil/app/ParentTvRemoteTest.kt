package com.jagabocil.app

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w390dp-h780dp")
class ParentTvRemoteTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val tv = TvSettings("none", "wifi", "androidtv", "192.168.1.50", "")

    @Test fun sharedRemoteSendsEverySupportedKeyAfterPairing() {
        val selected = mutableStateOf<TvSettings?>(null)
        val power = mutableListOf<TvPower>()
        val keys = mutableListOf<TvRemoteKey>()
        ui.activityRule.scenario.onActivity { activity ->
            activity.setContent {
                MaterialTheme {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        val connected = selected.value != null
                        TvRemotePanel(selected.value, connected, timed = false, canPowerOn = true,
                            onPower = { power += it }, onKey = { keys += it })
                    }
                }
            }
        }
        ui.onNodeWithContentDescription("Power").assertIsDisplayed().assertIsNotEnabled()
        ui.onNodeWithContentDescription("Volume +").performScrollTo().assertIsDisplayed().assertIsNotEnabled()
        ui.runOnIdle { selected.value = tv }
        ui.onNodeWithContentDescription("Power").performScrollTo().performClick()
        ui.onNodeWithContentDescription("Nyalakan TV").performScrollTo().performClick()
        ui.onNodeWithContentDescription("Matikan TV").performScrollTo().performClick()
        val digits = TvRemoteKey.entries.filter { it.label.toIntOrNull() != null }
        val controls = TvRemoteKey.entries - digits.toSet()
        controls.forEach { ui.onNodeWithContentDescription(it.label).performScrollTo().performClick() }
        ui.onNodeWithContentDescription("Tombol angka").performScrollTo().performClick()
        digits.forEach { ui.onNodeWithContentDescription(it.label).performScrollTo().performClick() }
        ui.onNodeWithContentDescription("Tombol arah").performScrollTo().performClick()
        ui.onNodeWithContentDescription("OK").assertExists()
        ui.runOnIdle {
            assertEquals(listOf(TvPower.Toggle, TvPower.On, TvPower.Off), power)
            assertEquals(controls + digits, keys)
        }
    }

    @Test fun childWithoutPermitCanTurnOffAndUseNavigationButCannotWakeOrToggle() {
        ui.activityRule.scenario.onActivity { activity ->
            activity.setContent {
                MaterialTheme {
                    TvRemotePanel(tv, enabled = true, timed = false, canPowerOn = false, onPower = {}, onKey = {})
                }
            }
        }
        ui.onNodeWithContentDescription("Power").assertIsNotEnabled()
        ui.onNodeWithContentDescription("Nyalakan TV").assertIsNotEnabled()
        ui.onNodeWithContentDescription("Matikan TV").assertIsEnabled()
        ui.onNodeWithContentDescription("OK").assertIsEnabled()
        ui.onNodeWithContentDescription("Home TV").assertIsEnabled()
    }

    @Test fun timedProfileStillAllowsPowerOffWithoutAlarmAccess() {
        val power = mutableListOf<TvPower>()
        ui.activityRule.scenario.onActivity { activity ->
            activity.setContent {
                MaterialTheme {
                    TvRemotePanel(tv, enabled = true, timed = true, canPowerOn = false, onPower = { power += it }, onKey = {})
                }
            }
        }
        ui.onNodeWithContentDescription("Power").assertDoesNotExist()
        ui.onNodeWithContentDescription("Nyalakan TV").assertIsNotEnabled()
        ui.onNodeWithContentDescription("Matikan TV").performClick()
        ui.runOnIdle { assertEquals(listOf(TvPower.Off), power) }
    }
}
