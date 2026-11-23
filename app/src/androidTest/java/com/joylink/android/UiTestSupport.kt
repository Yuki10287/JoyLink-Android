package com.joylink.android

import android.graphics.Bitmap
import android.view.View
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.UiController
import androidx.test.espresso.ViewAction
import androidx.test.espresso.matcher.ViewMatchers.isRoot
import androidx.test.platform.app.InstrumentationRegistry
import org.hamcrest.Matcher
import java.io.File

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
