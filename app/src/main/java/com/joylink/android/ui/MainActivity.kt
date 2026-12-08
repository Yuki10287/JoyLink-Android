package com.joylink.android.ui

import android.animation.ValueAnimator
import android.os.Bundle
import android.content.res.Configuration
import android.view.View
import android.widget.ImageView
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.os.BundleCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.joylink.android.JoyLinkApp
import com.google.android.material.snackbar.Snackbar
import com.joylink.android.R
import com.joylink.android.data.OrderDetails
import com.joylink.android.data.OrderGame
import com.joylink.android.data.OrderStatusFilter
import com.joylink.android.data.RentalEstimate
import com.joylink.android.data.RentalOrdersRepository
import com.joylink.android.databinding.ActivityMainBinding
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    val model: JoyLinkViewModel by viewModels { JoyLinkViewModel.Factory }
    internal val rentalOrders get() = (application as JoyLinkApp).rentalOrders
    private var rootTab = R.id.nav_catalog
    private var tabStates = Bundle()
    override fun onCreate(savedInstanceState: Bundle?) {
        // Previous versions can have the standalone order detail fragment in the saved back stack.
        val navigationState = savedInstanceState?.takeIf { it.getBoolean(INLINE_ORDER_NAVIGATION) }
        super.onCreate(navigationState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        val light = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK != Configuration.UI_MODE_NIGHT_YES
        WindowCompat.getInsetsController(window, binding.root).apply {
            isAppearanceLightStatusBars = light
            isAppearanceLightNavigationBars = light
        }
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            // The root owns the safe area; child Material views must not apply it again.
            WindowInsetsCompat.CONSUMED
        }
        rootTab = navigationState?.getInt("rootTab", R.id.nav_catalog) ?: R.id.nav_catalog
        tabStates = navigationState?.getBundle(TAB_STATES) ?: Bundle()
        binding.bottomNav.selectedItemId = rootTab
        binding.bottomNav.setOnItemSelectedListener { item -> showRoot(item.itemId); true }
        supportFragmentManager.addOnBackStackChangedListener(::updateBottomNavigation)
        if (navigationState == null) showRoot(rootTab)
        updateBottomNavigation()
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { model.events.collect { event ->
                    val anchor = binding.bottomNav.takeIf { it.isShown }
                        ?: binding.fragmentContainer.findViewById<View>(R.id.screen_actions)?.takeIf { it.isShown }
                    Snackbar.make(binding.root, event.text, if (event.undo == null) Snackbar.LENGTH_SHORT else Snackbar.LENGTH_LONG)
                        .apply {
                            if (anchor != null) setAnchorView(anchor)
                            event.undo?.let { entry -> setAction(R.string.undo) { model.restore(entry) } }
                        }.show()
                } }
                launch { model.wishlist.collect { entries ->
                    if(entries.isEmpty()) binding.bottomNav.removeBadge(R.id.nav_wishlist)
                    else binding.bottomNav.getOrCreateBadge(R.id.nav_wishlist).number = entries.size
                } }
                launch { model.cartEntries.collect { entries ->
                    if (entries.isEmpty()) binding.bottomNav.removeBadge(R.id.nav_cart)
                    else binding.bottomNav.getOrCreateBadge(R.id.nav_cart).number = entries.size
                } }
            }
        }
    }
    private fun updateBottomNavigation() {
        binding.bottomNav.isVisible = supportFragmentManager.backStackEntryCount == 0
    }

    private fun rootTag(tab: Int) = when (tab) {
            R.id.nav_wishlist -> "wishlist"
            R.id.nav_cart -> "cart"
            R.id.nav_account -> "account"
            else -> "catalog"
    }

    private fun showRoot(tab: Int, animate: Boolean = true) {
        val manager = supportFragmentManager
        if (manager.isStateSaved) return
        val previousTag = rootTag(rootTab)
        val tag = rootTag(tab)
        manager.popBackStackImmediate(null, FragmentManager.POP_BACK_STACK_INCLUSIVE)
        val previous = manager.findFragmentById(R.id.fragment_container)
        rootTab = tab
        binding.bottomNav.menu.findItem(tab)?.isChecked = true
        if (previous?.tag == tag) return
        if (previous != null && previous.tag == previousTag) {
            tabStates.putParcelable(previousTag, manager.saveFragmentInstanceState(previous))
        }
        val fragment = when (tab) {
            R.id.nav_wishlist -> WishlistFragment()
            R.id.nav_cart -> CartFragment()
            R.id.nav_account -> AccountFragment()
            else -> CatalogFragment()
        }
        fragment.setInitialSavedState(BundleCompat.getParcelable(tabStates, tag, Fragment.SavedState::class.java))
        val transaction = manager.beginTransaction().setReorderingAllowed(true)
        if (animate && previous != null && ValueAnimator.areAnimatorsEnabled()) {
            transaction.setCustomAnimations(R.anim.tab_enter, R.anim.tab_exit)
        }
        transaction.replace(R.id.fragment_container, fragment, tag).commit()
    }
    fun openGame(id: String, cover: ImageView? = null) {
        if (supportFragmentManager.findFragmentById(R.id.fragment_container) is DetailFragment) return
        val source = cover?.takeIf {
            ValueAnimator.areAnimatorsEnabled() && it.isAttachedToWindow && it.isLaidOut &&
                it.drawable != null && it.transitionName != null
        }
        val detail = DetailFragment().apply {
            arguments = Bundle().apply {
                putString("gameId", id)
                putString(DetailFragment.COVER_TRANSITION, source?.transitionName)
            }
        }
        push(detail, "detail", source)
    }
    internal fun openRental(gameId: String) {
        val manager = supportFragmentManager
        if (!manager.isStateSaved && manager.findFragmentByTag(RentalFragment.TAG) == null) {
            RentalFragment.forGame(gameId).showNow(manager, RentalFragment.TAG)
        }
    }
    internal fun openCheckout(games: List<OrderGame>, estimate: RentalEstimate, cartEntryKeys: List<String>) {
        push(CheckoutFragment.start(games, estimate, cartEntryKeys = cartEntryKeys), "checkout")
    }
    internal fun openPendingCheckout() {
        push(CheckoutFragment(), "checkout")
    }
    internal fun openLogin() {
        push(LoginFragment(), "login")
    }
    internal fun openRegistration() {
        push(AccountFormFragment.forMode(AccountFormFragment.Mode.REGISTER), "registration")
    }
    internal fun openProfile() {
        push(AccountFormFragment.forMode(AccountFormFragment.Mode.PROFILE), "profile")
    }
    internal fun openPassword() {
        push(AccountFormFragment.forMode(AccountFormFragment.Mode.PASSWORD), "password")
    }
    internal fun openAddressBook() {
        push(AddressBookFragment(), "address-book")
    }
    internal fun openShippingAddress(addressId: String? = null, selectForCheckout: Boolean = false) {
        push(ShippingAddressFragment.edit(addressId, selectForCheckout), "shipping-address")
    }
    internal fun reopenLoginAfterPasswordChange(username: String) {
        if (rootTab == R.id.nav_account) showRoot(rootTab)
        else binding.bottomNav.selectedItemId = R.id.nav_account
        push(LoginFragment.afterPasswordChange(username), "login")
    }
    internal fun openOrders(status: OrderStatusFilter = OrderStatusFilter.ALL) {
        push(OrdersFragment.show(null, null, null, status), "orders")
    }
    internal fun showOrders(
        orderId: String? = null,
        confirmedOrder: OrderDetails? = null,
        ordersOverride: RentalOrdersRepository? = null,
    ) {
        showRoot(R.id.nav_account, animate = false)
        push(OrdersFragment.show(orderId, confirmedOrder, ordersOverride), "orders")
    }
    internal fun showCart() {
        showRoot(R.id.nav_cart)
    }
    private fun push(fragment: Fragment, tag: String, sharedCover: View? = null) {
        if (supportFragmentManager.isStateSaved ||
            supportFragmentManager.findFragmentByTag(tag)?.isVisible == true
        ) return
        val transaction = supportFragmentManager.beginTransaction().setReorderingAllowed(true)
        val sharedName = sharedCover?.transitionName
        if (sharedCover != null && sharedName != null) {
            transaction.addSharedElement(sharedCover, sharedName)
        } else if (ValueAnimator.areAnimatorsEnabled()) {
            transaction.setCustomAnimations(R.anim.page_enter, R.anim.page_exit, R.anim.page_return, R.anim.page_pop_exit)
        }
        transaction.replace(R.id.fragment_container, fragment, tag)
            .addToBackStack(tag).commit()
    }
    fun showCatalog() { showRoot(R.id.nav_catalog) }
    fun editNote(id: String) {
        if(supportFragmentManager.findFragmentByTag("note") == null)
            NoteDialogFragment().apply { arguments = Bundle().apply { putString("gameId", id) } }.show(supportFragmentManager, "note")
    }
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean(INLINE_ORDER_NAVIGATION, true)
        outState.putInt("rootTab", rootTab)
        outState.putBundle(TAB_STATES, tabStates)
        super.onSaveInstanceState(outState)
    }

    private companion object {
        const val TAB_STATES = "tabStates"
        const val INLINE_ORDER_NAVIGATION = "inlineOrderNavigation"
    }
}
