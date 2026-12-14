package com.dustfiles.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.provider.Settings
import android.webkit.MimeTypeMap
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private var darkOrangeTheme by mutableStateOf(false)
private val Brand: Color get() = if (darkOrangeTheme) Color(0xFFFF8A24) else Color(0xFF73517F)
private val BrandDeep: Color get() = if (darkOrangeTheme) Color(0xFFE86F12) else Color(0xFF4C365F)
private val RoseAccent: Color get() = if (darkOrangeTheme) Color(0xFFFFB45C) else Color(0xFFD98AA8)
private val Page: Color get() = if (darkOrangeTheme) Color(0xFF111111) else Color(0xFFF8F5F8)
private val Ink: Color get() = if (darkOrangeTheme) Color(0xFFF5F1EB) else Color(0xFF322B38)
private val Muted: Color get() = if (darkOrangeTheme) Color(0xFFB8AEA3) else Color(0xFF827988)
private val Line: Color get() = if (darkOrangeTheme) Color(0xFF38322D) else Color(0xFFE9E3EC)
private val Orange: Color get() = if (darkOrangeTheme) Color(0xFFFF8A24) else Color(0xFFD87558)
private val Indigo = Color(0xFF8065AA)
private val Blue = Color(0xFF3B8FA1)
private val Green = Color(0xFF849F6A)
private val Slate = Color(0xFF777481)
private val Panel: Color get() = if (darkOrangeTheme) Color(0xFF1D1B19) else Color.White
private val SoftPanel: Color get() = if (darkOrangeTheme) Color(0xFF29241F) else Color(0xFFF8F5F8)

class MainActivity : ComponentActivity() {
    private var hasStorageAccess by mutableStateOf(false)
    private var selectedTreeUri by mutableStateOf<Uri?>(null)
    private var pendingApkUri by mutableStateOf<Uri?>(null)
    private var showInstallPermissionDialog by mutableStateOf(false)
    private var installSettingsOpened = false
    private var readyForResumeCheck = false

    private val treePicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            selectedTreeUri = uri
            getSharedPreferences("dust_files", MODE_PRIVATE)
                .edit()
                .putString("storage_tree_uri", uri.toString())
                .putBoolean("permission_setup_completed", true)
                .apply()
            hasStorageAccess = true
        }
    }

    private val legacyPermission = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val granted = result[Manifest.permission.READ_EXTERNAL_STORAGE] == true ||
            checkLegacyStoragePermission()
        if (granted) {
            getSharedPreferences("dust_files", MODE_PRIVATE)
                .edit().putBoolean("permission_setup_completed", true).apply()
        }
        hasStorageAccess = granted
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        selectedTreeUri = getSharedPreferences("dust_files", MODE_PRIVATE)
            .getString("storage_tree_uri", null)?.let(Uri::parse)
        hasStorageAccess = checkStorageAccess() || selectedTreeUri != null
        readyForResumeCheck = true

        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = BrandDeep,
                    onPrimary = Color.White,
                    background = Page,
                    onBackground = Ink,
                    surface = Panel,
                    onSurface = Ink,
                    secondary = Blue
                )
            ) {
                LaunchedEffect(hasStorageAccess) {
                    if (
                        hasStorageAccess &&
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                        !packageManager.canRequestPackageInstalls()
                    ) {
                        val prefs = getSharedPreferences("dust_files", MODE_PRIVATE)
                        if (!prefs.getBoolean("install_permission_prompted", false)) {
                            prefs.edit().putBoolean("install_permission_prompted", true).apply()
                            showInstallPermissionDialog = true
                        }
                    }
                }

                if (hasStorageAccess) {
                    DustFilesScreen(
                        rootUri = selectedTreeUri,
                        fullAccess = hasFullStoragePermission(),
                        onChooseFolder = { treePicker.launch(null) },
                        onOpenFile = { entry -> openEntry(entry) }
                    )
                } else {
                    PermissionScreen(
                        onAllow = { requestStorageAccess() },
                        onChooseFolder = { treePicker.launch(null) }
                    )
                }

                if (showInstallPermissionDialog) {
                    AlertDialog(
                        onDismissRequest = {
                            showInstallPermissionDialog = false
                            pendingApkUri = null
                        },
                        title = { Text("Allow APK installs") },
                        text = {
                            Text("Android needs you to allow Dust Files to start app installations. You will approve this in Android settings, and Android will still ask before installing each app.")
                        },
                        confirmButton = {
                            Button(onClick = { openInstallSourceSettings() }) {
                                Text("Continue")
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = {
                                showInstallPermissionDialog = false
                                pendingApkUri = null
                            }) {
                                Text("Not now")
                            }
                        }
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (readyForResumeCheck) {
            hasStorageAccess = checkStorageAccess() || selectedTreeUri != null
        }
        if (installSettingsOpened) {
            installSettingsOpened = false
            val uri = pendingApkUri
            pendingApkUri = null
            if (uri != null) {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || packageManager.canRequestPackageInstalls()) {
                    launchApkInstaller(uri)
                } else {
                    android.widget.Toast.makeText(
                        this,
                        "Install permission was not enabled. The APK was not installed.",
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private fun checkLegacyStoragePermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) ==
            PackageManager.PERMISSION_GRANTED

    private fun hasFullStoragePermission(): Boolean {
        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> Environment.isExternalStorageManager()
            Build.VERSION.SDK_INT == Build.VERSION_CODES.Q -> false
            else -> checkLegacyStoragePermission()
        }
    }

    private fun checkStorageAccess(): Boolean {
        val explicitlySelectedFolder = getSharedPreferences("dust_files", MODE_PRIVATE)
            .getBoolean("permission_setup_completed", false) && selectedTreeUri != null
        return hasFullStoragePermission() || explicitlySelectedFolder
    }

    private fun requestStorageAccess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val appSettings = Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:$packageName")
            )
            runCatching { startActivity(appSettings) }.onFailure {
                startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        } else if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q) {
            treePicker.launch(null)
        } else {
            val permissions = if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
                arrayOf(
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                )
            } else {
                arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
            legacyPermission.launch(permissions)
        }
    }

    private fun openEntry(entry: BrowserEntry) {
        val uri = when {
            entry.document != null -> entry.document.uri
            entry.file != null -> runCatching {
                FileProvider.getUriForFile(this, "$packageName.fileprovider", entry.file)
            }.getOrNull()
            else -> null
        } ?: return

        val extension = entry.name.substringAfterLast('.', "").lowercase(Locale.getDefault())
        if (extension == "apk") {
            pendingApkUri = uri
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !packageManager.canRequestPackageInstalls()) {
                showInstallPermissionDialog = true
            } else {
                pendingApkUri = null
                launchApkInstaller(uri)
            }
            return
        }

        val mime = entry.document?.type
            ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)
            ?: "*/*"

        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { startActivity(intent) }.onFailure {
            android.widget.Toast.makeText(this, "No app found to open this file.", android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    private fun openInstallSourceSettings() {
        showInstallPermissionDialog = false
        installSettingsOpened = true
        val settingsIntent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:$packageName")
        )
        runCatching { startActivity(settingsIntent) }.onFailure {
            installSettingsOpened = false
            showInstallPermissionDialog = true
        }
    }

    private fun launchApkInstaller(uri: Uri) {
        val installIntent = Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            putExtra(Intent.EXTRA_RETURN_RESULT, true)
        }
        runCatching {
            startActivity(installIntent)
        }.onFailure {
            val fallback = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            runCatching { startActivity(fallback) }.onFailure {
                android.widget.Toast.makeText(
                    this,
                    "Android could not open this APK file.",
                    android.widget.Toast.LENGTH_LONG
                ).show()
            }
        }
    }
}

