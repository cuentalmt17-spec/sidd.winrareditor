package com.sidd.winrareditor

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

class WorkService : Service() {

    companion object {
        const val CHANNEL_ID = "sidd_work_channel"
        const val NOTIF_ID = 1001

        const val ACTION_UPDATE = "com.sidd.winrareditor.ACTION_UPDATE"
        const val ACTION_STOP = "com.sidd.winrareditor.ACTION_STOP"

        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_TEXT = "extra_text"
        const val EXTRA_PROGRESS = "extra_progress"

        fun actualizarProgreso(
            context: Context,
            titulo: String,
            texto: String,
            progreso: Int
        ) {
            val intent = Intent(context, WorkService::class.java).apply {
                action = ACTION_UPDATE
                putExtra(EXTRA_TITLE, titulo)
                putExtra(EXTRA_TEXT, texto)
                putExtra(EXTRA_PROGRESS, progreso.coerceIn(0, 100))
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun detener(context: Context) {
            val intent = Intent(context, WorkService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }

    override fun onCreate() {
        super.onCreate()
        crearCanal()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_UPDATE -> {
                val titulo = intent.getStringExtra(EXTRA_TITLE) ?: "Winrar Editor Sidd"
                val texto = intent.getStringExtra(EXTRA_TEXT) ?: "Procesando..."
                val progreso = intent.getIntExtra(EXTRA_PROGRESS, 0)
                startForeground(NOTIF_ID, construirNotificacion(titulo, texto, progreso))
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun crearCanal() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val canal = NotificationChannel(
                CHANNEL_ID,
                "Progreso de tareas",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Muestra el progreso de extracción, unión y análisis MKV."
                setShowBadge(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(canal)
        }
    }

    private fun construirNotificacion(titulo: String, texto: String, progreso: Int): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(applicationInfo.icon)
            .setContentTitle(titulo)
            .setContentText("$texto ($progreso%)")
            .setProgress(100, progreso, progreso == 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(pi)
            .build()
    }
}
