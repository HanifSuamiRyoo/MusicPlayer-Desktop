import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.SwingPanel
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.awt.event.HierarchyEvent
import java.awt.event.HierarchyListener
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.event.MouseMotionAdapter
import java.io.File
import java.security.MessageDigest
import java.util.Base64
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import javax.imageio.ImageIO
import javax.swing.SwingUtilities

data class VideoPalette(
    val capsuleBg: Color,
    val surfaceBg: Color,
    val hoverBg: Color,
    val selectedBg: Color,
    val selectedBorder: Color,
    val border: Color,
    val primaryText: Color,
    val secondaryText: Color,
    val mutedText: Color,
    val accentBg: Color,
    val accentContent: Color
)

private data class VideoFolderGroup(
    val id: String,
    val name: String,
    val path: File,
    val sourceRoot: File,
    val isDirectRoot: Boolean,
    val videos: List<File>
)

private enum class VideoMenuPanel {
    NONE,
    SPEED,
    AUDIO,
    SUBTITLE
}

private val VIDEO_EXTENSIONS = setOf(
    "mp4", "mkv", "avi", "mov", "wmv", "flv", "webm", "m4v", "ts", "mpg", "mpeg"
)

private val SPEED_OPTIONS = listOf(0.5, 0.75, 1.0, 1.25, 1.5, 2.0)

private val isVideoDialogOpen = AtomicBoolean(false)

private val VIDEO_THUMB_CACHE_DIR: File by lazy {
    File(System.getProperty("user.home"), ".mediaku_video_thumbs")
}

private val VIDEO_FOLDERS_FILE: File by lazy {
    File(System.getProperty("user.home"), ".mediaku_video_folders.txt")
}

private val VIDEO_EXCLUDED_FOLDERS_FILE: File by lazy {
    File(System.getProperty("user.home"), ".mediaku_video_excluded.txt")
}

private val IS_WINDOWS: Boolean by lazy {
    System.getProperty("os.name").orEmpty().lowercase(Locale.ROOT).contains("win")
}

private fun normalizeDir(file: File): File {
    return runCatching { file.canonicalFile }
        .getOrDefault(file.absoluteFile.normalize())
}

private fun normalizeDirKey(file: File): String {
    return normalizeDir(file).path.lowercase(Locale.ROOT)
}

private fun loadSavedVideoFolders(fallbackFolder: File): List<File> {
    if (!VIDEO_FOLDERS_FILE.isFile) {
        val seed = if (fallbackFolder.exists() && fallbackFolder.isDirectory) {
            listOf(normalizeDir(fallbackFolder))
        } else {
            emptyList()
        }
        saveVideoFolders(seed)
        return seed
    }
    val lines = runCatching {
        VIDEO_FOLDERS_FILE.readLines(Charsets.UTF_8)
    }.getOrDefault(emptyList())
    val result = linkedMapOf<String, File>()
    for (line in lines) {
        val trimmed = line.trim()
        if (trimmed.isEmpty()) continue
        val dir = File(trimmed)
        if (dir.exists() && dir.isDirectory) {
            val norm = normalizeDir(dir)
            result.putIfAbsent(norm.path.lowercase(Locale.ROOT), norm)
        }
    }
    return result.values.toList()
}

private fun saveVideoFolders(folders: List<File>) {
    runCatching {
        val uniqueLines = folders
            .map { normalizeDir(it) }
            .distinctBy { it.path.lowercase(Locale.ROOT) }
            .map { it.absolutePath }
        VIDEO_FOLDERS_FILE.writeText(uniqueLines.joinToString("\n"), Charsets.UTF_8)
    }
}

private fun loadExcludedFolderKeys(): Set<String> {
    if (!VIDEO_EXCLUDED_FOLDERS_FILE.isFile) return emptySet()
    return runCatching {
        VIDEO_EXCLUDED_FOLDERS_FILE.readLines(Charsets.UTF_8)
            .map { it.trim().lowercase(Locale.ROOT) }
            .filter { it.isNotEmpty() }
            .toSet()
    }.getOrDefault(emptySet())
}

private fun saveExcludedFolderKeys(keys: Set<String>) {
    runCatching {
        VIDEO_EXCLUDED_FOLDERS_FILE.writeText(keys.joinToString("\n"), Charsets.UTF_8)
    }
}

private fun formatVideoTime(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0L)) / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}

private fun formatFileSize(bytes: Long): String {
    if (bytes <= 0L) return "—"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    val gb = mb / 1024.0
    return when {
        gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
        mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
        else -> String.format(Locale.US, "%.0f KB", kb)
    }
}

private fun formatSpeed(speed: Double): String {
    return if (speed % 1.0 == 0.0) {
        "${speed.toInt()}x"
    } else {
        String.format(Locale.US, "%.2fx", speed).replace("0x", "x")
    }
}

private fun videoThumbCacheFile(video: File): File {
    val key = "${video.absolutePath}|${video.length()}|${video.lastModified()}"
    val digest = MessageDigest.getInstance("MD5").digest(key.toByteArray(Charsets.UTF_8))
    val hash = digest.joinToString("") { "%02x".format(it) }
    return File(VIDEO_THUMB_CACHE_DIR, "$hash.jpg")
}

private fun loadThumbImageBitmap(file: File): ImageBitmap? {
    if (!file.isFile || file.length() <= 0L) return null
    return runCatching { ImageIO.read(file)?.toComposeImageBitmap() }.getOrNull()
}

