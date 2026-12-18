package com.lynx.alghaileeadmin

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.ConnectionPool
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class AdminMonitorService : Service() {

    companion object {
        const val CHANNEL_BG = "alghailee_admin_bg"
        const val CHANNEL_ALERTS = "alghailee_admin_alerts"
        const val NOTIF_BG_ID = 901
        const val ACTION_START = "START_MONITOR"
        const val ACTION_STOP = "STOP_MONITOR"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val fbUrl = "https://gaelic-cash-f63c8-default-rtdb.firebaseio.com"
    private val fbApiKey = "AIzaSyCiaV11NfUtRMfHf_bRCNWUYPnAK8VpVfU"

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(35, TimeUnit.SECONDS)
            .connectionPool(ConnectionPool(4, 5, TimeUnit.MINUTES))
            .retryOnConnectionFailure(true)
            .build()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_BG, "مراقبة لوحة الإدارة", NotificationManager.IMPORTANCE_LOW)
            )
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ALERTS, "تنبيهات الطلبات والتوثيق", NotificationManager.IMPORTANCE_HIGH).apply {
                    enableVibration(true)
                    enableLights(true)
                }
            )
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        startForeground(NOTIF_BG_ID, buildBgNotification())
        scope.launch {
            while (isActive) {
                try {
                    val prefs = getSharedPreferences("alghailee_admin_v5", MODE_PRIVATE)
                    if (!prefs.getBoolean("notify_enabled", true)) {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                        break
                    }
                    val tok = ensureFreshToken()
                    if (tok.isNotBlank()) {
                        checkNewOrders(tok, prefs)
                        checkNewCustomers(tok, prefs)
                    }
                } catch (_: Exception) {}
                delay(18000L)
            }
        }
        return START_STICKY
    }

    private fun buildBgNotification(): Notification {
        val pi = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_BG)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("إدارة الغيلي كاش")
            .setContentText("مراقبة الطلبات وطلبات التوثيق الجديدة مفعّلة 🔔")
            .setContentIntent(pi)
            .setOngoing(true)
            .build()
    }

    private fun showAlertNotification(notifId: Int, title: String, message: String, openTab: String) {
        val intent = Intent(this, MainActivity::class.java).apply {
            putExtra("open_tab", openTab)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            this, notifId, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(this, CHANNEL_ALERTS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(notifId, notif)
    }

    private fun checkNewOrders(tok: String, prefs: android.content.SharedPreferences) {
        val url = "$fbUrl/orders.json?orderBy=%22\$key%22&limitToLast=20&auth=$tok"
        val body = httpGet(url) ?: return
        val t = body.trim()
        if (!t.startsWith("{")) return
        val obj = JSONObject(t)
        val known = prefs.getStringSet("known_order_keys", null)?.toMutableSet()
        val currentKeys = mutableSetOf<String>()
        val keys = obj.keys()
        while (keys.hasNext()) currentKeys.add(keys.next())

        if (known == null) {
            prefs.edit().putStringSet("known_order_keys", currentKeys).apply()
            return
        }

        var changed = false
        for (k in currentKeys) {
            if (!known.contains(k)) {
                known.add(k)
                changed = true
                val o = obj.optJSONObject(k) ?: continue
                val type = o.optString("order_type", "طلب جديد")
                val coinVal = o.optDouble("amount_coin", 0.0)
                val amount = o.optString("amount", "").ifBlank {
                    if (coinVal > 0.0) String.format(java.util.Locale.US, "%.2f USDT", coinVal) else ""
                }
                val cust = o.optString("customer_name", "عميل")
                showAlertNotification(
                    notifId = (System.currentTimeMillis() % 100000).toInt() + 1000,
                    title = "💰 طلب جديد في الغيلي كاش",
                    message = "$type • $cust • $amount",
                    openTab = "orders"
                )
            }
        }
        if (changed) {
            prefs.edit().putStringSet("known_order_keys", known.toList().takeLast(200).toSet()).apply()
        }
    }

    private fun checkNewCustomers(tok: String, prefs: android.content.SharedPreferences) {
        val body = httpGet("$fbUrl/customers.json?shallow=true&auth=$tok") ?: return
        val t = body.trim()
        if (!t.startsWith("{")) return
        val obj = JSONObject(t)
        val known = prefs.getStringSet("known_cust_keys", null)?.toMutableSet()
        val currentKeys = mutableSetOf<String>()
        val keys = obj.keys()
        while (keys.hasNext()) currentKeys.add(keys.next())

        if (known == null) {
            prefs.edit().putStringSet("known_cust_keys", currentKeys).apply()
            return
        }

        var changed = false
        for (k in currentKeys) {
            if (!known.contains(k)) {
                known.add(k)
                changed = true
                val cBody = httpGet("$fbUrl/customers/$k.json?auth=$tok") ?: continue
                if (cBody.trim().startsWith("{")) {
                    val c = JSONObject(cBody)
                    val purpose = c.optString("purpose", "")
                    if (purpose.contains("بانتظار التفعيل")) {
                        val name = c.optString("full_name", "مشترك جديد")
                        val phone = c.optString("phone", "")
                        showAlertNotification(
                            notifId = (System.currentTimeMillis() % 100000).toInt() + 2000,
                            title = "🆔 طلب توثيق هوية جديد",
                            message = "العميل: $name ($phone) بانتظار المراجعة وإرسال الكود.",
                            openTab = "users"
                        )
                    }
                }
            }
        }
        if (changed) {
            prefs.edit().putStringSet("known_cust_keys", known.toList().takeLast(500).toSet()).apply()
        }
    }

    private fun httpGet(url: String): String? {
        return try {
            val req = Request.Builder().url(url).get().build()
            httpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string() else null
            }
        } catch (_: Exception) { null }
    }

    private fun ensureFreshToken(): String {
        val prefs = getSharedPreferences("alghailee_admin_v5", MODE_PRIVATE)
        val tok = prefs.getString("admin_id_token", "") ?: ""
        val exp = prefs.getLong("admin_token_expiry", 0L)
        if (tok.isNotBlank() && System.currentTimeMillis() < exp) return tok
        val ref = prefs.getString("admin_refresh_token", "") ?: ""
        if (ref.isBlank()) return tok
        return try {
            val req = Request.Builder()
                .url("https://securetoken.googleapis.com/v1/token?key=$fbApiKey")
                .post("grant_type=refresh_token&refresh_token=$ref".toRequestBody("application/x-www-form-urlencoded".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                val res = JSONObject(text)
                val newTok = res.optString("id_token", "")
                if (newTok.isNotBlank()) {
                    val newRef = res.optString("refresh_token", ref)
                    val expSec = res.optString("expires_in", "3600").toLongOrNull() ?: 3600L
                    prefs.edit()
                        .putString("admin_id_token", newTok)
                        .putString("admin_refresh_token", newRef)
                        .putLong("admin_token_expiry", System.currentTimeMillis() + (expSec - 120L) * 1000L)
                        .apply()
                    newTok
                } else tok
            }
        } catch (_: Exception) { tok }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
