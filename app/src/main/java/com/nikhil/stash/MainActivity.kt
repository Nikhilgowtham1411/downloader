package com.nikhil.stash

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.LruCache
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URL
import java.text.DateFormat
import java.util.Date

private val Bg = Color(0xFF0A0B0E)
private val Surface1 = Color(0xFF13151A)
private val Surface2 = Color(0xFF1B1E25)
private val Line = Color(0xFF242832)
private val TextMain = Color(0xFFEDEFF4)
private val Muted = Color(0xFF8B91A1)
private val Accent = Color(0xFF8AB4FF)
private val Bad = Color(0xFFFF8A8A)

private val Dm = FontFamily(
    Font(R.font.dmsans_regular, FontWeight.Normal),
    Font(R.font.dmsans_medium, FontWeight.Medium),
    Font(R.font.dmsans_semibold, FontWeight.SemiBold),
    Font(R.font.dmsans_semibold, FontWeight.Bold)
)

private fun typography(): Typography {
    val d = Typography()
    fun TextStyle.f() = copy(fontFamily = Dm)
    return d.copy(
        displayLarge = d.displayLarge.f(), displayMedium = d.displayMedium.f(), displaySmall = d.displaySmall.f(),
        headlineLarge = d.headlineLarge.f(), headlineMedium = d.headlineMedium.f(), headlineSmall = d.headlineSmall.f(),
        titleLarge = d.titleLarge.f(), titleMedium = d.titleMedium.f(), titleSmall = d.titleSmall.f(),
        bodyLarge = d.bodyLarge.f(), bodyMedium = d.bodyMedium.f(), bodySmall = d.bodySmall.f(),
        labelLarge = d.labelLarge.f(), labelMedium = d.labelMedium.f(), labelSmall = d.labelSmall.f()
    )
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handle(intent)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Accent, onPrimary = Bg, background = Bg, surface = Surface1,
                    onSurface = TextMain, surfaceVariant = Surface2
                ),
                typography = typography()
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
    Column(Modifier.padding(top = 18.dp, bottom = 14.dp)) {
        Text(text, fontSize = 28.sp, fontWeight = FontWeight.SemiBold, color = TextMain)
        Text(sub, fontSize = 13.sp, color = Muted)
    }
}

@Composable
private fun Thumb(url: String?, modifier: Modifier, onClick: (() -> Unit)? = null) {
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(Surface2)
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)) {
        val img by produceState<ImageBitmap?>(null, url) { value = if (url == null) null else Thumbs.get(url) }
        img?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}

@Composable
private fun Pill(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(50)).background(if (selected) Accent else Surface2)
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp)
    ) { Text(text, fontSize = 13.sp, color = if (selected) Bg else Muted, fontWeight = FontWeight.Medium) }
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

private fun qLabel(q: Int) = when { q == 0 -> "Best"; q < 0 -> "MP3"; else -> "${q}p" }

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
    val readyCount = Manager.links.count { it.state == LState.READY }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Title("Links", if (Manager.links.isEmpty()) "Paste a link to get started" else "${Manager.links.size} saved")
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = text, onValueChange = { text = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Paste link", color = Muted) },
                maxLines = 3, shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Accent, unfocusedBorderColor = Line,
                    focusedTextColor = TextMain, unfocusedTextColor = TextMain, cursorColor = Accent
                )
            )
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = {
                    if (text.isNotBlank()) { Manager.addLinks(text); text = "" }
                    else {
                        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        Manager.addLinks(cm.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString().orEmpty())
                    }
                },
                modifier = Modifier.height(56.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Bg)
            ) { Text(if (text.isBlank()) "Paste" else "Add", fontWeight = FontWeight.SemiBold) }
        }
        if (readyCount > 1) {
            TextButton(onClick = { Manager.downloadAll() }) { Text("Download all ($readyCount)", color = Accent) }
        }
        Spacer(Modifier.height(8.dp))
        if (Manager.links.isEmpty()) Empty("Nothing saved yet")
        else LazyColumn(verticalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
            items(Manager.links, key = { it.id }) { LinkCard(it) }
        }
    }
}

