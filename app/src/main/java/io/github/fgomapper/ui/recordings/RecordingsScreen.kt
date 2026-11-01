package io.github.fgomapper.ui.recordings

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import io.github.fate_grand_automata.R
import io.github.fate_grand_automata.ui.Heading
import io.github.fgomapper.capture.CaptureService
import io.github.fgomapper.record.SavedRecording
import io.github.fgomapper.ui.theme.FgoMapperTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** ui-design §3.4: the recordings in Movies/FGO Mapper, plus a Record button (the Home hook until S8). */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RecordingsScreen(vm: RecordingsViewModel) = FgoMapperTheme {
    val context = LocalContext.current
    val items by vm.recordings.collectAsState()
    val recording by CaptureService.recording
    var selected by remember { mutableStateOf(emptySet<Uri>()) }
    var confirmDelete by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    // On entry and whenever a recording ends (the new file is published by then).
    LaunchedEffect(recording) { vm.refresh() }
    LaunchedEffect(Unit) {
        vm.deleteFailed.collect { snackbar.showSnackbar(context.getString(R.string.mapper_recordings_delete_failed, it)) }
    }
    // Starts whatever the answer: a denied microphone records video only, and says so.
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        CaptureService.toggleRecording(context, null)
    }
    val record = {
        val missing = recordPermissions().filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
        if (recording || missing.isEmpty()) CaptureService.toggleRecording(context, null) else permissions.launch(missing.toTypedArray())
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            if (selected.isEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = record,
                    icon = { Icon(if (recording) Icons.Filled.Stop else Icons.Filled.FiberManualRecord, contentDescription = null) },
                    text = { Text(stringResource(if (recording) R.string.mapper_recordings_stop else R.string.mapper_recordings_record)) },
                )
            }
        },
        // FgaScreen already pads for the system bars.
        contentWindowInsets = WindowInsets(0),
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            LazyVerticalGrid(
                GridCells.Adaptive(220.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) { Heading(stringResource(R.string.mapper_recordings)) }
                if (items.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { EmptyState() }
                items(items, key = { it.uri.toString() }) { item ->
                    val toggle = { selected = if (item.uri in selected) selected - item.uri else selected + item.uri }
                    RecordingCard(
                        item,
                        selected = item.uri in selected,
                        onClick = {
                            if (selected.isNotEmpty()) {
                                toggle()
                            } else if (!open(context, item.uri)) {
                                scope.launch { snackbar.showSnackbar(context.getString(R.string.mapper_recordings_no_player)) }
                            }
                        },
                        onLongClick = toggle,
                    )
                }
            }
            if (selected.isNotEmpty()) {
                HorizontalFloatingToolbar(
                    expanded = true,
                    colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors(),
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp),
                ) {
                    IconButton(onClick = { share(context, selected) }) {
                        Icon(Icons.Filled.Share, stringResource(R.string.mapper_recordings_share))
                    }
                    IconButton(onClick = { confirmDelete = true }) {
                        Icon(Icons.Filled.Delete, stringResource(R.string.mapper_recordings_delete))
                    }
                    IconButton(onClick = { selected = items.map { it.uri }.toSet() }) {
                        Icon(Icons.Filled.SelectAll, stringResource(R.string.mapper_recordings_select_all))
                    }
                    IconButton(onClick = { selected = emptySet() }) {
                        Icon(Icons.Filled.Close, stringResource(R.string.mapper_recordings_close))
                    }
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(pluralStringResource(R.plurals.mapper_recordings_delete_title, selected.size, selected.size)) },
            text = { Text(stringResource(R.string.mapper_recordings_delete_message)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    vm.delete(selected)
                    selected = emptySet()
                }) { Text(stringResource(R.string.mapper_recordings_delete)) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(android.R.string.cancel)) } },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecordingCard(item: SavedRecording, selected: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val thumbnail by produceState<ImageBitmap?>(null, item.uri) {
        value = withContext(Dispatchers.IO) { runCatching { thumbnail(context, item.uri)?.asImageBitmap() }.getOrNull() }
    }
    ElevatedCard(
        colors = if (selected) CardDefaults.elevatedCardColors(containerColor = colors.secondaryContainer) else CardDefaults.elevatedCardColors(),
        modifier = Modifier.clip(CardDefaults.elevatedShape).combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(colors.surfaceVariant)) {
            thumbnail?.let { Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
            if (selected) Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = colors.primary, modifier = Modifier.padding(8.dp))
            Surface(
                shape = MaterialTheme.shapes.small,
                color = colors.inverseSurface,
                modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp),
            ) {
                Text(
                    DateUtils.formatElapsedTime(item.durationMs / 1000),
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            item.server?.let { server ->
                Surface(shape = MaterialTheme.shapes.small, color = colors.secondaryContainer) {
                    Text(server, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
                }
            }
            Text(
                DateUtils.formatDateTime(context, item.addedSec * 1000, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EmptyState() {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(top = 64.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(112.dp).background(colors.tertiaryContainer, MaterialShapes.Clover4Leaf.toShape()), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Videocam, contentDescription = null, tint = colors.onTertiaryContainer, modifier = Modifier.size(40.dp))
        }
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.mapper_recordings_empty), style = MaterialTheme.typography.bodyLarge)
    }
}

/** Game audio needs the microphone permission (29+); saving needs storage on 24–28. */
private fun recordPermissions() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
    listOf(Manifest.permission.RECORD_AUDIO)
} else {
    listOf(Manifest.permission.WRITE_EXTERNAL_STORAGE)
}

private fun open(context: Context, uri: Uri) = try {
    context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "video/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    true
} catch (_: ActivityNotFoundException) {
    false
}

private fun share(context: Context, uris: Set<Uri>) {
    val send = Intent(Intent.ACTION_SEND_MULTIPLE)
        .setType("video/mp4")
        .putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, null))
}

private fun thumbnail(context: Context, uri: Uri): Bitmap? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
    context.contentResolver.loadThumbnail(uri, android.util.Size(384, 216), null)
} else {
    @Suppress("DEPRECATION")
    MediaStore.Video.Thumbnails.getThumbnail(context.contentResolver, ContentUris.parseId(uri), MediaStore.Video.Thumbnails.MINI_KIND, null)
}
