package com.jagabocil.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.ViewModelProvider
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h640dp")
class ChildTvSetupTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val child = Child("child", "Rani", "manual", "1", 0, 15, "none", false)

    @Before fun startAtHome() {
        ui.runOnIdle {
            ViewModelProvider(ui.activity)[AppViewModel::class.java].screen = "home"
        }
    }

    private fun showProfile(profile: Child, role: String = "child") {
        val data = Dashboard(role, profile.name, false, listOf(profile), emptyList(), emptyList(), System.currentTimeMillis())
        ui.runOnIdle {
            val vm = ViewModelProvider(ui.activity)[AppViewModel::class.java]
            runBlocking { vm.applyDashboard(data, "") }
        }
    }

    @Test fun setupPrecedesReadingAndKeepsAccountSwitchingAvailable() {
        showProfile(child)
        ui.onNodeWithText("Hubungkan TV dulu").assertIsDisplayed()
        ui.onNodeWithText("Cari TV di Wi-Fi").assertIsDisplayed()
        ui.onNodeWithText("Beranda").assertDoesNotExist()
        ui.onNodeWithText("Ngaji").assertDoesNotExist()
        ui.onNodeWithContentDescription("Menu akun").performClick()
        ui.onNodeWithText("Ganti akun").performClick()
        ui.onNodeWithText("Pilih akun").assertIsDisplayed()
        ui.onNodeWithContentDescription("Kembali").performClick()
        ui.onNodeWithText("Hubungkan TV dulu").assertIsDisplayed()
    }

    @Test fun savedWifiAddressNeedsLocalPairingButWakeOnlyAndParentSkipSetup() {
        val tv = child.copy(tvTransport = "wifi", tvPlatform = "androidtv", tvHost = "192.168.1.50")
        showProfile(tv.copy(readingAssignment = "plan"))
        ui.onNodeWithText("Hubungkan TV").assertIsDisplayed()
        ui.onNodeWithText("Tugas bacaanmu").assertDoesNotExist()
        showProfile(child.copy(tvTransport = "wifi", tvMac = "00:11:22:33:44:55"))
        ui.onNodeWithText("Ngaji").assertIsDisplayed()
        ui.onNodeWithText("TV saya").performClick()
        ui.onNodeWithContentDescription("Nyalakan TV").assertIsNotEnabled()
        ui.onNodeWithContentDescription("Matikan TV").assertDoesNotExist()
        ui.onNodeWithContentDescription("OK").assertDoesNotExist()
        ui.onNodeWithText("Cek sambungan").assertIsDisplayed()
        ui.onNodeWithContentDescription("Kembali").performClick()
        showProfile(tv, "parent")
        ui.onNodeWithText("Remote TV").assertIsDisplayed()
        ui.onNodeWithText("Hubungkan TV dulu").assertDoesNotExist()
    }

    @Test fun remoteKeepsEditedNameForTheChosenDevice() {
        val tv = child.copy(tvTransport = "wifi", tvMac = "00:11:22:33:44:66")
        showProfile(tv)
        ui.onNodeWithText("TV saya").performClick()
        ui.onNodeWithContentDescription("Ubah nama TV").performClick()
        ui.onNode(hasSetTextAction()).performTextReplacement("  Coocaa ruang keluarga  ")
        ui.onNodeWithText("Simpan").performClick()
        ui.onNodeWithText("Coocaa ruang keluarga").assertIsDisplayed()
        ui.onNodeWithContentDescription("Kembali").performClick()
        showProfile(tv.copy(tvMac = "00:11:22:33:44:77"))
        ui.onNodeWithText("TV saya").performClick()
        ui.onNodeWithText("Coocaa ruang keluarga").assertDoesNotExist()
        showProfile(tv)
        ui.onNodeWithText("Coocaa ruang keluarga").assertIsDisplayed()
    }
}
