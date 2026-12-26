package com.proxyguard.auditor

import android.app.Activity
import android.content.Intent
import android.net.VpnService
import android.os.Bundle
import android.os.ParcelFileDescriptor
import java.net.ServerSocket
import kotlin.concurrent.thread

/**
 * A deliberately bad VPN: it covers only part of the traffic, lets apps go around it, and opens a
 * SOCKS5 port without a password, as some VPN apps do. The end-to-end test expects each of these to be found.
 */
class TestVpn : VpnService() {
    private var tunnel: ParcelFileDescriptor? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (tunnel != null) return START_STICKY
        tunnel = Builder().setSession("Test VPN").addAddress("10.8.0.2", 32).addRoute("10.8.0.0", 24).addDnsServer("1.1.1.1").setMtu(1420).allowBypass().establish()
        thread(isDaemon = true) {
            val door = ServerSocket(10808)
            while (true) {
                val s = door.accept()
                try {
                    s.soTimeout = 1000
                    val i = s.getInputStream()
                    if (i.read() == 5) { repeat(i.read()) { i.read() }; s.getOutputStream().write(byteArrayOf(5, 0)) }
                } catch (_: java.io.IOException) {} finally { s.close() }
            }
        }
        return START_STICKY
    }
}

class TestVpnActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        check(VpnService.prepare(this) == null) { "VPN permission was not given" }
        startService(Intent(this, TestVpn::class.java))
        finish()
    }
}
