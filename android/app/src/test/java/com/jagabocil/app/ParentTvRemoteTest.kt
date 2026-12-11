package com.jagabocil.app

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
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

    @Test fun powerAndVolumeAreVisibleBeforeSetupAndSendTheirCommandsAfterPairing() {
        val selected = mutableStateOf<TvSettings?>(null)
        val power = mutableListOf<ParentTvPower>()
        val keys = mutableListOf<TvRemoteKey>()
        ui.activityRule.scenario.onActivity { activity ->
            activity.setContent {
                MaterialTheme {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        val connected = selected.value != null
                        ParentRemotePower(selected.value, connected, timed = false, needsAlarm = false, onPower = { power += it })
                        ParentRemoteButtons(selected.value, connected, onKey = { keys += it })
                    }
                }
            }
        }
        ui.onNodeWithText("Power").assertIsDisplayed().assertIsNotEnabled()
        ui.onNodeWithText("Volume +").performScrollTo().assertIsDisplayed().assertIsNotEnabled()
        ui.runOnIdle { selected.value = tv }
        ui.onNodeWithText("Power").performScrollTo().performClick()
        ui.onNodeWithText("Nyalakan TV").performScrollTo().performClick()
        ui.onNodeWithText("Matikan TV").performScrollTo().performClick()
        ui.onNodeWithText("Volume +").performScrollTo().performClick()
        ui.runOnIdle {
            assertEquals(listOf(ParentTvPower.Toggle, ParentTvPower.On, ParentTvPower.Off), power)
            assertEquals(listOf(TvRemoteKey.VolumeUp), keys)
        }
    }

    @Test fun timedProfileStillAllowsPowerOffWithoutAlarmAccess() {
        val power = mutableListOf<ParentTvPower>()
        ui.activityRule.scenario.onActivity { activity ->
            activity.setContent {
                MaterialTheme {
                    ParentRemotePower(tv, connected = true, timed = true, needsAlarm = true, onPower = { power += it })
                }
            }
        }
        ui.onNodeWithText("Power").assertDoesNotExist()
        ui.onNodeWithText("Nyalakan TV").assertIsNotEnabled()
        ui.onNodeWithText("Matikan TV").performClick()
        ui.runOnIdle { assertEquals(listOf(ParentTvPower.Off), power) }
    }
}
