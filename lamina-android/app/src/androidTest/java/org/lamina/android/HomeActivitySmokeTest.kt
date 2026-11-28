package org.lamina.android

import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeActivitySmokeTest {
    @Test
    fun homeActivityIsExportedAndRegisteredForAndroidHome() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val component = ComponentName(context, LaminaHomeActivity::class.java)
        val activityInfo = context.packageManager.getActivityInfo(component, PackageManager.GET_META_DATA)
        assertTrue(activityInfo.exported)

        val homeIntent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_HOME)
            .addCategory(Intent.CATEGORY_DEFAULT)
        @Suppress("DEPRECATION")
        val matchingActivities = context.packageManager.queryIntentActivities(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
        assertTrue(
            "LaminaHomeActivity must be discoverable as a user-selectable Home app",
            matchingActivities.any { it.activityInfo?.name == LaminaHomeActivity::class.java.name },
        )
    }

    @Test
    fun homeActivityCanLaunchWithoutBeingMadeTheDefaultLauncher() {
        ActivityScenario.launch(LaminaHomeActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertEquals(LaminaHomeActivity::class.java, activity::class.java)
            }
        }
    }
}