private suspend fun extractVideoThumbnailsBatch(
    targets: List<Pair<File, File>>,
    onReady: suspend (File, ImageBitmap) -> Unit
) {
    if (!IS_WINDOWS || targets.isEmpty()) return
    withContext(Dispatchers.IO) {
        if (!VIDEO_THUMB_CACHE_DIR.exists()) {
            runCatching { VIDEO_THUMB_CACHE_DIR.mkdirs() }
        }
        val manifest = runCatching {
            File.createTempFile("mediaku_thumbs_", ".txt").apply {
                deleteOnExit()
                bufferedWriter(Charsets.UTF_8).use { writer ->
                    targets.forEach { (video, outFile) ->
                        writer.write(video.absolutePath)
                        writer.write('\t'.code)
                        writer.write(outFile.absolutePath)
                        writer.newLine()
                    }
                }
            }
        }.getOrNull() ?: return@withContext

        var process: Process? = null
        try {
            val safeManifest = manifest.absolutePath.replace("'", "''")
            val script = """
                [Console]::OutputEncoding = [System.Text.Encoding]::UTF8
                ${'$'}code = @'
                using System;
                using System.Drawing;
                using System.Drawing.Imaging;
                using System.Runtime.InteropServices;

                public static class MediakuShellThumb {
                    [StructLayout(LayoutKind.Sequential)]
                    public struct SIZE {
                        public int cx;
                        public int cy;
                        public SIZE(int cx, int cy) {
                            this.cx = cx;
                            this.cy = cy;
                        }
                    }

                    [ComImport]
                    [InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
                    [Guid("bcc18b79-ba16-442f-80c4-8a59c30c463b")]
                    public interface IShellItemImageFactory {
                        void GetImage(
                            [In, MarshalAs(UnmanagedType.Struct)] SIZE size,
                            [In] int flags,
                            [Out] out IntPtr phbm
                        );
                    }

                    [DllImport("shell32.dll", CharSet = CharSet.Unicode, PreserveSig = false)]
                    public static extern void SHCreateItemFromParsingName(
                        [In, MarshalAs(UnmanagedType.LPWStr)] string pszPath,
                        [In] IntPtr pbc,
                        [In, MarshalAs(UnmanagedType.LPStruct)] Guid riid,
                        [Out, MarshalAs(UnmanagedType.Interface)] out IShellItemImageFactory ppv
                    );

                    [DllImport("gdi32.dll")]
                    public static extern bool DeleteObject(IntPtr hObject);

                    public static bool SaveThumb(string inputPath, string outputPath, int width, int height) {
                        IntPtr hBitmap = IntPtr.Zero;
                        IShellItemImageFactory factory = null;
                        string tempPath = outputPath + ".tmp";
                        try {
                            Guid iid = new Guid("bcc18b79-ba16-442f-80c4-8a59c30c463b");
                            SHCreateItemFromParsingName(inputPath, IntPtr.Zero, iid, out factory);
                            if (factory == null) return false;
                            factory.GetImage(new SIZE(width, height), 0x09, out hBitmap);
                            if (hBitmap == IntPtr.Zero) return false;
                            using (Bitmap bmp = Image.FromHbitmap(hBitmap)) {
                                bmp.Save(tempPath, ImageFormat.Jpeg);
                            }
                            if (System.IO.File.Exists(outputPath)) {
                                System.IO.File.Delete(outputPath);
                            }
                            System.IO.File.Move(tempPath, outputPath);
                            return true;
                        } catch {
                            try {
                                if (System.IO.File.Exists(tempPath)) System.IO.File.Delete(tempPath);
                            } catch {}
                            return false;
                        } finally {
                            if (hBitmap != IntPtr.Zero) DeleteObject(hBitmap);
                            if (factory != null) Marshal.ReleaseComObject(factory);
                        }
                    }
                }
                '@
                Add-Type -ReferencedAssemblies System.Drawing -TypeDefinition ${'$'}code -ErrorAction Stop
                ${'$'}lines = [System.IO.File]::ReadAllLines('$safeManifest', [System.Text.Encoding]::UTF8)
                for (${'$'}i = 0; ${'$'}i -lt ${'$'}lines.Length; ${'$'}i++) {
                    ${'$'}parts = ${'$'}lines[${'$'}i].Split([char[]]@([char]9), 2)
                    if (${'$'}parts.Length -eq 2) {
                        ${'$'}ok = [MediakuShellThumb]::SaveThumb(${'$'}parts[0], ${'$'}parts[1], 240, 136)
                        if (${'$'}ok) {
                            [Console]::Out.WriteLine("OK|${'$'}i")
                            [Console]::Out.Flush()
                        }
                    }
                }
            """.trimIndent()

            val encoded = Base64.getEncoder().encodeToString(script.toByteArray(Charsets.UTF_16LE))
            process = ProcessBuilder(
                "powershell.exe",
                "-NoProfile",
                "-Sta",
                "-WindowStyle", "Hidden",
                "-EncodedCommand", encoded
            )
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start()

            process.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                while (currentCoroutineContext().isActive) {
                    val line = reader.readLine() ?: break
                    if (line.startsWith("OK|")) {
                        val idx = line.removePrefix("OK|").trim().toIntOrNull() ?: continue
                        val target = targets.getOrNull(idx) ?: continue
                        val bmp = loadThumbImageBitmap(target.second)
                        if (bmp != null) {
                            onReady(target.first, bmp)
                        }
                    }
                }
            }
            if (currentCoroutineContext().isActive) {
                process.waitFor()
            }
        } catch (_: Exception) {
            // Biar app tetep aman aja kalau gagal narik thumbnail
        } finally {
            runCatching {
                if (process?.isAlive == true) process?.destroyForcibly()
            }
            runCatching { manifest.delete() }
        }
    }
}

private fun naturalCompare(a: String, b: String): Int {
    val s1 = a.lowercase(Locale.ROOT)
    val s2 = b.lowercase(Locale.ROOT)
    var i = 0
    var j = 0
    while (i < s1.length && j < s2.length) {
        val c1 = s1[i]
        val c2 = s2[j]
        if (c1.isDigit() && c2.isDigit()) {
            val start1 = i
            val start2 = j
            while (i < s1.length && s1[i].isDigit()) i++
            while (j < s2.length && s2[j].isDigit()) j++
            var nz1 = start1
            while (nz1 < i && s1[nz1] == '0') nz1++
            var nz2 = start2
            while (nz2 < j && s2[nz2] == '0') nz2++
            val len1 = i - nz1
            val len2 = j - nz2
            if (len1 != len2) return len1 - len2
            var k = 0
            while (k < len1) {
                val d1 = s1[nz1 + k]
                val d2 = s2[nz2 + k]
                if (d1 != d2) return d1 - d2
                k++
            }
            val rawLen1 = i - start1
            val rawLen2 = j - start2
            if (rawLen1 != rawLen2) return rawLen1 - rawLen2
        } else {
            if (c1 != c2) return c1 - c2
            i++
            j++
        }
    }
    return s1.length - s2.length
}

private fun scanVideoFolder(folder: File): List<File> {
    if (!folder.exists() || !folder.isDirectory) return emptyList()
    return runCatching {
        folder.walkTopDown()
            .maxDepth(3)
            .filter { file ->
                file.isFile && file.extension.lowercase(Locale.ROOT) in VIDEO_EXTENSIONS
            }
            .sortedWith { a, b ->
                val cmp = naturalCompare(a.name, b.name)
                if (cmp != 0) cmp else naturalCompare(a.absolutePath, b.absolutePath)
            }
            .toList()
    }.getOrDefault(emptyList())
}

private fun buildMultiFolderGroups(
    rootFolders: List<File>,
    excludedKeys: Set<String>
): Pair<List<File>, List<VideoFolderGroup>> {
    if (rootFolders.isEmpty()) return Pair(emptyList(), emptyList())

    val seenVideoKeys = mutableSetOf<String>()
    val allVideos = mutableListOf<File>()
    val buckets = linkedMapOf<String, MutableList<File>>()
    val bucketMeta = mutableMapOf<String, Pair<File, File>>()

    for (root in rootFolders) {
        if (!root.exists() || !root.isDirectory) continue
        val rootNorm = normalizeDir(root)
        val rootKey = rootNorm.path.lowercase(Locale.ROOT)
        if (rootKey in excludedKeys) continue

        val scanned = scanVideoFolder(rootNorm)
        var addedForRoot = 0
        for (file in scanned) {
            val parentNorm = file.parentFile?.let { normalizeDir(it) } ?: rootNorm
            val parentKey = parentNorm.path.lowercase(Locale.ROOT)
            if (parentKey in excludedKeys) continue

            val fileKey = runCatching { file.canonicalPath }
                .getOrDefault(file.absolutePath)
                .lowercase(Locale.ROOT)
            if (!seenVideoKeys.add(fileKey)) continue

            allVideos.add(file)
            buckets.getOrPut(parentKey) { mutableListOf() }.add(file)
            bucketMeta.putIfAbsent(parentKey, parentNorm to rootNorm)
            addedForRoot++
        }

        if (addedForRoot == 0 && !buckets.containsKey(rootKey) && rootFolders.size > 1) {
            buckets[rootKey] = mutableListOf()
            bucketMeta[rootKey] = rootNorm to rootNorm
        }
    }

    val groups = buckets.mapNotNull { (id, files) ->
        val meta = bucketMeta[id] ?: return@mapNotNull null
        val (folderPath, sourceRoot) = meta
        val relPath = folderPath.relativeToOrNull(sourceRoot)?.path.orEmpty()
        val displayName = if (relPath.isBlank()) {
            folderPath.name.ifBlank { folderPath.path }
        } else {
            relPath.split('\\', '/').filter { it.isNotBlank() }.joinToString(" / ")
        }
        val sortedFiles = files.sortedWith { a, b ->
            val cmp = naturalCompare(a.name, b.name)
            if (cmp != 0) cmp else naturalCompare(a.absolutePath, b.absolutePath)
        }
        val isDirectRoot = normalizeDirKey(folderPath) == normalizeDirKey(sourceRoot)
        VideoFolderGroup(
            id = id,
            name = displayName,
            path = folderPath,
            sourceRoot = sourceRoot,
            isDirectRoot = isDirectRoot,
            videos = sortedFiles
        )
    }.sortedWith { a, b ->
        naturalCompare(a.name, b.name)
    }

    val sortedAllVideos = allVideos.sortedWith { a, b ->
        val cmp = naturalCompare(a.name, b.name)
        if (cmp != 0) cmp else naturalCompare(a.absolutePath, b.absolutePath)
    }

    return Pair(sortedAllVideos, groups)
}

