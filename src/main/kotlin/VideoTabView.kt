import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.awt.Canvas
import java.awt.event.HierarchyEvent
import java.awt.event.HierarchyListener
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.event.MouseMotionAdapter
import java.io.File
import java.util.Locale
import javax.swing.JFileChooser
import javax.swing.SwingUtilities
import javax.swing.filechooser.FileNameExtensionFilter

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

private fun scanVideoFolder(folder: File): List<File> {
    if (!folder.exists() || !folder.isDirectory) return emptyList()
    return runCatching {
        folder.walkTopDown()
            .maxDepth(3)
            .filter { file ->
                file.isFile && file.extension.lowercase(Locale.ROOT) in VIDEO_EXTENSIONS
            }
            .sortedBy { it.name.lowercase(Locale.ROOT) }
            .toList()
    }.getOrDefault(emptyList())
}

private fun chooseVideoFolder(initial: File, onSelected: (File) -> Unit) {
    SwingUtilities.invokeLater {
        val chooser = JFileChooser(initial.takeIf { it.exists() }).apply {
            dialogTitle = "Pilih Folder Video"
            fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
            isAcceptAllFileFilterUsed = false
        }
        if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION && chooser.selectedFile != null) {
            onSelected(chooser.selectedFile)
        }
    }
}

