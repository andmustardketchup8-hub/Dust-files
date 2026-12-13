package com.dustfiles.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Background = Color(0xFF101318)
private val SurfaceOne = Color(0xFF191F27)
private val SurfaceTwo = Color(0xFF222B35)
private val Accent = Color(0xFFE7B64A)
private val TextMain = Color(0xFFF4F5F7)
private val TextMuted = Color(0xFF9BA6B2)
private val DividerColor = Color(0xFF2B3540)

class MainActivity : ComponentActivity() {
    private var selectedTreeUri by mutableStateOf<Uri?>(null)

    private val folderPicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            getSharedPreferences("dust_files", MODE_PRIVATE)
                .edit().putString("storage_tree_uri", uri.toString()).apply()
            selectedTreeUri = uri
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        selectedTreeUri = getSharedPreferences("dust_files", MODE_PRIVATE)
            .getString("storage_tree_uri", null)?.let(Uri::parse)

        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Accent,
                    onPrimary = Color(0xFF19150B),
                    background = Background,
                    onBackground = TextMain,
                    surface = SurfaceOne,
                    onSurface = TextMain,
                    secondary = Accent
                )
            ) {
                DustFilesScreen(
                    rootUri = selectedTreeUri,
                    onChooseFolder = { folderPicker.launch(null) },
                    onOpenFile = { file ->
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

private data class FileEntry(
    val file: DocumentFile,
    val parent: DocumentFile
)

private data class Category(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val folderNames: List<String> = emptyList()
)

private val categories = listOf(
    Category("Downloads", "Files saved from the web and apps", Icons.Default.Download, listOf("Download", "Downloads")),
    Category("Images", "Photos, pictures and screenshots", Icons.Default.Image, listOf("Pictures", "DCIM")),
    Category("Videos", "Video clips and movies", Icons.Default.Movie, listOf("Movies", "Videos")),
    Category("Audio", "Music, recordings and sounds", Icons.Default.MusicNote, listOf("Music", "Audio")),
    Category("Documents", "PDFs and office files", Icons.Default.Description, listOf("Documents")),
    Category("APK files", "Android app installation files", Icons.Default.Android)
)

@Composable
private fun DustFilesScreen(
    rootUri: Uri?,
    onChooseFolder: () -> Unit,
    onOpenFile: (DocumentFile) -> Unit
) {
    val context = LocalContext.current
    val root = remember(rootUri) { rootUri?.let { DocumentFile.fromTreeUri(context, it) } }
    val path = remember(rootUri) { mutableStateListOf<DocumentFile>() }
    var section by remember(rootUri) { mutableStateOf("Home") }
    var activeCategory by remember(rootUri) { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var sortNewestFirst by remember { mutableStateOf(false) }
    var pendingCategory by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(root) {
        path.clear()
        if (root != null) path.add(root)
        pendingCategory?.let {
            activeCategory = it
            section = it
            pendingCategory = null
        }
    }

    val currentFolder = path.lastOrNull()
    val isHome = section == "Home"

    fun goHome() {
        activeCategory = null
        section = "Home"
        path.clear()
        root?.let { path.add(it) }
        query = ""
    }

    fun openStorage() {
        if (root == null) {
            onChooseFolder()
        } else {
            activeCategory = null
            path.clear()
            path.add(root)
            section = "Internal storage"
            query = ""
        }
    }

    fun openCategory(category: Category) {
        if (root == null) {
            pendingCategory = category.title
            onChooseFolder()
        } else {
            activeCategory = category.title
            path.clear()
            path.add(root)
            section = category.title
            query = ""
        }
    }

    fun openEntry(entry: FileEntry) {
        if (entry.file.isDirectory) {
            if (path.lastOrNull()?.uri == entry.parent.uri) {
                path.add(entry.file)
            } else {
                path.clear()
                if (root != null) path.add(root)
                if (entry.parent.uri != root?.uri && entry.parent.uri != rootUri) path.add(entry.parent)
                path.add(entry.file)
            }
            activeCategory = null
            section = entry.file.name ?: "Folder"
            query = ""
        } else {
            onOpenFile(entry.file)
        }
    }

    BackHandler(enabled = !isHome) {
        if (activeCategory != null) {
            activeCategory = null
            path.clear()
            root?.let { path.add(it) }
            section = "Home"
            query = ""
        } else if (path.size > 1) {
            path.removeAt(path.lastIndex)
            section = if (path.size == 1) "Internal storage" else (path.last().name ?: "Folder")
            query = ""
        } else {
            goHome()
        }
    }

    val visibleEntries = remember(root, currentFolder, activeCategory, query, sortNewestFirst) {
        val entries = when {
            isHome && query.isNotBlank() && root != null -> findFilesRecursively(root, 4, 300)
            activeCategory == "Recent files" && root != null -> findFilesRecursively(root, 4, 300)
            activeCategory == "APK files" && root != null ->
                findFilesRecursively(root, 3, 250).filter { it.file.name.orEmpty().endsWith(".apk", true) }
            activeCategory != null && root != null -> {
                val category = categories.firstOrNull { it.title == activeCategory }
                val sourceFolders = category?.folderNames.orEmpty()
                    .mapNotNull { findChild(root, it) }
                    .filter { it.isDirectory }
                sourceFolders.flatMap { folder -> safeList(folder).map { FileEntry(it, folder) } }
            }
            currentFolder != null -> safeList(currentFolder).map { FileEntry(it, currentFolder) }
            else -> emptyList()
        }

        val filtered = entries.filter { entry ->
            val nameMatches = entry.file.name.orEmpty().contains(query, ignoreCase = true)
            val categoryMatches = when (activeCategory) {
                "Images" -> entry.file.isDirectory || hasExtension(entry.file, setOf("jpg", "jpeg", "png", "gif", "webp", "heic", "bmp"))
                "Videos" -> entry.file.isDirectory || hasExtension(entry.file, setOf("mp4", "mkv", "mov", "webm", "avi", "3gp"))
                "Audio" -> entry.file.isDirectory || hasExtension(entry.file, setOf("mp3", "m4a", "wav", "ogg", "flac", "aac"))
                "Documents" -> entry.file.isDirectory || hasExtension(entry.file, setOf("pdf", "txt", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "rtf", "csv"))
                "APK files" -> hasExtension(entry.file, setOf("apk"))
                else -> true
            }
            nameMatches && categoryMatches
        }

        if (activeCategory == "APK files" || (activeCategory == "Recent files")) {
            filtered.sortedByDescending { it.file.lastModified() }
        } else if (sortNewestFirst) {
            filtered.sortedByDescending { it.file.lastModified() }
        } else {
            filtered.sortedWith(compareBy<FileEntry> { !it.file.isDirectory }.thenBy { it.file.name.orEmpty().lowercase(Locale.getDefault()) })
        }
    }

    val recentEntries = remember(root) {
        root?.let { findFilesRecursively(it, 2, 60).sortedByDescending { entry -> entry.file.lastModified() }.take(6) }
            ?: emptyList()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Background)
            .padding(horizontal = 18.dp)
    ) {
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!isHome) {
                IconButton(onClick = {
                    if (activeCategory != null) {
                        activeCategory = null
                        path.clear()
                        root?.let { path.add(it) }
                        section = "Home"
                    } else if (path.size > 1) {
                        path.removeAt(path.lastIndex)
                        section = if (path.size == 1) "Internal storage" else (path.last().name ?: "Folder")
                    } else goHome()
                    query = ""
                }) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = TextMain)
                }
            } else {
                Surface(shape = RoundedCornerShape(13.dp), color = Accent, modifier = Modifier.size(42.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Folder, contentDescription = null, tint = Color(0xFF211A0B), modifier = Modifier.size(25.dp))
                    }
                }
                Spacer(Modifier.width(11.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    if (isHome) "DUST FILES" else "BROWSE",
                    color = Accent,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    if (isHome) "Your files, organized." else section,
                    color = TextMain,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onChooseFolder) {
                Icon(Icons.Default.FolderOpen, contentDescription = "Choose storage", tint = Accent)
            }
        }

        Spacer(Modifier.height(14.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = RoundedCornerShape(15.dp),
            placeholder = { Text("Search files and folders", color = TextMuted) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = TextMuted) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }) {
                        Icon(Icons.Default.Close, contentDescription = "Clear search", tint = TextMuted)
                    }
                }
            },
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Accent,
                unfocusedBorderColor = DividerColor,
                focusedTextColor = TextMain,
                unfocusedTextColor = TextMain,
                cursorColor = Accent
            )
        )
        Spacer(Modifier.height(14.dp))

        if (isHome && query.isBlank()) {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(13.dp),
                contentPadding = PaddingValues(bottom = 12.dp)
            ) {
                item {
                    StorageCard(
                        connected = root != null,
                        storageName = root?.name ?: "No storage folder connected",
                        onClick = { openStorage() }
                    )
                }
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("QUICK ACCESS", color = TextMuted, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.weight(1f))
                        Text("6 locations", color = TextMuted, style = MaterialTheme.typography.labelSmall)
                    }
                }
                items(categories.chunked(2)) { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(11.dp), modifier = Modifier.fillMaxWidth()) {
                        pair.forEach { category ->
                            CategoryCard(category, Modifier.weight(1f)) { openCategory(category) }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("RECENT FILES", color = TextMuted, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = {
                            activeCategory = "Recent files"
                            section = "Recent files"
                            path.clear()
                            root?.let { path.add(it) }
                        }) { Text("See all", color = Accent) }
                    }
                }
                if (root == null) {
                    item { EmptyState("Connect your storage", "Choose your main Internal storage folder to see your downloads and other files.") }
                } else if (recentEntries.isEmpty()) {
                    item { EmptyState("Nothing here yet", "Files you open or download will appear here.") }
                } else {
                    items(recentEntries) { entry ->
                        FileListRow(entry.file, onClick = { onOpenFile(entry.file) })
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    when {
                        root == null -> "Connect storage to browse your files."
                        visibleEntries.isEmpty() -> "No matching files"
                        else -> "${visibleEntries.size} items"
                    },
                    color = TextMuted,
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { sortNewestFirst = !sortNewestFirst }) {
                    Icon(Icons.Default.Sort, contentDescription = null, tint = Accent, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(if (sortNewestFirst) "Newest" else "Name", color = Accent)
                }
            }
            if (root == null) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    EmptyState("Connect your storage", "Choose Internal shared storage so Dust Files can display your real Downloads folder.", onChooseFolder)
                }
            } else if (visibleEntries.isEmpty()) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    val message = when (activeCategory) {
                        "Downloads" -> "Your Download folder is empty, or it has a different name."
                        "APK files" -> "No APK installation files were found in the accessible folders."
                        else -> "There are no files here yet."
                    }
                    EmptyState("No files found", message)
                }
            } else {
                LazyColumn(modifier = Modifier.weight(1f), contentPadding = PaddingValues(bottom = 14.dp)) {
                    items(visibleEntries, key = { it.file.uri.toString() }) { entry ->
                        FileListRow(entry.file, onClick = { openEntry(entry) })
                    }
                }
            }
        }

        BottomBar(
            selected = when {
                section == "Home" -> "Home"
                section == "Recent files" -> "Recent"
                else -> "Storage"
            },
            onHome = { goHome() },
            onStorage = { openStorage() },
            onRecent = {
                if (root == null) onChooseFolder()
                else {
                    activeCategory = "Recent files"
                    section = "Recent files"
                    path.clear()
                    path.add(root)
                    query = ""
                }
            }
        )
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun StorageCard(connected: Boolean, storageName: String, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceTwo)
    ) {
        Row(Modifier.padding(17.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = RoundedCornerShape(14.dp), color = Accent.copy(alpha = 0.16f), modifier = Modifier.size(48.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Storage, contentDescription = null, tint = Accent, modifier = Modifier.size(26.dp))
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Internal storage", color = TextMain, fontWeight = FontWeight.SemiBold)
                Text(
                    if (connected) storageName else "Tap to connect your device folders",
                    color = TextMuted,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = Accent)
        }
    }
}