@Composable
private fun LinkCard(l: Link) {
    val ctx = LocalContext.current
    Card(colors = cardColors, border = cardBorder, shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(12.dp)) {
            Box {
                Thumb(l.thumb, Modifier.fillMaxWidth().aspectRatio(16f / 9f)) { openLink(ctx, l.url) }
                if (l.duration > 0) Box(
                    Modifier.align(Alignment.BottomEnd).padding(8.dp).clip(RoundedCornerShape(6.dp))
                        .background(Color(0xCC000000)).padding(horizontal = 6.dp, vertical = 2.dp)
                ) { Text(fmtDur(l.duration), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium) }
            }
            Spacer(Modifier.height(10.dp))
            Text(l.title ?: Manager.host(l.url), color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Medium,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            l.uploader?.let { Text(it, color = Muted, fontSize = 12.sp, maxLines = 1) }
            Text(l.url, color = Accent, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clickable { openLink(ctx, l.url) }.padding(vertical = 3.dp))
            when (l.state) {
                LState.FETCHING -> Text("Loading preview…", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                LState.ERROR -> Text(l.error, color = Bad, fontSize = 12.sp, maxLines = 4, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp))
                LState.READY -> {}
            }
            if (l.state == LState.READY) {
                Spacer(Modifier.height(8.dp))
                val opts = buildList { add(0); l.heights.filter { it >= 240 }.take(5).forEach { add(it) }; add(-1) }
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    opts.forEach { q -> Pill(qLabel(q), l.quality == q) { l.quality = q } }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = { Manager.download(l) },
                    enabled = l.state != LState.FETCHING,
                    modifier = Modifier.weight(1f).height(44.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Bg)
                ) { Text("Download", fontWeight = FontWeight.SemiBold) }
                if (l.state == LState.ERROR) TextButton(onClick = { Manager.refetch(l) }) { Text("Retry", color = Accent) }
                TextButton(onClick = { Manager.removeLink(l) }) { Text("Remove", color = Muted) }
            }
        }
    }
}

// ---------------------------------------------------------------- downloading

@Composable
private fun DownloadingTab() {
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Title("Downloading", if (Manager.jobs.isEmpty()) "Nothing in progress" else "${Manager.jobs.size} in progress")
        if (Manager.jobs.isEmpty()) Empty("Downloads you start show up here")
        else LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
            items(Manager.jobs, key = { it.id }) { JobCard(it) }
        }
    }
}

@Composable
private fun JobCard(j: Job) {
    val ctx = LocalContext.current
    Card(colors = cardColors, border = cardBorder, shape = RoundedCornerShape(18.dp)) {
        Row(Modifier.padding(12.dp)) {
            Thumb(j.link.thumb, Modifier.width(104.dp).height(58.dp)) { openLink(ctx, j.link.url) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(j.title, color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(qLabel(j.quality), color = Muted, fontSize = 12.sp)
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
                        Text(j.message, color = Bad, fontSize = 12.sp, maxLines = 5, overflow = TextOverflow.Ellipsis)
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
        Title("Downloaded", if (Manager.done.isEmpty()) "Nothing yet" else "${Manager.done.size} files")
        if (Manager.done.isEmpty()) Empty("Finished downloads appear here")
        else LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
            items(Manager.done, key = { it.id }) { d ->
                Card(colors = cardColors, border = cardBorder, shape = RoundedCornerShape(18.dp)) {
                    Row(Modifier.padding(12.dp)) {
                        Thumb(d.thumb, Modifier.width(104.dp).height(58.dp))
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

/** Tiny in-memory thumbnail loader (goes through the same in-app proxy so blocked networks still work). */
private object Thumbs {
    private val cache = LruCache<String, ImageBitmap>(60)
    suspend fun get(url: String): ImageBitmap? {
        cache.get(url)?.let { return it }
        return withContext(Dispatchers.IO) {
            for (viaProxy in listOf(true, false)) {
                try {
                    val u = URL(url)
                    val c = if (viaProxy && LocalProxy.port != 0)
                        u.openConnection(Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", LocalProxy.port))) as HttpURLConnection
                    else u.openConnection() as HttpURLConnection
                    c.connectTimeout = 10000; c.readTimeout = 10000
                    c.setRequestProperty("User-Agent", "Mozilla/5.0")
                    val bmp = c.inputStream.use { BitmapFactory.decodeStream(it) }
                    val ib = bmp?.asImageBitmap()
                    if (ib != null) { cache.put(url, ib); return@withContext ib }
                } catch (_: Throwable) {}
            }
            null
        }
    }
}