private fun runWindowsDialogScript(script: String): String? {
    val encoded = Base64.getEncoder().encodeToString(script.toByteArray(Charsets.UTF_16LE))
    val process = ProcessBuilder(
        "powershell.exe",
        "-NoProfile",
        "-Sta",
        "-WindowStyle", "Hidden",
        "-EncodedCommand", encoded
    )
        .redirectError(ProcessBuilder.Redirect.DISCARD)
        .start()
    val output = process.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }.trim()
    process.waitFor()
    return output.ifEmpty { null }
}

private fun chooseVideoFolder(initial: File, onSelected: (File) -> Unit) {
    if (!isVideoDialogOpen.compareAndSet(false, true)) return
    Thread {
        try {
            val safeInitial = if (initial.exists() && initial.isDirectory) {
                initial.absolutePath.replace("'", "''")
            } else {
                ""
            }
            val script = """
                [Console]::OutputEncoding = [System.Text.Encoding]::UTF8
                Add-Type -AssemblyName System.Windows.Forms
                [System.Windows.Forms.Application]::EnableVisualStyles()
                ${'$'}dialog = New-Object System.Windows.Forms.FolderBrowserDialog
                ${'$'}dialog.Description = 'Pilih folder video yang mau dimasukin nih'
                ${'$'}dialog.ShowNewFolderButton = ${'$'}true
                if ('$safeInitial' -ne '') {
                    ${'$'}dialog.SelectedPath = '$safeInitial'
                }
                ${'$'}owner = New-Object System.Windows.Forms.Form
                ${'$'}owner.TopMost = ${'$'}true
                ${'$'}owner.ShowInTaskbar = ${'$'}false
                ${'$'}owner.FormBorderStyle = 'None'
                ${'$'}owner.Opacity = 0
                ${'$'}owner.Width = 0
                ${'$'}owner.Height = 0
                ${'$'}owner.StartPosition = 'CenterScreen'
                ${'$'}owner.Show()
                ${'$'}owner.Activate()
                ${'$'}owner.TopMost = ${'$'}false
                ${'$'}res = ${'$'}dialog.ShowDialog(${'$'}owner)
                ${'$'}owner.Dispose()
                if (${'$'}res -eq [System.Windows.Forms.DialogResult]::OK -and ${'$'}dialog.SelectedPath) {
                    Write-Output ${'$'}dialog.SelectedPath
                }
            """.trimIndent()
            val output = runWindowsDialogScript(script)
            if (output != null) {
                val selected = File(output)
                if (selected.exists() && selected.isDirectory) {
                    SwingUtilities.invokeLater { onSelected(selected) }
                }
            }
        } catch (_: Exception) {
            // Biar app tetep aman aja kalau dialog gagal kebuka
        } finally {
            isVideoDialogOpen.set(false)
        }
    }.apply { isDaemon = true }.start()
}

private fun chooseSubtitleFile(initial: File, onSelected: (File) -> Unit) {
    if (!isVideoDialogOpen.compareAndSet(false, true)) return
    Thread {
        try {
            val parentDir = initial.parentFile
            val initialDir = when {
                initial.exists() && initial.isDirectory -> initial
                parentDir != null && parentDir.exists() -> parentDir
                else -> null
            }
            val safeInitial = initialDir?.absolutePath?.replace("'", "''") ?: ""
            val script = """
                [Console]::OutputEncoding = [System.Text.Encoding]::UTF8
                Add-Type -AssemblyName System.Windows.Forms
                [System.Windows.Forms.Application]::EnableVisualStyles()
                ${'$'}dialog = New-Object System.Windows.Forms.OpenFileDialog
                ${'$'}dialog.Title = 'Pilih file subtitle-nya nih'
                ${'$'}dialog.Filter = 'Subtitle (*.srt;*.ass;*.ssa;*.vtt;*.sub)|*.srt;*.ass;*.ssa;*.vtt;*.sub|Semua File (*.*)|*.*'
                ${'$'}dialog.Multiselect = ${'$'}false
                if ('$safeInitial' -ne '') {
                    ${'$'}dialog.InitialDirectory = '$safeInitial'
                }
                ${'$'}owner = New-Object System.Windows.Forms.Form
                ${'$'}owner.TopMost = ${'$'}true
                ${'$'}owner.ShowInTaskbar = ${'$'}false
                ${'$'}owner.FormBorderStyle = 'None'
                ${'$'}owner.Opacity = 0
                ${'$'}owner.Width = 0
                ${'$'}owner.Height = 0
                ${'$'}owner.StartPosition = 'CenterScreen'
                ${'$'}owner.Show()
                ${'$'}owner.Activate()
                ${'$'}owner.TopMost = ${'$'}false
                ${'$'}res = ${'$'}dialog.ShowDialog(${'$'}owner)
                ${'$'}owner.Dispose()
                if (${'$'}res -eq [System.Windows.Forms.DialogResult]::OK -and ${'$'}dialog.FileName) {
                    Write-Output ${'$'}dialog.FileName
                }
            """.trimIndent()
            val output = runWindowsDialogScript(script)
            if (output != null) {
                val selected = File(output)
                if (selected.exists() && selected.isFile) {
                    SwingUtilities.invokeLater { onSelected(selected) }
                }
            }
        } catch (_: Exception) {
            // Biar app tetep aman aja kalau dialog gagal kebuka
        } finally {
            isVideoDialogOpen.set(false)
        }
    }.apply { isDaemon = true }.start()
}

