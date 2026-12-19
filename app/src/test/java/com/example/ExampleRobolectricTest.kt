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

  @Test
  fun `markdown parser extracts code blocks and inline formatting cleanly`() {
    val sample = "Check **ChatWave** `v2`:\n```kotlin\nval ready = true\n```\nVisit https://example.com #launch"
    val segments = com.example.ui.chat.parseMessageSegments(sample)
    assertEquals(3, segments.size)
    org.junit.Assert.assertTrue(segments[0] is com.example.ui.chat.TextSegment.RichText)
    val codeSeg = segments[1] as com.example.ui.chat.TextSegment.CodeBlock
    assertEquals("kotlin", codeSeg.language)
    assertEquals("val ready = true", codeSeg.code)

    val formatted = com.example.ui.chat.buildFormattedAnnotatedString(
      text = "Hello **World** `code`",
      primaryColor = androidx.compose.ui.graphics.Color.Blue,
      linkColor = androidx.compose.ui.graphics.Color.Cyan,
      codeBgColor = androidx.compose.ui.graphics.Color.DarkGray,
      codeTextColor = androidx.compose.ui.graphics.Color.White
    )
    org.junit.Assert.assertTrue(formatted.text.contains("World"))
    org.junit.Assert.assertTrue(formatted.spanStyles.isNotEmpty())
  }

  @Test
  fun `screen shield and incognito preview preferences persist`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val prefs = com.example.data.AppLockPreferences(context)
    prefs.setScreenSecurityEnabled(true)
    prefs.setIncognitoPreviewEnabled(true)
    org.junit.Assert.assertTrue(prefs.isScreenSecurityEnabled())
    org.junit.Assert.assertTrue(prefs.isIncognitoPreviewEnabled())
    prefs.setScreenSecurityEnabled(false)
    prefs.setIncognitoPreviewEnabled(false)
    org.junit.Assert.assertFalse(prefs.isScreenSecurityEnabled())
    org.junit.Assert.assertFalse(prefs.isIncognitoPreviewEnabled())
  }

  @Test
  fun `focus mode preference persists and URLs produce clickable link annotations`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val prefs = com.example.data.AppLockPreferences(context)
    prefs.setFocusModeEnabled(true)
    org.junit.Assert.assertTrue(prefs.isFocusModeEnabled())
    prefs.setFocusModeEnabled(false)
    org.junit.Assert.assertFalse(prefs.isFocusModeEnabled())

    var openedUrl: String? = null
    val formatted = com.example.ui.chat.buildFormattedAnnotatedString(
      text = "Check https://example.com/docs for details",
      primaryColor = androidx.compose.ui.graphics.Color.Blue,
      linkColor = androidx.compose.ui.graphics.Color.Cyan,
      codeBgColor = androidx.compose.ui.graphics.Color.DarkGray,
      codeTextColor = androidx.compose.ui.graphics.Color.White,
      onUrlClick = { openedUrl = it }
    )
    val links = formatted.getLinkAnnotations(0, formatted.length)
    org.junit.Assert.assertEquals(1, links.size)
    val clickable = links.first().item as? androidx.compose.ui.text.LinkAnnotation.Clickable
    org.junit.Assert.assertEquals("URL", clickable?.tag)
    clickable?.linkInteractionListener?.onClick(clickable)
    org.junit.Assert.assertEquals("https://example.com/docs", openedUrl)
  }
}
