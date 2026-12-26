package com.proxyguard.auditor;

import android.content.Intent;
import android.net.VpnService;
import android.os.ParcelFileDescriptor;
import java.io.IOException;
import java.io.InputStream;
import java.net.ServerSocket;
import java.net.Socket;

/**
 * A deliberately bad VPN: it covers only part of the traffic, lets apps go around it, and opens a
 * SOCKS5 port without a password, as some VPN apps do. The end-to-end test expects each of these to be found.
 * Written in Java because a test package does not carry the Kotlin library.
 */
public class TestVpn extends VpnService {
    private ParcelFileDescriptor tunnel;

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (tunnel != null) return START_STICKY;
        tunnel = new Builder().setSession("Test VPN").addAddress("10.8.0.2", 32).addRoute("10.8.0.0", 24)
                .addDnsServer("1.1.1.1").setMtu(1420).allowBypass().establish();
        Thread t = new Thread(new Runnable() {
            @Override public void run() { serve(); }
        });
        t.setDaemon(true);
        t.start();
        return START_STICKY;
    }

    private static void serve() {
        try (ServerSocket door = new ServerSocket(10808)) {
            while (true) {
                try (Socket s = door.accept()) {
                    s.setSoTimeout(1000);
                    InputStream in = s.getInputStream();
                    if (in.read() == 5) {
                        int n = in.read();
                        for (int i = 0; i < n; i++) in.read();
                        s.getOutputStream().write(new byte[] {5, 0});
                    }
                } catch (IOException ignored) { }
            }
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
