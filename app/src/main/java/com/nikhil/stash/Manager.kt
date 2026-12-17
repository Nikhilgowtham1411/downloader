package com.nikhil.stash

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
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
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

enum class LState { FETCHING, READY, ERROR }
enum class Status { QUEUED, RUNNING, FAILED, CANCELED }

class Link(val id: String, val url: String) {
    var title by mutableStateOf<String?>(null)
    var thumb by mutableStateOf<String?>(null)
    var duration by mutableIntStateOf(0)
    var uploader by mutableStateOf<String?>(null)
    var state by mutableStateOf(LState.FETCHING)
    var error by mutableStateOf("")
    /** Heights offered by the site (e.g. 1080, 720). */
    var heights by mutableStateOf<List<Int>>(emptyList())
    /** 0 = best, -1 = audio only (MP3), otherwise a max height. */
    var quality by mutableIntStateOf(0)
}

class Job(val link: Link, val quality: Int) {
    val id: String = UUID.randomUUID().toString()
    var title by mutableStateOf(link.title ?: Manager.host(link.url))
    var progress by mutableFloatStateOf(0f)
    var status by mutableStateOf(Status.QUEUED)
    var message by mutableStateOf("")
}

data class Done(
    val id: String, val url: String, val title: String, val thumb: String?,
    val uri: String, val mime: String, val size: Long, val ts: Long
)

/** Everything stays on this phone. The only network traffic is to the site you paste a link from. */
object Manager {
    @Volatile var ready = false
    @Volatile var initError: String? = null
    val links = mutableStateListOf<Link>()
    val jobs = mutableStateListOf<Job>()
    val done = mutableStateListOf<Done>()

    private var appCtx: Context? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val fetchSem = Semaphore(3)
    private val dlSem = Semaphore(2)
    private val active = AtomicInteger(0)
    private val updateLock = Any()
    private var updatedOnce = false

    fun host(u: String): String = try { Uri.parse(u).host?.removePrefix("www.") ?: u } catch (_: Throwable) { u }

    // ---------- persistence (unlimited, local file only) ----------
    fun load(ctx: Context) {
        appCtx = ctx.applicationContext
        val f = File(ctx.filesDir, "stash.json")
        if (f.exists()) try {
            val o = JSONObject(f.readText())
            o.optJSONArray("links")?.let { a ->
                for (i in 0 until a.length()) {
                    val j = a.getJSONObject(i)
                    val l = Link(j.getString("id"), j.getString("url"))
                    l.title = j.optString("title").ifEmpty { null }
                    l.thumb = j.optString("thumb").ifEmpty { null }
                    l.uploader = j.optString("up").ifEmpty { null }
                    l.duration = j.optInt("dur", 0)
                    j.optJSONArray("h")?.let { h -> l.heights = (0 until h.length()).map { k -> h.getInt(k) } }
                    l.state = if (l.title != null) LState.READY else LState.FETCHING
                    links.add(l)
                }
            }
            o.optJSONArray("done")?.let { a ->
                for (i in 0 until a.length()) {
                    val j = a.getJSONObject(i)
                    done.add(Done(j.getString("id"), j.optString("url"), j.optString("title"),
                        j.optString("thumb").ifEmpty { null }, j.getString("uri"), j.optString("mime"),
                        j.optLong("size"), j.optLong("ts")))
                }
            }
        } catch (_: Throwable) {}
        links.filter { it.state == LState.FETCHING }.forEach { l -> scope.launch { fetch(l) } }
    }

    private fun persist() {
        val ctx = appCtx ?: return
        synchronized(this) {
            val o = JSONObject()
            val la = JSONArray()
            links.toList().forEach {
                la.put(JSONObject().put("id", it.id).put("url", it.url).put("title", it.title ?: "")
                    .put("thumb", it.thumb ?: "").put("up", it.uploader ?: "").put("dur", it.duration)
                    .put("h", JSONArray(it.heights)))
            }
            val da = JSONArray()
            done.toList().forEach {
                da.put(JSONObject().put("id", it.id).put("url", it.url).put("title", it.title)
                    .put("thumb", it.thumb ?: "").put("uri", it.uri).put("mime", it.mime)
                    .put("size", it.size).put("ts", it.ts))
            }
            o.put("links", la).put("done", da)
            try { File(ctx.filesDir, "stash.json").writeText(o.toString()) } catch (_: Throwable) {}
        }
    }

