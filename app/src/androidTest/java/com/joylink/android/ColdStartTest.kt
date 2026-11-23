package com.joylink.android

import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.*
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withContentDescription
import androidx.test.platform.app.InstrumentationRegistry
import com.joylink.android.ui.MainActivity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

// Run separately after force-stop, with emulator networking disabled by the validation command.
@RunWith(AndroidJUnit4::class)
class ColdStartTest {
    @Test fun offlineColdStartReadsDiskAndSupportsEditing() {
        assumeTrue("Run after AppFlowTest with networking disabled", InstrumentationRegistry.getArguments().getString("offlineColdStart") == "true")
        val app: JoyLinkApp = ApplicationProvider.getApplicationContext()
        runBlocking { assertEquals("实验三验证：重启和断网后仍保留这条备注。", app.database.wishlist().find(app.repository.scopeId, "1")?.note) }
        ActivityScenario.launch(MainActivity::class.java).use {
            onView(withId(R.id.nav_wishlist)).perform(click())
            waitForUi("离线冷启动读出备注") { root -> root.findViewById<TextView>(R.id.note)?.text?.contains("实验三验证") == true }
            onView(withContentDescription("编辑塞尔达传说 王国之泪的备注")).perform(click())
            waitForUi("离线备注可编辑") { root -> root.findViewById<android.view.View>(R.id.save)?.isEnabled == true }
            onView(withId(R.id.note_input)).perform(replaceText("离线修改也已保存"), closeSoftKeyboard())
            screenshot("04-note-editor")
            onView(withId(R.id.save)).perform(click())
            waitForUi("离线修改同步到界面") { root -> root.findViewById<TextView>(R.id.note)?.text == "离线修改也已保存" }
            waitForUi("保存提示收起") { root -> root.findViewById<android.view.View>(com.google.android.material.R.id.snackbar_text) == null }
            screenshot("04-offline")
            runBlocking { assertEquals("离线修改也已保存", app.database.wishlist().find(app.repository.scopeId, "1")?.note) }
            runBlocking { app.repository.remove("1") }
        }
    }
}
