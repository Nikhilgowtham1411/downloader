package com.nikhil.stash

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.text.DateFormat
import java.util.Date

private val Bg = Color(0xFF0B0C0F)
private val Surface1 = Color(0xFF14161B)
private val Surface2 = Color(0xFF1C1F26)
private val Line = Color(0xFF262A33)
private val TextMain = Color(0xFFE8EAF0)
private val Muted = Color(0xFF8A90A0)
private val Accent = Color(0xFF8AB4FF)
private val Bad = Color(0xFFFF8A8A)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handle(intent)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Accent, onPrimary = Bg, background = Bg, surface = Surface1,
                    onSurface = TextMain, surfaceVariant = Surface2
                )
            ) { Root() }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(i: Intent?) {
        if (i?.action == Intent.ACTION_SEND) Manager.addLinks(i.getStringExtra(Intent.EXTRA_TEXT).orEmpty())
    }
}

@Composable
private fun Root() {
    var tab by remember { mutableIntStateOf(0) }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33) perm.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    Scaffold(
        containerColor = Bg,
        bottomBar = {
            NavigationBar(containerColor = Surface1) {
                val c = NavigationBarItemDefaults.colors(
                    selectedIconColor = Accent, selectedTextColor = Accent, indicatorColor = Surface2,
                    unselectedIconColor = Muted, unselectedTextColor = Muted
                )
                NavigationBarItem(tab == 0, { tab = 0 }, { Icon(painterResource(R.drawable.ic_home), null) },
                    label = { Text("Home") }, colors = c)
                NavigationBarItem(tab == 1, { tab = 1 }, { Icon(painterResource(R.drawable.ic_down), null) },
                    label = { Text(if (Manager.jobs.isEmpty()) "Downloading" else "Downloading (${Manager.jobs.size})") }, colors = c)
                NavigationBarItem(tab == 2, { tab = 2 }, { Icon(painterResource(R.drawable.ic_check), null) },
                    label = { Text("Downloaded") }, colors = c)
            }
        }
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (tab) { 0 -> Home(); 1 -> DownloadingTab(); else -> DownloadedTab() }
        }
    }
}

// ---------------------------------------------------------------- shared bits

@Composable
private fun Title(text: String, sub: String) {
    Column(Modifier.padding(top = 16.dp, bottom = 12.dp)) {
        Text(text, fontSize = 26.sp, fontWeight = FontWeight.SemiBold, color = TextMain)
        Text(sub, fontSize = 13.sp, color = Muted)
    }
}

@Composable
private fun Thumb(url: String?, modifier: Modifier, onClick: (() -> Unit)? = null) {
    Box(modifier.clip(RoundedCornerShape(10.dp)).background(Surface2)
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)) {
        val img by produceState<ImageBitmap?>(null, url) { value = if (url == null) null else Thumbs.get(url) }
        img?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}

@Composable
private fun Pill(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(50)).background(if (selected) Accent else Surface2)
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 7.dp)
    ) { Text(text, fontSize = 12.sp, color = if (selected) Bg else Muted, fontWeight = FontWeight.Medium) }
}

@Composable
private fun Empty(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text, color = Muted, fontSize = 14.sp)
    }
}

private fun fmtDur(s: Int): String =
    if (s <= 0) "" else if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s % 3600 / 60, s % 60) else "%d:%02d".format(s / 60, s % 60)

private fun fmtSize(b: Long): String =
    if (b >= 1_000_000_000) "%.1f GB".format(b / 1e9) else "%.1f MB".format(b / 1e6)

/** Opens the original page and lets the user pick which browser to use. */
private fun openLink(ctx: Context, url: String) {
    try {
        val i = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        ctx.startActivity(Intent.createChooser(i, "Open with").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Throwable) {}
}

private val cardColors @Composable get() = CardDefaults.cardColors(containerColor = Surface1)
private val cardBorder = BorderStroke(1.dp, Line)

// ---------------------------------------------------------------- home

@Composable
private fun Home() {
    val ctx = LocalContext.current
    var text by remember { mutableStateOf("") }
    var quality by remember { mutableStateOf(Quality.BEST) }
    val readyCount = Manager.links.count { it.state == LState.READY }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Title("Links", "${Manager.links.size} saved")
        OutlinedTextField(
            value = text, onValueChange = { text = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Paste one or many links", color = Muted) },
            maxLines = 4, shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Accent, unfocusedBorderColor = Line,
                focusedTextColor = TextMain, unfocusedTextColor = TextMain, cursorColor = Accent
            )
        )
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(
                onClick = { if (text.isNotBlank()) { Manager.addLinks(text); text = "" } },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Bg)
            ) { Text("Add") }
            TextButton(onClick = {
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                val t = cm.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString().orEmpty()
                Manager.addLinks(t)
            }) { Text("Paste from clipboard", color = Accent) }
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) { Quality.values().forEach { q -> Pill(q.label, quality == q) { quality = q } } }
        if (readyCount > 1) {
            TextButton(onClick = { Manager.downloadAll(quality) }) {
                Text("Download all ($readyCount)", color = Accent)
            }
        }
        if (Manager.links.isEmpty()) Empty("Saved links appear here")
        else LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
            items(Manager.links, key = { it.id }) { LinkCard(it, quality) }
        }
    }
}

