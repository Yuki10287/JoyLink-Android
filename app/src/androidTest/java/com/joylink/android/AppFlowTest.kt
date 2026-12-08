package com.joylink.android

import android.view.View
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.*
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.*
import com.joylink.android.ui.MainActivity
import org.junit.Test
import org.junit.runner.RunWith
import kotlinx.coroutines.runBlocking

@RunWith(AndroidJUnit4::class)
class AppFlowTest {
    @Test fun searchDetailFavoriteEditAndRecreate() {
        val app: JoyLinkApp = ApplicationProvider.getApplicationContext()
        runBlocking { app.repository.remove("1") }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            waitForUi("目录载入") { (it.findViewById<RecyclerView>(R.id.games)?.adapter?.itemCount ?: 0) > 0 }
            screenshot("01-catalog")
            onView(withId(R.id.search)).perform(replaceText("塞尔达传说 王国之泪"), closeSoftKeyboard())
            waitForUi("搜索到唯一卡带") { root ->
                val games = root.findViewById<RecyclerView>(R.id.games)
                games != null && games.adapter?.itemCount == 1 && !games.isAnimating && !games.hasPendingAdapterUpdates() &&
                    games.findViewById<View>(R.id.cover)?.contentDescription == "查看塞尔达传说 王国之泪详情"
            }
            onView(withContentDescription("查看塞尔达传说 王国之泪详情")).perform(click())
            waitForUi("详情可收藏") { it.findViewById<View>(R.id.favorite)?.isShown == true }
            onView(withId(R.id.favorite)).perform(click())
            waitForUi("收藏成功") { root ->
                root.findViewById<View>(R.id.favorite)?.contentDescription == root.resources.getString(R.string.remove_wishlist)
            }
            onView(withId(R.id.edit_note)).perform(scrollTo(), click())
            waitForUi("备注可编辑") { it.findViewById<android.view.View>(R.id.save)?.isEnabled == true }
            onView(withId(R.id.note_input)).perform(replaceText("实验三验证：重启和断网后仍保留这条备注。"), closeSoftKeyboard())
            onView(withId(R.id.save)).perform(click())
            waitForUi("备注反映到详情") { it.findViewById<TextView>(R.id.note)?.text?.contains("实验三验证") == true }
            waitForUi("保存提示收起") { it.findViewById<android.view.View>(com.google.android.material.R.id.snackbar_text) == null }
            screenshot("02-detail")
            onView(withId(R.id.back)).perform(click())
            onView(withId(R.id.nav_wishlist)).perform(click())
            waitForUi("心愿单载入") { it.findViewById<RecyclerView>(R.id.entries)?.adapter?.itemCount == 1 }
            onView(withId(R.id.note)).check(matches(withText("实验三验证：重启和断网后仍保留这条备注。")))
            screenshot("03-wishlist")
            scenario.recreate()
            waitForUi("重建后心愿单保留") { it.findViewById<TextView>(R.id.note)?.text?.contains("实验三验证") == true }
            onView(withContentDescription("移除塞尔达传说 王国之泪")).perform(click())
            waitForUi("移除后为空") { it.findViewById<RecyclerView>(R.id.entries)?.adapter?.itemCount == 0 }
            onView(withText(R.string.undo)).perform(click())
            waitForUi("撤销恢复备注") { it.findViewById<TextView>(R.id.note)?.text?.contains("实验三验证") == true }
        }
    }
}
