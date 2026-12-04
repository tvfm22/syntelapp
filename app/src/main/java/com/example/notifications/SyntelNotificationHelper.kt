package com.example.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.webkit.CookieManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.BuildConfig
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Native Android notification engine connected directly to the live Syntel/Kuker Django backend
 * (`/<cafe_code>/notifications/recent/`) using the authenticated WebView session cookies.
 */
object SyntelNotificationHelper {

    const val CHANNEL_ID = "syntel_notifications_channel"
    const val EXTRA_NOTIFICATION_URL = "extra_notification_url"

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = context.getString(R.string.notif_channel_desc)
                enableVibration(true)
            }
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    fun canPostNotifications(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun showNotification(
        context: Context,
        title: String,
        message: String,
        targetUrl: String,
        notificationId: Int = (title + message).hashCode(),
    ) {
        if (!canPostNotifications(context)) return
        ensureChannel(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_NOTIFICATION_URL, targetUrl)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val safeTitle = title.ifBlank { context.getString(R.string.app_name) }
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_kuker)
            .setColor(0xFF7C3AED.toInt())
            .setContentTitle(safeTitle)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        runCatching {
            NotificationManagerCompat.from(context).notify(notificationId, builder.build())
        }
    }

    /**
     * Polls the live Django site's `/<cafe_code>/notifications/recent/` endpoint with the
     * active WebView cookies and dispatches native Android notifications for new unread items.
     */
    suspend fun pollAndNotify(context: Context) = withContext(Dispatchers.IO) {
        if (!canPostNotifications(context)) return@withContext

        val cafeCode = NotificationPrefs.getActiveCafe(context)
        if (cafeCode.isBlank()) return@withContext

        val baseUrl = BuildConfig.SYNTEL_BASE_URL.trimEnd('/') + "/"
        val cookieHeader = runCatching {
            CookieManager.getInstance().getCookie(baseUrl)
        }.getOrNull().orEmpty()
        if (cookieHeader.isBlank()) return@withContext

        val recentUrl = "${baseUrl}${cafeCode}/notifications/recent/"
        val notifPageUrl = "${baseUrl}${cafeCode}/notifications/"

        val request = Request.Builder()
            .url(recentUrl)
            .header("Cookie", cookieHeader)
            .header("Accept", "application/json")
            .header("X-Requested-With", "XMLHttpRequest")
            .get()
            .build()

        val bodyString = runCatching {
            httpClient.newCall(request).execute().use { resp ->
                if (resp.code == 200) resp.body?.string() else null
            }
        }.getOrNull() ?: return@withContext

        val items = runCatching {
            val json = JSONObject(bodyString)
            val arr = json.optJSONArray("notifications") ?: return@runCatching emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    add(
                        RemoteNotificationItem(
                            title = obj.optString("title", ""),
                            message = obj.optString("message", ""),
                            isRead = obj.optBoolean("is_read", false),
                            createdAt = obj.optString("created_at", ""),
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())

        if (items.isEmpty()) return@withContext

        val (initialized, seenKeys) = NotificationPrefs.getSeenKeys(context)
        val unreadNew = items.filter { !it.isRead && it.uniqueKey !in seenKeys }

        if (unreadNew.isNotEmpty()) {
            if (!initialized) {
                // First sync after login: show at most the latest unread alert so we don't spam old ones
                val latest = unreadNew.first()
                showNotification(
                    context = context,
                    title = latest.title,
                    message = latest.message,
                    targetUrl = notifPageUrl,
                    notificationId = latest.uniqueKey.hashCode(),
                )
            } else {
                // Subsequent syncs: notify every brand-new unread notification
                unreadNew.reversed().forEach { item ->
                    showNotification(
                        context = context,
                        title = item.title,
                        message = item.message,
                        targetUrl = notifPageUrl,
                        notificationId = item.uniqueKey.hashCode(),
                    )
                }
            }
        }

        val allKeys = items.map { it.uniqueKey }
        if (allKeys.isNotEmpty()) {
            NotificationPrefs.addSeenKeys(context, allKeys)
        }
    }

    private data class RemoteNotificationItem(
        val title: String,
        val message: String,
        val isRead: Boolean,
        val createdAt: String,
    ) {
        val uniqueKey: String get() = "$createdAt|$title|$message"
    }
}
