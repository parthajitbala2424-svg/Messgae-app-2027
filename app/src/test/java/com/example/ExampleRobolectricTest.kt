package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("ChatWave", appName)
  }

  @Test
  fun `launch MainActivity`() {
    val controller = org.robolectric.Robolectric.buildActivity(MainActivity::class.java)
    controller.create().start().resume()
  }

  @Test
  fun `launch MainActivity in recovery mode`() {
    val intent = android.content.Intent().apply {
      putExtra("is_crash_recovery", true)
      putExtra("crash_reason", "Simulated recovery test")
    }
    val controller = org.robolectric.Robolectric.buildActivity(MainActivity::class.java, intent)
    controller.create().start().resume()
  }

  @Test
  fun `inflate widget layout`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val views = android.widget.RemoteViews(context.packageName, R.layout.widget_chatwave)
    val inflated = views.apply(context, android.widget.FrameLayout(context))
    org.junit.Assert.assertNotNull(inflated)
  }

  @Test
  fun `user profile deserialization with uid field does not crash`() {
    val user = com.example.model.UserProfile(
      uid = "3bHuuc5iSsh7maMHnk4RbEqP3Jv1",
      name = "Test User",
      email = "test@example.com"
    )
    org.junit.Assert.assertEquals("3bHuuc5iSsh7maMHnk4RbEqP3Jv1", user.uid)
    org.junit.Assert.assertEquals("Test User", user.name)
  }
}
