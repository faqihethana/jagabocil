package com.jagabocil.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.ViewModelProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h640dp")
class ReadingTutorialTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun tap(label: String) {
        ui.onNodeWithText(label).performScrollTo().performClick()
    }

    @Test fun familyCanSkipReplayAndFinishTheTutorial() {
        tap("Lewati")
        ui.onNodeWithText("Aku anak").assertIsDisplayed()
        ui.activityRule.scenario.recreate()
        ui.onNodeWithText("Orang tua").assertIsDisplayed()
        tap("Coba tutorial")
        ui.onNodeWithText("Langkah 1 dari 4").assertIsDisplayed()
        tap("Hubungkan TV contoh")
        ui.onNodeWithText("TV contoh terhubung").assertIsDisplayed()
        tap("Buka buku contoh")
        ui.activityRule.scenario.recreate()
        ui.onNodeWithText("Sudah baca").performScrollTo().assertIsDisplayed()

        tap("Sudah baca")
        tap("Coba rekam")
        ui.runOnIdle {
            val vm = ViewModelProvider(ui.activity)[AppViewModel::class.java]
            assertFalse(vm.recording)
            assertEquals(null, vm.recordedFile)
        }
        tap("Selesai merekam")
        tap("Kirim contoh bacaan")
        ui.onNodeWithText("Bacaan terkirim").assertIsDisplayed()
        tap("Lihat dari sisi orang tua")
        tap("Setujui tugas terakhir")
        ui.onNodeWithText("Izin TV siap").assertIsDisplayed()
        tap("Nyalakan TV contoh")
        ui.onNodeWithText("TV contoh menyala!").assertIsDisplayed()
        tap("Selesai")
        ui.onNodeWithText("Aku anak").assertIsDisplayed()
    }
}
