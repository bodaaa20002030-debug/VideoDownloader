package com.example.videodownloader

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
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

class DownloadService : Service() {

    companion object {
        const val CHANNEL_ID = "downloads"
        const val NOTIF_ID = 1
        const val NOTIF_DONE_ID = 2
        const val ACTION_CANCEL = "com.example.videodownloader.CANCEL"
        const val EXTRA_URLS = "urls"
        const val EXTRA_INFO = "info"
        const val EXTRA_HEIGHT = "height"
        const val EXTRA_AUDIO = "audio"
        const val EXTRA_SUBS = "subs"
        const val EXTRA_FAST = "fast"
        const val EXTRA_TITLE = "title"

        fun start(
            ctx: Context,
            urls: ArrayList<String>,
            infoPath: String,
            height: Int,
            audioOnly: Boolean,
            subs: Boolean,
            fast: Boolean,
            title: String
        ) {
            val st = Core.State
            st.running = true
            st.cancelRequested = false
            st.index = 0
            st.total = urls.size
            st.progress = 0
            st.stage = 0
            st.indeterminate = true
            st.title = title
            st.message = ""
            val i = Intent(ctx, DownloadService::class.java)
            i.putStringArrayListExtra(EXTRA_URLS, urls)
            i.putExtra(EXTRA_INFO, infoPath)
            i.putExtra(EXTRA_HEIGHT, height)
            i.putExtra(EXTRA_AUDIO, audioOnly)
            i.putExtra(EXTRA_SUBS, subs)
            i.putExtra(EXTRA_FAST, fast)
            i.putExtra(EXTRA_TITLE, title)
            ContextCompat.startForegroundService(ctx, i)
        }
    }

    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent != null && intent.action == ACTION_CANCEL) {
            Thread { Core.cancelCurrent() }.start()
            return START_NOT_STICKY
        }

        createChannel()
        ServiceCompat.startForeground(
            this,
            NOTIF_ID,
            buildOngoing("تحميل الفيديو", "جاري التحضير...", 0, true),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        )

        if (intent == null) {
            if (!Core.State.workerActive) {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            return START_NOT_STICKY
        }
        if (Core.State.workerActive) return START_NOT_STICKY

        val urls = intent.getStringArrayListExtra(EXTRA_URLS) ?: arrayListOf()
        val infoPath = intent.getStringExtra(EXTRA_INFO) ?: ""
        val height = intent.getIntExtra(EXTRA_HEIGHT, 0)
        val audioOnly = intent.getBooleanExtra(EXTRA_AUDIO, false)
        val subs = intent.getBooleanExtra(EXTRA_SUBS, false)
        val fast = intent.getBooleanExtra(EXTRA_FAST, false)
        val title = intent.getStringExtra(EXTRA_TITLE) ?: "جاري التحميل"

        Core.State.workerActive = true
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "VideoDownloader:dl")
            wakeLock?.acquire(2 * 60 * 60 * 1000L)
        } catch (e: Exception) {
        }

        Thread { runJob(urls, infoPath, height, audioOnly, subs, fast, title) }.start()
        return START_NOT_STICKY
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(CHANNEL_ID, "التحميلات", NotificationManager.IMPORTANCE_LOW)
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(ch)
        }
    }

    private fun buildOngoing(
        title: String,
        text: String,
        progress: Int,
        indeterminate: Boolean
    ): Notification {
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val cancel = PendingIntent.getService(
            this, 1,
            Intent(this, DownloadService::class.java).setAction(ACTION_CANCEL),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, progress, indeterminate)
            .addAction(0, "إلغاء", cancel)
            .build()
    }

    private fun update() {
        val st = Core.State
        val head = if (st.total > 1) "(${st.index}/${st.total}) ${st.title}" else st.title
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIF_ID, buildOngoing(head, st.stageText(), st.progress, st.indeterminate))
        st.fire()
    }

    private fun runJob(
        urls: List<String>,
        infoPath: String,
        height: Int,
        audioOnly: Boolean,
        subs: Boolean,
        fast: Boolean,
        baseTitle: String
    ) {
        val st = Core.State
        var ok = 0
        var failed = 0
        var lastError = ""
        try {
            for ((idx, url) in urls.withIndex()) {
                if (st.cancelRequested) break
                st.index = idx + 1
                st.progress = 0
                st.stage = 0
                st.indeterminate = true
                st.title = baseTitle
                update()
                try {
                    val file = Core.downloadOne(
                        this,
                        url,
                        if (urls.size == 1) infoPath else "",
                        height,
                        audioOnly,
                        subs,
                        fast
                    ) { p ->
                        st.progress = p
                        update()
                    }
                    st.stage = 2
                    st.indeterminate = true
                    update()
                    val saved = Core.saveToGallery(this, file)
                    Core.addHistory(
                        this,
                        HistoryItem(
                            file.nameWithoutExtension,
                            saved.uri,
                            saved.isAudio,
                            saved.mime,
                            System.currentTimeMillis()
                        )
                    )
                    ok++
                } catch (e: Exception) {
                    if (st.cancelRequested) break
                    failed++
                    lastError = e.message ?: ""
                }
            }
        } catch (t: Throwable) {
            failed++
            lastError = t.message ?: ""
        } finally {
            val cancelled = st.cancelRequested
            st.messageOk = ok > 0 && !cancelled
            st.message = when {
                cancelled -> "تم إلغاء التحميل"
                ok > 0 && failed == 0 -> "تم التحميل ✅ ($ok)\nهتلاقيه في المعرض (مجلد VideoDownloader) وفي سجل التحميلات تحت"
                ok > 0 -> "تم تحميل $ok وفشل $failed"
                else -> "حصل خطأ: ${lastError.takeLast(300)}" + Core.errorHint(lastError)
            }
            st.running = false
            st.workerActive = false
            st.indeterminate = false
            try {
                if (wakeLock?.isHeld == true) wakeLock?.release()
            } catch (e: Exception) {
            }
            stopForeground(STOP_FOREGROUND_REMOVE)

            val open = PendingIntent.getActivity(
                this, 0,
                Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val done = NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle("تحميل الفيديو")
                .setContentText(st.message.lines().first())
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(NOTIF_DONE_ID, done)

            st.fire()
            stopSelf()
        }
    }
}
