package com.proxyguard.auditor

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.proxyguard.auditor.export.Exporter
import com.proxyguard.auditor.export.Format
import com.proxyguard.auditor.net.AndroidPlatform
import com.proxyguard.auditor.net.ConnectionReader
import com.proxyguard.auditor.net.PhoneChecks
import com.proxyguard.core.AuditReport
import com.proxyguard.core.ConnectionKind
import com.proxyguard.core.Lang
import com.proxyguard.core.Scorer
import com.proxyguard.core.ScoringRules
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Runs on an emulator, which has no VPN, so it covers the parts that do not need one. */
@RunWith(AndroidJUnit4::class)
class SmokeTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun homeAsksToConnectAndArabicWorks() {
        ui.onNodeWithText("Connect first, then come back").assertExists()
        ui.onNodeWithText("Settings").performClick()
        ui.onNodeWithText("العربية").performScrollTo().performClick()
        ui.onNodeWithText("الفحص").performClick()
        ui.onNodeWithText("اتصل أولًا ثم عُد").assertExists()
        ui.onNodeWithText("الإعدادات").performClick()
        ui.onNodeWithText("English").performScrollTo().performClick()
        ui.onNodeWithText("Test").performClick()
    }

    @Test fun connectionReaderAndWebRtcWork() {
        val live = ConnectionReader(context).read()
        assertEquals(ConnectionKind.NONE, live.snapshot.kind)
        assertNotNull("WebRTC page did not run", runBlocking { AndroidPlatform(context, live).webRtc("stun.cloudflare.com", 3478) })
    }

    @Test fun appSurvivesABrowserCrash() {
        val live = ConnectionReader(context).read()
        // chrome://crash is Android's own way to test this. An unhandled one closes the whole app.
        val r = runBlocking { AndroidPlatform(context, live) { it.loadUrl("chrome://crash") }.webRtc("stun.cloudflare.com", 3478) }
        assertNull("a crashed page must count as not tested", r)
    }

    @Test fun everyReportFormatIsWritten() {
        val live = ConnectionReader(context).read()
        val r = AuditReport(0, ConnectionKind.VPN, "WIFI", emptyList(), PhoneChecks.run(live), Scorer(ScoringRules.load()).score(emptyList()))
        for (l in Lang.entries) for (f in Format.entries) {
            Exporter.share(context, r, f, l, true)
            assertTrue(File(context.cacheDir, "exports").listFiles()!!.single().length() > 50)
        }
        Exporter.clear(context)
    }
}