@Composable
private fun PermissionScreen(onAllow: () -> Unit, onChooseFolder: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().background(Page).padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(shape = RoundedCornerShape(24.dp), color = Brand, modifier = Modifier.size(82.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Folder, contentDescription = null, tint = Color.White, modifier = Modifier.size(45.dp))
            }
        }
        Spacer(Modifier.height(24.dp))
        Text("Allow file access", color = Ink, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        Text(
            "Dust Files needs your permission before opening the file manager.",
            color = Muted,
            style = MaterialTheme.typography.bodyLarge
        )
        Spacer(Modifier.height(24.dp))
        Card(
            colors = CardDefaults.cardColors(containerColor = Color.White),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
                PermissionDetail(Icons.Default.FolderOpen, "Browse folders and downloads")
                PermissionDetail(Icons.Default.Image, "View photos, videos and audio")
                PermissionDetail(Icons.Default.DriveFileMove, "Organize files you choose")
            }
        }
        Spacer(Modifier.height(22.dp))
        Button(
            onClick = onAllow,
            modifier = Modifier.fillMaxWidth().height(54.dp),
            shape = RoundedCornerShape(15.dp),
            colors = ButtonDefaults.buttonColors(containerColor = BrandDeep)
        ) {
            Text("Allow access", fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(10.dp))
        OutlinedButton(
            onClick = onChooseFolder,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(15.dp)
        ) {
            Text("Choose a folder instead", color = BrandDeep)
        }
        Spacer(Modifier.height(16.dp))
        Text(
            "Android may open a system settings page for the file-access permission. Dust Files cannot access private data inside other apps.",
            color = Muted,
            style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
private fun PermissionDetail(icon: ImageVector, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = BrandDeep, modifier = Modifier.size(23.dp))
        Spacer(Modifier.width(13.dp))
        Text(label, color = Ink, style = MaterialTheme.typography.bodyMedium)
    }
}

private data class BrowserEntry(
    val name: String,
    val isDirectory: Boolean,
    val size: Long,
    val modified: Long,
    val mime: String?,
    val file: File? = null,
    val document: DocumentFile? = null
)

private data class StorageStats(
    val used: Long = 0L,
    val total: Long = 0L,
    val images: Long = 0L,
    val audio: Long = 0L,
    val videos: Long = 0L
) {
    val percent: Int
        get() = if (total <= 0L) 0 else ((used.toDouble() / total.toDouble()) * 100.0).toInt().coerceIn(0, 100)
}

private data class AppItem(val name: String, val packageName: String)

private val imageExtensions = setOf("jpg", "jpeg", "png", "gif", "webp", "heic", "bmp")
private val audioExtensions = setOf("mp3", "m4a", "wav", "ogg", "flac", "aac", "opus")
private val videoExtensions = setOf("mp4", "mkv", "mov", "webm", "avi", "3gp", "m4v")

private fun extensionOf(name: String): String = name.substringAfterLast('.', "").lowercase(Locale.getDefault())
 
private fun scanFileEntries(root: File, extensions: Set<String>, maxItems: Int = 6000): List<BrowserEntry> {
    val results = mutableListOf<BrowserEntry>()
    val pending = ArrayDeque<File>()
    pending.add(root)
    var visited = 0
    while (pending.isNotEmpty() && visited < maxItems) {
        val dir = pending.removeLast()
        val children = runCatching { dir.listFiles()?.toList() ?: emptyList() }.getOrDefault(emptyList())
        for (child in children) {
            if (visited++ >= maxItems) break
            if (child.isDirectory) {
                if (!child.name.startsWith(".")) pending.add(child)
            } else if (extensionOf(child.name) in extensions) {
                results.add(entryFrom(child))
            }
        }
    }
    return results
}

private fun scanDocumentEntries(root: DocumentFile, extensions: Set<String>, maxItems: Int = 2500): List<BrowserEntry> {
    val results = mutableListOf<BrowserEntry>()
    val pending = ArrayDeque<DocumentFile>()
    pending.add(root)
    var visited = 0
    while (pending.isNotEmpty() && visited < maxItems) {
        val dir = pending.removeLast()
        val children = runCatching { dir.listFiles().toList() }.getOrDefault(emptyList())
        for (child in children) {
            if (visited++ >= maxItems) break
            if (child.isDirectory) {
                pending.add(child)
            } else if (extensionOf(child.name ?: "") in extensions) {
                results.add(entryFrom(child))
            }
        }
    }
    return results
}


private fun entryFrom(file: File): BrowserEntry = BrowserEntry(
    name = file.name,
    isDirectory = file.isDirectory,
    size = if (file.isFile) file.length() else 0L,
    modified = file.lastModified(),
    mime = null,
    file = file
)

private fun entryFrom(document: DocumentFile): BrowserEntry = BrowserEntry(
    name = document.name ?: "Untitled",
    isDirectory = document.isDirectory,
    size = if (document.isFile) document.length() else 0L,
    modified = document.lastModified(),
    mime = document.type,
    document = document
)

