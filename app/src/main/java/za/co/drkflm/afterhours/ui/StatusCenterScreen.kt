package za.co.aftrhrs.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.viewinterop.AndroidView
import android.widget.VideoView
import androidx.compose.runtime.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import android.net.Uri
import java.io.File
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.network.httpHeaders
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.ktor.http.HttpMethod
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*
import za.co.aftrhrs.data.ApiClient
import za.co.aftrhrs.data.obj

private data class StatusRow(val id: String, val owner: String, val text: String, val expires: String, val views: Int, val mine: Boolean, val mediaUrl: String? = null)
private val statusReactions = listOf("👍", "❤️", "🔥", "🤮", "👎")

@Composable
internal fun StatusCenterScreen(initialOwnerId: String? = null, onClose: () -> Unit, viewerOnly: Boolean = false) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var mine by remember { mutableStateOf(listOf<StatusRow>()) }
    var others by remember { mutableStateOf(listOf<StatusRow>()) }
    var text by remember { mutableStateOf("") }
    var liked by remember { mutableStateOf(true) }
    var matches by remember { mutableStateOf(true) }
    var chats by remember { mutableStateOf(true) }
    var selected by remember { mutableStateOf<StatusRow?>(null) }
    var viewerStatuses by remember { mutableStateOf(emptyList<StatusRow>()) }
    var viewerIndex by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    suspend fun load() {
        val response = ApiClient.statusRequest("").jsonObject
        mine = response["mine"]?.jsonArray.orEmpty().mapNotNull { e ->
            val o = e.jsonObject
            StatusRow(o["id"]?.jsonPrimitive?.content ?: return@mapNotNull null, "", o["text"]?.jsonPrimitive?.contentOrNull ?: "", o["expiresAt"]?.jsonPrimitive?.contentOrNull ?: "", o["viewCount"]?.jsonPrimitive?.intOrNull ?: 0, true, o["mediaUrl"]?.jsonPrimitive?.contentOrNull)
        }
        others = response["others"]?.jsonArray.orEmpty().mapNotNull { e ->
            val o = e.jsonObject
            StatusRow(o["id"]?.jsonPrimitive?.content ?: return@mapNotNull null, o["userId"]?.jsonPrimitive?.contentOrNull ?: "", o["text"]?.jsonPrimitive?.contentOrNull ?: "", o["expiresAt"]?.jsonPrimitive?.contentOrNull ?: "", 0, false, o["mediaUrl"]?.jsonPrimitive?.contentOrNull)
        }
        if (!viewerOnly) {
            val privacy = ApiClient.statusRequest("privacy").jsonObject
            liked = privacy["liked"]?.jsonPrimitive?.booleanOrNull ?: true
            matches = privacy["matches"]?.jsonPrimitive?.booleanOrNull ?: true
            chats = privacy["conversations"]?.jsonPrimitive?.booleanOrNull ?: true
        }
    }
    val mediaPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) scope.launch {
            runCatching {
                val mime = context.contentResolver.getType(uri).orEmpty()
                val ext = if (mime.startsWith("video/")) "mp4" else "jpg"
                val temp = File.createTempFile("aftrhrs-status-", ".$ext", context.cacheDir)
                context.contentResolver.openInputStream(uri)?.use { input -> temp.outputStream().use { output -> input.copyTo(output) } } ?: error("Unable to read selected media")
                ApiClient.uploadStatus(temp, text.trim())
                text = ""; load(); temp.delete()
            }.onFailure { error = it.message }
        }
    }
    LaunchedEffect(initialOwnerId) {
        runCatching {
            load()
            if (initialOwnerId != null) {
                viewerStatuses = others.filter { it.owner == initialOwnerId }
                viewerIndex = 0
                selected = viewerStatuses.firstOrNull()
                if (viewerOnly && selected == null) error = "This status is no longer available."
                viewerStatuses.firstOrNull()?.let { ApiClient.statusRequest("${it.id}/view", HttpMethod.Post, buildJsonObject {}) }
            }
        }.onFailure {
            if (it is CancellationException) throw it
            error = it.message ?: "Could not load status."
        }
    }

    if (!viewerOnly) Column(Modifier.fillMaxSize().background(Color(0xFF17131D)).padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Statuses", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = Color.White)
            IconButton(onClick = onClose) { Icon(Icons.Default.Close, "Close statuses", tint = Color.White) }
        }
        Text("Statuses disappear after 24 hours.", color = Color(0xFFBFAFC5))
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(text, { text = it.take(500) }, label = { Text("Write a status") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.align(Alignment.End)) { OutlinedButton(onClick = { mediaPicker.launch("image/*") }) { Text("Image") }; OutlinedButton(onClick = { mediaPicker.launch("video/*") }) { Text("Video") } }
        Button(enabled = text.isNotBlank() && !busy, onClick = {
            busy = true
            scope.launch {
                runCatching { ApiClient.statusRequest("", HttpMethod.Post, obj("kind" to "TEXT", "text" to text.trim())); text = ""; load() }
                    .onFailure { error = it.message }
                busy = false
            }
        }, modifier = Modifier.align(Alignment.End)) { Text(if (busy) "Posting…" else "Add status") }

        Text("Who can see your statuses", style = MaterialTheme.typography.titleMedium, color = Color.White, modifier = Modifier.padding(top = 12.dp))
        listOf("People I’ve liked" to liked, "Matches" to matches, "Active conversations" to chats).forEachIndexed { index, pair ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(pair.second, onCheckedChange = { value ->
                    when (index) { 0 -> liked = value; 1 -> matches = value; else -> chats = value }
                    scope.launch { runCatching { ApiClient.statusRequest("privacy", HttpMethod.Put, obj("liked" to liked, "matches" to matches, "conversations" to chats)) }.onFailure { error = it.message } }
                })
                Text(pair.first, color = Color.White)
            }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (mine.isNotEmpty()) item { Text("Your statuses", color = Color.White, style = MaterialTheme.typography.titleMedium) }
            items(mine, key = { it.id }) { status ->
                StatusCard(status, onClick = { viewerStatuses = mine; viewerIndex = mine.indexOf(status); selected = status }, onDelete = {
                    scope.launch { runCatching { ApiClient.statusRequest("${status.id}/status", HttpMethod.Delete); load() }.onFailure { error = it.message } }
                })
            }
            if (others.isNotEmpty()) item { Text("Recent statuses", color = Color.White, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp)) }
            items(others, key = { it.id }) { status -> StatusCard(status, onClick = {
                viewerStatuses = others.filter { it.owner == status.owner }
                viewerIndex = viewerStatuses.indexOf(status)
                selected = status
                scope.launch { runCatching { ApiClient.statusRequest("${status.id}/view", HttpMethod.Post, buildJsonObject {}) } }
            }, onDelete = null) }
        }
    }
    val closeViewer: () -> Unit = { if (viewerOnly) onClose() else selected = null }
    if (viewerOnly && selected == null) {
        AlertDialog(
            onDismissRequest = onClose,
            title = { Text("Status") },
            text = { Text(error ?: "Loading status…") },
            confirmButton = { TextButton(onClick = onClose) { Text("Close") } },
        )
    }
    selected?.let { status ->
        Dialog(onDismissRequest = closeViewer, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                if (status.mediaUrl?.let { it.endsWith(".mp4", true) || it.endsWith(".mov", true) || it.endsWith(".webm", true) } == true) {
                    key(status.id) {
                        AndroidView(factory = { context ->
                            VideoView(context).apply {
                                val headers = buildMap {
                                    za.co.aftrhrs.data.Network.cookieHeader().takeIf { it.isNotBlank() }?.let { put("Cookie", it) }
                                    put("X-AFTRHRS-Client", "AFTRHRS-Native-Android/1.0")
                                }
                                setVideoURI(Uri.parse(ApiClient.mediaUrl(status.mediaUrl)), headers)
                                setOnPreparedListener { player -> player.isLooping = true; start() }
                            }
                        }, modifier = Modifier.fillMaxWidth().fillMaxHeight(0.78f).align(Alignment.Center))
                    }
                } else {
                    status.mediaUrl?.let { media ->
                        AsyncImage(model = ImageRequest.Builder(LocalContext.current).data(ApiClient.mediaUrl(media)).httpHeaders(ApiClient.imageHeaders()).build(), contentDescription = "Status media", modifier = Modifier.fillMaxWidth().fillMaxHeight(0.78f).align(Alignment.Center))
                    }
                }
                Box(Modifier.fillMaxSize().padding(bottom = 132.dp).clickable {
                    val next = viewerIndex + 1
                    if (next >= viewerStatuses.size) closeViewer() else {
                        viewerIndex = next
                        selected = viewerStatuses[next]
                        if (!viewerStatuses[next].mine) scope.launch {
                            runCatching { ApiClient.statusRequest("${viewerStatuses[next].id}/view", HttpMethod.Post, buildJsonObject {}) }
                        }
                    }
                })
                IconButton(onClick = closeViewer, modifier = Modifier.align(Alignment.TopEnd).padding(12.dp)) {
                    Icon(Icons.Default.Close, "Close status", tint = Color.White)
                }
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0xCC17131D)).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(status.text.ifBlank { " " }, color = Color.White, style = MaterialTheme.typography.titleMedium)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        statusReactions.forEach { emoji ->
                            Text(emoji, color = Color.White, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.clickable {
                                scope.launch { runCatching { ApiClient.statusRequest("${status.id}/reaction", HttpMethod.Post, obj("emoji" to emoji)) } }
                            }.padding(6.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable private fun StatusCard(status: StatusRow, onClick: () -> Unit, onDelete: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().background(Color(0xFF302633), MaterialTheme.shapes.medium).clickable(onClick = onClick).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).background(Color(0xFF9E39FF), CircleShape), contentAlignment = Alignment.Center) { Text("S", color = Color.White, fontWeight = FontWeight.Bold) }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(status.text.ifBlank { "Media status" }, color = Color.White, maxLines = 2)
            if (status.mine) Text("${status.views} views", color = Color(0xFFBFAFC5), style = MaterialTheme.typography.labelSmall)
        }
        onDelete?.let { IconButton(onClick = it) { Icon(Icons.Default.Delete, "Delete status", tint = Color.White) } }
    }
}
