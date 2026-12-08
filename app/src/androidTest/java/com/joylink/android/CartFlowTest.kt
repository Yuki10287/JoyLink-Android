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
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.Visibility.GONE
import androidx.test.espresso.matcher.ViewMatchers.isDescendantOfA
import androidx.test.espresso.matcher.ViewMatchers.isEnabled
import androidx.test.espresso.matcher.ViewMatchers.withContentDescription
import androidx.test.espresso.matcher.ViewMatchers.withEffectiveVisibility
import androidx.test.espresso.matcher.ViewMatchers.hasChildCount
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withSubstring
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.joylink.android.data.RentalEstimate
import com.joylink.android.ui.MainActivity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.hamcrest.Matchers.not
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CartFlowTest {
    @Test
    fun addsAWishlistCartridgeAndOpensTheSameCart() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as JoyLinkApp
        val game = runBlocking {
            app.repository.initialize()
            requireNotNull(app.repository.database.games().observeGame("4").first())
        }
        val savedByTest = runBlocking { app.repository.add(game) }
        val existingKeys = app.rentalCart.entries.value.map { it.key }.toSet()
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                onView(withId(R.id.nav_wishlist)).perform(click())
                val add = "将 ${game.name} 加入购物车"
                val open = "${game.name} 已加入，查看购物车"
                waitForUi("心愿单卡带可以加购") { root ->
                    root.findViewById<View>(R.id.wishlist_cart)?.contentDescription == add
                }
                onView(withContentDescription(add)).perform(click())
                waitForUi("心愿单显示已加购") { root ->
                    root.findViewById<View>(R.id.wishlist_cart)?.contentDescription == open
                }
                screenshot("12-wishlist-cart")
                onView(withContentDescription(open)).perform(click())
                waitForUi("购物车显示刚加购的卡带") {
                    it.findViewById<View>(R.id.cart_selected)?.isShown == true
                }
                onView(withContentDescription("选择${game.name}")).check(matches(isDisplayed()))
                assertEquals(1, app.rentalCart.entries.value.count { it.gameId == game.id })
            }
        } finally {
            runBlocking {
                if (savedByTest) app.repository.remove(game.id)
                val addedKeys = app.rentalCart.entries.value.filter { it.gameId == game.id && it.key !in existingKeys }
                app.rentalCart.remove(addedKeys.map { it.key })
            }
        }
    }

    @Test
    fun showsThreeCartridgeCoversAtCheckoutWithASharedRentalPeriod() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as JoyLinkApp
        val existingKeys = app.rentalCart.entries.value.mapTo(hashSetOf()) { it.key }
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                val gamesInCart = catalogueGamesForRental(app, 3)
                val names = gamesInCart.map { it.name }
                for (name in names) {
                    onView(withId(R.id.search)).perform(replaceText(name), pressImeActionButton())
                    val add = app.getString(R.string.catalog_add_game, name)
                    waitForUi("目录卡片可以直接加入购物车") { root ->
                        val games = root.findViewById<RecyclerView>(R.id.games)
                        val action = root.findViewById<View>(R.id.quick_cart)
                        games != null && games.adapter?.itemCount == 1 && !games.isAnimating && !games.hasPendingAdapterUpdates() &&
                            action?.isEnabled == true && action.contentDescription == add
                    }
                    onView(withContentDescription(add)).perform(click())
                    waitForUi("卡带已加入购物车") { root ->
                        root.findViewById<View>(R.id.quick_cart)?.contentDescription ==
                            app.getString(R.string.catalog_game_in_cart, name)
                    }
                }
                onView(withId(R.id.games)).check(matches(isDisplayed()))
                screenshot("06-direct-add")
                onView(withId(R.id.nav_cart)).perform(click())
                onView(withId(R.id.nav_cart)).check(matches(isDisplayed()))
                waitForSelection(3)
                val addedIds = app.rentalCart.entries.value.filterNot { it.key in existingKeys }.map { it.gameId }
                assertEquals(gamesInCart.map { it.id }, addedIds)
                onView(withId(R.id.cart_duration_row)).check(matches(isDescendantOfA(withId(R.id.screen_actions))))
                onView(withId(R.id.rental_days_input)).check(matches(withText("3")))
                onView(withId(R.id.rental_plus)).perform(click())
                waitForEstimate(requireNotNull(RentalEstimate.calculate(gamesInCart, 4)))
                val secondCartridge = onView(withContentDescription(app.getString(R.string.cart_select_item, names[1])))
                secondCartridge.perform(click())
                waitForSelection(2)
                waitForEstimate(requireNotNull(RentalEstimate.calculate(gamesInCart.filterNot { it.name == names[1] }, 4)))
                secondCartridge.perform(click())
                waitForSelection(3)
                onView(withId(R.id.rental_days_input)).perform(replaceText("31"), closeSoftKeyboard())
                onView(withId(R.id.cart_rent)).check(matches(not(isEnabled())))
                onView(withId(R.id.cart_total)).check(matches(withEffectiveVisibility(GONE)))
                onView(withId(R.id.rental_days_input)).perform(replaceText("30"), closeSoftKeyboard())
                val combined = requireNotNull(RentalEstimate.calculate(gamesInCart, 30))
                waitForEstimate(combined)
                scenario.recreate()
                waitForSelection(3)
                onView(withId(R.id.rental_days_input)).check(matches(withText("30")))
                waitForEstimate(combined)
                screenshot("07-cart")
                onView(withId(R.id.cart_rent)).perform(click())
                onView(withId(R.id.order_screen_title)).check(matches(withText(R.string.checkout_title)))
                onView(withId(R.id.checkout_terms)).check(matches(withSubstring("3 张卡带 · 租期 30 天")))
                onView(withId(R.id.checkout_preview)).check(matches(isDisplayed()))
                onView(withId(R.id.checkout_cartridges)).check(matches(withEffectiveVisibility(GONE)))
                screenshot("13-checkout-overview")
                onView(withId(R.id.checkout_toggle_games)).perform(click())
                onView(withId(R.id.checkout_cartridges)).check(matches(hasChildCount(3)))
                for (name in names) onView(withText(name)).check(matches(isDisplayed()))
                screenshot("14-checkout-cartridges")
                onView(withId(R.id.order_back)).perform(click())
                waitForSelection(3)
                onView(withId(R.id.rental_days_input)).check(matches(withText("30")))
                waitForEstimate(combined)
                onView(withContentDescription(app.getString(R.string.cart_remove_item, names[1]))).perform(click())
                waitForSelection(2)
                waitForEstimate(requireNotNull(RentalEstimate.calculate(gamesInCart.filterIndexed { index, _ -> index != 1 }, 30)))
            }
        } finally {
            runBlocking { app.rentalCart.remove(app.rentalCart.entries.value.map { it.key }.filterNot { it in existingKeys }) }
        }
    }

    private fun waitForSelection(count: Int) = waitForUi("已选 $count 张卡带") { root ->
        root.findViewById<TextView>(R.id.cart_selected)?.text == root.resources.getString(R.string.cart_selected, count) &&
            root.findViewById<TextView>(R.id.cart_rent)?.isEnabled == true
    }

    private fun waitForEstimate(estimate: RentalEstimate) = waitForUi("购物车费用随租期和选中卡带更新") { root ->
        root.findViewById<TextView>(R.id.cart_total)?.text ==
            root.resources.getString(R.string.cart_estimated_total, estimate.total.toPlainString()) &&
            root.findViewById<TextView>(R.id.cart_fees)?.text == root.resources.getString(
                R.string.cart_fee_components, estimate.rent.toPlainString(), estimate.deposit.toPlainString(),
            )
    }
}
