package com.v2ray.ang.ui.ubte

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/**
 * Receives ubtelink://auth/callback?... from Chrome Custom Tabs / external browser and forwards
 * it safely into the singleTask UbteMainActivity.
 */
class UbteAuthCallbackActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val callbackUri = intent?.data?.toString()
        val forward = Intent(this, UbteMainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            if (!callbackUri.isNullOrBlank()) {
                putExtra(UbteMainActivity.EXTRA_AUTH_CALLBACK_URI, callbackUri)
            }
        }
        startActivity(forward)
        finish()
    }
}
