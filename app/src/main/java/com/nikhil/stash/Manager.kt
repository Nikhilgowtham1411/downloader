package com.nikhil.stash

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

enum class Quality(val label: String) {
    BEST("Best"), P1080("1080p"), P720("720p"), P480("480p"), AUDIO("MP3")
}

enum class Status { QUEUED, RUNNING, DONE, FAILED, CANCELED }

class Job(val id: String, val url: String, val quality: Quality) {
    var title by mutableStateOf(url)
    var progress by mutableFloatStateOf(0f)
    var status by mutableStateOf(Status.QUEUED)
    var message by mutableStateOf("")
    var savedUri by mutableStateOf<Uri?>(null)
    var mime by mutableStateOf("*/*")
}

/** All state lives in memory only — nothing about what you download is written to disk. */
object Manager {
    @Volatile var ready = false
    @Volatile var initError: String? = null
    val jobs = mutableStateListOf<Job>()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val active = AtomicInteger(0)

    fun start(ctx: Context, rawUrl: String, q: Quality) {
        val app = ctx.applicationContext
        val url = rawUrl.trim().let { extractUrl(it) ?: it }
        val job = Job(UUID.randomUUID().toString(), url, q)
        jobs.add(0, job)
        if (active.getAndIncrement() == 0) {
            ContextCompat.startForegroundService(app, Intent(app, KeepAliveService::class.java))
        }
        scope.launch {
            try { run(app, job) } finally {
                if (active.decrementAndGet() == 0) app.stopService(Intent(app, KeepAliveService::class.java))
            }
        }
    }

    fun cancel(job: Job) {
        try { YoutubeDL.getInstance().destroyProcessById(job.id) } catch (_: Throwable) {}
        if (job.status == Status.RUNNING || job.status == Status.QUEUED) job.status = Status.CANCELED
    }

    fun clearAll(ctx: Context) {
        jobs.filter { it.status == Status.RUNNING || it.status == Status.QUEUED }.forEach { cancel(it) }
        jobs.clear()
        File(ctx.cacheDir, "dl").deleteRecursively()
    }

    private fun extractUrl(s: String): String? =
        Regex("https?://\\S+").find(s)?.value

    private suspend fun run(ctx: Context, job: Job) {
        var waited = 0
        while (!ready && initError == null && waited < 60) { delay(500); waited++ }
        if (!ready) { fail(job, initError ?: "Engine not ready, try again"); return }

        job.status = Status.RUNNING
        val dir = File(ctx.cacheDir, "dl/${job.id}").apply { mkdirs() }
        var retried = false
        while (true) {
            try {
                val req = YoutubeDLRequest(job.url)
                req.addOption("--no-playlist")
                req.addOption("--no-mtime")
                req.addOption("--no-cache-dir")
                req.addOption("-N", "8")
                req.addOption("-o", dir.absolutePath + "/%(title).80s.%(ext)s")
                when (job.quality) {
                    Quality.BEST -> {
                        req.addOption("-f", "bv*+ba/b")
                        req.addOption("--merge-output-format", "mp4")
                    }
                    Quality.P1080, Quality.P720, Quality.P480 -> {
                        val h = when (job.quality) { Quality.P1080 -> 1080; Quality.P720 -> 720; else -> 480 }
                        req.addOption("-f", "bv*[height<=$h]+ba/b[height<=$h]/b")
                        req.addOption("--merge-output-format", "mp4")
                    }
                    Quality.AUDIO -> {
                        req.addOption("-x")
                        req.addOption("--audio-format", "mp3")
                        req.addOption("--audio-quality", "0")
                    }
                }
                YoutubeDL.getInstance().execute(req, job.id) { p, _, line ->
                    if (p >= 0f) job.progress = p / 100f
                    val m = Regex("Destination: .*/([^/]+)$").find(line)
                    if (m != null) job.title = m.groupValues[1]
                }
                break
            } catch (e: Throwable) {
                if (job.status == Status.CANCELED) { dir.deleteRecursively(); return }
                if (!retried) {
                    retried = true
                    job.message = "Updating engine, retrying…"
                    try { YoutubeDL.getInstance().updateYoutubeDL(ctx) } catch (_: Throwable) {}
                    continue
                }
                fail(job, reason(e)); dir.deleteRecursively(); return
            }
        }

        val files = dir.listFiles()?.filter {
            it.isFile && !it.name.endsWith(".part") && !it.name.endsWith(".ytdl") && !it.name.endsWith(".temp")
        }.orEmpty()
        if (files.isEmpty()) { fail(job, "Nothing was downloaded"); dir.deleteRecursively(); return }
        for (f in files) {
            try {
                save(ctx, job, f)
            } catch (e: Throwable) {
                fail(job, "Save failed: ${e.message}"); dir.deleteRecursively(); return
            }
        }
        dir.deleteRecursively()
        job.progress = 1f
        job.message = "Saved to Movies/Downloader"
        job.status = Status.DONE
    }

    private fun reason(e: Throwable): String {
        val msg = e.message.orEmpty()
        val line = msg.lines().lastOrNull { it.contains("ERROR") } ?: msg.lines().lastOrNull { it.isNotBlank() } ?: "Download failed"
        return line.replace(Regex("^ERROR:\\s*"), "").take(200)
    }

    private fun fail(job: Job, msg: String) {
        if (job.status == Status.CANCELED) return
        job.message = msg
        job.status = Status.FAILED
    }

    private fun save(ctx: Context, job: Job, f: File) {
        val ext = f.extension.lowercase()
        val mime = when (ext) {
            "mp4", "m4v" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "mp3" -> "audio/mpeg"
            "m4a" -> "audio/mp4"
            "opus", "ogg" -> "audio/ogg"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            else -> "application/octet-stream"
        }
        val (collection, rel) = when {
            mime.startsWith("video/") -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI to Environment.DIRECTORY_MOVIES + "/Downloader"
            mime.startsWith("audio/") -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI to Environment.DIRECTORY_MUSIC + "/Downloader"
            mime.startsWith("image/") -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI to Environment.DIRECTORY_PICTURES + "/Downloader"
            else -> MediaStore.Downloads.EXTERNAL_CONTENT_URI to Environment.DIRECTORY_DOWNLOADS + "/Downloader"
        }
        val cv = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, f.name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, rel)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val r = ctx.contentResolver
        val uri = r.insert(collection, cv) ?: error("MediaStore insert failed")
        r.openOutputStream(uri)!!.use { out -> f.inputStream().use { it.copyTo(out) } }
        cv.clear(); cv.put(MediaStore.MediaColumns.IS_PENDING, 0)
        r.update(uri, cv, null, null)
        job.savedUri = uri
        job.mime = mime
        job.title = f.name
    }
}
