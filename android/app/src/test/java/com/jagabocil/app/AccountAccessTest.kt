package com.jagabocil.app

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w400dp-h720dp")
class AccountAccessTest {
    private val parent = SavedAccount("parent", "bersama", "Orang Tua Uji")
    private val child = SavedAccount("child", "bersama", "Anak Uji")

    private val accounts = object : ExternalResource() {
        override fun before() {
            val store = SessionStore(RuntimeEnvironment.getApplication())
            store.clear()
            store.remember(parent)
            store.remember(child)
        }

        override fun after() {
            val store = SessionStore(RuntimeEnvironment.getApplication())
            store.clear()
            store.forget(parent)
            store.forget(child)
        }
    }

    private val ui = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(accounts).around(ui)

    @Test fun bothRolesCanBeSelectedWithTheSameUsername() {
        ui.onNodeWithText("Pilih akun").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText(parent.name).performScrollTo().performClick()
        ui.onNodeWithText("Masuk sebagai orang tua").assertIsDisplayed()
        ui.onNodeWithText(parent.username).assertIsDisplayed()
        ui.onNodeWithContentDescription("Kembali").performClick()
        ui.onNodeWithText(child.name).performScrollTo().performClick()
        ui.onNodeWithText("Masuk sebagai anak").assertIsDisplayed()
        ui.onNodeWithText(child.username).assertIsDisplayed()
    }

    @Test fun unlockedBiometricTokenIsOnlyHeldForTheActiveProcess() {
        val context = RuntimeEnvironment.getApplication()
        val store = SessionStore(context)
        try {
            store.activateUnlocked("unlocked-for-test", parent)
            assertEquals(parent.id, store.activeAccountId())
            assertEquals("unlocked-for-test", SessionStore(context).token())
            assertNull(context.getSharedPreferences("session", Context.MODE_PRIVATE).getString("token", null))
            store.clear()
            assertEquals("", store.token())
            assertEquals(listOf(parent, child), store.accounts())
        } finally { store.clear() }
    }
}
