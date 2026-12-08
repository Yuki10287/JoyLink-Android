package com.joylink.android

import android.widget.TextView
import android.view.View
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.closeSoftKeyboard
import androidx.test.espresso.action.ViewActions.pressImeActionButton
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isEnabled
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.isDescendantOfA
import androidx.test.espresso.matcher.ViewMatchers.withContentDescription
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withSubstring
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.joylink.android.ui.MainActivity
import com.joylink.android.ui.DetailFragment
import com.joylink.android.ui.RentalFragment
import org.hamcrest.Matchers.allOf
import org.hamcrest.Matchers.not
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RentalFlowTest {
    @Test
    fun editsTheDurationAndGoesStraightToCheckout() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as JoyLinkApp
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val game = catalogueGamesForRental(app, 1).single()
            val coverDescription = "查看${game.name}详情"
            onView(withId(R.id.search)).perform(replaceText(game.name), pressImeActionButton())
            waitForUi("搜索结果已显示") {
                val list = it.findViewById<RecyclerView>(R.id.games)
                list != null && list.adapter?.itemCount == 1 && !list.isAnimating &&
                    !list.hasPendingAdapterUpdates() &&
                    list.findViewById<View>(R.id.cover)?.contentDescription == coverDescription
            }
            onView(withContentDescription(coverDescription)).perform(click())
            waitForUi("可租卡带详情") { it.findViewById<View>(R.id.rent)?.run { isShown && isEnabled } == true }
            onView(withId(R.id.rent)).perform(click())
            waitForUi("目录报价载入") {
                it.findViewById<TextView>(R.id.rental_action)?.isEnabled == true
            }

            onView(withId(R.id.rental_days_input)).check(matches(withText("3")))
            onView(withId(R.id.rental_minus)).check(matches(not(isEnabled())))
            onView(withId(R.id.rental_plus)).perform(click())
            onView(withId(R.id.rental_days_input)).check(matches(withText("4")))
            onView(withId(R.id.rental_minus)).perform(click())
            onView(withId(R.id.rental_days_input)).check(matches(withText("3")))
            onView(withId(R.id.rental_days_input)).perform(replaceText("2"), closeSoftKeyboard())
            onView(withId(R.id.rental_action)).check(matches(not(isEnabled())))
            onView(withId(R.id.rental_days_input)).perform(replaceText("31"), closeSoftKeyboard())
            onView(withId(R.id.rental_action)).check(matches(not(isEnabled())))
            onView(withId(R.id.rental_days_input)).perform(replaceText("30"), closeSoftKeyboard())
            onView(withId(R.id.rental_plus)).check(matches(not(isEnabled())))
            onView(withId(R.id.rental_days_input)).perform(replaceText("7"), closeSoftKeyboard())
            onView(allOf(withId(R.id.order_fact_label), isDescendantOfA(withId(R.id.rental_rent))))
                .check(matches(withSubstring("7 天")))
            scenario.onActivity { activity ->
                assertTrue(activity.supportFragmentManager.findFragmentById(R.id.fragment_container) is DetailFragment)
                val sheet = activity.supportFragmentManager.findFragmentByTag(RentalFragment.TAG) as? RentalFragment
                assertTrue(sheet?.showsDialog == true)
            }
            screenshot("05-rental-estimate")

            scenario.recreate()
            onView(withId(R.id.rental_days_input)).check(matches(withText("7")))
            waitForUi("重建后报价已恢复") { it.findViewById<View>(R.id.rental_action)?.isEnabled == true }
            onView(withId(R.id.rental_action)).perform(click())
            onView(withId(R.id.order_screen_title)).check(matches(withText(R.string.checkout_title)))
            onView(withId(R.id.checkout_terms)).check(matches(withSubstring("7 天")))
            screenshot("06-checkout")
            onView(withId(R.id.order_back)).perform(click())
            onView(withId(R.id.rent)).perform(click())
            onView(withId(R.id.rental_days_input)).check(matches(withText("7")))
            waitForUi("返回后报价已恢复") { it.findViewById<View>(R.id.rental_action)?.isEnabled == true }

            onView(withId(R.id.rental_action)).perform(click())
            onView(withId(R.id.checkout_action)).perform(click())
            onView(withId(R.id.login_username)).check(matches(isDisplayed()))
            onView(withId(R.id.login_password)).check(matches(isDisplayed()))
            repeat(2) { onView(withId(R.id.order_back)).perform(click()) }
            onView(withId(R.id.back)).perform(click())
            onView(withId(R.id.nav_account)).perform(click())
            onView(withId(R.id.account_orders)).perform(click())
            onView(withId(R.id.orders_login)).check(matches(isDisplayed()))
        }
    }
}
