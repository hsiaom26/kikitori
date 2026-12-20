package dev.local.jatranslator

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper

/** 收聽中的前景服務，App 不在畫面上時才能繼續。MediaProjection 只用來擷取聲音，不取畫面 */
class ListenService : Service() {
    private var projection: MediaProjection? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent.action == ACTION_STOP) {
            Session.stop()
            stopSelf()
            return START_NOT_STICKY
        }
        val source = Source.valueOf(intent.getStringExtra(EXTRA_SOURCE)!!)
        val type = if (source == Source.SYSTEM) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        } else {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        }
        try {
            startForeground(NOTIFICATION_ID, notification(source), type)
            if (source == Source.SYSTEM) {
                val consent = intent.getParcelableExtra(EXTRA_CONSENT, Intent::class.java)!!
                val created = getSystemService(MediaProjectionManager::class.java)
                    .getMediaProjection(intent.getIntExtra(EXTRA_RESULT, 0), consent)!!
                projection = created
                created.registerCallback(
                    object : MediaProjection.Callback() {
                        override fun onStop() {
                            if (projection === created) Session.stop("系統聲音擷取被結束了")
                        }
                    },
                    Handler(Looper.getMainLooper()),
                )
            }
            Session.start(this, source, projection)
        } catch (e: Exception) {
            Session.fail("無法開始（${e.javaClass.simpleName}）")
            stopSelf()
        }
        return START_NOT_STICKY
    }

    /** 診斷紀錄（不含文字），見 RecognitionTrace */
    override fun dump(fd: java.io.FileDescriptor, writer: java.io.PrintWriter, args: Array<out String>?) {
        RecognitionTrace.dump().forEach(writer::println)
    }

    override fun onDestroy() {
        val old = projection
        projection = null
        old?.stop()
        Session.stop()
        FloatingCaptions.hide()
        super.onDestroy()
    }

    private fun notification(source: Source): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "收聽中", NotificationManager.IMPORTANCE_LOW),
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, ListenService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE,
        )
        val icon = Icon.createWithResource(this, R.drawable.ic_notification)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(icon)
            .setContentTitle("字幕收聽中（${source.title}・${Session.language.title}）")
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(icon, "停止", stop).build())
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val CHANNEL = "listening"
        private const val NOTIFICATION_ID = 1
        private const val ACTION_STOP = "stop"
        private const val EXTRA_SOURCE = "source"
        private const val EXTRA_RESULT = "result"
        private const val EXTRA_CONSENT = "consent"

        fun start(context: Context, source: Source, resultCode: Int = 0, consent: Intent? = null) {
            context.startForegroundService(
                Intent(context, ListenService::class.java)
                    .putExtra(EXTRA_SOURCE, source.name)
                    .putExtra(EXTRA_RESULT, resultCode)
                    .putExtra(EXTRA_CONSENT, consent),
            )
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, ListenService::class.java))
        }
    }
}
