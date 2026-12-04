package com.example

import android.content.Intent
import android.os.Bundle
import android.webkit.CookieManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.notifications.SyntelNotificationHelper
import com.example.ui.SyntelAppRoot

class MainActivity : ComponentActivity() {

    private var pendingNotificationUrl by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                android.graphics.Color.WHITE,
                android.graphics.Color.WHITE,
            ),
            navigationBarStyle = SystemBarStyle.light(
                android.graphics.Color.WHITE,
                android.graphics.Color.WHITE,
            ),
        )
        pendingNotificationUrl = intent?.getStringExtra(SyntelNotificationHelper.EXTRA_NOTIFICATION_URL)

        setContent {
            SyntelAppRoot(
                pendingNotificationUrl = pendingNotificationUrl,
                onConsumeNotificationUrl = { pendingNotificationUrl = null },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val url = intent.getStringExtra(SyntelNotificationHelper.EXTRA_NOTIFICATION_URL)
        if (!url.isNullOrBlank()) {
            pendingNotificationUrl = url
        }
    }

    override fun onPause() {
        super.onPause()
        runCatching { CookieManager.getInstance().flush() }
    }
}
