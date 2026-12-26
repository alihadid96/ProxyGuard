package com.proxyguard.auditor;

import android.app.Activity;
import android.content.Intent;
import android.net.VpnService;
import android.os.Bundle;

public class TestVpnActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (VpnService.prepare(this) != null) throw new IllegalStateException("VPN permission was not given");
        startService(new Intent(this, TestVpn.class));
        finish();
    }
}
