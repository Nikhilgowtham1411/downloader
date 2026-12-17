package com.nikhil.stash

import android.content.Context
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class EngineTest {
    @Test
    fun engineInfoAndDownload() {
        try { run() } catch (e: Throwable) {
            throw AssertionError("STASH_FAIL " + (e.message ?: "").replace("\n", " ## ").take(3000))
        }
    }

    private fun run() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        YoutubeDL.getInstance().init(ctx)
        FFmpeg.getInstance().init(ctx)
        val url = "https://www.w3schools.com/html/mov_bbb.mp4"
        val info = YoutubeDL.getInstance().getInfo(YoutubeDLRequest(url))
        Log.i("STASH_TEST", "info ok title=${info.title}")
        val dir = File(ctx.cacheDir, "t").apply { mkdirs() }
        val req = YoutubeDLRequest(url)
        req.addOption("-o", dir.absolutePath + "/%(title)s.%(ext)s")
        YoutubeDL.getInstance().execute(req) { _, _, _ -> }
        val n = dir.listFiles()?.size ?: 0
        Log.i("STASH_TEST", "downloaded files=$n")
        assertTrue(n > 0)
    }
}