private fun sortedEntries(fileDirectory: File?, documentDirectory: DocumentFile?): List<BrowserEntry> {
    val result = when {
        fileDirectory != null -> fileDirectory.listFiles()?.map(::entryFrom) ?: emptyList()
        documentDirectory != null -> runCatching {
            documentDirectory.listFiles().map(::entryFrom)
        }.getOrDefault(emptyList())
        else -> emptyList()
    }
    return result.sortedWith(
        compareBy<BrowserEntry> { !it.isDirectory }
            .thenBy { it.name.lowercase(Locale.getDefault()) }
    )
}

private fun childDirectory(rootFile: File?, rootDoc: DocumentFile?, names: List<String>): Pair<File?, DocumentFile?> {
    if (rootFile != null) {
        val found = names.map { File(rootFile, it) }.firstOrNull { it.exists() && it.isDirectory }
        if (found != null) return found to null
    }
    if (rootDoc != null) {
        val found = runCatching {
            rootDoc.listFiles().firstOrNull { it.isDirectory && names.any { n -> it.name.equals(n, true) } }
        }.getOrNull()
        if (found != null) return null to found
    }
    return null to null
}

private suspend fun collectStats(): StorageStats = withContext(Dispatchers.IO) {
    val root = Environment.getExternalStorageDirectory()
    runCatching {
        val stat = StatFs(root.absolutePath)
        val total = stat.totalBytes
        val available = stat.availableBytes

        // Read the storage tree once and total all media types together.
        // This replaces three separate recursive scans during startup.
        var images = 0L
        var audio = 0L
        var videos = 0L
        val pending = ArrayDeque<File>()
        pending.add(root)
        var visited = 0
        val maxItems = 8000

        while (pending.isNotEmpty() && visited < maxItems) {
            val directory = pending.removeLast()
            val children = runCatching { directory.listFiles() }.getOrNull() ?: continue
            for (child in children) {
                if (visited++ >= maxItems) break
                if (child.isDirectory) {
                    if (!child.name.startsWith(".")) pending.add(child)
                } else {
                    val size = child.length()
                    when (extensionOf(child.name)) {
                        in imageExtensions -> images += size
                        in audioExtensions -> audio += size
                        in videoExtensions -> videos += size
                    }
                }
            }
        }

        StorageStats(
            used = (total - available).coerceAtLeast(0L),
            total = total,
            images = images,
            audio = audio,
            videos = videos
        )
    }.getOrDefault(StorageStats())
}

private fun formatBytes(bytes: Long): String = when {
    bytes <= 0L -> "0 MB"
    bytes < 1024L * 1024L -> String.format(Locale.getDefault(), "%.0f KB", bytes / 1024.0)
    bytes < 1024L * 1024L * 1024L -> String.format(Locale.getDefault(), "%.1f MB", bytes / (1024.0 * 1024.0))
    else -> String.format(Locale.getDefault(), "%.1f GB", bytes / (1024.0 * 1024.0 * 1024.0))
}

private fun findSecondaryStorage(context: android.content.Context): File? {
    val candidates = context.getExternalFilesDirs(null).filterNotNull().drop(1)
    for (candidate in candidates) {
        var root: File? = candidate
        repeat(4) { root = root?.parentFile }
        if (root?.exists() == true && root?.isDirectory == true) return root
    }
    return null
}

private fun loadLauncherApps(context: android.content.Context): List<AppItem> {
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return runCatching {
        context.packageManager.queryIntentActivities(intent, 0)
            .mapNotNull { info ->
                val activityInfo = info.activityInfo ?: return@mapNotNull null
                AppItem(
                    name = info.loadLabel(context.packageManager)?.toString() ?: activityInfo.packageName,
                    packageName = activityInfo.packageName
                )
            }
            .distinctBy { it.packageName }
            .sortedBy { it.name.lowercase(Locale.getDefault()) }
    }.getOrDefault(emptyList())
}