    // ---------- engine ----------
    fun updateEngine() {
        synchronized(updateLock) {
            if (updatedOnce) return
            updatedOnce = true
            try { YoutubeDL.getInstance().updateYoutubeDL(appCtx!!) } catch (_: Throwable) {}
        }
    }

    private suspend fun awaitReady() {
        var n = 0
        while (!ready && initError == null && n < 120) { delay(500); n++ }
    }

    private fun useProxy(req: YoutubeDLRequest) {
        if (LocalProxy.port != 0) req.addOption("--proxy", LocalProxy.url)
    }

    // ---------- links ----------
    /** Adds every URL found in [text]. No limit on how many are kept. Returns how many were new. */
    fun addLinks(text: String): Int {
        val urls = Regex("https?://[^\\s]+").findAll(text)
            .map { it.value.trimEnd(',', ')', '.', ';', '"', '\'') }.distinct().toList()
        var added = 0
        for (u in urls) {
            if (links.any { it.url == u } || jobs.any { it.link.url == u }) continue
            val l = Link(UUID.randomUUID().toString(), u)
            links.add(0, l)
            added++
            scope.launch { fetch(l) }
        }
        if (added > 0) persist()
        return added
    }

    fun refetch(l: Link) { l.state = LState.FETCHING; scope.launch { fetch(l) } }

    fun removeLink(l: Link) { links.remove(l); persist() }

    private suspend fun fetch(l: Link) {
        fetchSem.withPermit {
            awaitReady()
            if (!ready) { l.error = initError ?: "Engine not ready"; l.state = LState.ERROR; return }
            l.state = LState.FETCHING
            var retried = false
            while (true) {
                try {
                    val req = YoutubeDLRequest(l.url)
                    req.addOption("--no-playlist")
                    useProxy(req)
                    val info = YoutubeDL.getInstance().getInfo(req)
                    l.title = info.title
                    l.thumb = info.thumbnail
                    l.uploader = info.uploader
                    l.duration = info.duration
                    l.heights = try {
                        info.formats?.mapNotNull { f -> f.height.takeIf { h -> h > 0 } }?.distinct()?.sortedDescending().orEmpty()
                    } catch (_: Throwable) { emptyList() }
                    l.state = LState.READY
                    persist()
                    return
                } catch (e: Throwable) {
                    if (!retried) { retried = true; updateEngine(); continue }
                    l.error = reason(e); l.state = LState.ERROR; persist(); return
                }
            }
        }
    }

    // ---------- downloads ----------
    fun download(l: Link) {
        links.remove(l); persist()
        enqueue(Job(l, l.quality).also { jobs.add(0, it) })
    }

    fun downloadAll() {
        links.filter { it.state == LState.READY }.toList().forEach { download(it) }
    }

    fun retry(job: Job) = enqueue(job)

    fun removeJob(job: Job) {
        if (job.status == Status.RUNNING || job.status == Status.QUEUED) cancel(job)
        jobs.remove(job)
    }

    fun cancel(job: Job) {
        try { YoutubeDL.getInstance().destroyProcessById(job.id) } catch (_: Throwable) {}
        if (job.status == Status.RUNNING || job.status == Status.QUEUED) job.status = Status.CANCELED
    }

    private fun enqueue(job: Job) {
        val app = appCtx ?: return
        job.status = Status.QUEUED; job.message = ""; job.progress = 0f
        if (active.getAndIncrement() == 0) {
            ContextCompat.startForegroundService(app, Intent(app, KeepAliveService::class.java))
        }
        scope.launch {
            try { dlSem.withPermit { run(app, job) } } finally {
                if (active.decrementAndGet() == 0) app.stopService(Intent(app, KeepAliveService::class.java))
            }
        }
    }

    fun deleteDone(d: Done) {
        try { appCtx?.contentResolver?.delete(Uri.parse(d.uri), null, null) } catch (_: Throwable) {}
        done.remove(d); persist()
    }