@Composable
fun VideoTabView(
    videoPlayer: DesktopVideoPlayer,
    videoFolder: File,
    palette: VideoPalette,
    isFullscreen: Boolean,
    isCanvasVisible: Boolean,
    onChangeFolder: (File) -> Unit,
    onToggleFullscreen: () -> Unit,
    onBeforePlayVideo: () -> Unit,
    onSaveVolume: (Double) -> Unit
) {
    val isPlaying by videoPlayer.isPlaying.collectAsState()
    val positionMs by videoPlayer.positionMs.collectAsState()
    val durationMs by videoPlayer.durationMs.collectAsState()
    val currentFile by videoPlayer.currentFile.collectAsState()
    val volume by videoPlayer.volume.collectAsState()
    val speed by videoPlayer.speed.collectAsState()
    val audioTracks by videoPlayer.audioTracks.collectAsState()
    val subTracks by videoPlayer.subTracks.collectAsState()
    val errorMessage by videoPlayer.errorMessage.collectAsState()

    var savedFolders by remember { mutableStateOf<List<File>>(emptyList()) }
    var excludedKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    var foldersLoaded by remember { mutableStateOf(false) }

    var videos by remember { mutableStateOf<List<File>>(emptyList()) }
    var groups by remember { mutableStateOf<List<VideoFolderGroup>>(emptyList()) }
    var selectedFolderId by remember { mutableStateOf<String?>(null) }
    var isScanning by remember { mutableStateOf(false) }
    var refreshTrigger by remember { mutableStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var isSearchFocused by remember { mutableStateOf(false) }
    var showSidebarList by remember { mutableStateOf(true) }
    var activeMenu by remember { mutableStateOf(VideoMenuPanel.NONE) }
    var lastVolume by remember { mutableStateOf(volume.coerceAtLeast(0.1)) }
    var pendingVideoFile by remember { mutableStateOf<File?>(null) }
    var isCanvasAttached by remember { mutableStateOf(false) }
    var dismissedError by remember { mutableStateOf<String?>(null) }
    val thumbMap = remember { mutableStateMapOf<String, ImageBitmap>() }

    var controlsVisible by remember { mutableStateOf(true) }
    var interactionTick by remember { mutableStateOf(0) }

    var isSeeking by remember { mutableStateOf(false) }
    var seekFraction by remember { mutableStateOf(0f) }

    val focusRequester = remember { FocusRequester() }
    val showVideoCanvas = isCanvasVisible && (currentFile != null || pendingVideoFile != null)

    val hasMultipleGroups = groups.size > 1
    val activeGroup = remember(groups, selectedFolderId) {
        selectedFolderId?.let { id -> groups.firstOrNull { it.id == id } }
    }
    val currentGroup = remember(currentFile, groups) {
        val curPath = currentFile?.absolutePath ?: return@remember null
        groups.firstOrNull { g -> g.videos.any { it.absolutePath == curPath } }
    }
    val trimmedQuery = searchQuery.trim().lowercase(Locale.ROOT)
    val showFolderList = groups.isNotEmpty() && activeGroup == null && trimmedQuery.isEmpty()

    val displayedVideos = remember(videos, groups, activeGroup, hasMultipleGroups, trimmedQuery) {
        if (activeGroup != null) {
            val list = if (trimmedQuery.isEmpty()) {
                activeGroup.videos
            } else {
                activeGroup.videos.filter { it.name.lowercase(Locale.ROOT).contains(trimmedQuery) }
            }
            list.map { file -> Pair<VideoFolderGroup?, File>(null, file) }
        } else if (trimmedQuery.isEmpty()) {
            val list = groups.firstOrNull()?.videos ?: videos
            list.map { file -> Pair<VideoFolderGroup?, File>(null, file) }
        } else {
            groups.flatMap { group ->
                val folderMatches = group.name.lowercase(Locale.ROOT).contains(trimmedQuery)
                group.videos
                    .filter { file -> folderMatches || file.name.lowercase(Locale.ROOT).contains(trimmedQuery) }
                    .map { file ->
                        val labelGroup = if (hasMultipleGroups) group else null
                        Pair(labelGroup, file)
                    }
            }
        }
    }

    val firstVideo = activeGroup?.videos?.firstOrNull()
        ?: groups.firstOrNull { it.videos.isNotEmpty() }?.videos?.firstOrNull()
        ?: videos.firstOrNull()

    val pickerInitialDir = savedFolders.lastOrNull() ?: videoFolder

    LaunchedEffect(Unit) {
        val (loadedFolders, loadedExcluded) = withContext(Dispatchers.IO) {
            Pair(loadSavedVideoFolders(videoFolder), loadExcludedFolderKeys())
        }
        savedFolders = loadedFolders
        excludedKeys = loadedExcluded
        foldersLoaded = true
    }

    LaunchedEffect(foldersLoaded, savedFolders, excludedKeys, refreshTrigger) {
        if (!foldersLoaded) return@LaunchedEffect
        isScanning = true
        val (scanned, grouped) = withContext(Dispatchers.IO) {
            buildMultiFolderGroups(savedFolders, excludedKeys)
        }
        videos = scanned
        groups = grouped
        if (selectedFolderId != null && grouped.none { it.id == selectedFolderId }) {
            selectedFolderId = null
        }
        isScanning = false
    }

    LaunchedEffect(videos, groups, activeGroup?.id) {
        if (videos.isEmpty()) return@LaunchedEffect
        val ordered = buildList {
            if (activeGroup != null) {
                addAll(activeGroup.videos)
            } else {
                groups.forEach { g ->
                    g.videos.firstOrNull()?.let { add(it) }
                }
            }
            addAll(videos)
        }.distinctBy { it.absolutePath }.take(120)

        val missing = mutableListOf<Pair<File, File>>()
        for (file in ordered) {
            if (thumbMap.containsKey(file.absolutePath)) continue
            val cacheFile = videoThumbCacheFile(file)
            val cachedBmp = withContext(Dispatchers.IO) { loadThumbImageBitmap(cacheFile) }
            if (cachedBmp != null) {
                thumbMap[file.absolutePath] = cachedBmp
            } else {
                missing.add(file to cacheFile)
            }
        }
        if (missing.isNotEmpty()) {
            extractVideoThumbnailsBatch(missing) { video, bmp ->
                withContext(Dispatchers.Main) {
                    thumbMap[video.absolutePath] = bmp
                }
            }
        }
    }

    LaunchedEffect(errorMessage) {
        if (errorMessage != null) dismissedError = null
    }

    LaunchedEffect(isFullscreen) {
        if (isFullscreen) {
            showSidebarList = false
            controlsVisible = true
            interactionTick++
        } else {
            controlsVisible = true
            showSidebarList = true
        }
    }

    LaunchedEffect(isFullscreen, isPlaying, activeMenu, interactionTick) {
        if (isFullscreen && isPlaying && activeMenu == VideoMenuPanel.NONE) {
            delay(3200L)
            controlsVisible = false
        } else {
            controlsVisible = true
        }
    }

    val videoCanvas = remember(videoPlayer) {
        videoPlayer.createCanvas().apply {
            background = java.awt.Color.BLACK
        }
    }

    val latestTogglePlay by rememberUpdatedState {
        if (currentFile != null) {
            videoPlayer.togglePlayPause()
            controlsVisible = true
            interactionTick++
        }
    }
    val latestToggleFullscreen by rememberUpdatedState {
        onToggleFullscreen()
        controlsVisible = true
        interactionTick++
    }
    val latestWakeControls by rememberUpdatedState {
        controlsVisible = true
        interactionTick++
    }

    val hierarchyListener = remember(videoCanvas, videoPlayer) {
        HierarchyListener { event ->
            if ((event.changeFlags and HierarchyEvent.DISPLAYABILITY_CHANGED.toLong()) != 0L) {
                if (videoCanvas.isDisplayable) {
                    SwingUtilities.invokeLater {
                        if (videoCanvas.isDisplayable && !videoPlayer.isAttached()) {
                            videoPlayer.attachCanvas(videoCanvas)
                            isCanvasAttached = videoPlayer.isAttached()
                        }
                    }
                } else {
                    isCanvasAttached = false
                }
            }
        }
    }

    val mouseListener = remember(videoCanvas) {
        object : MouseAdapter() {
            override fun mouseClicked(e: MouseEvent) {
                if (e.button == MouseEvent.BUTTON1) {
                    if (e.clickCount >= 2) {
                        latestToggleFullscreen()
                    } else {
                        latestTogglePlay()
                    }
                }
            }
        }
    }

    val mouseMotionListener = remember(videoCanvas) {
        object : MouseMotionAdapter() {
            override fun mouseMoved(e: MouseEvent) {
                latestWakeControls()
            }
        }
    }

    DisposableEffect(videoCanvas, videoPlayer) {
        videoCanvas.addHierarchyListener(hierarchyListener)
        videoCanvas.addMouseListener(mouseListener)
        videoCanvas.addMouseMotionListener(mouseMotionListener)
        onDispose {
            videoCanvas.removeHierarchyListener(hierarchyListener)
            videoCanvas.removeMouseListener(mouseListener)
            videoCanvas.removeMouseMotionListener(mouseMotionListener)
            if (videoPlayer.isAttached()) {
                videoPlayer.detachCanvas()
            }
            isCanvasAttached = false
        }
    }

    DisposableEffect(showVideoCanvas) {
        onDispose {
            if (showVideoCanvas && videoPlayer.isAttached()) {
                videoPlayer.detachCanvas()
                isCanvasAttached = false
            }
        }
    }

    LaunchedEffect(showVideoCanvas, pendingVideoFile, isCanvasAttached) {
        if (showVideoCanvas && !isCanvasAttached) {
            repeat(30) {
                if (videoCanvas.isDisplayable && !videoPlayer.isAttached()) {
                    withContext(Dispatchers.Main) {
                        videoPlayer.attachCanvas(videoCanvas)
                        isCanvasAttached = videoPlayer.isAttached()
                    }
                }
                if (isCanvasAttached || videoPlayer.isAttached()) {
                    isCanvasAttached = true
                    return@repeat
                }
                delay(35L)
            }
        }
        val next = pendingVideoFile
        if (next != null && showVideoCanvas && (isCanvasAttached || videoPlayer.isAttached())) {
            pendingVideoFile = null
            videoPlayer.loadAndPlay(next)
        }
    }

    fun addFolder(folder: File) {
        val norm = normalizeDir(folder)
        val key = norm.path.lowercase(Locale.ROOT)
        val wasEmpty = savedFolders.isEmpty()

        val newExcluded = excludedKeys.filterNot { it == key }.toSet()
        if (newExcluded.size != excludedKeys.size) {
            excludedKeys = newExcluded
            saveExcludedFolderKeys(newExcluded)
        }

        val existingKeys = savedFolders.map { normalizeDirKey(it) }.toSet()
        if (key !in existingKeys) {
            val updated = savedFolders + norm
            savedFolders = updated
            saveVideoFolders(updated)
            if (wasEmpty) {
                onChangeFolder(norm)
            }
        } else {
            refreshTrigger++
        }
        selectedFolderId = null
        searchQuery = ""
    }

    fun removeFolderGroup(group: VideoFolderGroup) {
        val rootKey = normalizeDirKey(group.sourceRoot)
        val siblingsCount = groups.count { normalizeDirKey(it.sourceRoot) == rootKey }
        if (group.isDirectRoot || siblingsCount <= 1) {
            val updated = savedFolders.filterNot { normalizeDirKey(it) == rootKey }
            savedFolders = updated
            saveVideoFolders(updated)
            val newExcluded = excludedKeys.filterNot { it == group.id || it == rootKey }.toSet()
            if (newExcluded.size != excludedKeys.size) {
                excludedKeys = newExcluded
                saveExcludedFolderKeys(newExcluded)
            }
        } else {
            val newExcluded = excludedKeys + group.id
            excludedKeys = newExcluded
            saveExcludedFolderKeys(newExcluded)
        }
        if (selectedFolderId == group.id) {
            selectedFolderId = null
        }
    }

    fun startVideo(file: File) {
        dismissedError = null
        activeMenu = VideoMenuPanel.NONE
        onBeforePlayVideo()
        if (showVideoCanvas && (isCanvasAttached || videoPlayer.isAttached())) {
            videoPlayer.loadAndPlay(file)
        } else {
            pendingVideoFile = file
        }
        controlsVisible = true
        interactionTick++
    }

    fun playAdjacent(offset: Int) {
        val list = when {
            currentGroup != null && currentGroup.videos.isNotEmpty() -> currentGroup.videos
            trimmedQuery.isNotEmpty() && displayedVideos.isNotEmpty() -> displayedVideos.map { it.second }
            activeGroup != null && activeGroup.videos.isNotEmpty() -> activeGroup.videos
            else -> videos
        }
        if (list.isEmpty()) return
        val curIdx = currentFile?.let { cur ->
            list.indexOfFirst { it.absolutePath == cur.absolutePath }
        } ?: -1
        val nextIdx = if (curIdx < 0) 0 else (curIdx + offset + list.size) % list.size
        startVideo(list[nextIdx])
    }

    fun toggleMute() {
        val target = if (volume > 0.001) 0.0 else lastVolume
        videoPlayer.setVolume(target)
        onSaveVolume(target)
    }

    val safeDuration = durationMs.coerceAtLeast(0L)
    val sliderProgress = if (isSeeking) {
        seekFraction
    } else if (safeDuration > 0L) {
        (positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val displayedPosition = if (isSeeking) {
        (seekFraction * safeDuration).toLong()
    } else {
        positionMs.coerceIn(0L, if (safeDuration > 0L) safeDuration else positionMs.coerceAtLeast(0L))
    }

    val volumeIcon = when {
        volume <= 0.001 -> Icons.Rounded.VolumeOff
        volume < 0.5 -> Icons.Rounded.VolumeDown
        else -> Icons.Rounded.VolumeUp
    }

    val headerTitle = activeGroup?.name ?: "List Video"
    val headerSubtitle = when {
        !foldersLoaded || isScanning -> "Lagi nyariin video..."
        activeGroup != null -> "${activeGroup.videos.size} video siap putar"
        groups.isEmpty() -> "Masih kosong nih"
        hasMultipleGroups -> "${groups.size} folder • ${videos.size} tontonan"
        else -> "1 folder • ${videos.size} tontonan"
    }
    val searchPlaceholder = when {
        activeGroup != null -> "Nyari apa di ${activeGroup.name}?"
        groups.isNotEmpty() -> "Nyari folder atau video apa?"
        else -> "Mau nyari video apa nih?"
    }

    val playingFolderLabel = currentGroup?.takeIf { hasMultipleGroups }?.name
    val topMetaText = currentFile?.let { file ->
        val base = "${file.extension.uppercase(Locale.ROOT)} • ${formatFileSize(file.length())}"
        if (playingFolderLabel != null) "$playingFolderLabel • $base" else base
    } ?: "Klik video di kiri buat gas nonton nih"

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isFullscreen) Color.Black else Color.Transparent)
            .focusRequester(focusRequester)
            .onPreviewKeyEvent { event ->
                if (isSearchFocused || event.type != KeyEventType.KeyDown) {
                    false
                } else {
                    when (event.key) {
                        Key.Spacebar -> {
                            if (currentFile != null) {
                                videoPlayer.togglePlayPause()
                                controlsVisible = true
                                interactionTick++
                                true
                            } else {
                                false
                            }
                        }
                        Key.DirectionLeft -> {
                            if (currentFile != null) {
                                videoPlayer.seekRelative(-10_000L)
                                controlsVisible = true
                                interactionTick++
                                true
                            } else {
                                false
                            }
                        }
                        Key.DirectionRight -> {
                            if (currentFile != null) {
                                videoPlayer.seekRelative(10_000L)
                                controlsVisible = true
                                interactionTick++
                                true
                            } else {
                                false
                            }
                        }
                        Key.F -> {
                            onToggleFullscreen()
                            true
                        }
                        Key.M -> {
                            toggleMute()
                            true
                        }
                        else -> false
                    }
                }
            }
    ) {
        AnimatedVisibility(
            visible = !isFullscreen && showSidebarList,
            enter = fadeIn(animationSpec = tween<Float>(120)),
            exit = fadeOut(animationSpec = tween<Float>(100))
        ) {
            Row(modifier = Modifier.fillMaxHeight()) {
                Column(
                    modifier = Modifier
                        .width(292.dp)
                        .fillMaxHeight()
                        .background(palette.surfaceBg.copy(alpha = 0.72f))
                        .padding(horizontal = 14.dp, vertical = 14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (activeGroup != null) {
                                VideoIconButton(
                                    icon = Icons.Rounded.ChevronLeft,
                                    contentDescription = "Balik ke list folder",
                                    palette = palette,
                                    size = 28.dp,
                                    iconSize = 19.dp,
                                    onClick = {
                                        selectedFolderId = null
                                        searchQuery = ""
                                    }
                                )
                                Spacer(Modifier.width(6.dp))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = headerTitle,
                                    color = palette.primaryText,
                                    fontSize = if (activeGroup != null) 15.5.sp else 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = headerSubtitle,
                                    color = palette.secondaryText,
                                    fontSize = 11.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            VideoIconButton(
                                icon = Icons.Rounded.Refresh,
                                contentDescription = "Refresh dulu",
                                palette = palette,
                                size = 30.dp,
                                iconSize = 17.dp,
                                onClick = { refreshTrigger++ }
                            )
                            if (activeGroup == null) {
                                VideoPillButton(
                                    label = "Tambah",
                                    icon = Icons.Rounded.Add,
                                    palette = palette,
                                    onClick = { chooseVideoFolder(pickerInitialDir, ::addFolder) }
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(34.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(palette.capsuleBg)
                            .border(
                                1.dp,
                                if (isSearchFocused) palette.selectedBorder else palette.border,
                                RoundedCornerShape(9.dp)
                            )
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.Search,
                            contentDescription = null,
                            tint = if (isSearchFocused) palette.primaryText else palette.mutedText,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(7.dp))
                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = searchPlaceholder,
                                    color = palette.mutedText,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                textStyle = LocalTextStyle.current.copy(
                                    color = palette.primaryText,
                                    fontSize = 12.sp
                                ),
                                cursorBrush = SolidColor(palette.primaryText),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .onFocusChanged { isSearchFocused = it.isFocused }
                            )
                        }
                        if (searchQuery.isNotEmpty()) {
                            VideoIconButton(
                                icon = Icons.Rounded.Close,
                                contentDescription = "Bersihin",
                                palette = palette,
                                size = 20.dp,
                                iconSize = 13.dp,
                                onClick = { searchQuery = "" }
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    HorizontalDivider(thickness = 1.dp, color = palette.border)
                    Spacer(Modifier.height(8.dp))

                    if (groups.isEmpty() && !isScanning && foldersLoaded) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    Icons.Rounded.Movie,
                                    contentDescription = null,
                                    tint = palette.mutedText,
                                    modifier = Modifier.size(40.dp)
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = "Yah, foldernya masih kosong melompong nih",
                                    color = palette.primaryText,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Gas masukin MP4, MKV, AVI, MOV, atau WEBM ya",
                                    color = palette.mutedText,
                                    fontSize = 11.sp,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.height(12.dp))
                                VideoPillButton(
                                    label = "Yuk tambah folder",
                                    icon = Icons.Rounded.Add,
                                    palette = palette,
                                    onClick = { chooseVideoFolder(pickerInitialDir, ::addFolder) }
                                )
                            }
                        }
                    } else if (showFolderList) {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                            contentPadding = PaddingValues(bottom = 10.dp)
                        ) {
                            items(groups, key = { it.id }) { group ->
                                val containsCurrent = currentGroup?.id == group.id
                                val coverBitmap = group.videos.firstNotNullOfOrNull { thumbMap[it.absolutePath] }
                                VideoFolderItem(
                                    group = group,
                                    coverBitmap = coverBitmap,
                                    containsCurrent = containsCurrent,
                                    isPlaying = containsCurrent && isPlaying,
                                    palette = palette,
                                    onClick = {
                                        selectedFolderId = group.id
                                        searchQuery = ""
                                    },
                                    onRemove = { removeFolderGroup(group) }
                                )
                            }
                        }
                    } else if (displayedVideos.isEmpty() && !isScanning) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    if (trimmedQuery.isNotEmpty()) Icons.Rounded.Search else Icons.Rounded.Movie,
                                    contentDescription = null,
                                    tint = palette.mutedText,
                                    modifier = Modifier.size(36.dp)
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = if (trimmedQuery.isNotEmpty()) {
                                        "Waduh, videonya nggak ketemu nih"
                                    } else {
                                        "Isi folder ini masih kosong nih"
                                    },
                                    color = palette.primaryText,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            contentPadding = PaddingValues(bottom = 10.dp)
                        ) {
                            items(displayedVideos, key = { it.second.absolutePath }) { (groupLabel, file) ->
                                val isSelected = currentFile?.absolutePath == file.absolutePath
                                VideoListItem(
                                    file = file,
                                    thumbnailBitmap = thumbMap[file.absolutePath],
                                    folderLabel = groupLabel?.name,
                                    isSelected = isSelected,
                                    isPlaying = isSelected && isPlaying,
                                    palette = palette,
                                    onClick = { startVideo(file) }
                                )
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .fillMaxHeight()
                        .background(palette.border)
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .background(Color.Black)
        ) {
            if (!isFullscreen) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .background(palette.capsuleBg)
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    VideoIconButton(
                        icon = if (showSidebarList) Icons.Rounded.ChevronLeft else Icons.Rounded.FormatListBulleted,
                        contentDescription = if (showSidebarList) "Umpetin list" else "Munculin list",
                        palette = palette,
                        size = 30.dp,
                        iconSize = 18.dp,
                        onClick = { showSidebarList = !showSidebarList }
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = currentFile?.nameWithoutExtension ?: "Layar Nonton",
                            color = palette.primaryText,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = topMetaText,
                            color = palette.mutedText,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (currentFile != null) {
                        VideoIconButton(
                            icon = Icons.Rounded.Stop,
                            contentDescription = "Udahin dulu",
                            palette = palette,
                            size = 30.dp,
                            iconSize = 17.dp,
                            onClick = {
                                activeMenu = VideoMenuPanel.NONE
                                videoPlayer.stopAndRelease()
                            }
                        )
                    }
                }
                HorizontalDivider(thickness = 1.dp, color = palette.border)
            }

            if (errorMessage != null && errorMessage != dismissedError) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF3A161A))
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = Color(0xFFFF8A8A),
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = errorMessage ?: "",
                        color = Color(0xFFFFD8D8),
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    VideoIconButton(
                        icon = Icons.Rounded.Close,
                        contentDescription = "Tutup",
                        palette = palette,
                        size = 24.dp,
                        iconSize = 14.dp,
                        onClick = { dismissedError = errorMessage }
                    )
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(Color.Black),
                contentAlignment = Alignment.Center
            ) {
                if (showVideoCanvas) {
                    SwingPanel(
                        background = Color.Black,
                        factory = { videoCanvas },
                        modifier = Modifier.fillMaxSize(),
                        update = { canvas ->
                            if (canvas.isDisplayable && !videoPlayer.isAttached()) {
                                SwingUtilities.invokeLater {
                                    if (canvas.isDisplayable && !videoPlayer.isAttached()) {
                                        videoPlayer.attachCanvas(canvas)
                                        isCanvasAttached = videoPlayer.isAttached()
                                    }
                                }
                            }
                        }
                    )
                } else if (currentFile != null && !isCanvasVisible) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            Icons.Rounded.Movie,
                            contentDescription = null,
                            tint = palette.mutedText,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "Tutup popup-nya dulu biar videonya nongol lagi",
                            color = palette.secondaryText,
                            fontSize = 12.5.sp
                        )
                    }
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(68.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(palette.surfaceBg)
                                .border(1.dp, palette.border, RoundedCornerShape(18.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.VideoLibrary,
                                contentDescription = null,
                                tint = palette.primaryText,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = "Aduh belum ada video yang diputar nih",
                            color = palette.primaryText,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Gas pilih video di samping atau tambahin folder baru dulu yuk",
                            color = palette.secondaryText,
                            fontSize = 12.5.sp,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(16.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            VideoPillButton(
                                label = "Tambah Folder",
                                icon = Icons.Rounded.Add,
                                palette = palette,
                                onClick = { chooseVideoFolder(pickerInitialDir, ::addFolder) }
                            )
                            if (firstVideo != null) {
                                VideoPillButton(
                                    label = "Gas tonton pertama",
                                    icon = Icons.Rounded.PlayArrow,
                                    palette = palette,
                                    onClick = { startVideo(firstVideo) }
                                )
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = (!isFullscreen || controlsVisible) && activeMenu != VideoMenuPanel.NONE,
                enter = fadeIn(animationSpec = tween<Float>(140)) + expandVertically(animationSpec = tween(160)),
                exit = fadeOut(animationSpec = tween<Float>(110)) + shrinkVertically(animationSpec = tween(140))
            ) {
                VideoPopupPanel(
                    activeMenu = activeMenu,
                    speed = speed,
                    audioTracks = audioTracks,
                    subTracks = subTracks,
                    palette = palette,
                    onSelectSpeed = { value ->
                        videoPlayer.setSpeed(value)
                        activeMenu = VideoMenuPanel.NONE
                        interactionTick++
                    },
                    onSelectAudio = { id ->
                        videoPlayer.selectAudioTrack(id)
                        activeMenu = VideoMenuPanel.NONE
                        interactionTick++
                    },
                    onSelectSubtitle = { id ->
                        videoPlayer.selectSubtitleTrack(id)
                        activeMenu = VideoMenuPanel.NONE
                        interactionTick++
                    },
                    onAddExternalSubtitle = {
                        val initialDir = currentFile?.parentFile ?: pickerInitialDir
                        chooseSubtitleFile(initialDir) { subFile ->
                            videoPlayer.addExternalSubtitle(subFile)
                            activeMenu = VideoMenuPanel.NONE
                        }
                    },
                    onClose = { activeMenu = VideoMenuPanel.NONE }
                )
            }

            AnimatedVisibility(
                visible = !isFullscreen || controlsVisible,
                enter = fadeIn(animationSpec = tween<Float>(150)) + expandVertically(animationSpec = tween(160)),
                exit = fadeOut(animationSpec = tween<Float>(130)) + shrinkVertically(animationSpec = tween(150))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.capsuleBg)
                        .border(width = 1.dp, color = palette.border)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = formatVideoTime(displayedPosition),
                            color = palette.secondaryText,
                            fontSize = 11.sp,
                            textAlign = TextAlign.End,
                            modifier = Modifier.width(52.dp)
                        )
                        VideoThinSlider(
                            value = sliderProgress,
                            enabled = currentFile != null && safeDuration > 0L,
                            onValueChange = { fraction ->
                                isSeeking = true
                                seekFraction = fraction
                                interactionTick++
                            },
                            onValueChangeFinished = { fraction ->
                                if (safeDuration > 0L) {
                                    videoPlayer.seekTo((fraction * safeDuration).toLong())
                                }
                                isSeeking = false
                                interactionTick++
                            },
                            activeColor = palette.primaryText,
                            inactiveColor = palette.border,
                            thumbColor = palette.primaryText,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = formatVideoTime(safeDuration),
                            color = palette.secondaryText,
                            fontSize = 11.sp,
                            textAlign = TextAlign.Start,
                            modifier = Modifier.width(52.dp)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            VideoIconButton(
                                icon = Icons.Rounded.SkipPrevious,
                                contentDescription = "Video sebelumnya",
                                palette = palette,
                                size = 32.dp,
                                iconSize = 20.dp,
                                onClick = { playAdjacent(-1) }
                            )
                            VideoIconButton(
                                icon = Icons.Rounded.Replay10,
                                contentDescription = "Ulang 10 detik",
                                palette = palette,
                                size = 32.dp,
                                iconSize = 18.dp,
                                onClick = {
                                    if (currentFile != null) videoPlayer.seekRelative(-10_000L)
                                    interactionTick++
                                }
                            )
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(palette.accentBg)
                                    .clickable {
                                        if (currentFile == null && firstVideo != null) {
                                            startVideo(firstVideo)
                                        } else {
                                            videoPlayer.togglePlayPause()
                                            interactionTick++
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (isPlaying) "Rehat bentar" else "Gas putar",
                                    tint = palette.accentContent,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            VideoIconButton(
                                icon = Icons.Rounded.Forward10,
                                contentDescription = "Skip 10 detik",
                                palette = palette,
                                size = 32.dp,
                                iconSize = 18.dp,
                                onClick = {
                                    if (currentFile != null) videoPlayer.seekRelative(10_000L)
                                    interactionTick++
                                }
                            )
                            VideoIconButton(
                                icon = Icons.Rounded.SkipNext,
                                contentDescription = "Lanjut video berikutnya",
                                palette = palette,
                                size = 32.dp,
                                iconSize = 20.dp,
                                onClick = { playAdjacent(1) }
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            VideoPillButton(
                                label = formatSpeed(speed),
                                icon = Icons.Rounded.Speed,
                                palette = palette,
                                active = activeMenu == VideoMenuPanel.SPEED,
                                onClick = {
                                    activeMenu = if (activeMenu == VideoMenuPanel.SPEED) {
                                        VideoMenuPanel.NONE
                                    } else {
                                        VideoMenuPanel.SPEED
                                    }
                                    interactionTick++
                                }
                            )
                            VideoIconButton(
                                icon = Icons.Rounded.Audiotrack,
                                contentDescription = "Pilihan audio",
                                palette = palette,
                                active = activeMenu == VideoMenuPanel.AUDIO,
                                size = 32.dp,
                                iconSize = 18.dp,
                                onClick = {
                                    activeMenu = if (activeMenu == VideoMenuPanel.AUDIO) {
                                        VideoMenuPanel.NONE
                                    } else {
                                        VideoMenuPanel.AUDIO
                                    }
                                    interactionTick++
                                }
                            )
                            VideoIconButton(
                                icon = Icons.Rounded.Subtitles,
                                contentDescription = "Subtitle",
                                palette = palette,
                                active = activeMenu == VideoMenuPanel.SUBTITLE,
                                size = 32.dp,
                                iconSize = 18.dp,
                                onClick = {
                                    activeMenu = if (activeMenu == VideoMenuPanel.SUBTITLE) {
                                        VideoMenuPanel.NONE
                                    } else {
                                        VideoMenuPanel.SUBTITLE
                                    }
                                    interactionTick++
                                }
                            )
                            VideoIconButton(
                                icon = volumeIcon,
                                contentDescription = "Atur suara",
                                palette = palette,
                                size = 32.dp,
                                iconSize = 18.dp,
                                onClick = { toggleMute() }
                            )
                            VideoThinSlider(
                                value = volume.toFloat(),
                                onValueChange = { frac ->
                                    val next = frac.toDouble().coerceIn(0.0, 1.0)
                                    videoPlayer.setVolume(next)
                                    if (next > 0.001) lastVolume = next
                                    onSaveVolume(next)
                                    interactionTick++
                                },
                                activeColor = palette.primaryText,
                                inactiveColor = palette.border,
                                thumbColor = palette.primaryText,
                                modifier = Modifier.width(84.dp)
                            )
                            VideoIconButton(
                                icon = if (isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                                contentDescription = if (isFullscreen) "Balik normal" else "Layar penuh",
                                palette = palette,
                                size = 32.dp,
                                iconSize = 20.dp,
                                onClick = {
                                    activeMenu = VideoMenuPanel.NONE
                                    onToggleFullscreen()
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VideoFolderItem(
    group: VideoFolderGroup,
    coverBitmap: ImageBitmap?,
    containsCurrent: Boolean,
    isPlaying: Boolean,
    palette: VideoPalette,
    onClick: () -> Unit,
    onRemove: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()

    val bg = when {
        containsCurrent -> palette.selectedBg
        hovered -> palette.hoverBg
        else -> Color.Transparent
    }
    val borderColor = when {
        containsCurrent -> palette.selectedBorder
        hovered -> palette.border
        else -> Color.Transparent
    }
    val iconVector = when {
        isPlaying -> Icons.Rounded.Pause
        containsCurrent -> Icons.Rounded.PlayArrow
        hovered -> Icons.Rounded.FolderOpen
        else -> Icons.Rounded.Folder
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(10.dp))
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (coverBitmap != null) {
            Box(
                modifier = Modifier
                    .width(56.dp)
                    .height(34.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .border(
                        1.dp,
                        if (containsCurrent) palette.accentBg else palette.border.copy(alpha = 0.6f),
                        RoundedCornerShape(7.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    bitmap = coverBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = if (containsCurrent) 0.52f else 0.34f))
                )
                Icon(
                    iconVector,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (containsCurrent) palette.accentBg else palette.capsuleBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    iconVector,
                    contentDescription = null,
                    tint = if (containsCurrent) palette.accentContent else palette.primaryText.copy(alpha = 0.85f),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = group.name,
                color = palette.primaryText,
                fontSize = 12.5.sp,
                fontWeight = if (containsCurrent || hovered) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (containsCurrent) "${group.videos.size} video • Lagi diputar" else "${group.videos.size} video",
                color = if (containsCurrent) palette.secondaryText else palette.mutedText,
                fontSize = 10.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (hovered) {
            VideoIconButton(
                icon = Icons.Rounded.Close,
                contentDescription = "Cabut dari list",
                palette = palette,
                size = 24.dp,
                iconSize = 14.dp,
                onClick = onRemove
            )
            Spacer(Modifier.width(2.dp))
        }
        Icon(
            Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = if (hovered || containsCurrent) palette.primaryText else palette.mutedText,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun VideoPopupPanel(
    activeMenu: VideoMenuPanel,
    speed: Double,
    audioTracks: List<MediaStreamTrack>,
    subTracks: List<MediaStreamTrack>,
    palette: VideoPalette,
    onSelectSpeed: (Double) -> Unit,
    onSelectAudio: (Int) -> Unit,
    onSelectSubtitle: (Int?) -> Unit,
    onAddExternalSubtitle: () -> Unit,
    onClose: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.surfaceBg)
            .border(width = 1.dp, color = palette.selectedBorder)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = when (activeMenu) {
                    VideoMenuPanel.SPEED -> "Mau secepet apa nih?"
                    VideoMenuPanel.AUDIO -> "Mau pake audio yang mana?"
                    VideoMenuPanel.SUBTITLE -> "Pilih subtitle biar makin paham"
                    VideoMenuPanel.NONE -> ""
                },
                color = palette.primaryText,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (activeMenu == VideoMenuPanel.SUBTITLE) {
                    VideoPillButton(
                        label = "Tambah .SRT/.ASS",
                        icon = Icons.Rounded.Add,
                        palette = palette,
                        onClick = onAddExternalSubtitle
                    )
                }
                VideoIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = "Tutup",
                    palette = palette,
                    size = 24.dp,
                    iconSize = 14.dp,
                    onClick = onClose
                )
            }
        }

        when (activeMenu) {
            VideoMenuPanel.SPEED -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SPEED_OPTIONS.forEach { option ->
                        val isSelected = kotlin.math.abs(speed - option) < 0.01
                        VideoPillButton(
                            label = formatSpeed(option),
                            palette = palette,
                            active = isSelected,
                            onClick = { onSelectSpeed(option) }
                        )
                    }
                }
            }

            VideoMenuPanel.AUDIO -> {
                if (audioTracks.isEmpty()) {
                    Text(
                        text = "Yah, trek audionya nggak kebaca nih",
                        color = palette.mutedText,
                        fontSize = 12.sp
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        audioTracks.forEach { track ->
                            VideoTrackOptionRow(
                                label = track.label.ifBlank { "Audio #${track.id}" },
                                selected = track.selected,
                                palette = palette,
                                onClick = { onSelectAudio(track.id) }
                            )
                        }
                    }
                }
            }

            VideoMenuPanel.SUBTITLE -> {
                val noneSelected = subTracks.none { it.selected }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    VideoTrackOptionRow(
                        label = "Matiin aja",
                        selected = noneSelected,
                        palette = palette,
                        onClick = { onSelectSubtitle(null) }
                    )
                    subTracks.forEach { track ->
                        val suffix = if (track.isExternal) " • File luar" else ""
                        VideoTrackOptionRow(
                            label = track.label.ifBlank { "Subtitle #${track.id}" } + suffix,
                            selected = track.selected,
                            palette = palette,
                            onClick = { onSelectSubtitle(track.id) }
                        )
                    }
                }
            }

            VideoMenuPanel.NONE -> Unit
        }
    }
}

@Composable
private fun VideoTrackOptionRow(
    label: String,
    selected: Boolean,
    palette: VideoPalette,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(
                when {
                    selected -> palette.selectedBg
                    hovered -> palette.hoverBg
                    else -> Color.Transparent
                }
            )
            .border(
                1.dp,
                if (selected) palette.selectedBorder else Color.Transparent,
                RoundedCornerShape(8.dp)
            )
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (selected) palette.primaryText else palette.mutedText,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            color = palette.primaryText,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun VideoListItem(
    file: File,
    thumbnailBitmap: ImageBitmap?,
    folderLabel: String? = null,
    isSelected: Boolean,
    isPlaying: Boolean,
    palette: VideoPalette,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()

    val bg = when {
        isSelected -> palette.selectedBg
        hovered -> palette.hoverBg
        else -> Color.Transparent
    }
    val borderColor = when {
        isSelected -> palette.selectedBorder
        hovered -> palette.border
        else -> Color.Transparent
    }
    val metaText = buildString {
        if (!folderLabel.isNullOrBlank()) {
            append(folderLabel)
            append(" • ")
        }
        append(file.extension.uppercase(Locale.ROOT))
        append(" • ")
        append(formatFileSize(file.length()))
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(9.dp))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(9.dp))
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(68.dp)
                .height(39.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(if (isSelected) palette.accentBg else palette.capsuleBg)
                .border(
                    1.dp,
                    if (isSelected) palette.accentBg else palette.border.copy(alpha = 0.55f),
                    RoundedCornerShape(7.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            if (thumbnailBitmap != null) {
                Image(
                    bitmap = thumbnailBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                if (isSelected) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.45f))
                    )
                    Icon(
                        if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            } else {
                Icon(
                    if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.Movie,
                    contentDescription = null,
                    tint = if (isSelected) palette.accentContent else palette.mutedText,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = file.nameWithoutExtension,
                color = palette.primaryText,
                fontSize = 11.5.sp,
                lineHeight = 14.sp,
                fontWeight = if (isSelected || hovered) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = metaText,
                color = palette.mutedText,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun VideoIconButton(
    icon: ImageVector,
    contentDescription: String,
    palette: VideoPalette,
    active: Boolean = false,
    size: Dp = 32.dp,
    iconSize: Dp = 18.dp,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()

    val bg = when {
        active -> palette.selectedBg
        hovered -> palette.hoverBg
        else -> Color.Transparent
    }
    val borderColor = when {
        active -> palette.selectedBorder
        hovered -> palette.border
        else -> Color.Transparent
    }
    val tint = if (active || hovered) palette.primaryText else palette.secondaryText

    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(8.dp))
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(iconSize)
        )
    }
}

@Composable
private fun VideoPillButton(
    label: String,
    palette: VideoPalette,
    icon: ImageVector? = null,
    active: Boolean = false,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val hoverProgress by animateFloatAsState(
        targetValue = if (hovered || active) 1f else 0f,
        animationSpec = tween<Float>(durationMillis = 140, easing = FastOutSlowInEasing)
    )

    val bg = lerp(palette.surfaceBg, if (active) palette.accentBg else palette.hoverBg, hoverProgress.coerceIn(0f, 1f))
    val fg = if (active) palette.accentContent else palette.primaryText
    val borderColor = lerp(palette.border, if (active) palette.accentBg else palette.selectedBorder, hoverProgress.coerceIn(0f, 1f))

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(8.dp))
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(5.dp))
        }
        Text(
            text = label,
            color = fg,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun VideoThinSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onValueChangeFinished: ((Float) -> Unit)? = null,
    activeColor: Color = Color.White,
    inactiveColor: Color = Color(0x44FFFFFF),
    thumbColor: Color = Color.White
) {
    val clamped = value.coerceIn(0f, 1f)
    val interaction = remember { MutableInteractionSource() }
    val isHovered by interaction.collectIsHoveredAsState()
    var isDragging by remember { mutableStateOf(false) }
    var lastFraction by remember { mutableStateOf(clamped) }

    val latestOnChange by rememberUpdatedState(onValueChange)
    val latestOnFinished by rememberUpdatedState(onValueChangeFinished)

    val trackHeight by animateDpAsState(
        targetValue = if (isHovered || isDragging) 5.dp else 3.dp,
        animationSpec = tween<Dp>(durationMillis = 120, easing = FastOutSlowInEasing)
    )
    val thumbSize by animateDpAsState(
        targetValue = if (isHovered || isDragging) 13.dp else 9.dp,
        animationSpec = tween<Dp>(durationMillis = 120, easing = FastOutSlowInEasing)
    )

    BoxWithConstraints(
        modifier = modifier
            .height(22.dp)
            .hoverable(interaction)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures { offset ->
                    val width = size.width.toFloat().coerceAtLeast(1f)
                    val fraction = (offset.x / width).coerceIn(0f, 1f)
                    lastFraction = fraction
                    latestOnChange(fraction)
                    latestOnFinished?.invoke(fraction)
                }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        isDragging = true
                        val width = size.width.toFloat().coerceAtLeast(1f)
                        val fraction = (offset.x / width).coerceIn(0f, 1f)
                        lastFraction = fraction
                        latestOnChange(fraction)
                    },
                    onDragEnd = {
                        isDragging = false
                        latestOnFinished?.invoke(lastFraction)
                    },
                    onDragCancel = {
                        isDragging = false
                        latestOnFinished?.invoke(lastFraction)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val width = size.width.toFloat().coerceAtLeast(1f)
                        val fraction = (change.position.x / width).coerceIn(0f, 1f)
                        lastFraction = fraction
                        latestOnChange(fraction)
                    }
                )
            },
        contentAlignment = Alignment.CenterStart
    ) {
        val usableWidth = (maxWidth - thumbSize).coerceAtLeast(0.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(trackHeight)
                .clip(CircleShape)
                .background(if (enabled) inactiveColor else inactiveColor.copy(alpha = 0.45f))
        )
        Box(
            modifier = Modifier
                .fillMaxWidth(if (enabled) clamped else 0f)
                .height(trackHeight)
                .clip(CircleShape)
                .background(if (enabled) activeColor else activeColor.copy(alpha = 0.3f))
        )
        if (enabled) {
            Box(
                modifier = Modifier
                    .offset(x = usableWidth * clamped)
                    .size(thumbSize)
                    .clip(CircleShape)
                    .background(thumbColor)
                    .border(1.dp, Color(0x66000000), CircleShape)
            )
        }
    }
}
