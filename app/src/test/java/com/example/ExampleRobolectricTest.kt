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

  @Test
  fun `developer info constants match requested identity`() {
    assertEquals("Parthajit Bala", com.example.util.DeveloperInfo.NAME)
    assertEquals("parthajitbala1998@gmail.com", com.example.util.DeveloperInfo.EMAIL)
    assertEquals("+91 9474112549", com.example.util.DeveloperInfo.PHONE_DISPLAY)
  }

  @Test
  fun `safe calculator evaluates precedence and rejects div by zero`() {
    assertEquals("14", com.example.util.SafeCalculator.formatResult(com.example.util.SafeCalculator.evaluate("2+3*4")!!))
    assertEquals("20", com.example.util.SafeCalculator.formatResult(com.example.util.SafeCalculator.evaluate("(2+3)*4")!!))
    org.junit.Assert.assertNull(com.example.util.SafeCalculator.evaluate("10/0"))
  }

  @Test
  fun `unit converter and wcag contrast ratio calculate accurately`() {
    val miles = com.example.util.UnitConverter.convert(com.example.util.UnitConverter.Category.LENGTH, 10.0, false)
    org.junit.Assert.assertTrue(miles in 6.2..6.3)
    val f = com.example.util.UnitConverter.convert(com.example.util.UnitConverter.Category.TEMP, 100.0, false)
    assertEquals("212", com.example.util.SafeCalculator.formatResult(f))
    val white = android.graphics.Color.WHITE
    val black = android.graphics.Color.BLACK
    org.junit.Assert.assertTrue(com.example.util.WcagContrastChecker.contrastRatio(white, black) > 20.0)
  }

  @Test
  fun `password generator and fancy formatter work reliably`() {
    val pw = com.example.util.PasswordGenerator.generate(16, includeSymbols = true, digitsOnly = false)
    assertEquals(16, pw.length)
    val pin = com.example.util.PasswordGenerator.generate(6, includeSymbols = false, digitsOnly = true)
    org.junit.Assert.assertTrue(pin.all { it.isDigit() } && pin.length == 6)
    org.junit.Assert.assertTrue(com.example.util.FancyTextFormatter.boldMarkdown("Hi") == "**Hi**")
    org.junit.Assert.assertTrue(com.example.util.FancyTextFormatter.bannerBox("CW").contains("CW"))
  }

  @Test
  fun `chat analytics computes counts and top sender`() {
    val msgs = listOf(
      com.example.model.ChatMessage(id = "1", senderId = "u1", senderName = "Alice", text = "Hello world"),
      com.example.model.ChatMessage(id = "2", senderId = "u2", senderName = "Bob", text = "Hey Alice", fileType = "text"),
      com.example.model.ChatMessage(id = "3", senderId = "u1", senderName = "Alice", fileType = "audio", audioDurationSec = 4)
    )
    val stats = com.example.util.ChatAnalyticsEngine.analyze(msgs, "u1")
    assertEquals(3, stats.totalMessages)
    assertEquals(2, stats.sentByMe)
    assertEquals(1, stats.voiceCount)
    assertEquals("Alice", stats.topSenderName)
    assertEquals(4, stats.totalWords)
  }

  @Test
  fun `personal productivity notes and streak persist`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val note = com.example.data.PersonalNoteItem("n1", "Test task", done = false)
    com.example.data.PersonalProductivityPrefs.saveNotes(context, listOf(note))
    val loaded = com.example.data.PersonalProductivityPrefs.loadNotes(context)
    org.junit.Assert.assertTrue(loaded.any { it.id == "n1" && it.text == "Test task" })
    val s1 = com.example.data.PersonalProductivityPrefs.recordActivity(context)
    org.junit.Assert.assertTrue(s1.currentStreak >= 1 && s1.todayCount >= 1)
  }

  @Test
  fun `phone auth helper normalizes india and bangladesh numbers to e164`() {
    assertEquals("+919474112549", com.example.util.PhoneAuthHelper.normalizeE164("+91", "94741 12549"))
    assertEquals("+919474112549", com.example.util.PhoneAuthHelper.normalizeE164("+91", "094741-12549"))
    assertEquals("+8801711234567", com.example.util.PhoneAuthHelper.normalizeE164("+880", "01711-234567"))
    assertEquals("+8801711234567", com.example.util.PhoneAuthHelper.normalizeE164("+91", "+880 1711 234567"))
    org.junit.Assert.assertTrue(com.example.util.PhoneAuthHelper.isValidE164("+919474112549"))
    org.junit.Assert.assertFalse(com.example.util.PhoneAuthHelper.isValidE164("94741"))
  }

  @Test
  fun `phone auth error mapper provides actionable bengali guidance`() {
    val msg1 = com.example.util.PhoneAuthHelper.mapPhoneAuthError("ERROR_OPERATION_NOT_ALLOWED", null)
    org.junit.Assert.assertTrue(msg1.contains("Firebase Console"))
    val msg2 = com.example.util.PhoneAuthHelper.mapPhoneAuthError("ERROR_INVALID_VERIFICATION_CODE", null)
    org.junit.Assert.assertTrue(msg2.contains("OTP"))
  }

  @Test
  fun `lifestyle emi and discount calculators are accurate`() {
    val emi = com.example.util.LifestyleCalculators.calculateEmi(12000.0, 0.0, 12)!!
    assertEquals(1000.0, emi.monthlyEmi, 0.01)
    assertEquals(0.0, emi.totalInterest, 0.01)
    val (finalPrice, saved) = com.example.util.LifestyleCalculators.calculateDiscount(2000.0, 25.0)
    assertEquals(1500.0, finalPrice, 0.01)
    assertEquals(500.0, saved, 0.01)
  }

  @Test
  fun `age calculator and stopwatch formatter work properly`() {
    val now = java.util.Calendar.getInstance().apply { set(2026, 11, 19, 0, 0, 0) }
    val age = com.example.util.LifestyleCalculators.calculateAge(2000, 12, 19, now)!!
    assertEquals(26, age.years)
    assertEquals(0, age.months)
    assertEquals("01:05.3", com.example.util.LifestyleCalculators.formatStopwatch(65_300L))
  }

  @Test
  fun `birthday today returns zero days remaining even in afternoon`() {
    val afternoon = java.util.Calendar.getInstance().apply { set(2026, 11, 19, 15, 30, 0) }
    val age = com.example.util.LifestyleCalculators.calculateAge(2000, 12, 19, afternoon)!!
    assertEquals(26, age.years)
    assertEquals(0, age.daysUntilBirthday)
  }

  @Test
  fun `bmi gst and split tip calculators compute accurately`() {
    val bmi = com.example.util.LifestyleCalculators.calculateBmi(70.0, 175.0)!!
    assertEquals(22.86, bmi.bmi, 0.02)
    assertEquals("Healthy Weight", bmi.category)
    assertEquals(2.45, bmi.dailyWaterLiters, 0.05)

    val gstExcl = com.example.util.LifestyleCalculators.calculateGst(1000.0, 18.0, inclusive = false)!!
    assertEquals(180.0, gstExcl.gstAmount, 0.01)
    assertEquals(1180.0, gstExcl.totalAmount, 0.01)

    val gstIncl = com.example.util.LifestyleCalculators.calculateGst(1180.0, 18.0, inclusive = true)!!
    assertEquals(1000.0, gstIncl.baseAmount, 0.01)
    assertEquals(180.0, gstIncl.gstAmount, 0.01)

    val split = com.example.util.LifestyleCalculators.calculateSplitTip(1000.0, 10.0, 4)!!
    assertEquals(100.0, split.tipAmount, 0.01)
    assertEquals(1100.0, split.grandTotal, 0.01)
    assertEquals(275.0, split.perPerson, 0.01)
  }

  @Test
  fun `countdown formatter handles zero and minutes safely`() {
    assertEquals("00:00", com.example.util.LifestyleCalculators.formatCountdown(-5))
    assertEquals("25:00", com.example.util.LifestyleCalculators.formatCountdown(1500))
    assertEquals("01:09", com.example.util.LifestyleCalculators.formatCountdown(69))
  }

  @Test
  fun `habit tracker toggles today streak and persists`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    com.example.data.PersonalProductivityPrefs.saveHabits(
      context,
      listOf(com.example.data.HabitItem("h_test", "Read 15 min"))
    )
    val now = 1_766_100_000_000L
    val afterCheck = com.example.data.PersonalProductivityPrefs.toggleHabitToday(context, "h_test", now)
    assertEquals(1, afterCheck.first().streak)
    val afterUncheck = com.example.data.PersonalProductivityPrefs.toggleHabitToday(context, "h_test", now)
    assertEquals(0, afterUncheck.first().streak)
  }

  @Test
  fun `expense ledger persists and exports csv summary`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val list = listOf(
      com.example.data.ExpenseEntry("e1", "Salary", 10000.0, isIncome = true, category = "Salary"),
      com.example.data.ExpenseEntry("e2", "Lunch", 250.0, isIncome = false, category = "Food")
    )
    com.example.data.PersonalProductivityPrefs.saveExpenses(context, list)
    val loaded = com.example.data.PersonalProductivityPrefs.loadExpenses(context)
    assertEquals(2, loaded.size)
    val csv = com.example.data.PersonalProductivityPrefs.buildExpensesSummaryCsv(loaded)
    org.junit.Assert.assertTrue(csv.contains("9750.00"))
    org.junit.Assert.assertTrue(csv.contains("INCOME"))
    org.junit.Assert.assertTrue(csv.contains("EXPENSE"))
  }

  @Test
  fun `web pairing helper parses qr uri and hosted link properly`() {
    val qr = com.example.util.WebPairingHelper.parsePairingUri(
      "chatwave://web?s=abcdef1234567890&k=secretkey123456&name=Google%20Chrome%20(Desktop)"
    )!!
    assertEquals("abcdef1234567890", qr.sessionId)
    assertEquals("secretkey123456", qr.pairKey)
    assertEquals("Google Chrome (Desktop)", qr.browserName)

    val hosted = com.example.util.WebPairingHelper.parsePairingUri(
      "https://gen-lang-client-0334424259.web.app/?pair=1234567890abcdef&k=mykey"
    )!!
    assertEquals("1234567890abcdef", hosted.sessionId)
    assertEquals("mykey", hosted.pairKey)

    org.junit.Assert.assertNull(com.example.util.WebPairingHelper.parsePairingUri("https://google.com"))
    org.junit.Assert.assertNull(com.example.util.WebPairingHelper.parsePairingUri("chatwave://web?s=short"))
  }

  @Test
  fun `web pairing code normalization and sha256 work properly`() {
    assertEquals("AB12CD34", com.example.util.WebPairingHelper.normalizePairCode("ab12-cd34"))
    org.junit.Assert.assertTrue(com.example.util.WebPairingHelper.isValidPairCode("ab12 cd34"))
    org.junit.Assert.assertFalse(com.example.util.WebPairingHelper.isValidPairCode("1234"))
    assertEquals("AB12-CD34", com.example.util.WebPairingHelper.formatPairCodeDisplay("ab12cd34"))
    assertEquals(64, com.example.util.WebPairingHelper.sha256Hex("test-key").length)
    org.junit.Assert.assertTrue(com.example.util.WebPairingHelper.isWebSessionDocId("web_abcdef"))
    assertEquals("abcdef", com.example.util.WebPairingHelper.extractRawWebSessionId("web_abcdef"))
  }

  @Test
  fun `desktop web server constant time auth and query parsing work properly`() {
    org.junit.Assert.assertTrue(com.example.util.DesktopWebServer.verifyConstantTime("482910", "482910"))
    org.junit.Assert.assertFalse(com.example.util.DesktopWebServer.verifyConstantTime("482910", "482911"))
    org.junit.Assert.assertFalse(com.example.util.DesktopWebServer.verifyConstantTime("", ""))
    val parsed = com.example.util.DesktopWebServer.parseQuery("chatId=abc_123&t=deadbeef")
    assertEquals("abc_123", parsed["chatId"])
    assertEquals("deadbeef", parsed["t"])
  }

  @Test
  fun `call quality helper classifies signal bars and labels accurately`() {
    assertEquals(0, com.example.call.CallQualityHelper.classifySignalBars(-1, 0.0))
    assertEquals(4, com.example.call.CallQualityHelper.classifySignalBars(45, 0.2))
    assertEquals(3, com.example.call.CallQualityHelper.classifySignalBars(130, 2.0))
    assertEquals(2, com.example.call.CallQualityHelper.classifySignalBars(250, 5.0))
    assertEquals(1, com.example.call.CallQualityHelper.classifySignalBars(420, 12.0))
    assertEquals("Ultra HD", com.example.call.CallQualityHelper.classifyQualityLabel(4))
    assertEquals("Weak Net", com.example.call.CallQualityHelper.classifyQualityLabel(1))
    assertEquals("—", com.example.call.CallQualityHelper.formatBitrateLabel(0))
    assertEquals("640 kbps", com.example.call.CallQualityHelper.formatBitrateLabel(640))
    assertEquals("1.5 Mbps", com.example.call.CallQualityHelper.formatBitrateLabel(1500))
  }

  @Test
  fun `call quality helper tunes opus sdp for both existing and missing fmtp lines`() {
    val withFmtp = "m=audio 9 UDP/TLS/RTP/SAVPF 111\r\na=rtpmap:111 opus/48000/2\r\na=fmtp:111 minptime=10;useinbandfec=0"
    val tuned1 = com.example.call.CallQualityHelper.tuneOpusSdpForSmoothVoice(withFmtp)
    org.junit.Assert.assertTrue(tuned1.contains("minptime=10"))
    org.junit.Assert.assertTrue(tuned1.contains("useinbandfec=1"))
    org.junit.Assert.assertTrue(tuned1.contains("usedtx=1"))
    org.junit.Assert.assertTrue(tuned1.contains("stereo=0"))
    org.junit.Assert.assertTrue(tuned1.contains("maxaveragebitrate=32000"))

    val withoutFmtp = "m=audio 9 UDP/TLS/RTP/SAVPF 111\r\na=rtpmap:111 opus/48000/2\r\na=sendrecv"
    val tuned2 = com.example.call.CallQualityHelper.tuneOpusSdpForSmoothVoice(withoutFmtp)
    org.junit.Assert.assertTrue(tuned2.contains("a=fmtp:111 "))
    org.junit.Assert.assertTrue(tuned2.contains("usedtx=1"))
  }

  @Test
  fun `call quality helper computes pcm mic energy level cleanly`() {
    val silence = ByteArray(64)
    assertEquals(0f, com.example.call.CallQualityHelper.computePcmMicLevel(silence), 0.001f)

    val loud = ByteArray(64)
    for (i in 0 until loud.size step 2) {
      val sample: Short = if ((i / 2) % 2 == 0) 12000 else -12000
      loud[i] = (sample.toInt() and 0xFF).toByte()
      loud[i + 1] = ((sample.toInt() shr 8) and 0xFF).toByte()
    }
    val level = com.example.call.CallQualityHelper.computePcmMicLevel(loud)
    org.junit.Assert.assertTrue(level in 0.5f..1.0f)
  }

  @Test
  fun `notification sync store shouldNotifyChat enforces all guards`() {
    org.junit.Assert.assertTrue(
      com.example.util.NotificationSyncStore.shouldNotifyChat(
        prevMs = 100L, updatedMs = 200L, unreadCount = 1, isMuted = false, fromOther = true, isForeground = false
      )
    )
    org.junit.Assert.assertFalse(
      com.example.util.NotificationSyncStore.shouldNotifyChat(
        prevMs = 100L, updatedMs = 200L, unreadCount = 1, isMuted = false, fromOther = true, isForeground = true
      )
    )
    org.junit.Assert.assertFalse(
      com.example.util.NotificationSyncStore.shouldNotifyChat(
        prevMs = 100L, updatedMs = 200L, unreadCount = 1, isMuted = true, fromOther = true, isForeground = false
      )
    )
    org.junit.Assert.assertFalse(
      com.example.util.NotificationSyncStore.shouldNotifyChat(
        prevMs = 100L, updatedMs = 200L, unreadCount = 1, isMuted = false, fromOther = false, isForeground = false
      )
    )
    org.junit.Assert.assertFalse(
      com.example.util.NotificationSyncStore.shouldNotifyChat(
        prevMs = 100L, updatedMs = 200L, unreadCount = 0, isMuted = false, fromOther = true, isForeground = false
      )
    )
    org.junit.Assert.assertFalse(
      com.example.util.NotificationSyncStore.shouldNotifyChat(
        prevMs = 200L, updatedMs = 200L, unreadCount = 2, isMuted = false, fromOther = true, isForeground = false
      )
    )
  }

  @Test
  fun `notification sync store caps history dedupes retries and persists timestamps`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    com.example.util.NotificationSyncStore.clearAll(context)
    org.junit.Assert.assertFalse(com.example.util.NotificationSyncStore.isInitialized(context))

    com.example.util.NotificationSyncStore.seedInitialTimes(context, mapOf("c1" to 1000L))
    org.junit.Assert.assertTrue(com.example.util.NotificationSyncStore.isInitialized(context))
    assertEquals(1000L, com.example.util.NotificationSyncStore.getLastChatTime(context, "c1"))
    com.example.util.NotificationSyncStore.setLastChatTime(context, "c1", 500L)
    assertEquals(1000L, com.example.util.NotificationSyncStore.getLastChatTime(context, "c1"))
    com.example.util.NotificationSyncStore.setLastChatTime(context, "c1", 2000L)
    assertEquals(2000L, com.example.util.NotificationSyncStore.getLastChatTime(context, "c1"))

    for (i in 1..8) {
      com.example.util.NotificationSyncStore.appendMessageHistory(
        context = context,
        chatId = "c1",
        senderName = "Alice",
        text = "Message $i",
        isSelf = false,
        timestampMs = 10_000L + i * 5_000L
      )
    }
    // Rapid duplicate retry should be ignored
    com.example.util.NotificationSyncStore.appendMessageHistory(
      context = context,
      chatId = "c1",
      senderName = "Alice",
      text = "Message 8",
      isSelf = false,
      timestampMs = 10_000L + 8 * 5_000L + 500L
    )
    val hist = com.example.util.NotificationSyncStore.getMessageHistory(context, "c1")
    assertEquals(com.example.util.NotificationSyncStore.MAX_HISTORY_ENTRIES, hist.size)
    assertEquals("Message 3", hist.first().text)
    assertEquals("Message 8", hist.last().text)

    com.example.util.NotificationSyncStore.markCallNotified(context, "call_99")
    org.junit.Assert.assertTrue(com.example.util.NotificationSyncStore.hasNotifiedCall(context, "call_99"))
    com.example.util.NotificationSyncStore.clearMessageHistory(context, "c1")
    org.junit.Assert.assertTrue(com.example.util.NotificationSyncStore.getMessageHistory(context, "c1").isEmpty())
  }

  @Test
  fun `chat notification helper generates non colliding positive ids and request codes`() {
    val id1 = com.example.util.ChatNotificationHelper.notifIdForChat("chat_alpha")
    val id2 = com.example.util.ChatNotificationHelper.notifIdForChat("chat_beta")
    org.junit.Assert.assertTrue(id1 >= 10_000)
    org.junit.Assert.assertTrue(id2 >= 10_000)
    org.junit.Assert.assertNotEquals(id1, com.example.util.ChatNotificationHelper.FOREGROUND_SERVICE_NOTIFICATION_ID)
    org.junit.Assert.assertNotEquals(id1, id2)

    val codes = (0..3).map { slot -> com.example.util.ChatNotificationHelper.requestCodeForChat("chat_alpha", slot) }.toSet()
    assertEquals(4, codes.size)
    org.junit.Assert.assertTrue(codes.all { it > 0 })
  }

  @Test
  fun `chat grouping helper groups consecutive messages and hides duplicate sender names`() {
    org.junit.Assert.assertTrue(
      com.example.ui.chat.ChatGroupingHelper.isGroupedWith(
        prevSenderId = "u1", prevTimeMs = 100_000L, currSenderId = "u1", currTimeMs = 200_000L
      )
    )
    org.junit.Assert.assertFalse(
      com.example.ui.chat.ChatGroupingHelper.isGroupedWith(
        prevSenderId = "u1", prevTimeMs = 100_000L, currSenderId = "u1", currTimeMs = 400_000L
      )
    )
    org.junit.Assert.assertFalse(
      com.example.ui.chat.ChatGroupingHelper.isGroupedWith(
        prevSenderId = "u1", prevTimeMs = 100_000L, currSenderId = "u2", currTimeMs = 110_000L
      )
    )
    org.junit.Assert.assertFalse(
      com.example.ui.chat.ChatGroupingHelper.isGroupedWith(
        prevSenderId = "u1", prevTimeMs = 100_000L, currSenderId = "u1", currTimeMs = 110_000L, sameDay = false
      )
    )
    org.junit.Assert.assertFalse(
      com.example.ui.chat.ChatGroupingHelper.isGroupedWith(
        prevSenderId = "u1", prevTimeMs = 100_000L, currSenderId = "u1", currTimeMs = 110_000L, prevDeleted = true
      )
    )
    org.junit.Assert.assertTrue(
      com.example.ui.chat.ChatGroupingHelper.shouldShowSenderName(isMe = false, isGroupOrAi = true, groupedWithPrev = false)
    )
    org.junit.Assert.assertFalse(
      com.example.ui.chat.ChatGroupingHelper.shouldShowSenderName(isMe = false, isGroupOrAi = true, groupedWithPrev = true)
    )
    org.junit.Assert.assertFalse(
      com.example.ui.chat.ChatGroupingHelper.shouldShowSenderName(isMe = true, isGroupOrAi = true, groupedWithPrev = false)
    )
    org.junit.Assert.assertNull(com.example.ui.chat.ChatGroupingHelper.formatCharCountBadge(45))
    assertEquals("120", com.example.ui.chat.ChatGroupingHelper.formatCharCountBadge(120))
    org.junit.Assert.assertTrue(com.example.ui.chat.ChatGroupingHelper.isMyReaction("❤️", "❤️"))
    org.junit.Assert.assertFalse(com.example.ui.chat.ChatGroupingHelper.isMyReaction("👍", "❤️"))
  }

  @Test
  fun chatDashboardMetrics_computesKpisAndDecoyFiltering() {
    val me = "u_me"
    val chats = listOf(
      com.example.model.ChatThread(
        id = "c1",
        group = false,
        unreadCounts = mapOf(me to 3),
        pinnedBy = listOf(me)
      ),
      com.example.model.ChatThread(
        id = "c2",
        group = true,
        unreadCounts = mapOf(me to 2)
      ),
      com.example.model.ChatThread(
        id = "c3",
        savedVault = true,
        unreadCounts = mapOf(me to 4)
      ),
      com.example.model.ChatThread(
        id = "c4",
        archivedBy = listOf(me),
        unreadCounts = mapOf(me to 7)
      )
    )
    val users = listOf(
      com.example.model.UserProfile(uid = me, online = true, showOnlineStatus = true),
      com.example.model.UserProfile(uid = "u2", online = true, showOnlineStatus = true),
      com.example.model.UserProfile(uid = "u3", online = true, showOnlineStatus = false),
      com.example.model.UserProfile(uid = "u4", online = false, showOnlineStatus = true)
    )
    val statuses = listOf(
      com.example.model.StatusStory(id = "s1", userId = "u2"),
      com.example.model.StatusStory(id = "s2", userId = "u2"),
      com.example.model.StatusStory(id = "s3", userId = "u3")
    )

    val normal = com.example.data.ChatDashboardMetrics.compute(chats, users, statuses, me)
    assertEquals(3, normal.totalActiveChats)
    assertEquals(3, normal.unreadChats)
    assertEquals(9, normal.totalUnreadMessages)
    assertEquals(1, normal.groupCount)
    assertEquals(1, normal.pinnedCount)
    assertEquals(1, normal.archivedCount)
    assertEquals(1, normal.onlineCount)
    assertEquals(2, normal.storyCount)
    assertEquals("1 online • 9 new", com.example.data.ChatDashboardMetrics.formatPulseSubtitle(normal))

    val decoy = com.example.data.ChatDashboardMetrics.compute(
      chats, users, statuses, me, isDecoyMode = true, lockedChatIds = setOf("c2")
    )
    assertEquals(1, decoy.totalActiveChats)
    assertEquals(1, decoy.unreadChats)
    assertEquals(3, decoy.totalUnreadMessages)
    assertEquals(0, decoy.groupCount)
  }
}