    private suspend fun run(ctx: Context, job: Job) {
        if (job.status == Status.CANCELED) return
        awaitReady()
        if (!ready) { fail(job, initError ?: "Engine not ready, try again"); return }
        job.status = Status.RUNNING
        val dir = File(ctx.cacheDir, "dl/${job.id}").apply { deleteRecursively(); mkdirs() }
        var retried = false
        while (true) {
            try {
                val req = YoutubeDLRequest(job.link.url)
                req.addOption("--no-playlist")
                useProxy(req)
                req.addOption("--no-mtime")
                req.addOption("--no-cache-dir")
                req.addOption("--retries", "10")
                req.addOption("--fragment-retries", "10")
                req.addOption("-N", "8")
                req.addOption("-o", dir.absolutePath + "/%(title).80s.%(ext)s")
                val q = job.quality
                when {
                    q == 0 -> { req.addOption("-f", "bv*+ba/b"); req.addOption("--merge-output-format", "mp4") }
                    q > 0 -> {
                        req.addOption("-f", "bv*[height<=$q]+ba/b[height<=$q]/b")
                        req.addOption("--merge-output-format", "mp4")
                    }
                    else -> { req.addOption("-x"); req.addOption("--audio-format", "mp3"); req.addOption("--audio-quality", "0") }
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
                    updateEngine()
                    continue
                }
                fail(job, reason(e)); dir.deleteRecursively(); return
            }
        }
        val files = dir.listFiles()?.filter {
            it.isFile && !it.name.endsWith(".part") && !it.name.endsWith(".ytdl") && !it.name.endsWith(".temp")
        }.orEmpty()
        if (files.isEmpty()) { fail(job, "Nothing was downloaded"); dir.deleteRecursively(); return }
        try {
            files.forEach { done.add(0, save(ctx, job, it)) }
        } catch (e: Throwable) {
            fail(job, "Save failed: ${e.message}"); dir.deleteRecursively(); return
        }
        dir.deleteRecursively()
        jobs.remove(job)
        persist()
    }

    private fun reason(e: Throwable): String {
        val msg = e.message.orEmpty()
        val line = msg.lines().lastOrNull { it.contains("ERROR") } ?: msg.lines().lastOrNull { it.isNotBlank() } ?: "Failed"
        val clean = line.replace(Regex("^ERROR:\\s*"), "")
        if (clean.contains("reset by peer", true) || clean.contains("timed out", true) || clean.contains("Unable to download webpage", true))
            return "Couldn't reach the site (connection reset). Tap Retry. Details: " + clean.take(110)
        return clean.take(220)
    }

    private fun fail(job: Job, msg: String) {
        if (job.status == Status.CANCELED) return
        job.message = msg; job.status = Status.FAILED
    }

    private fun save(ctx: Context, job: Job, f: File): Done {
        val mime = when (f.extension.lowercase()) {
            "mp4", "m4v" -> "video/mp4"; "mkv" -> "video/x-matroska"; "webm" -> "video/webm"
            "mp3" -> "audio/mpeg"; "m4a" -> "audio/mp4"; "opus", "ogg" -> "audio/ogg"
            "jpg", "jpeg" -> "image/jpeg"; "png" -> "image/png"; "webp" -> "image/webp"; "gif" -> "image/gif"
            else -> "application/octet-stream"
        }
        val (collection, rel) = when {
            mime.startsWith("video/") -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI to Environment.DIRECTORY_MOVIES + "/Stash"
            mime.startsWith("audio/") -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI to Environment.DIRECTORY_MUSIC + "/Stash"
            mime.startsWith("image/") -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI to Environment.DIRECTORY_PICTURES + "/Stash"
            else -> MediaStore.Downloads.EXTERNAL_CONTENT_URI to Environment.DIRECTORY_DOWNLOADS + "/Stash"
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
        return Done(UUID.randomUUID().toString(), job.link.url, f.nameWithoutExtension, job.link.thumb,
            uri.toString(), mime, f.length(), System.currentTimeMillis())
    }
}
