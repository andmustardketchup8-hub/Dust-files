package com.dustfiles.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile

private val Ink = Color(0xFF171717)
private val Panel = Color(0xFF242424)
private val Gold = Color(0xFFE8B84B)
private val Muted = Color(0xFFAAA59A)

class MainActivity : ComponentActivity() {
    private var treeUri by mutableStateOf<Uri?>(null)
    private val folderPicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            treeUri = uri
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Gold, background = Ink, surface = Panel)) {
                DustFilesScreen(
                    root = treeUri,
                    onChooseFolder = { folderPicker.launch(null) },
                    onOpen = { file ->
                        val intent = Intent(Intent.ACTION_VIEW).apply {
                            setDataAndType(file.uri, file.type ?: "*/*")
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        runCatching { startActivity(intent) }
                    }
                )
            }
        }
    }
}

data class FileRow(val name: String, val detail: String, val icon: ImageVector, val uri: Uri? = null, val type: String? = null, val folder: Boolean = false)

@Composable
private fun DustFilesScreen(root: Uri?, onChooseFolder: () -> Unit, onOpen: (FileRow) -> Unit) {
    var section by remember { mutableStateOf("Home") }
    var query by remember { mutableStateOf("") }
    val categories = listOf(
        Triple("Images", Icons.Default.Image, "Photos and screenshots"),
        Triple("Audio", Icons.Default.MusicNote, "Music and sound files"),
        Triple("Videos", Icons.Default.Movie, "Video files"),
        Triple("Documents", Icons.Default.Description, "PDFs and documents"),
        Triple("Downloads", Icons.Default.Download, "Downloaded files"),
        Triple("Apps", Icons.Default.Android, "APK files and app info")
    )
    val rows = remember(root, section) {
        val doc = root?.let { DocumentFile.fromTreeUri(AppContextHolder.context!!, it) }
        doc?.listFiles()?.map {
            FileRow(it.name ?: "Unnamed", if (it.isDirectory) "Folder" else readableSize(it.length()), if (it.isDirectory) Icons.Default.Folder else Icons.Default.InsertDriveFile, it.uri, it.type, it.isDirectory)
        } ?: emptyList()
    }
    Column(Modifier.fillMaxSize().background(Ink).padding(horizontal = 22.dp, vertical = 18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Column {
                Text("DUST FILES", color = Gold, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Text(section, color = Color.White, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
            }
            IconButton(onClick = onChooseFolder) { Icon(Icons.Default.FolderOpen, "Choose storage folder", tint = Gold) }
        }
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(), placeholder = { Text("Search files and folders", color = Muted) }, leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true, shape = RoundedCornerShape(14.dp))
        Spacer(Modifier.height(16.dp))
        if (section == "Home") {
            Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth().clickable { onChooseFolder() }) {
                Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.FolderSpecial, null, tint = Gold, modifier = Modifier.size(34.dp))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Internal storage", color = Color.White, fontWeight = FontWeight.SemiBold)
                        Text(if (root == null) "Choose a folder to start browsing" else "Storage folder connected", color = Muted, style = MaterialTheme.typography.bodySmall)
                    }
                    Icon(Icons.Default.ChevronRight, null, tint = Muted)
                }
            }
            Spacer(Modifier.height(18.dp))
            Text("CATEGORIES", color = Muted, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            categories.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { (name, icon, desc) ->
                        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f).padding(bottom = 10.dp).clickable { section = name }) {
                            Column(Modifier.padding(15.dp)) {
                                Icon(icon, null, tint = Gold, modifier = Modifier.size(25.dp))
                                Spacer(Modifier.height(10.dp))
                                Text(name, color = Color.White, fontWeight = FontWeight.SemiBold)
                                Text(desc, color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                            }
                        }
                    }
                }
            }
            Text("BROWSE", color = Muted, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            listOf("Internal Storage" to Icons.Default.Storage, "Recent Files" to Icons.Default.History).forEach { (name, icon) ->
                NavRow(name, icon) { if (name == "Internal Storage") onChooseFolder() else section = name }
            }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(if (root == null) "Choose a folder to view files." else "Showing accessible items", color = Muted)
                TextButton(onClick = onChooseFolder) { Text("Change folder", color = Gold) }
            }
            LazyColumn {
                items(rows.filter { it.name.contains(query, true) }) { row ->
                    NavRow(row.name, row.icon, row.detail) { if (row.folder) section = row.name else onOpen(row) }
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(16.dp)).padding(8.dp), horizontalArrangement = Arrangement.SpaceAround) {
            listOf("Home" to Icons.Default.Home, "Storage" to Icons.Default.Storage, "Recent" to Icons.Default.History).forEach { (name, icon) ->
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { section = if (name == "Storage") "Internal Storage" else if (name == "Recent") "Recent Files" else "Home" }.padding(8.dp)) {
                    Icon(icon, null, tint = if ((section == "Home" && name == "Home") || (section.contains("Storage") && name == "Storage") || (section.contains("Recent") && name == "Recent")) Gold else Muted)
                    Text(name, color = Muted, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun NavRow(name: String, icon: ImageVector, detail: String = "", onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = Gold, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(name, color = Color.White, fontWeight = FontWeight.Medium)
            if (detail.isNotEmpty()) Text(detail, color = Muted, style = MaterialTheme.typography.labelSmall)
        }
        Icon(Icons.Default.ChevronRight, null, tint = Muted)
    }
}

private fun readableSize(bytes: Long): String = if (bytes < 1024) "$bytes B" else if (bytes < 1024*1024) "${bytes/1024} KB" else "${bytes/(1024*1024)} MB"

private object AppContextHolder { var context: android.content.Context? = null }
