package com.joylink.android.ui

import android.os.Bundle
import android.content.res.Configuration
import android.view.View
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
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
import com.joylink.android.data.RentalEstimate
import com.joylink.android.databinding.ActivityMainBinding
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    val model: JoyLinkViewModel by viewModels { JoyLinkViewModel.Factory }
    internal val rentalOrders get() = (application as JoyLinkApp).rentalOrders
    private var rootTab = R.id.nav_catalog
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
        rootTab = savedInstanceState?.getInt("rootTab", R.id.nav_catalog) ?: R.id.nav_catalog
        binding.bottomNav.selectedItemId = rootTab
        binding.bottomNav.setOnItemSelectedListener { item -> showRoot(item.itemId); true }
        supportFragmentManager.addOnBackStackChangedListener(::updateBottomNavigation)
        if (savedInstanceState == null) showRoot(rootTab)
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
            }
        }
    }
    private fun updateBottomNavigation() {
        binding.bottomNav.isVisible = supportFragmentManager.backStackEntryCount == 0
    }

    private fun showRoot(tab: Int) {
        val tag = when (tab) {
            R.id.nav_wishlist -> "wishlist"
            R.id.nav_orders -> "orders"
            else -> "catalog"
        }
        supportFragmentManager.popBackStackImmediate(null, FragmentManager.POP_BACK_STACK_INCLUSIVE)
        rootTab = tab
        if (supportFragmentManager.findFragmentById(R.id.fragment_container)?.tag == tag) return
        val fragment = when (tab) {
            R.id.nav_wishlist -> WishlistFragment()
            R.id.nav_orders -> OrdersFragment()
            else -> CatalogFragment()
        }
        supportFragmentManager.beginTransaction().setReorderingAllowed(true)
            .replace(R.id.fragment_container, fragment, tag)
            .commit()
    }
    fun openGame(id: String) {
        if (supportFragmentManager.findFragmentById(R.id.fragment_container) is DetailFragment) return
        val detail = DetailFragment().apply { arguments = Bundle().apply { putString("gameId", id) } }
        push(detail, "detail")
    }
    internal fun openRental(gameId: String) {
        push(RentalFragment.forGame(gameId), "rental")
    }
    internal fun openCheckout(gameId: String, gameName: String, estimate: RentalEstimate) {
        push(CheckoutFragment.start(gameId, gameName, estimate), "checkout")
    }
    internal fun openPendingCheckout() {
        push(CheckoutFragment(), "checkout")
    }
    internal fun openLogin() {
        push(LoginFragment(), "login")
    }
    internal fun openShippingAddress() {
        push(ShippingAddressFragment(), "shipping-address")
    }
    internal fun openOrder(orderId: String) {
        push(OrderDetailFragment.show(orderId), "order-detail")
    }
    internal fun showOrders() {
        if (rootTab == R.id.nav_orders) showRoot(rootTab)
        else binding.bottomNav.selectedItemId = R.id.nav_orders
    }
    internal fun showCompletedOrder(orderId: String) {
        showOrders()
        openOrder(orderId)
    }
    private fun push(fragment: Fragment, tag: String) {
        if (supportFragmentManager.isStateSaved ||
            supportFragmentManager.findFragmentByTag(tag)?.isVisible == true
        ) return
        supportFragmentManager.beginTransaction().setReorderingAllowed(true)
            .replace(R.id.fragment_container, fragment, tag)
            .addToBackStack(tag).commit()
    }
    fun showCatalog() { binding.bottomNav.selectedItemId = R.id.nav_catalog }
    fun editNote(id: String) {
        if(supportFragmentManager.findFragmentByTag("note") == null)
            NoteDialogFragment().apply { arguments = Bundle().apply { putString("gameId", id) } }.show(supportFragmentManager, "note")
    }
    override fun onSaveInstanceState(outState: Bundle) { outState.putInt("rootTab", rootTab); super.onSaveInstanceState(outState) }
}
