package com.joylink.android

import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.joylink.android.ui.MainActivity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Run seed on 0.9.1, install 0.9.2 with adb install -r, then run verify on the same isolated app. */
@RunWith(AndroidJUnit4::class)
class UpgradePersistenceTest {
    @Test fun seedPreviousVersion() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("upgradePhase") == "seed")
        val app = app()
        assertEquals("0.9.1", app.packageManager.getPackageInfo(app.packageName, 0).versionName)
        app.repository.initialize()
        val game = requireNotNull(app.database.games().observeGame("1").first())
        app.repository.add(game)
        app.repository.saveNote("1", NOTE)
        app.rentalCart.add(game)
        val entry = app.rentalCart.entries.value.single { it.gameId == "1" }
        app.rentalCart.select(entry.key, false)
        app.getSharedPreferences("upgrade-test", 0).edit().putString("entryKey", entry.key).commit()
        assertEquals(NOTE, app.database.wishlist().find(app.repository.scopeId, "1")?.note)
    }

    @Test fun installedUpgradeKeepsNotesCartAndSelection() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("upgradePhase") == "verify")
        val app = app()
        assertEquals("0.9.2", app.packageManager.getPackageInfo(app.packageName, 0).versionName)
        val expectedKey = app.getSharedPreferences("upgrade-test", 0).getString("entryKey", null)
        assertNotNull(expectedKey)
        runBlocking { assertEquals(NOTE, app.database.wishlist().find(app.repository.scopeId, "1")?.note) }
        val entry = app.rentalCart.entries.value.single { it.gameId == "1" }
        assertEquals(expectedKey, entry.key)
        assertFalse(entry.selected)
        ActivityScenario.launch(MainActivity::class.java).use {
            onView(withId(R.id.nav_wishlist)).perform(click())
            waitForUi("Saved note displayed after APK upgrade") { it.findViewById<TextView>(R.id.note)?.text?.toString() == NOTE }
            screenshot("18-upgrade-keeps-note")
        }
    }

    private fun app() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as JoyLinkApp
    private companion object { const val NOTE = "覆盖安装验证：收藏、备注和购物车选择必须保留。" }
}