@Composable
private fun DustFilesScreen(
    rootUri: Uri?,
    fullAccess: Boolean,
    onChooseFolder: () -> Unit,
    onOpenFile: (BrowserEntry) -> Unit
) {
    val context = LocalContext.current
    val rootFile = remember(fullAccess) {
        if (fullAccess) Environment.getExternalStorageDirectory() else null
    }
    val rootDocument = remember(rootUri, fullAccess) {
        if (!fullAccess && rootUri != null) DocumentFile.fromTreeUri(context, rootUri) else null
    }

    var selectedTab by remember { mutableStateOf("LOCAL") }
    var mode by remember { mutableStateOf("HOME") }
    var useDarkOrange by remember {
        mutableStateOf(context.getSharedPreferences("dust_files", android.content.Context.MODE_PRIVATE)
            .getBoolean("dark_orange_theme", false))
    }
    SideEffect { darkOrangeTheme = useDarkOrange }
    var title by remember { mutableStateOf("Internal storage") }
    var currentFile by remember { mutableStateOf<File?>(null) }
    var currentDocument by remember { mutableStateOf<DocumentFile?>(null) }
    var activeExtensions by remember { mutableStateOf<Set<String>?>(null) }
    var search by remember { mutableStateOf("") }
    var newestFirst by remember { mutableStateOf(false) }
    var selectionMode by remember { mutableStateOf(false) }
    val selectedKeys = remember { mutableStateListOf<String>() }
    fun entryKey(entry: BrowserEntry): String = entry.file?.absolutePath ?: entry.document?.uri?.toString() ?: entry.name
    fun toggleSelected(entry: BrowserEntry) {
        val key = entryKey(entry)
        if (selectedKeys.contains(key)) selectedKeys.remove(key) else selectedKeys.add(key)
        selectionMode = selectedKeys.isNotEmpty()
    }
    val fileStack = remember { mutableStateListOf<File>() }
    val documentStack = remember { mutableStateListOf<DocumentFile>() }
    var stats by remember { mutableStateOf(StorageStats()) }
    var statsLoading by remember { mutableStateOf(true) }
    var apps by remember { mutableStateOf<List<AppItem>>(emptyList()) }
    var appsLoading by remember { mutableStateOf(true) }
    var previewEntry by remember { mutableStateOf<BrowserEntry?>(null) }
    var pendingFileAction by remember { mutableStateOf("COPY") }
    var pendingActionEntries by remember { mutableStateOf<List<BrowserEntry>>(emptyList()) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var renameEntry by remember { mutableStateOf<BrowserEntry?>(null) }
    var renameText by remember { mutableStateOf("") }

    fun refreshCurrentFolder() {
        rawEntries = sortedEntries(currentFile, currentDocument)
    }

    fun deleteSelectedItems() {
        pendingActionEntries.forEach { entry ->
            runCatching {
                entry.file?.let { if (it.isDirectory) it.deleteRecursively() else it.delete() }
                entry.document?.delete()
            }
        }
        selectedKeys.clear()
        selectionMode = false
        refreshCurrentFolder()
    }

    fun shareSelectedItems(items: List<BrowserEntry>) {
        val uris = ArrayList<Uri>()
        items.filterNot { it.isDirectory }.forEach { entry ->
            val uri = entry.file?.let {
                runCatching { androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", it) }.getOrNull()
            } ?: entry.document?.uri
            if (uri != null) uris.add(uri)
        }
        if (uris.isEmpty()) return
        val intent = if (uris.size == 1) Intent(Intent.ACTION_SEND).apply {
            type = items.firstOrNull { !it.isDirectory }?.mime ?: "*/*"
            putExtra(Intent.EXTRA_STREAM, uris.first())
        } else Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "*/*"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        }
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        runCatching { context.startActivity(Intent.createChooser(intent, "Share files")) }
    }

    fun copyIntoDestination(items: List<BrowserEntry>, destinationUri: Uri, move: Boolean) {
        val destination = DocumentFile.fromTreeUri(context, destinationUri) ?: return
        var completed = 0
        items.forEach { entry ->
            val copied = runCatching { copyEntryIntoDocument(context, entry, destination) }.getOrDefault(false)
            if (copied) {
                completed++
                if (move) runCatching {
                    entry.file?.let { if (it.isDirectory) it.deleteRecursively() else it.delete() }
                    entry.document?.delete()
                }
            }
        }
        android.widget.Toast.makeText(context, "${if (move) "Moved" else "Copied"} $completed of ${items.size} item(s)", android.widget.Toast.LENGTH_LONG).show()
        selectedKeys.clear()
        selectionMode = false
        refreshCurrentFolder()
    }

    val destinationPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            copyIntoDestination(pendingActionEntries, uri, pendingFileAction == "MOVE")
        }
    }

    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) { loadLauncherApps(context) }
        appsLoading = false
    }

    LaunchedEffect(fullAccess) {
        if (fullAccess) {
            statsLoading = true
            stats = collectStats()
            statsLoading = false
        } else {
            statsLoading = false
        }
    }

    fun openRoot() {
        mode = "BROWSE"
        title = "Main storage"
        activeExtensions = null
        search = ""
        fileStack.clear()
        documentStack.clear()
        currentFile = rootFile
        currentDocument = rootDocument
        if (rootFile != null) fileStack.add(rootFile)
        if (rootDocument != null) documentStack.add(rootDocument)
    }

    fun openDownloads() {
        val (fileDirectory, docDirectory) = childDirectory(rootFile, rootDocument, listOf("Download", "Downloads"))
        if (fileDirectory != null || docDirectory != null) {
            mode = "BROWSE"
            title = "Downloads"
            activeExtensions = null
            search = ""
            fileStack.clear()
            documentStack.clear()
            if (rootFile != null) fileStack.add(rootFile)
            if (rootDocument != null) documentStack.add(rootDocument)
            if (fileDirectory != null) fileStack.add(fileDirectory)
            if (docDirectory != null) documentStack.add(docDirectory)
            currentFile = fileDirectory
            currentDocument = docDirectory
        } else {
            openRoot()
            title = "Downloads"
            activeExtensions = emptySet()
        }
    }

    fun openFilter(filter: Set<String>, label: String) {
        openRoot()
        title = label
        activeExtensions = filter
    }

    fun goBack() {
        if (selectionMode) {
            selectedKeys.clear()
            selectionMode = false
            return
        }
        if (mode == "IMAGE") {
            mode = "BROWSE"
            return
        }
        // Downloads is a shortcut opened from the home page. Once its own folder
        // is reached, Back should return home rather than expose the storage root.
        if (mode == "BROWSE" && title == "Downloads" &&
            (fileStack.size <= 2 || documentStack.size <= 2)) {
            mode = "HOME"
            title = "Internal storage"
            search = ""
            activeExtensions = null
            fileStack.clear()
            documentStack.clear()
            return
        }
        if (mode == "BROWSE" && activeExtensions != null) {
            mode = "HOME"
            title = "Internal storage"
            search = ""
            activeExtensions = null
            fileStack.clear()
            documentStack.clear()
            return
        }
        if (mode == "BROWSE" && fileStack.size > 1) {
            fileStack.removeAt(fileStack.lastIndex)
            currentFile = fileStack.lastOrNull()
            title = if (fileStack.size <= 1) "Main storage" else (currentFile?.name ?: "Main storage")
        } else if (mode == "BROWSE" && documentStack.size > 1) {
            documentStack.removeAt(documentStack.lastIndex)
            currentDocument = documentStack.lastOrNull()
            title = if (documentStack.size <= 1) "Main storage" else (currentDocument?.name ?: "Main storage")
        } else {
            mode = "HOME"
            title = "Internal storage"
            search = ""
        }
    }

    BackHandler(enabled = mode != "HOME" || selectedTab != "LOCAL") {
        if (mode != "HOME") goBack() else selectedTab = "LOCAL"
    }

    var rawEntries by remember { mutableStateOf<List<BrowserEntry>>(emptyList()) }
    var entriesLoading by remember { mutableStateOf(false) }

    // Directory enumeration and recursive file-type searches run off the UI thread.
    LaunchedEffect(currentFile, currentDocument, activeExtensions, rootFile, rootDocument, mode) {
        if (mode == "BROWSE") {
            entriesLoading = true
            rawEntries = withContext(Dispatchers.IO) {
                if (activeExtensions != null) {
                    when {
                        rootFile != null -> scanFileEntries(rootFile, activeExtensions!!)
                        rootDocument != null -> scanDocumentEntries(rootDocument, activeExtensions!!)
                        else -> emptyList()
                    }
                } else {
                    sortedEntries(currentFile, currentDocument)
                }
            }
            entriesLoading = false
        }
    }

    val visibleEntries = remember(rawEntries, search, newestFirst, activeExtensions) {
        val filtered = rawEntries.filter { entry ->
            (entry.name.contains(search.trim(), ignoreCase = true) || search.isBlank()) &&
                entry.name != " "
        }
        if (newestFirst || activeExtensions != null) filtered.sortedByDescending { it.modified }
        else filtered.sortedWith(
            compareBy<BrowserEntry> { !it.isDirectory }
                .thenBy { it.name.lowercase(Locale.getDefault()) }
        )
    }

    val secondaryStorage = remember { findSecondaryStorage(context) }

    val homeScrollState = rememberScrollState()
    Column(
        Modifier.fillMaxSize()
            .background(Page)
            .then(if (mode == "HOME") Modifier.verticalScroll(homeScrollState) else Modifier)
    ) {
        if (mode == "HOME") {
            StorageHeader(
                stats = stats,
                loading = statsLoading,
                onImages = { openFilter(imageExtensions, "Images") },
                onAudio = { openFilter(audioExtensions, "Audio") },
                onVideos = { openFilter(videoExtensions, "Videos") },
                onAnalyze = { mode = "ANALYZE"; title = "Storage analysis" },
                onSettings = { mode = "SETTINGS"; title = "Settings" }
            )
            Row(
                modifier = Modifier.fillMaxWidth().background(Page).padding(horizontal = 16.dp, vertical = 13.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("LOCAL" to "On device", "LIBRARY" to "Library", "NETWORK" to "Network").forEach { (tab, label) ->
                    Surface(
                        modifier = Modifier.weight(1f).height(43.dp).clickable { selectedTab = tab },
                        color = if (selectedTab == tab) BrandDeep else Panel,
                        shape = RoundedCornerShape(14.dp),
                        shadowElevation = if (selectedTab == tab) 2.dp else 0.dp
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                label,
                                color = if (selectedTab == tab) Color.White else Ink,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (selectedTab == tab) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
            }

            when (selectedTab) {
                "LOCAL" -> Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(11.dp)
                ) {
                    Text(
                        "Browse your device",
                        color = Ink,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(bottom = 2.dp)
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                        QuickActionCard("Main storage", "All folders and files", Icons.Default.Smartphone, Orange, Modifier.weight(1f), ::openRoot)
                        QuickActionCard("Downloads", "Saved downloads", Icons.Default.Download, Blue, Modifier.weight(1f), ::openDownloads)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                        QuickActionCard("SD card", "Removable storage", Icons.Default.SdCard, Indigo, Modifier.weight(1f)) {
                            if (secondaryStorage != null) {
                                mode = "BROWSE"
                                title = "SD card"
                                activeExtensions = null
                                currentFile = secondaryStorage
                                currentDocument = null
                                fileStack.clear()
                                fileStack.add(secondaryStorage)
                                documentStack.clear()
                            } else onChooseFolder()
                        }
                        QuickActionCard("Apps", "Installed applications", Icons.Default.Android, Green, Modifier.weight(1f)) {
                            mode = "APPS"
                            title = "Apps"
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                        QuickActionCard("Recycle bin", "Deleted items", Icons.Default.DeleteOutline, Slate, Modifier.fillMaxWidth()) {
                            mode = "TRASH"
                            title = "Recycle Bin"
                        }
                    }
                }
                "LIBRARY" -> EmptyPanel(
                    icon = Icons.Default.CollectionsBookmark,
                    title = "Your library",
                    message = "Saved shortcuts and favorites will appear here."
                )
                else -> EmptyPanel(
                    icon = Icons.Default.Lan,
                    title = "Network",
                    message = "Network locations can be added here in a future update."
                )
            }
        } else if (mode == "SETTINGS") {
            SimpleTopBar("Settings", onBack = ::goBack)
            Column(
                Modifier.fillMaxSize().background(Page).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text("Appearance", color = Ink, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("Choose how Dust Files looks. Your choice is saved on this device.", color = Muted)
                Card(
                    modifier = Modifier.fillMaxWidth().clickable {
                        useDarkOrange = false
                        context.getSharedPreferences("dust_files", android.content.Context.MODE_PRIVATE)
                            .edit().putBoolean("dark_orange_theme", false).apply()
                    },
                    colors = CardDefaults.cardColors(containerColor = Panel),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Surface(Modifier.size(38.dp), shape = RoundedCornerShape(10.dp), color = Color(0xFFF8F5F8)) {
                            Box(contentAlignment = Alignment.Center) { Icon(Icons.Default.Palette, null, tint = Color(0xFF4C365F)) }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Normal theme", color = Ink, fontWeight = FontWeight.SemiBold)
                            Text("The original light purple look", color = Muted, style = MaterialTheme.typography.bodySmall)
                        }
                        if (!useDarkOrange) Icon(Icons.Default.CheckCircle, null, tint = Brand)
                    }
                }
                Card(
                    modifier = Modifier.fillMaxWidth().clickable {
                        useDarkOrange = true
                        context.getSharedPreferences("dust_files", android.content.Context.MODE_PRIVATE)
                            .edit().putBoolean("dark_orange_theme", true).apply()
                    },
                    colors = CardDefaults.cardColors(containerColor = Panel),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Surface(Modifier.size(38.dp), shape = RoundedCornerShape(10.dp), color = Color(0xFF29241F)) {
                            Box(contentAlignment = Alignment.Center) { Icon(Icons.Default.DarkMode, null, tint = Color(0xFFFF8A24)) }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Black & orange", color = Ink, fontWeight = FontWeight.SemiBold)
                            Text("A dark background with orange accents", color = Muted, style = MaterialTheme.typography.bodySmall)
                        }
                        if (useDarkOrange) Icon(Icons.Default.CheckCircle, null, tint = Brand)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    "Developed by Ease",
                    color = Muted,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }
        } else if (mode == "BROWSE") {
            BrowseScreen(
                title = title,
                entries = visibleEntries,
                isLoading = entriesLoading,
                search = search,
                onSearchChange = { search = it },
                newestFirst = newestFirst,
                onSort = { newestFirst = !newestFirst },
                onBack = ::goBack,
                selectionMode = selectionMode,
                selectedCount = selectedKeys.size,
                allSelected = visibleEntries.isNotEmpty() && visibleEntries.all { selectedKeys.contains(entryKey(it)) },
                onToggleSelection = ::toggleSelected,
                onStartSelection = { entry -> if (!selectionMode) { selectionMode = true; toggleSelected(entry) } },
                onSelectAll = {
                    if (visibleEntries.isNotEmpty()) {
                        selectedKeys.clear()
                        selectedKeys.addAll(visibleEntries.map(::entryKey))
                        selectionMode = true
                    }
                },
                onClearSelection = { selectedKeys.clear(); selectionMode = false },
                isSelected = { entry -> selectedKeys.contains(entryKey(entry)) },
                onCopy = {
                    pendingActionEntries = rawEntries.filter { selectedKeys.contains(entryKey(it)) }
                    pendingFileAction = "COPY"
                    destinationPicker.launch(null)
                },
                onMove = {
                    pendingActionEntries = rawEntries.filter { selectedKeys.contains(entryKey(it)) }
                    pendingFileAction = "MOVE"
                    destinationPicker.launch(null)
                },
                onDelete = {
                    pendingActionEntries = rawEntries.filter { selectedKeys.contains(entryKey(it)) }
                    showDeleteConfirm = true
                },
                onRename = {
                    val item = rawEntries.firstOrNull { selectedKeys.contains(entryKey(it)) }
                    if (item != null && selectedKeys.size == 1) {
                        renameEntry = item
                        renameText = item.name
                    }
                },
                onShare = {
                    shareSelectedItems(rawEntries.filter { selectedKeys.contains(entryKey(it)) })
                },
                onMore = { },
                onOpen = { entry ->
                    if (selectionMode) {
                        toggleSelected(entry)
                    } else if (entry.isDirectory) {
                        entry.file?.let {
                            fileStack.add(it)
                            currentFile = it
                            title = it.name
                        }
                        entry.document?.let {
                            documentStack.add(it)
                            currentDocument = it
                            title = it.name ?: "Folder"
                        }
                        activeExtensions = null
                        search = ""
                    } else if (extensionOf(entry.name) in imageExtensions) {
                        previewEntry = entry
                        mode = "IMAGE"
                    } else onOpenFile(entry)
                }
            )
            if (showDeleteConfirm) {
                AlertDialog(
                    onDismissRequest = { showDeleteConfirm = false },
                    title = { Text("Delete selected items?") },
                    text = { Text("This will permanently delete ${pendingActionEntries.size} selected item(s).") },
                    confirmButton = {
                        TextButton(onClick = { showDeleteConfirm = false; deleteSelectedItems() }) { Text("Delete", color = BrandDeep) }
                    },
                    dismissButton = { TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") } }
                )
            }
            renameEntry?.let { item ->
                AlertDialog(
                    onDismissRequest = { renameEntry = null },
                    title = { Text("Rename") },
                    text = {
                        OutlinedTextField(value = renameText, onValueChange = { renameText = it }, singleLine = true)
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            val newName = renameText.trim()
                            if (newName.isNotBlank() && newName != item.name) {
                                runCatching {
                                    item.file?.let { it.renameTo(File(it.parentFile, newName)) }
                                    item.document?.renameTo(newName)
                                }
                                refreshCurrentFolder()
                            }
                            renameEntry = null
                            selectedKeys.clear()
                            selectionMode = false
                        }) { Text("Save") }
                    },
                    dismissButton = { TextButton(onClick = { renameEntry = null }) { Text("Cancel") } }
                )
            }
        } else if (mode == "IMAGE") {
            SimpleTopBar(previewEntry?.name ?: "Picture", onBack = ::goBack)
            previewEntry?.let { ImagePreview(entry = it, context = context) }
        } else if (mode == "APPS") {
            SimpleTopBar("Apps", onBack = ::goBack)
            if (appsLoading) {
                EmptyPanel(Icons.Default.Android, "Loading apps", "Reading installed applications…")
            } else if (apps.isEmpty()) {
                EmptyPanel(Icons.Default.Android, "No apps found", "Android did not return any launchable apps.")
            } else {
                LazyColumn(Modifier.fillMaxSize().background(Panel)) {
                    items(apps, key = { it.packageName }) { app ->
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                context.packageManager.getLaunchIntentForPackage(app.packageName)?.let {
                                    runCatching { context.startActivity(it) }
                                }
                            }.padding(horizontal = 18.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(shape = CircleShape, color = Green.copy(alpha = 0.15f), modifier = Modifier.size(42.dp)) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Default.Android, null, tint = Green)
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(app.name, color = Ink, fontWeight = FontWeight.Medium)
                                Text(app.packageName, color = Muted, style = MaterialTheme.typography.labelSmall)
                            }
                            Icon(Icons.Default.ChevronRight, null, tint = Muted)
                        }
                        HorizontalDivider(color = Line)
                    }
                }
            }
        } else if (mode == "TRASH") {
            SimpleTopBar("Recycle Bin", onBack = ::goBack)
            EmptyPanel(Icons.Default.DeleteOutline, "Recycle Bin is empty", "Deleted-file recovery will be added in a future update.")
        } else {
            SimpleTopBar("Storage analysis", onBack = ::goBack)
            Column(Modifier.fillMaxWidth().background(Panel).padding(20.dp)) {
                Text("Internal storage", color = Ink, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Text(
                    "${formatBytes(stats.used)} used of ${formatBytes(stats.total)}",
                    color = Muted
                )
                Spacer(Modifier.height(20.dp))
                AnalysisLine("Images", stats.images, Blue)
                AnalysisLine("Audio", stats.audio, Green)
                AnalysisLine("Videos", stats.videos, Orange)
            }
        }
    }
}

