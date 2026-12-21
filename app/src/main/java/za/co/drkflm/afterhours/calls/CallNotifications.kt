package za.co.aftrhrs.calls

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import za.co.aftrhrs.R

internal object CallNotifications {
    const val NOTIFICATION_ID = 84521
    private const val RING = "aftrhrs_incoming_calls"
    private const val ACTIVE = "aftrhrs_ongoing_calls"
    fun channels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(RING, "Incoming calls", NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE), AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE).build())
            enableVibration(true); lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        })
        manager.createNotificationChannel(NotificationChannel(ACTIVE, "Ongoing calls", NotificationManager.IMPORTANCE_LOW))
    }
    private fun screen(context: Context, id: String, answer: Boolean): PendingIntent =
        PendingIntent.getActivity(context, if (answer) 84523 else 84522, CallActivity.intent(context, id, answer), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    private fun end(context: Context, id: String): PendingIntent =
        PendingIntent.getBroadcast(context, 84524, Intent(context, CallActionReceiver::class.java).putExtra("callId", id), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    fun build(context: Context, call: CallUi): Notification {
        channels(context)
        val incoming = call.stage == CallStage.Incoming
        val person = Person.Builder().setName("AFTRHRS member").setImportant(true).build()
        val builder = NotificationCompat.Builder(context, if (incoming) RING else ACTIVE)
            .setSmallIcon(android.R.drawable.sym_call_incoming)
            .setContentTitle(if (incoming) "Incoming AFTRHRS ${call.invite.mode.title.lowercase()}" else "AFTRHRS call")
            .setContentText(if (incoming) "Answer or decline" else "Tap to return to the call")
            .setContentIntent(screen(context, call.invite.id, false))
            .setCategory(NotificationCompat.CATEGORY_CALL).setOngoing(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setPriority(NotificationCompat.PRIORITY_HIGH)
            .setStyle(if (incoming) NotificationCompat.CallStyle.forIncomingCall(person, end(context, call.invite.id), screen(context, call.invite.id, true))
                else NotificationCompat.CallStyle.forOngoingCall(person, end(context, call.invite.id)))
        if (incoming) {
            builder.setTimeoutAfter((call.invite.expiresAt - System.currentTimeMillis()).coerceAtLeast(1))
            if (Build.VERSION.SDK_INT < 34 || context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()) {
                builder.setFullScreenIntent(screen(context, call.invite.id, false), true)
            }
        } else builder.setOnlyAlertOnce(true)
        return builder.build()
    }
    fun post(context: Context, call: CallUi) { runCatching { context.getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, build(context, call)) } }
    fun cancel(context: Context) { context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID) }
}
class CallActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) { intent.getStringExtra("callId")?.let(NativeCalls::hangUp) }
}
class CallForegroundService : Service() {
    private var activeId: String? = null
    private var capture = false
    private var video = false
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val id = intent?.getStringExtra("callId")
        val call = NativeCalls.current.value
        if (id == null || call?.invite?.id != id) { stopSelf(); return START_NOT_STICKY }
        if (id != activeId) { capture = false; video = false; activeId = id }
        capture = capture || (intent?.getBooleanExtra("capture", false) == true)
        video = video || (intent?.getBooleanExtra("video", false) == true)
        val types = if (Build.VERSION.SDK_INT >= 30) ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL or
            (if (capture) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0) or (if (video) ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA else 0)
            else if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL else 0
        try {
            ServiceCompat.startForeground(this, CallNotifications.NOTIFICATION_ID, CallNotifications.build(this, call), types)
            NativeCalls.serviceReady(id, capture, video)
        } catch (_: Exception) { NativeCalls.serviceFailed(id); stopSelf() }
        return START_NOT_STICKY
    }
    override fun onDestroy() { activeId?.let(NativeCalls::serviceFailed); super.onDestroy() }
    companion object {
        fun start(context: Context, id: String, capture: Boolean, video: Boolean): Boolean = runCatching {
            ContextCompat.startForegroundService(context, Intent(context, CallForegroundService::class.java)
                .putExtra("callId", id).putExtra("capture", capture).putExtra("video", video)); true
        }.getOrDefault(false)
        fun stop(context: Context) { context.stopService(Intent(context, CallForegroundService::class.java)) }
    }
}
