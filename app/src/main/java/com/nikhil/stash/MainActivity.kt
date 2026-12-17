package com.nikhil.stash

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Accent = Color(0xFF8B7CFF)
private val Bg = Color(0xFF0E0F13)
private val Card = Color(0xFF181A21)

class MainActivity : ComponentActivity() {
    private var incoming by mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Privacy: hides content from screenshots and the recent-apps preview.
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        handle(intent)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Accent, background = Bg, surface = Card)) {
                Screen(incoming) { incoming = "" }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(i: Intent?) {
        if (i?.action == Intent.ACTION_SEND) incoming = i.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
    }
}

@Composable
private fun Screen(incoming: String, consumed: () -> Unit) {
    val ctx = LocalContext.current
    var url by remember { mutableStateOf("") }
    var quality by remember { mutableStateOf(Quality.BEST) }
    if (incoming.isNotBlank()) { url = incoming; consumed() }

    val perm = androidx.activity.compose.rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {}
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33) perm.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    Column(
        Modifier.fillMaxSize().background(Bg).statusBarsPadding().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Stash", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Text("Private video downloader · runs only on your phone", color = Color(0xFF9AA0AE), fontSize = 13.sp)

        OutlinedTextField(
            value = url, onValueChange = { url = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Paste video link") },
            maxLines = 3
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                url = cm.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString().orEmpty()
            }) { Text("Paste") }
            Quality.values().forEach { q ->
                FilterChip(
                    selected = quality == q, onClick = { quality = q },
                    label = { Text(q.label, fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Accent, selectedLabelColor = Color.Black)
                )
            }
        }
        Button(
            onClick = { if (url.isNotBlank()) { Manager.start(ctx, url, quality); url = "" } },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.Black)
        ) { Text("Download", fontWeight = FontWeight.Bold) }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("This session", color = Color(0xFF9AA0AE))
            TextButton(onClick = { Manager.clearAll(ctx) }) { Text("Clear list") }
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(Manager.jobs, key = { it.id }) { JobRow(it) }
        }
    }
}

@Composable
private fun JobRow(job: Job) {
    val ctx = LocalContext.current
    Card(colors = CardDefaults.cardColors(containerColor = Card), shape = RoundedCornerShape(14.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(job.title, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 14.sp)
            when (job.status) {
                Status.QUEUED, Status.RUNNING -> {
                    if (job.progress > 0f) LinearProgressIndicator(progress = { job.progress }, Modifier.fillMaxWidth(), color = Accent)
                    else LinearProgressIndicator(Modifier.fillMaxWidth(), color = Accent)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            if (job.message.isNotEmpty()) job.message else "${(job.progress * 100).toInt()}%",
                            color = Color(0xFF9AA0AE), fontSize = 12.sp
                        )
                        TextButton(onClick = { Manager.cancel(job) }) { Text("Cancel") }
                    }
                }
                Status.DONE -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Saved ✓  ${job.message}", color = Color(0xFF6EE7A0), fontSize = 12.sp)
                    TextButton(onClick = {
                        job.savedUri?.let {
                            ctx.startActivity(
                                Intent(Intent.ACTION_VIEW).setDataAndType(it, job.mime)
                                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    }) { Text("Open") }
                }
                Status.FAILED -> Text("Failed: ${job.message}", color = Color(0xFFFF7A7A), fontSize = 12.sp)
                Status.CANCELED -> Text("Canceled", color = Color(0xFF9AA0AE), fontSize = 12.sp)
            }
        }
    }
}
