package com.joylink.android

import android.graphics.Bitmap
import android.view.View
import androidx.recyclerview.widget.RecyclerView
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.UiController
import androidx.test.espresso.ViewAction
import androidx.test.espresso.matcher.ViewMatchers.isRoot
import androidx.test.platform.app.InstrumentationRegistry
import com.joylink.android.data.Game
import com.joylink.android.data.RentalEstimate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.hamcrest.Matcher
import java.io.File

internal fun catalogueGamesForRental(app: JoyLinkApp, count: Int): List<Game> {
    waitForUi("目录更新完成") { root ->
        val list = root.findViewById<RecyclerView>(R.id.games)
        list != null && (list.adapter?.itemCount ?: 0) > 0 &&
            !list.hasPendingAdapterUpdates() && root.findViewById<View>(R.id.progress)?.isShown == false
    }
    val games = runBlocking { app.repository.games.first() }
    val cartIds = app.rentalCart.entries.value.mapTo(hashSetOf()) { it.gameId }
    val available = games.asSequence()
        .filter { it.availableStock > 0 && it.id !in cartIds }
        .filter { RentalEstimate.calculate(it.dailyRent, it.deposit, RentalEstimate.allowedDays.first) != null }
        .filter { candidate -> games.count { it.name.contains(candidate.name, ignoreCase = true) } == 1 }
        .take(count)
        .toList()
    check(available.size == count) { "需要 $count 张可租且未加购的卡带，当前找到 ${available.size} 张" }
    return available
}

fun waitForUi(description: String, predicate: (View) -> Boolean) {
    onView(isRoot()).perform(object : ViewAction {
        override fun getConstraints(): Matcher<View> = isRoot()
        override fun getDescription() = description
        override fun perform(controller: UiController, view: View) {
            val deadline = System.currentTimeMillis() + 12_000
            do { if(predicate(view))return; controller.loopMainThreadForAtLeast(80) } while(System.currentTimeMillis() < deadline)
            throw AssertionError("等待失败：$description")
        }
    })
}
fun screenshot(name: String) {
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    instrumentation.waitForIdleSync()
    val directory = File(instrumentation.targetContext.getExternalFilesDir(null), "evidence").apply { mkdirs() }
    instrumentation.uiAutomation.takeScreenshot()?.let { bitmap ->
        File(directory, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }
}