@Composable
private fun LinkCard(l: Link, q: Quality) {
    val ctx = LocalContext.current
    Card(colors = cardColors, border = cardBorder, shape = RoundedCornerShape(16.dp)) {
        Row(Modifier.padding(12.dp)) {
            Thumb(l.thumb, Modifier.width(120.dp).height(68.dp)) { openLink(ctx, l.url) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(l.title ?: Manager.host(l.url), color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                val meta = listOfNotNull(fmtDur(l.duration).ifEmpty { null }, l.uploader).joinToString("  ·  ")
                if (meta.isNotEmpty()) Text(meta, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(l.url, color = Accent, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clickable { openLink(ctx, l.url) }.padding(vertical = 2.dp))
                when (l.state) {
                    LState.FETCHING -> Text("Loading preview…", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                    LState.ERROR -> Text(l.error, color = Bad, fontSize = 12.sp, maxLines = 3, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 4.dp))
                    else -> {}
                }
                Row(Modifier.padding(top = 4.dp)) {
                    TextButton(onClick = { Manager.download(l, q) }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                        Text("Download", color = Accent)
                    }
                    if (l.state == LState.ERROR) TextButton(onClick = { Manager.refetch(l) }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                        Text("Retry", color = Muted)
                    }
                    TextButton(onClick = { Manager.removeLink(l) }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                        Text("Remove", color = Muted)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- downloading

@Composable
private fun DownloadingTab() {
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Title("Downloading", "${Manager.jobs.size} in progress")
        if (Manager.jobs.isEmpty()) Empty("Nothing downloading")
        else LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
            items(Manager.jobs, key = { it.id }) { JobCard(it) }
        }
    }
}

@Composable
private fun JobCard(j: Job) {
    val ctx = LocalContext.current
    Card(colors = cardColors, border = cardBorder, shape = RoundedCornerShape(16.dp)) {
        Row(Modifier.padding(12.dp)) {
            Thumb(j.link.thumb, Modifier.width(96.dp).height(54.dp)) { openLink(ctx, j.link.url) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(j.title, color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(6.dp))
                when (j.status) {
                    Status.QUEUED, Status.RUNNING -> {
                        if (j.progress > 0f) LinearProgressIndicator(progress = { j.progress }, Modifier.fillMaxWidth(), color = Accent, trackColor = Surface2)
                        else LinearProgressIndicator(Modifier.fillMaxWidth(), color = Accent, trackColor = Surface2)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (j.message.isNotEmpty()) j.message
                                else if (j.status == Status.QUEUED) "Queued" else "${(j.progress * 100).toInt()}%",
                                color = Muted, fontSize = 12.sp
                            )
                            TextButton(onClick = { Manager.cancel(j) }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Cancel", color = Muted) }
                        }
                    }
                    Status.FAILED -> {
                        Text(j.message, color = Bad, fontSize = 12.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
                        Row {
                            TextButton(onClick = { Manager.retry(j) }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Retry", color = Accent) }
                            TextButton(onClick = { Manager.removeJob(j) }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Remove", color = Muted) }
                        }
                    }
                    Status.CANCELED -> {
                        Text("Canceled", color = Muted, fontSize = 12.sp)
                        Row {
                            TextButton(onClick = { Manager.retry(j) }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Retry", color = Accent) }
                            TextButton(onClick = { Manager.removeJob(j) }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Remove", color = Muted) }
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- downloaded

@Composable
private fun DownloadedTab() {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Title("Downloaded", "${Manager.done.size} files")
        if (Manager.done.isEmpty()) Empty("Finished downloads appear here")
        else LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
            items(Manager.done, key = { it.id }) { d ->
                Card(colors = cardColors, border = cardBorder, shape = RoundedCornerShape(16.dp)) {
                    Row(Modifier.padding(12.dp)) {
                        Thumb(d.thumb, Modifier.width(96.dp).height(54.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(d.title, color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text("${fmtSize(d.size)}  ·  ${DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(d.ts))}", color = Muted, fontSize = 12.sp)
                            Row {
                                TextButton(onClick = {
                                    try {
                                        ctx.startActivity(
                                            Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(d.uri), d.mime)
                                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                                        )
                                    } catch (_: Throwable) {}
                                }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Open", color = Accent) }
                                TextButton(onClick = { Manager.deleteDone(d) }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Delete", color = Muted) }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Tiny in-memory thumbnail loader: fetches the preview image straight from the site's CDN. */
private object Thumbs {
    private val cache = LruCache<String, ImageBitmap>(60)
    suspend fun get(url: String): ImageBitmap? {
        cache.get(url)?.let { return it }
        return withContext(Dispatchers.IO) {
            try {
                val c = URL(url).openConnection() as HttpURLConnection
                c.connectTimeout = 10000; c.readTimeout = 10000
                c.setRequestProperty("User-Agent", "Mozilla/5.0")
                val bmp = c.inputStream.use { BitmapFactory.decodeStream(it) }
                bmp?.asImageBitmap()?.also { cache.put(url, it) }
            } catch (_: Throwable) { null }
        }
    }
}
