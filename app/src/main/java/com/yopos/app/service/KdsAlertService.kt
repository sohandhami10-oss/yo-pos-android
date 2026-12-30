package com.yopos.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import com.yopos.app.MainActivity
import com.yopos.app.R
import com.yopos.app.data.remote.FirebasePaths
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Background Foreground Service that runs ONLY on Kitchen (KDS) logged-in devices
 * (or all devices if "Ring ONLY on Kitchen Login" is disabled in Settings).
 *
 * When a waiter places a new KOT order:
 * 1. Rings the custom ringtone URL (cached locally, falls back to built-in alarm sound).
 * 2. Shows a high-priority heads-up + full-screen notification even if app is minimized / screen off.
 * 3. Emits KdsAlertBus event so the in-app popup card displays immediately with Accept & Stop controls.
 */
class KdsAlertService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var kotListener: ListenerRegistration? = null
    private var seenKotIds = mutableSetOf<String>()
    private var initializedSnapshot = false

    private var orgId: String = ""
    private var outletId: String = ""
    private var ringtoneUrl: String = ""
    private var volumePercent: Int = 80
    private var loopRingtone: Boolean = true
    private var popupEnabled: Boolean = true

    override fun onCreate() {
        super.onCreate()
        ensureChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_SERVICE -> {
                stopAll()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_STOP_RING -> {
                KdsAlertBus.dismiss()
                cancelAlertNotification()
                return START_STICKY
            }
            ACTION_ACCEPT_KOT -> {
                val kotId = intent.getStringExtra(EXTRA_KOT_ID).orEmpty()
                val oOrg = intent.getStringExtra(EXTRA_ORG_ID).orEmpty()
                val oOut = intent.getStringExtra(EXTRA_OUTLET_ID).orEmpty()
                KdsAlertBus.dismiss()
                cancelAlertNotification()
                if (kotId.isNotBlank() && oOrg.isNotBlank() && oOut.isNotBlank()) {
                    acceptKotInFirestore(oOrg, oOut, kotId)
                }
                return START_STICKY
            }
        }

        val nextOrg = intent?.getStringExtra(EXTRA_ORG_ID).orEmpty()
        val nextOutlet = intent?.getStringExtra(EXTRA_OUTLET_ID).orEmpty()
        ringtoneUrl = intent?.getStringExtra(EXTRA_RINGTONE_URL).orEmpty()
        volumePercent = intent?.getIntExtra(EXTRA_VOLUME, 80) ?: 80
        loopRingtone = intent?.getBooleanExtra(EXTRA_LOOP, true) ?: true
        popupEnabled = intent?.getBooleanExtra(EXTRA_POPUP, true) ?: true

        startForegroundSafe()

        if (nextOrg.isNotBlank() && nextOutlet.isNotBlank() && (nextOrg != orgId || nextOutlet != outletId || kotListener == null)) {
            orgId = nextOrg
            outletId = nextOutlet
            attachKotListener()
        }

        return START_STICKY
    }

    private fun startForegroundSafe() {
        val notification = buildPersistentNotification()
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIF_ID_SERVICE,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIF_ID_SERVICE, notification)
            }
        }.onFailure {
            runCatching { startForeground(NOTIF_ID_SERVICE, notification) }
        }
    }

    private fun attachKotListener() {
        kotListener?.remove()
        initializedSnapshot = false
        seenKotIds.clear()

        val col = FirebaseFirestore.getInstance()
            .collection(FirebasePaths.outletCollection(orgId, outletId, FirebasePaths.COL_KOT_TICKETS))

        kotListener = col.whereEqualTo("status", "NEW").addSnapshotListener { snap, _ ->
            snap ?: return@addSnapshotListener
            val currentIds = snap.documents.map { it.id }.toSet()
            if (!initializedSnapshot) {
                // Seed existing NEW KOTs so service startup doesn't falsely ring old tickets
                seenKotIds.addAll(currentIds)
                initializedSnapshot = true
                return@addSnapshotListener
            }
            val newlyArrived = snap.documents.filter { !seenKotIds.contains(it.id) }
            seenKotIds.addAll(currentIds)

            newlyArrived.forEach { doc ->
                val table = doc.getString("table") ?: "COUNTER"
                val channel = doc.getString("channel") ?: "DINE_IN"
                val waiter = doc.getString("createdBy") ?: doc.getString("servedBy") ?: "Waiter"
                @Suppress("UNCHECKED_CAST")
                val rawItems = doc.get("items") as? List<Map<String, Any?>> ?: emptyList()
                val summary = rawItems.map { m ->
                    val qty = (m["qty"] as? Number)?.toInt() ?: 1
                    val name = (m["name"] as? String).orEmpty()
                    "${qty}× $name"
                }.ifEmpty { listOf("New kitchen items") }

                val alert = KdsIncomingOrderAlert(
                    kotId = doc.id,
                    orgId = orgId,
                    outletId = outletId,
                    table = table,
                    channel = channel,
                    itemsSummary = summary,
                    waitStaff = waiter
                )

                // 1. Emit popup event for foreground KDS / app UI
                if (popupEnabled) {
                    KdsAlertBus.emit(alert)
                }

                // 2. Ring custom URL ringtone (cached/fallback)
                scope.launch {
                    KdsRingtonePlayer.startAlert(
                        context = applicationContext,
                        rawUrl = ringtoneUrl,
                        volumePercent = volumePercent,
                        loop = loopRingtone,
                        vibrate = true
                    )
                }

                // 3. Post heads-up + full-screen alert notification (works in background / screen off)
                postIncomingOrderNotification(alert)
            }
        }
    }

    private fun acceptKotInFirestore(oOrg: String, oOut: String, kotId: String) {
        val fs = FirebaseFirestore.getInstance()
        runCatching {
            fs.collection(FirebasePaths.outletCollection(oOrg, oOut, FirebasePaths.COL_KOT_TICKETS))
                .document(kotId)
                .update(mapOf("status" to "PREPARING", "updatedAt" to FieldValue.serverTimestamp()))
            fs.collection(FirebasePaths.outletCollection(oOrg, oOut, FirebasePaths.COL_ORDER_TRACKING))
                .document(kotId)
                .set(
                    mapOf("currentStatus" to "PREPARING", "isLive" to true, "trackingActive" to true, "updatedAtMs" to System.currentTimeMillis()),
                    SetOptions.merge()
                )
        }
    }

    private fun buildPersistentNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val muteIntent = PendingIntent.getService(
            this, 1,
            Intent(this, KdsAlertService::class.java).apply { action = ACTION_STOP_RING },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_SERVICE)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("YO POS KDS Active")
            .setContentText("Listening in background for new waiter orders…")
            .setContentIntent(openIntent)
            .addAction(android.R.drawable.ic_lock_silent_mode, "Stop Ring", muteIntent)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun postIncomingOrderNotification(alert: KdsIncomingOrderAlert) {
        val openIntent = PendingIntent.getActivity(
            this, 10,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
                putExtra("open_kds", true)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val acceptIntent = PendingIntent.getService(
            this, 11,
            Intent(this, KdsAlertService::class.java).apply {
                action = ACTION_ACCEPT_KOT
                putExtra(EXTRA_KOT_ID, alert.kotId)
                putExtra(EXTRA_ORG_ID, alert.orgId)
                putExtra(EXTRA_OUTLET_ID, alert.outletId)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopRingIntent = PendingIntent.getService(
            this, 12,
            Intent(this, KdsAlertService::class.java).apply { action = ACTION_STOP_RING },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val previewText = alert.itemsSummary.take(4).joinToString(", ")
        val notif = NotificationCompat.Builder(this, CHANNEL_ALERT)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("🔔 NEW ORDER — ${alert.table}")
            .setContentText(previewText)
            .setStyle(NotificationCompat.BigTextStyle().bigText("${alert.channel} • By ${alert.waitStaff}\n$previewText"))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setSilent(true) // Custom ringtone handled by KdsRingtonePlayer
            .setContentIntent(openIntent)
            .setFullScreenIntent(openIntent, true)
            .addAction(android.R.drawable.ic_media_play, "Accept & Prep", acceptIntent)
            .addAction(android.R.drawable.ic_lock_silent_mode, "Stop Ring", stopRingIntent)
            .build()

        val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        mgr.notify(NOTIF_ID_ALERT, notif)
    }

    private fun cancelAlertNotification() {
        val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        mgr.cancel(NOTIF_ID_ALERT)
    }

    private fun ensureChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val svcChannel = NotificationChannel(
            CHANNEL_SERVICE,
            "KDS Background Listener",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Keeps Kitchen Display listening for new waiter orders"
            setSound(null, null)
        }
        val alertChannel = NotificationChannel(
            CHANNEL_ALERT,
            "KDS New Order Alerts",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "High-priority popup alerts for incoming kitchen orders"
            enableVibration(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setSound(null, null) // Sound driven by KdsRingtonePlayer URL audio
        }
        mgr.createNotificationChannel(svcChannel)
        mgr.createNotificationChannel(alertChannel)
    }

    private fun stopAll() {
        kotListener?.remove()
        kotListener = null
        KdsAlertBus.dismiss()
        cancelAlertNotification()
    }

    override fun onDestroy() {
        stopAll()
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_SERVICE = "yopos_kds_listener"
        private const val CHANNEL_ALERT = "yopos_kds_new_order_alert"
        private const val NOTIF_ID_SERVICE = 4101
        private const val NOTIF_ID_ALERT = 4102

        const val ACTION_STOP_SERVICE = "com.yopos.app.KDS_STOP_SERVICE"
        const val ACTION_STOP_RING = "com.yopos.app.KDS_STOP_RING"
        const val ACTION_ACCEPT_KOT = "com.yopos.app.KDS_ACCEPT_KOT"

        private const val EXTRA_ORG_ID = "extra_org_id"
        private const val EXTRA_OUTLET_ID = "extra_outlet_id"
        private const val EXTRA_RINGTONE_URL = "extra_ringtone_url"
        private const val EXTRA_VOLUME = "extra_volume"
        private const val EXTRA_LOOP = "extra_loop"
        private const val EXTRA_POPUP = "extra_popup"
        private const val EXTRA_KOT_ID = "extra_kot_id"

        fun start(
            context: Context,
            orgId: String,
            outletId: String,
            ringtoneUrl: String,
            volumePercent: Int,
            loop: Boolean,
            popupEnabled: Boolean
        ) {
            if (orgId.isBlank() || outletId.isBlank()) return
            val intent = Intent(context, KdsAlertService::class.java).apply {
                putExtra(EXTRA_ORG_ID, orgId)
                putExtra(EXTRA_OUTLET_ID, outletId)
                putExtra(EXTRA_RINGTONE_URL, ringtoneUrl)
                putExtra(EXTRA_VOLUME, volumePercent)
                putExtra(EXTRA_LOOP, loop)
                putExtra(EXTRA_POPUP, popupEnabled)
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, KdsAlertService::class.java))
            }
            KdsAlertBus.dismiss()
        }

        fun acceptKot(context: Context, alert: KdsIncomingOrderAlert) {
            val intent = Intent(context, KdsAlertService::class.java).apply {
                action = ACTION_ACCEPT_KOT
                putExtra(EXTRA_KOT_ID, alert.kotId)
                putExtra(EXTRA_ORG_ID, alert.orgId)
                putExtra(EXTRA_OUTLET_ID, alert.outletId)
            }
            runCatching { context.startService(intent) }
            KdsAlertBus.dismiss()
        }
    }
}
