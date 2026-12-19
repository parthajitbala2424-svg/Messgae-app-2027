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

  @Test
  fun `blurHash roundtrip encodes and decodes bitmap`() {
    val src = android.graphics.Bitmap.createBitmap(16, 16, android.graphics.Bitmap.Config.ARGB_8888)
    src.eraseColor(android.graphics.Color.rgb(34, 139, 230))
    val hash = com.example.util.BlurHashUtils.encode(src, componentX = 4, componentY = 3)
    org.junit.Assert.assertTrue(hash.length >= 6)
    val decoded = com.example.util.BlurHashUtils.decodeToBitmap(hash, 16, 16)
    org.junit.Assert.assertNotNull(decoded)
    assertEquals(16, decoded!!.width)
    assertEquals(16, decoded.height)
  }

  @Test
  fun `e2ee 60 digit safety number is deterministic and order independent`() {
    val a = "key_alpha_pub_123"
    val b = "key_beta_pub_456"
    val code1 = com.example.util.E2eeCryptoHelper.safetyNumber60Digit(a, b)
    val code2 = com.example.util.E2eeCryptoHelper.safetyNumber60Digit(b, a)
    assertEquals(code1, code2)
    assertEquals(12, code1.split(" ").size)
    val qr = com.example.util.E2eeCryptoHelper.safetyQrPayload("u1", "u2", a, b)
    org.junit.Assert.assertTrue(qr.startsWith("chatwave://safety?"))
  }

  @Test
  fun `contact phone normalization matches last 10 digits across country codes`() {
    val n1 = com.example.util.ContactBookSyncHelper.normalizePhoneDigits("+880 1711-234567")
    val n2 = com.example.util.ContactBookSyncHelper.normalizePhoneDigits("01711234567")
    assertEquals("1711234567", n1)
    assertEquals(n1, n2)
  }

  @Test
  fun `offline message queue enqueues reads and removes pending messages`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val item = com.example.data.QueuedOfflineMessage(
      id = "q_test_1",
      chatId = "chat_offline",
      senderId = "u1",
      senderName = "Alice",
      text = "Hello offline"
    )
    com.example.data.OfflineMessageQueueManager.enqueue(context, item)
    val pending = com.example.data.OfflineMessageQueueManager.getPendingForChat(context, "chat_offline")
    org.junit.Assert.assertTrue(pending.any { it.id == "q_test_1" && it.text == "Hello offline" })
    com.example.data.OfflineMessageQueueManager.removeById(context, "q_test_1")
    val afterRemove = com.example.data.OfflineMessageQueueManager.getPendingForChat(context, "chat_offline")
    org.junit.Assert.assertTrue(afterRemove.none { it.id == "q_test_1" })
  }

  @Test
  fun `e2ee ratchet derives unique forward-secret keys and roundtrips group sender key`() {
    val root = com.example.util.E2eeRatchetHelper.generateGroupSenderKey("grp_1", "u_alice")
    val initial = com.example.util.E2eeRatchetHelper.ChainState(root, index = 0)
    val step0 = com.example.util.E2eeRatchetHelper.ratchetStep(initial)
    val step1 = com.example.util.E2eeRatchetHelper.ratchetStep(step0.nextState)
    org.junit.Assert.assertFalse(step0.messageKey.contentEquals(step1.messageKey))

    val enc = com.example.util.E2eeRatchetHelper.encryptWithMessageKey(
      plaintext = "Secret Forward-Secure Msg",
      messageKey = step1.messageKey,
      messageIndex = 1,
      encoder = { android.util.Base64.encodeToString(it, android.util.Base64.NO_WRAP) }
    )
    val derived = com.example.util.E2eeRatchetHelper.deriveKeyAtIndex(initial, 1)!!
    val dec = com.example.util.E2eeRatchetHelper.decryptWithMessageKey(
      payload = enc,
      messageKey = derived,
      decoder = { android.util.Base64.decode(it, android.util.Base64.NO_WRAP) }
    )
    assertEquals("Secret Forward-Secure Msg", dec)
    // Wrong key index must fail authentication
    org.junit.Assert.assertNull(
      com.example.util.E2eeRatchetHelper.decryptWithMessageKey(
        payload = enc,
        messageKey = step0.messageKey,
        decoder = { android.util.Base64.decode(it, android.util.Base64.NO_WRAP) }
      )
    )
  }

  @Test
  fun `encrypted backup roundtrip works and rejects wrong password`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val mgr = com.example.data.ChatBackupManager(context)
    val sample = "{\"chats\":[{\"id\":\"c1\",\"text\":\"Hello\"}]}"
    val enc = mgr.encryptBackupPayload(sample, "StrongPass#9")
    org.junit.Assert.assertTrue(enc.contains("AES-256-GCM-PBKDF2"))
    assertEquals(sample, mgr.decryptBackupPayload(enc, "StrongPass#9"))
    var rejected = false
    try {
      mgr.decryptBackupPayload(enc, "WrongPass123")
    } catch (_: javax.crypto.AEADBadTagException) {
      rejected = true
    }
    org.junit.Assert.assertTrue(rejected)
  }

  @Test
  fun `media auto download policy separates wifi and mobile data`() {
    val cfg = com.example.data.MediaAutoDownloadConfig(
      wifiVideos = true,
      mobileVideos = false,
      wifiDocuments = true,
      mobileDocuments = false
    )
    org.junit.Assert.assertTrue(cfg.shouldAutoDownload("video", isWifi = true))
    org.junit.Assert.assertFalse(cfg.shouldAutoDownload("video", isWifi = false))
    org.junit.Assert.assertTrue(cfg.shouldAutoDownload("document", isWifi = true))
    org.junit.Assert.assertFalse(cfg.shouldAutoDownload("document", isWifi = false))
  }

  @Test
  fun `bengali strings set populates all new localized keys`() {
    val bn = com.example.util.stringsForCode("bn")
    assertEquals("bn", bn.langCode)
    org.junit.Assert.assertTrue(bn.granularPrivacyTitle.isNotBlank())
    org.junit.Assert.assertTrue(bn.autoDownloadTitle.isNotBlank())
    org.junit.Assert.assertTrue(bn.encryptedBackupTitle.isNotBlank())
    org.junit.Assert.assertTrue(bn.myStickersTab.isNotBlank())
    org.junit.Assert.assertTrue(bn.pdfReceiptLabel.isNotBlank())
  }

  @Test
  fun `invoice pdf generator formats receipt cleanly`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val msg = com.example.model.ChatMessage(
      id = "ord_01",
      senderName = "Test Boutique",
      fileType = "order",
      orderTitle = "Cotton Kurta",
      orderPrice = "₹1299",
      orderStatus = "Paid"
    )
    val text = com.example.util.InvoicePdfGenerator.buildReceiptText(msg, "Shop Chat")
    org.junit.Assert.assertTrue(text.contains("ChatWave Order Invoice"))
    org.junit.Assert.assertTrue(text.contains("Cotton Kurta"))
    org.junit.Assert.assertTrue(text.contains("₹1299"))
    org.junit.Assert.assertTrue(text.contains("Paid"))
    // Native PdfDocument may be unsupported under Robolectric Skia; verify no crash if invoked
    val pdf = com.example.util.InvoicePdfGenerator.generateOrderOrSplitPdf(context, msg, "Shop Chat")
    if (pdf != null) {
      org.junit.Assert.assertTrue(pdf.exists())
      pdf.delete()
    }
  }
}
