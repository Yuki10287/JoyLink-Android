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
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isEnabled
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withContentDescription
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withSubstring
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.joylink.android.ui.MainActivity
import org.hamcrest.Matchers.not
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RentalFlowTest {
    @Test
    fun checksTheEstimateAndReturnsToTheChosenDurationAfterRecreation() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            waitForUi("目录载入") {
                (it.findViewById<RecyclerView>(R.id.games)?.adapter?.itemCount ?: 0) > 0
            }
            onView(withId(R.id.search)).perform(replaceText("塞尔达传说 王国之泪"), pressImeActionButton())
            waitForUi("搜索结果已显示") {
                val list = it.findViewById<RecyclerView>(R.id.games)
                list != null && list.adapter?.itemCount == 1 && !list.isAnimating &&
                    !list.hasPendingAdapterUpdates() &&
                    list.findViewById<View>(R.id.cover)?.contentDescription == "查看塞尔达传说 王国之泪详情"
            }
            onView(withContentDescription("查看塞尔达传说 王国之泪详情")).perform(click())
            waitForUi("详情页已显示") { it.findViewById<View>(R.id.rent)?.isShown == true }
            onView(withId(R.id.rent)).perform(scrollTo(), click())
            waitForUi("目录报价载入") {
                it.findViewById<TextView>(R.id.rental_action)?.isEnabled == true
            }

            onView(withId(R.id.rental_days_input)).check(matches(withText("3")))
            onView(withId(R.id.rental_days_input)).perform(replaceText("2"), closeSoftKeyboard())
            onView(withId(R.id.rental_action)).check(matches(not(isEnabled())))
            onView(withId(R.id.rental_days_input)).perform(replaceText("31"), closeSoftKeyboard())
            onView(withId(R.id.rental_action)).check(matches(not(isEnabled())))
            onView(withId(R.id.rental_days_input)).perform(replaceText("7"), closeSoftKeyboard())
            onView(withId(R.id.rental_rent)).check(matches(withSubstring("7 天")))
            screenshot("05-rental-estimate")

            onView(withId(R.id.rental_action)).perform(scrollTo(), click())
            onView(withId(R.id.rental_title)).check(matches(withText(R.string.rental_confirm_title)))
            scenario.recreate()
            onView(withId(R.id.rental_title)).check(matches(withText(R.string.rental_confirm_title)))
            onView(withId(R.id.rental_rent)).check(matches(withSubstring("7 天")))
            screenshot("06-rental-confirmation")

            onView(withId(R.id.rental_action)).perform(scrollTo(), click())
            onView(withId(R.id.rental_title)).check(matches(withText(R.string.rental_title)))
            onView(withId(R.id.rental_days_input)).check(matches(withText("7")))

            onView(withId(R.id.rental_action)).perform(scrollTo(), click())
            onView(withId(R.id.rental_checkout)).perform(scrollTo(), click())
            onView(withId(R.id.checkout_terms)).check(matches(withSubstring("7 天")))
            onView(withId(R.id.checkout_action)).perform(scrollTo(), click())
            onView(withId(R.id.login_username)).check(matches(isDisplayed()))
            onView(withId(R.id.login_password)).check(matches(isDisplayed()))
            onView(withId(R.id.nav_orders)).perform(click())
            onView(withId(R.id.orders_login)).check(matches(isDisplayed()))
        }
    }
}