private fun chooseSubtitleFile(initial: File, onSelected: (File) -> Unit) {
    SwingUtilities.invokeLater {
        val chooser = JFileChooser(initial.takeIf { it.exists() }).apply {
            dialogTitle = "Pilih File Subtitle"
            fileSelectionMode = JFileChooser.FILES_ONLY
            fileFilter = FileNameExtensionFilter(
                "File Subtitle (*.srt, *.ass, *.ssa, *.vtt, *.sub)",
                "srt", "ass", "ssa", "vtt", "sub"
            )
        }
        if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION && chooser.selectedFile != null) {
            onSelected(chooser.selectedFile)
        }
    }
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

    var videos by remember { mutableStateOf<List<File>>(emptyList()) }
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

    var controlsVisible by remember { mutableStateOf(true) }
    var interactionTick by remember { mutableStateOf(0) }

    var isSeeking by remember { mutableStateOf(false) }
    var seekFraction by remember { mutableStateOf(0f) }

    val focusRequester = remember { FocusRequester() }
    val showVideoCanvas = isCanvasVisible && (currentFile != null || pendingVideoFile != null)

    val filteredVideos = remember(videos, searchQuery) {
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) videos
        else videos.filter { it.name.lowercase(Locale.ROOT).contains(q) }
    }

    LaunchedEffect(videoFolder, refreshTrigger) {
        isScanning = true
        videos = withContext(Dispatchers.IO) {
            scanVideoFolder(videoFolder)
        }
        isScanning = false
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
        val list = filteredVideos.ifEmpty { videos }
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
            enter = fadeIn(animationSpec = tween<Float>(180)),
            exit = fadeOut(animationSpec = tween<Float>(140))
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
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = "Daftar Video",
                                color = palette.primaryText,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (isScanning) "Memindai folder..." else "${videos.size} video di ${videoFolder.name.ifBlank { "Video" }}",
                                color = palette.secondaryText,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            VideoIconButton(
                                icon = Icons.Rounded.Refresh,
                                contentDescription = "Refresh",
                                palette = palette,
                                size = 30.dp,
                                iconSize = 17.dp,
                                onClick = { refreshTrigger++ }
                            )
                            VideoIconButton(
                                icon = Icons.Rounded.FolderOpen,
                                contentDescription = "Ganti Folder Video",
                                palette = palette,
                                size = 30.dp,
                                iconSize = 17.dp,
                                onClick = { chooseVideoFolder(videoFolder, onChangeFolder) }
                            )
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
                                Text("Cari video...", color = palette.mutedText, fontSize = 12.sp)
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
                                contentDescription = "Hapus",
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

                    if (filteredVideos.isEmpty() && !isScanning) {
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
                                    text = if (videos.isEmpty()) "Folder video masih kosong" else "Video nggak ketemu",
                                    color = palette.primaryText,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Format didukung: MP4, MKV, AVI, MOV, WEBM",
                                    color = palette.mutedText,
                                    fontSize = 11.sp,
                                    textAlign = TextAlign.Center
                                )
                                if (videos.isEmpty()) {
                                    Spacer(Modifier.height(12.dp))
                                    VideoPillButton(
                                        label = "Pilih Folder Video",
                                        icon = Icons.Rounded.FolderOpen,
                                        palette = palette,
                                        onClick = { chooseVideoFolder(videoFolder, onChangeFolder) }
                                    )
                                }
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            contentPadding = PaddingValues(bottom = 10.dp)
                        ) {
                            items(filteredVideos, key = { it.absolutePath }) { file ->
                                val isSelected = currentFile?.absolutePath == file.absolutePath
                                VideoListItem(
                                    file = file,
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
                        contentDescription = if (showSidebarList) "Sembunyikan Daftar" else "Tampilkan Daftar",
                        palette = palette,
                        size = 30.dp,
                        iconSize = 18.dp,
                        onClick = { showSidebarList = !showSidebarList }
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = currentFile?.nameWithoutExtension ?: "Pemutar Video (libmpv)",
                            color = palette.primaryText,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = currentFile?.let { "${it.extension.uppercase(Locale.ROOT)} • ${formatFileSize(it.length())}" }
                                ?: "Pilih file video di sebelah kiri buat mulai nonton",
                            color = palette.mutedText,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (currentFile != null) {
                        VideoIconButton(
                            icon = Icons.Rounded.Stop,
                            contentDescription = "Hentikan Video",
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
                        contentDescription = "Tutup Error",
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
                            text = "Tutup popup buat ngeliat video lagi",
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
                            text = "Belum ada video diputar",
                            color = palette.primaryText,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Pilih video dari daftar di samping atau ganti folder video kamu",
                            color = palette.secondaryText,
                            fontSize = 12.5.sp,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(16.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            VideoPillButton(
                                label = "Pilih Folder",
                                icon = Icons.Rounded.FolderOpen,
                                palette = palette,
                                onClick = { chooseVideoFolder(videoFolder, onChangeFolder) }
                            )
                            if (videos.isNotEmpty()) {
                                VideoPillButton(
                                    label = "Putar Video Pertama",
                                    icon = Icons.Rounded.PlayArrow,
                                    palette = palette,
                                    onClick = { startVideo(videos.first()) }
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
                        val initialDir = currentFile?.parentFile ?: videoFolder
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
                                contentDescription = "Video Sebelumnya",
                                palette = palette,
                                size = 32.dp,
                                iconSize = 20.dp,
                                onClick = { playAdjacent(-1) }
                            )
                            VideoIconButton(
                                icon = Icons.Rounded.Replay10,
                                contentDescription = "Mundur 10 Detik",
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
                                        if (currentFile == null && videos.isNotEmpty()) {
                                            startVideo(videos.first())
                                        } else {
                                            videoPlayer.togglePlayPause()
                                            interactionTick++
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (isPlaying) "Jeda" else "Putar",
                                    tint = palette.accentContent,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            VideoIconButton(
                                icon = Icons.Rounded.Forward10,
                                contentDescription = "Maju 10 Detik",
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
                                contentDescription = "Video Berikutnya",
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
                                contentDescription = "Trek Audio",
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
                                contentDescription = "Volume",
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
                                contentDescription = if (isFullscreen) "Keluar Fullscreen" else "Fullscreen",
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
                    VideoMenuPanel.SPEED -> "Kecepatan Putar"
                    VideoMenuPanel.AUDIO -> "Pilih Trek Audio"
                    VideoMenuPanel.SUBTITLE -> "Pilih Subtitle"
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
                        label = "Muat .SRT/.ASS",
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
                        text = "Nggak ada trek audio terdeteksi",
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
                        label = "Mati (Off)",
                        selected = noneSelected,
                        palette = palette,
                        onClick = { onSelectSubtitle(null) }
                    )
                    subTracks.forEach { track ->
                        val suffix = if (track.isExternal) " • Eksternal" else ""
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

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(9.dp))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(9.dp))
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(if (isSelected) palette.accentBg else palette.capsuleBg),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.Movie,
                contentDescription = null,
                tint = if (isSelected) palette.accentContent else palette.mutedText,
                modifier = Modifier.size(17.dp)
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = file.nameWithoutExtension,
                color = palette.primaryText,
                fontSize = 12.sp,
                fontWeight = if (isSelected || hovered) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${file.extension.uppercase(Locale.ROOT)} • ${formatFileSize(file.length())}",
                color = palette.mutedText,
                fontSize = 10.5.sp,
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
