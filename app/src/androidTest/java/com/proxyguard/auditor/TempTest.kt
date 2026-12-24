package com.proxyguard.auditor
import android.webkit.WebView
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
class TempTest {
    @Test fun unhandled() {
        val i = InstrumentationRegistry.getInstrumentation()
        i.runOnMainSync { WebView(i.targetContext).loadUrl("chrome://crash") }
        Thread.sleep(6000)
    }
}
