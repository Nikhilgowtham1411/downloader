package com.nikhil.stash

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW)
        )
        CoroutineScope(Dispatchers.IO).launch {
            try {
                YoutubeDL.getInstance().init(this@App)
                FFmpeg.getInstance().init(this@App)
                Manager.ready = true
                // keep extractors fresh so sites keep working
                try { YoutubeDL.getInstance().updateYoutubeDL(this@App) } catch (_: Throwable) {}
            } catch (e: Throwable) {
                Manager.initError = e.message ?: "init failed"
            }
        }
    }

    companion object { const val CHANNEL = "dl" }
}
