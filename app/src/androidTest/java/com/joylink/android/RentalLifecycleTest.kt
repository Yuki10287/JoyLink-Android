package com.joylink.android

import android.content.Context
import android.view.View
import android.widget.EditText
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.closeSoftKeyboard
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.joylink.android.data.RentalApi
import com.joylink.android.data.RentalOrdersRepository
import com.joylink.android.ui.LoginViewModel
import com.joylink.android.ui.MainActivity
import com.joylink.android.ui.ShippingAddressViewModel
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class RentalLifecycleTest {
    @Test
    fun addressDraftSurvivesRecreationAndSavesTheEditedValues() {
        val fixture = RentalHttpFixture()
        fixture.expectLogin()
        fixture.expect("GET", "/api/account/addresses/41") { succeed(address()) }
        fixture.expect("PUT", "/api/account/addresses/41") { request ->
            assertEquals("Unsaved draft", request.body.getString("addressText"))
            assertEquals("Edited recipient", request.body.getString("recipientName"))
            assertFalse(request.body.getBoolean("isDefault"))
            succeed(address().put("addressText", "Unsaved draft").put("recipientName", "Edited recipient").put("isDefault", false))
        }
        withRepository(fixture) { _ ->
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { it.openShippingAddress("41") }
                waitForUi("Address loaded") { root -> root.findViewById<EditText>(R.id.address_full_input)?.text?.toString() == "Original address" }
                onView(withId(R.id.address_recipient_input)).perform(replaceText("Edited recipient"), closeSoftKeyboard())
                onView(withId(R.id.address_full_input)).perform(replaceText("Unsaved draft"), closeSoftKeyboard())
                onView(withId(R.id.address_default)).perform(click())
                scenario.recreate()
                onView(withId(R.id.address_full_input)).check(matches(withText("Unsaved draft")))
                onView(withId(R.id.address_recipient_input)).check(matches(withText("Edited recipient")))
                scenario.onActivity { assertFalse(it.findViewById<android.widget.CompoundButton>(R.id.address_default).isChecked) }
                onView(withId(R.id.address_save_button)).perform(click())
                waitForUi("Address saved and editor closed") { it.findViewById<View>(R.id.address_save_button) == null }
            }
        }
        fixture.assertConsumed()
    }

    @Test
    fun profileDraftSurvivesRecreationWithoutASecondFetch() {
        val fixture = RentalHttpFixture()
        fixture.expectLogin()
        val profile = JSONObject().put("id", "9").put("role", "CUSTOMER").put("username", "test_customer")
            .put("nickname", "Server nickname").put("email", "old@example.test")
        fixture.expect("GET", "/api/account") { succeed(profile) }
        fixture.expect("PUT", "/api/account/profile") { request ->
            assertEquals("Draft nickname", request.body.getString("nickname"))
            assertEquals("new@example.test", request.body.getString("email"))
            succeed(JSONObject(profile.toString()).put("nickname", "Draft nickname").put("email", "new@example.test"))
        }
        withRepository(fixture) { repository ->
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { it.openProfile() }
                waitForUi("Profile loaded") { root -> root.findViewById<EditText>(R.id.account_nickname_input)?.text?.toString() == "Server nickname" }
                onView(withId(R.id.account_nickname_input)).perform(replaceText("Draft nickname"), closeSoftKeyboard())
                onView(withId(R.id.account_email_input)).perform(replaceText("new@example.test"), closeSoftKeyboard())
                scenario.recreate()
                onView(withId(R.id.account_nickname_input)).check(matches(withText("Draft nickname")))
                onView(withId(R.id.account_email_input)).check(matches(withText("new@example.test")))
                onView(withId(R.id.form_submit)).perform(click())
                waitForUi("Profile saved and form closed") { it.findViewById<View>(R.id.form_submit) == null }
                assertEquals("Draft nickname", repository.state.value.customer?.name)
            }
        }
        fixture.assertConsumed()
    }

    @Test
    fun anInFlightLoginCompletesOnceAfterRecreation() {
        val fixture = RentalHttpFixture()
        val requested = CountDownLatch(1)
        val finish = CountDownLatch(1)
        fixture.expectLogin {
            requested.countDown()
            assertTrue("Release simulated login", finish.await(20, TimeUnit.SECONDS))
        }
        withRepository(fixture, signIn = false) { repository ->
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { it.openLogin() }
                waitForUi("Login displayed") { it.findViewById<View>(R.id.login_submit)?.isShown == true }
                onView(withId(R.id.login_username)).perform(replaceText("test_customer"), closeSoftKeyboard())
                onView(withId(R.id.login_password)).perform(replaceText("fixture-password"), closeSoftKeyboard())
                onView(withId(R.id.login_submit)).perform(click())
                try {
                    assertTrue(requested.await(10, TimeUnit.SECONDS))
                    scenario.recreate()
                    waitForUi("Login still in progress") { it.findViewById<View>(R.id.login_submit)?.isEnabled == false }
                    onView(withId(R.id.login_username)).check(matches(withText("test_customer")))
                } finally { finish.countDown() }
                waitForUi("Login completed and returned") { it.findViewById<View>(R.id.login_submit) == null }
                assertEquals("9", repository.state.value.customer?.id)
            }
        }
        fixture.assertConsumed()
    }

    @Test
    fun restoredSavedStateKeepsAddressDraftsButExcludesPasswords() {
        val fixture = RentalHttpFixture()
        fixture.expectLogin()
        withRepository(fixture) { repository ->
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                val loginState = SavedStateHandle()
                val login = LoginViewModel(repository, loginState)
                login.setUsername("draft_user")
                login.setPassword("must-stay-in-memory")
                val restoredLogin = LoginViewModel(repository, copyState(loginState))
                assertEquals("draft_user", restoredLogin.state.value.username)
                assertEquals("", restoredLogin.state.value.password)
                assertFalse(loginState.keys().any { it.contains("password", ignoreCase = true) })

                val addressState = SavedStateHandle(mapOf("addressDraftCustomer" to "9", "addressDraftLoaded" to true, "addressId" to "41"))
                val address = ShippingAddressViewModel(repository, addressState)
                address.edit("addressRecipient", "Restored recipient")
                address.edit("addressPhone", "13800000000")
                address.edit("addressText", "Restored draft")
                address.setDefault(true)
                val restoredAddress = ShippingAddressViewModel(repository, copyState(addressState))
                assertEquals(address.state.value.draft, restoredAddress.state.value.draft)
                assertTrue(restoredAddress.state.value.loaded)
                // Clear ViewModels to cancel their session observers after this test.
                androidx.lifecycle.ViewModelStore().apply {
                    put("address", address); put("restored", restoredAddress); put("login", login); put("restoredLogin", restoredLogin)
                    clear()
                }
            }
        }
        fixture.assertConsumed()
    }

    private fun copyState(source: SavedStateHandle) = SavedStateHandle(source.keys().associateWith { source.get<Any?>(it) })
    private fun address() = JSONObject().put("id", "41").put("recipientName", "Original recipient")
        .put("phone", "13800000000").put("addressText", "Original address").put("isDefault", true)

    private fun withRepository(fixture: RentalHttpFixture, signIn: Boolean = true, action: (RentalOrdersRepository) -> Unit) {
        val app: JoyLinkApp = ApplicationProvider.getApplicationContext()
        val name = "lifecycle-test-${UUID.randomUUID()}"
        val repository = RentalOrdersRepository(app.getSharedPreferences(name, Context.MODE_PRIVATE), RentalApi(fixture::connect))
        if (signIn) runBlocking { repository.signIn("test_customer", "fixture-password") }
        val field = JoyLinkApp::class.java.getDeclaredField("rentalOrders\$delegate").apply { isAccessible = true }
        val previous = field.get(app)
        field.set(app, lazyOf(repository))
        try { action(repository) } finally { field.set(app, previous); app.deleteSharedPreferences(name) }
    }
}