@Composable
private fun StorageHeader(
    stats: StorageStats,
    loading: Boolean,
    onImages: () -> Unit,
    onAudio: () -> Unit,
    onVideos: () -> Unit,
    onAnalyze: () -> Unit,
    onSettings: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Brush.linearGradient(listOf(BrandDeep, Brand, Color(0xFF966D95))))
            .padding(horizontal = 18.dp, vertical = 16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color.White.copy(alpha = 0.17f),
                modifier = Modifier.size(39.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.FolderOpen, contentDescription = null, tint = Color.White, modifier = Modifier.size(23.dp))
                }
            }
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Text("DUST FILES", color = Color.White.copy(alpha = 0.82f), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                Text("Your space, at a glance", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
            IconButton(onClick = onAnalyze) {
                Icon(Icons.Default.Tune, contentDescription = "Storage analysis", tint = Color.White)
            }
            IconButton(onClick = onSettings) {
                Icon(Icons.Default.Settings, contentDescription = "Settings", tint = Color.White)
            }
        }
        Spacer(Modifier.height(14.dp))
        Surface(
            color = Panel,
            shape = RoundedCornerShape(19.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("DEVICE STORAGE", color = Muted, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(3.dp))
                        Text(
                            if (stats.total > 0L) "${formatBytes(stats.used)} used of ${formatBytes(stats.total)}" else "Storage details are loading",
                            color = Ink,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(11.dp),
                        color = if (darkOrangeTheme) Brand else Page
                    ) {
                        Text(
                            if (loading || stats.total == 0L) "--" else "${stats.percent}% used",
                            color = if (darkOrangeTheme) Color(0xFF17120D) else BrandDeep,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }
                Spacer(Modifier.height(11.dp))
                Box(
                    Modifier.fillMaxWidth().height(9.dp).clip(RoundedCornerShape(20.dp)).background(Line)
                ) {
                    Box(
                        Modifier.fillMaxWidth(if (stats.total > 0L) stats.percent / 100f else 0f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(20.dp))
                            .background(Brush.horizontalGradient(listOf(Brand, RoseAccent)))
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StorageTypeChip("Images", if (loading) "…" else formatBytes(stats.images), Blue, Modifier.weight(1f), onImages)
                    StorageTypeChip("Audio", if (loading) "…" else formatBytes(stats.audio), Green, Modifier.weight(1f), onAudio)
                    StorageTypeChip("Video", if (loading) "…" else formatBytes(stats.videos), Orange, Modifier.weight(1f), onVideos)
                }
            }
        }
    }
}

@Composable
private fun StorageTypeChip(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(11.dp),
        color = Page
    ) {
        Column(Modifier.padding(horizontal = 9.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(7.dp).background(accent, CircleShape))
                Spacer(Modifier.width(5.dp))
                Text(label, color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 1)
            }
            Spacer(Modifier.height(3.dp))
            Text(value, color = Ink, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

@Composable
private fun QuickActionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        modifier = modifier.height(104.dp),
        shape = RoundedCornerShape(17.dp),
        colors = CardDefaults.cardColors(containerColor = Panel),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 11.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = RoundedCornerShape(11.dp), color = accent.copy(alpha = 0.16f), modifier = Modifier.size(39.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(21.dp))
                    }
                }
                Spacer(Modifier.weight(1f))
                Icon(Icons.Default.ChevronRight, contentDescription = null, tint = Muted.copy(alpha = 0.8f), modifier = Modifier.size(17.dp))
            }
            Column {
                Text(title, color = Ink, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BrowseScreen(
    title: String,
    entries: List<BrowserEntry>,
    isLoading: Boolean,
    search: String,
    onSearchChange: (String) -> Unit,
    newestFirst: Boolean,
    onSort: () -> Unit,
    onBack: () -> Unit,
    selectionMode: Boolean,
    selectedCount: Int,
    allSelected: Boolean,
    onToggleSelection: (BrowserEntry) -> Unit,
    onStartSelection: (BrowserEntry) -> Unit,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    isSelected: (BrowserEntry) -> Boolean,
    onCopy: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
    onRename: () -> Unit,
    onShare: () -> Unit,
    onMore: () -> Unit,
    onOpen: (BrowserEntry) -> Unit
) {
    var moreExpanded by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(Page)) {
        if (selectionMode) {
            Row(Modifier.fillMaxWidth().background(Page).padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClearSelection) { Icon(Icons.Default.Close, contentDescription = "Clear selection", tint = Ink) }
                Text("$selectedCount selected", modifier = Modifier.weight(1f), color = Ink, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                TextButton(onClick = onSelectAll) { Text(if (allSelected) "Selected all" else "Select all", color = BrandDeep) }
            }
        } else SimpleTopBar(title, onBack)
        Row(Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = search,
                onValueChange = onSearchChange,
                modifier = Modifier.weight(1f),
                singleLine = true,
                placeholder = { Text("Search in this folder", color = Muted) },
                leadingIcon = { Icon(Icons.Default.Search, null, tint = Muted) },
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = BrandDeep,
                    unfocusedBorderColor = Line,
                    focusedTextColor = Ink,
                    unfocusedTextColor = Ink
                )
            )
            IconButton(onClick = onSort) {
                Icon(Icons.Default.Sort, contentDescription = if (newestFirst) "Sort by name" else "Sort by date", tint = BrandDeep)
            }
        }
        Text(
            "${entries.size} items",
            color = Muted,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp)
        )
        if (entries.isEmpty() && isLoading) {
            EmptyPanel(Icons.Default.FolderOpen, "Loading files", "Reading this folder…")
        } else if (entries.isEmpty()) {
            EmptyPanel(Icons.Default.FolderOpen, "This folder is empty", "Files and folders you can access will appear here.")
        } else {
            LazyColumn(Modifier.weight(1f)) {
                items(entries, key = { it.file?.absolutePath ?: it.document?.uri?.toString() ?: it.name }) { entry ->
                    Row(
                        Modifier.fillMaxWidth().combinedClickable(
                            onClick = { if (selectionMode) onToggleSelection(entry) else onOpen(entry) },
                            onLongClick = { onStartSelection(entry) }
                        ).padding(horizontal = 17.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (entry.isDirectory) Color(0xFFF9E8E1) else Color(0xFFEDE8F4),
                            modifier = Modifier.size(43.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    if (entry.isDirectory) Icons.Default.Folder else fileIcon(entry.name),
                                    contentDescription = null,
                                    tint = if (entry.isDirectory) Orange else BrandDeep
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(entry.name, color = Ink, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                if (entry.isDirectory) "Folder" else "${formatBytes(entry.size)} • ${formatDate(entry.modified)}",
                                color = Muted,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                        if (selectionMode) {
                            Icon(
                                if (isSelected(entry)) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                contentDescription = if (isSelected(entry)) "Selected" else "Not selected",
                                tint = if (isSelected(entry)) Brand else Muted
                            )
                        } else Icon(Icons.Default.ChevronRight, null, tint = Muted)
                    }
                    HorizontalDivider(color = Line)
                }
            }
        }
        if (selectionMode) {
            Row(
                Modifier.fillMaxWidth().background(if (darkOrangeTheme) Color(0xFF29241F) else Color(0xFF77746D))
                    .navigationBarsPadding().padding(horizontal = 4.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SelectionAction(Icons.Default.ContentCopy, "Copy", onCopy)
                SelectionAction(Icons.Default.DriveFileMove, "Move", onMove)
                SelectionAction(Icons.Default.Edit, "Rename", onRename, enabled = selectedCount == 1)
                SelectionAction(Icons.Default.Delete, "Delete", onDelete)
                SelectionAction(Icons.Default.Share, "Share", onShare)
                Box {
                    Box {
                        SelectionAction(Icons.Default.MoreVert, "More", { moreExpanded = true })
                        DropdownMenu(expanded = moreExpanded, onDismissRequest = { moreExpanded = false }) {
                            DropdownMenuItem(text = { Text("Share selected") }, onClick = { moreExpanded = false; onShare() }, leadingIcon = { Icon(Icons.Default.Share, null) })
                            DropdownMenuItem(text = { Text("Delete selected") }, onClick = { moreExpanded = false; onDelete() }, leadingIcon = { Icon(Icons.Default.Delete, null) })
                            DropdownMenuItem(text = { Text("Clear selection") }, onClick = { moreExpanded = false; onClearSelection() }, leadingIcon = { Icon(Icons.Default.Close, null) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectionAction(icon: ImageVector, label: String, onClick: () -> Unit, enabled: Boolean = true) {
    Column(
        Modifier.widthIn(min = 48.dp).clickable(enabled = enabled, onClick = onClick).padding(horizontal = 5.dp, vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, contentDescription = label, tint = if (enabled) (if (darkOrangeTheme) Brand else Color.White) else Muted)
        Text(label, color = if (enabled) (if (darkOrangeTheme) Ink else Color.White) else Muted, style = MaterialTheme.typography.labelSmall)
    }
}

private fun copyEntryIntoDocument(
    context: android.content.Context,
    entry: BrowserEntry,
    destination: DocumentFile
): Boolean {
    val sourceName = entry.name
    val baseName = sourceName.substringBeforeLast('.', sourceName)
    val ext = if (sourceName.contains('.')) ".${sourceName.substringAfterLast('.')}" else ""
    var targetName = sourceName
    var index = 1
    while (destination.findFile(targetName) != null) {
        targetName = "$baseName ($index)$ext"
        index++
    }
    if (entry.isDirectory) {
        val target = destination.createDirectory(targetName) ?: return false
        val children: List<BrowserEntry> = when {
            entry.file != null -> entry.file.listFiles()?.map(::entryFrom) ?: emptyList()
            entry.document != null -> entry.document.listFiles().map(::entryFrom)
            else -> emptyList()
        }
        return children.all { copyEntryIntoDocument(context, it, target) }
    }
    val mime = entry.mime ?: android.webkit.MimeTypeMap.getSingleton()
        .getMimeTypeFromExtension(extensionOf(entry.name)) ?: "application/octet-stream"
    val target = destination.createFile(mime, targetName) ?: return false
    val input = entry.file?.inputStream() ?: entry.document?.uri?.let { context.contentResolver.openInputStream(it) }
        ?: return false
    val output = context.contentResolver.openOutputStream(target.uri, "w") ?: return false
    return runCatching {
        input.use { source -> output.use { sink -> source.copyTo(sink) } }
        true
    }.getOrDefault(false)
}

private fun fileIcon(name: String): ImageVector = when (extensionOf(name)) {
    "apk" -> Icons.Default.Android
    "pdf" -> Icons.Default.PictureAsPdf
    "jpg", "jpeg", "png", "gif", "webp", "heic" -> Icons.Default.Image
    "mp3", "m4a", "wav", "ogg", "flac" -> Icons.Default.MusicNote
    "mp4", "mkv", "mov", "webm", "avi" -> Icons.Default.Movie
    else -> Icons.Default.InsertDriveFile
}

private fun formatDate(time: Long): String =
    if (time <= 0L) "Date unavailable"
    else SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(time))

@Composable
private fun SimpleTopBar(title: String, onBack: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(Page).padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = Ink)
        }
        Text(title, color = Ink, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun EmptyPanel(icon: ImageVector, title: String, message: String) {
    Column(
        Modifier.fillMaxSize().background(Page).padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(shape = CircleShape, color = Brand.copy(alpha = 0.12f), modifier = Modifier.size(66.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = BrandDeep, modifier = Modifier.size(31.dp))
            }
        }
        Spacer(Modifier.height(15.dp))
        Text(title, color = Ink, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text(message, color = Muted, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun AnalysisLine(label: String, bytes: Long, color: Color) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(color, CircleShape))
        Spacer(Modifier.width(10.dp))
        Text(label, color = Ink, modifier = Modifier.weight(1f))
        Text(formatBytes(bytes), color = Muted, fontWeight = FontWeight.SemiBold)
    }
    HorizontalDivider(color = Line)
}

@Composable
private fun ImagePreview(entry: BrowserEntry, context: android.content.Context) {
    var bitmap by remember(entry) { mutableStateOf<android.graphics.Bitmap?>(null) }
    var failed by remember(entry) { mutableStateOf(false) }
    LaunchedEffect(entry) {
        bitmap = withContext(Dispatchers.IO) {
            runCatching {
                entry.file?.let { BitmapFactory.decodeFile(it.absolutePath) }
                    ?: entry.document?.uri?.let { uri ->
                        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                    }
            }.getOrNull()
        }
        failed = bitmap == null
    }
    Box(
        Modifier.fillMaxSize().background(Color(0xFF17151A)),
        contentAlignment = Alignment.Center
    ) {
        val imageBitmap = bitmap
        if (imageBitmap != null) {
            Image(
                bitmap = imageBitmap.asImageBitmap(),
                contentDescription = entry.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(8.dp)
            )
        } else if (failed) {
            Text("This picture could not be previewed.", color = Color.White)
        } else {
            CircularProgressIndicator(color = Color.White)
        }
    }
}