@Composable
private fun CategoryCard(category: Category, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = modifier.height(105.dp),
        shape = RoundedCornerShape(17.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceOne)
    ) {
        Column(Modifier.fillMaxSize().padding(13.dp), verticalArrangement = Arrangement.Center) {
            Surface(shape = CircleShape, color = Accent.copy(alpha = 0.13f), modifier = Modifier.size(34.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(category.icon, contentDescription = null, tint = Accent, modifier = Modifier.size(19.dp))
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(category.title, color = TextMain, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall)
            Text(category.subtitle, color = TextMuted, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun FileListRow(file: DocumentFile, onClick: () -> Unit) {
    val name = file.name ?: "Untitled"
    val isFolder = file.isDirectory
    val icon = when {
        isFolder -> Icons.Default.Folder
        name.endsWith(".apk", true) -> Icons.Default.Android
        name.endsWith(".pdf", true) -> Icons.Default.PictureAsPdf
        else -> Icons.Default.InsertDriveFile
    }
    val detail = if (isFolder) {
        "Folder"
    } else {
        val size = readableSize(file.length())
        val modified = file.lastModified().takeIf { it > 0L }?.let {
            SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(it))
        }
        listOfNotNull(size, modified).joinToString(" • ")
    }

    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = if (isFolder) Accent.copy(alpha = 0.13f) else SurfaceTwo,
            modifier = Modifier.size(43.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = if (isFolder) Accent else TextMuted, modifier = Modifier.size(22.dp))
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(name, color = TextMain, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, color = TextMuted, style = MaterialTheme.typography.labelSmall)
        }
        Icon(
            if (isFolder) Icons.Default.ChevronRight else Icons.Default.MoreHoriz,
            contentDescription = if (isFolder) "Open folder" else "Open file",
            tint = TextMuted
        )
    }
    HorizontalDivider(color = DividerColor.copy(alpha = 0.65f), thickness = 0.6.dp)
}

@Composable
private fun EmptyState(title: String, message: String, action: (() -> Unit)? = null) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(shape = CircleShape, color = SurfaceTwo, modifier = Modifier.size(62.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Default.FolderOpen, contentDescription = null, tint = Accent, modifier = Modifier.size(30.dp))
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(title, color = TextMain, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        Text(message, color = TextMuted, style = MaterialTheme.typography.bodySmall)
        if (action != null) {
            Spacer(Modifier.height(14.dp))
            Button(onClick = action, colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color(0xFF211A0B))) {
                Text("Choose storage", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun BottomBar(
    selected: String,
    onHome: () -> Unit,
    onStorage: () -> Unit,
    onRecent: () -> Unit
) {
    Surface(
        color = SurfaceOne,
        shape = RoundedCornerShape(17.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            BottomItem("Home", Icons.Default.Home, selected == "Home", onHome)
            BottomItem("Storage", Icons.Default.Storage, selected == "Storage", onStorage)
            BottomItem("Recent", Icons.Default.History, selected == "Recent", onRecent)
        }
    }
}

@Composable
private fun BottomItem(label: String, icon: ImageVector, selected: Boolean, onClick: () -> Unit) {
    Column(
        modifier = Modifier.width(90.dp).clickable(onClick = onClick).padding(vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, contentDescription = label, tint = if (selected) Accent else TextMuted)
        Spacer(Modifier.height(3.dp))
        Text(label, color = if (selected) Accent else TextMuted, style = MaterialTheme.typography.labelSmall, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
    }
}

private fun safeList(folder: DocumentFile): List<DocumentFile> =
    runCatching { folder.listFiles().toList() }.getOrDefault(emptyList())

private fun findChild(parent: DocumentFile, name: String): DocumentFile? =
    safeList(parent).firstOrNull { it.name.equals(name, ignoreCase = true) }

private fun hasExtension(file: DocumentFile, extensions: Set<String>): Boolean =
    file.name.orEmpty().substringAfterLast('.', "").lowercase(Locale.getDefault()) in extensions

private fun findFilesRecursively(
    folder: DocumentFile,
    maxDepth: Int,
    limit: Int
): List<FileEntry> {
    val results = mutableListOf<FileEntry>()
    fun visit(current: DocumentFile, depth: Int) {
        if (results.size >= limit) return
        safeList(current).forEach { child ->
            if (results.size >= limit) return
            if (child.isDirectory && depth < maxDepth) {
                visit(child, depth + 1)
            } else if (child.isFile) {
                results.add(FileEntry(child, current))
            }
        }
    }
    visit(folder, 0)
    return results
}

private fun readableSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024L * 1024L -> String.format(Locale.getDefault(), "%.0f KB", bytes / 1024.0)
    bytes < 1024L * 1024L * 1024L -> String.format(Locale.getDefault(), "%.1f MB", bytes / (1024.0 * 1024.0))
    else -> String.format(Locale.getDefault(), "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
}
