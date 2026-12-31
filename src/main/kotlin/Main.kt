import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.window.WindowDraggableArea
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.*
import javafx.application.Platform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.util.prefs.Preferences
import javax.imageio.ImageIO
import javax.swing.JFileChooser
import javax.swing.SwingUtilities
import javax.swing.UIManager

private val prefs: Preferences = Preferences.userRoot().node("music_player_desktop")

private enum class AppTab {
    LIBRARY,
    LYRICS
}

private data class AppPalette(
    val isGlass: Boolean,
    val windowBg: Color,
    val sidebarBg: Color,
    val capsuleBg: Color,
    val surfaceBg: Color,
    val hoverBg: Color,
    val selectedBg: Color,
    val border: Color,
    val primaryText: Color,
    val secondaryText: Color,
    val mutedText: Color,
    val accentBg: Color,
    val accentContent: Color
)

private fun buildPalette(isGlass: Boolean): AppPalette = if (isGlass) {
    AppPalette(
        isGlass = true,
        windowBg = Color(0xE80E0E12),
        sidebarBg = Color(0x6616161C),
        capsuleBg = Color(0xCC191920),
        surfaceBg = Color(0x5522222A),
        hoverBg = Color(0x28FFFFFF),
        selectedBg = Color(0x24FFFFFF),
        border = Color(0x26FFFFFF),
        primaryText = Color(0xFFF5F5F7),
        secondaryText = Color(0xFFB5B5BE),
        mutedText = Color(0xFF7D7D87),
        accentBg = Color(0xFFF5F5F7),
        accentContent = Color(0xFF0A0A0D)
    )
} else {
    AppPalette(
        isGlass = false,
        windowBg = Color(0xFF000000),
        sidebarBg = Color(0xFF080808),
        capsuleBg = Color(0xFF0F0F0F),
        surfaceBg = Color(0xFF141414),
        hoverBg = Color(0x1EFFFFFF),
        selectedBg = Color(0xFF1F1F1F),
        border = Color(0xFF242424),
        primaryText = Color(0xFFFFFFFF),
        secondaryText = Color(0xFFA0A0A5),
        mutedText = Color(0xFF62626A),
        accentBg = Color(0xFFFFFFFF),
        accentContent = Color(0xFF000000)
    )
}

private fun decodeCoverBitmap(bytes: ByteArray?): ImageBitmap? {
    if (bytes == null || bytes.isEmpty()) return null
    return runCatching {
        ImageIO.read(ByteArrayInputStream(bytes))?.toComposeImageBitmap()
    }.getOrNull()
}

private fun chooseMusicFolder(initial: File, onSelected: (File) -> Unit) {
    SwingUtilities.invokeLater {
        val chooser = JFileChooser(initial.takeIf { it.exists() }).apply {
            dialogTitle = "Pilih Folder Musik"
            fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
            isAcceptAllFileFilterUsed = false
        }
        val result = chooser.showOpenDialog(null)
        if (result == JFileChooser.APPROVE_OPTION && chooser.selectedFile != null) {
            onSelected(chooser.selectedFile)
        }
    }
}

fun main() {
    runCatching { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()) }
    runCatching { Platform.startup {} }
    Platform.setImplicitExit(false)

    val audioPlayer = DesktopAudioPlayer()
    val savedVolume = prefs.getDouble("volume", 0.85).coerceIn(0.0, 1.0)
    audioPlayer.setVolume(savedVolume)

    application {
        val windowState = rememberWindowState(
            width = 1040.dp,
            height = 660.dp,
            position = WindowPosition(Alignment.Center)
        )

        val closeApp = {
            audioPlayer.release()
            Platform.exit()
            exitApplication()
        }

        Window(
            onCloseRequest = closeApp,
            state = windowState,
            title = "Music Player",
            undecorated = true,
            transparent = true,
            resizable = true
        ) {
            val isMaximized = windowState.placement == WindowPlacement.Maximized
            val cornerRadius = if (isMaximized) 0.dp else 18.dp

            MaterialTheme(
                colorScheme = darkColorScheme(
                    background = Color.Black,
                    surface = Color(0xFF101012),
                    primary = Color.White,
                    onPrimary = Color.Black,
                    onBackground = Color.White,
                    onSurface = Color.White
                )
            ) {
                DesktopMusicApp(
                    windowScope = this,
                    audioPlayer = audioPlayer,
                    cornerRadius = cornerRadius,
                    isMaximized = isMaximized,
                    onClose = closeApp,
                    onMinimize = { windowState.isMinimized = true },
                    onToggleMaximize = {
                        windowState.placement = if (isMaximized) {
                            WindowPlacement.Floating
                        } else {
                            WindowPlacement.Maximized
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun DesktopMusicApp(
    windowScope: FrameWindowScope,
    audioPlayer: DesktopAudioPlayer,
    cornerRadius: Dp,
    isMaximized: Boolean,
    onClose: () -> Unit,
    onMinimize: () -> Unit,
    onToggleMaximize: () -> Unit
) {
    val scope = rememberCoroutineScope()

    var isGlassMode by remember { mutableStateOf(prefs.getBoolean("glass_mode", true)) }
    val palette = remember(isGlassMode) { buildPalette(isGlassMode) }

    var musicFolder by remember {
        val savedPath = prefs.get("music_folder", null)
        val initial = savedPath?.let { File(it) }?.takeIf { it.exists() && it.isDirectory }
            ?: File(System.getProperty("user.home"), "Music")
        mutableStateOf(initial)
    }

    var tracks by remember { mutableStateOf<List<DesktopTrack>>(emptyList()) }
    var isScanning by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var activeTab by remember { mutableStateOf(AppTab.LIBRARY) }
    var currentTrack by remember { mutableStateOf<DesktopTrack?>(null) }
    var lyricLines by remember { mutableStateOf<List<LrcLine>>(emptyList()) }
    var isShuffle by remember { mutableStateOf(false) }
    var isRepeat by remember { mutableStateOf(false) }
    var lastVolume by remember { mutableStateOf(prefs.getDouble("volume", 0.85).coerceAtLeast(0.1)) }
    var editingTrack by remember { mutableStateOf<DesktopTrack?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    val isPlaying by audioPlayer.isPlaying.collectAsState()
    val positionMs by audioPlayer.positionMs.collectAsState()
    val durationMs by audioPlayer.durationMs.collectAsState()
    val volume by audioPlayer.volume.collectAsState()

    val filteredTracks = remember(tracks, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) tracks
        else tracks.filter {
            it.title.lowercase().contains(q) ||
                it.artist.lowercase().contains(q) ||
                it.album.lowercase().contains(q)
        }
    }

    val activeCoverBitmap by produceState<ImageBitmap?>(null, currentTrack?.coverBytes) {
        value = withContext(Dispatchers.Default) {
            decodeCoverBitmap(currentTrack?.coverBytes)
        }
    }

    val activeLyricIndex = remember(lyricLines, positionMs) {
        LrcParser.findActiveIndex(lyricLines, positionMs)
    }

    fun showStatus(msg: String) {
        statusMessage = msg
        scope.launch {
            delay(2600)
            if (statusMessage == msg) statusMessage = null
        }
    }

    fun reloadLibrary(folder: File = musicFolder) {
        scope.launch {
            isScanning = true
            val scanned = withContext(Dispatchers.IO) {
                DesktopMetadataEditor.scanFolder(folder)
            }
            tracks = scanned
            val curPath = currentTrack?.file?.absolutePath
            if (curPath != null) {
                currentTrack = scanned.find { it.file.absolutePath == curPath } ?: currentTrack
            }
            isScanning = false
        }
    }

    fun playTrack(track: DesktopTrack) {
        currentTrack = track
        audioPlayer.loadAndPlay(track.file)
        scope.launch {
            val rawLrc = withContext(Dispatchers.IO) {
                DesktopMetadataEditor.readLrcText(track.lrcFile)
            }
            lyricLines = LrcParser.parse(rawLrc)
        }
    }

    fun playNext(fromAutoEnd: Boolean = false) {
        if (tracks.isEmpty()) return
        val current = currentTrack
        if (fromAutoEnd && isRepeat && current != null) {
            audioPlayer.seekTo(0L)
            audioPlayer.loadAndPlay(current.file)
            return
        }
        val next = when {
            isShuffle && tracks.size > 1 -> tracks.filter { it.file.absolutePath != current?.file?.absolutePath }.random()
            current == null -> tracks.first()
            else -> {
                val idx = tracks.indexOfFirst { it.file.absolutePath == current.file.absolutePath }
                tracks[(idx + 1) % tracks.size]
            }
        }
        playTrack(next)
    }

    fun playPrevious() {
        if (tracks.isEmpty()) return
        if (positionMs > 4000L) {
            audioPlayer.seekTo(0L)
            return
        }
        val current = currentTrack
        val prev = if (current == null) {
            tracks.first()
        } else {
            val idx = tracks.indexOfFirst { it.file.absolutePath == current.file.absolutePath }
            tracks[if (idx <= 0) tracks.lastIndex else idx - 1]
        }
        playTrack(prev)
    }

    val latestPlayNext by rememberUpdatedState(newValue = { playNext(fromAutoEnd = true) })
    DisposableEffect(audioPlayer) {
        audioPlayer.onTrackEnded = {
            SwingUtilities.invokeLater { latestPlayNext() }
        }
        onDispose {
            audioPlayer.onTrackEnded = null
        }
    }

    LaunchedEffect(musicFolder) {
        reloadLibrary(musicFolder)
    }

    val shape = RoundedCornerShape(cornerRadius)
    val effectiveDuration = if (durationMs > 0L) durationMs else (currentTrack?.durationMs ?: 0L)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(shape)
            .background(palette.windowBg)
            .border(if (isMaximized) 0.dp else 1.dp, palette.border, shape)
    ) {
        // Latar blur ala Apple Music pas mode Glass aktif
        if (palette.isGlass) {
            if (activeCoverBitmap != null) {
                Image(
                    bitmap = activeCoverBitmap!!,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .blur(76.dp)
                        .alpha(0.28f)
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0x99121218),
                                Color(0xCC0D0D11),
                                Color(0xE609090C)
                            )
                        )
                    )
            )
        }

        Column(modifier = Modifier.fillMaxSize()) {
            // Top bar macOS yang bisa di-drag
            with(windowScope) {
                WindowDraggableArea(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MacTrafficLights(
                            onClose = onClose,
                            onMinimize = onMinimize,
                            onToggleMaximize = onToggleMaximize
                        )

                        Spacer(Modifier.width(20.dp))

                        // Search pill rapih
                        Row(
                            modifier = Modifier
                                .widthIn(min = 240.dp, max = 380.dp)
                                .weight(1f, fill = false)
                                .height(32.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.surfaceBg)
                                .border(1.dp, palette.border, RoundedCornerShape(10.dp))
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Rounded.Search,
                                contentDescription = null,
                                tint = palette.mutedText,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                if (searchQuery.isEmpty()) {
                                    Text(
                                        "Cari lagu, artis, album...",
                                        color = palette.mutedText,
                                        fontSize = 12.sp
                                    )
                                }
                                androidx.compose.foundation.text.BasicTextField(
                                    value = searchQuery,
                                    onValueChange = {
                                        searchQuery = it
                                        if (activeTab == AppTab.LYRICS && it.isNotBlank()) {
                                            activeTab = AppTab.LIBRARY
                                        }
                                    },
                                    singleLine = true,
                                    textStyle = LocalTextStyle.current.copy(
                                        color = palette.primaryText,
                                        fontSize = 12.sp
                                    ),
                                    cursorBrush = androidx.compose.ui.graphics.SolidColor(palette.primaryText),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            if (searchQuery.isNotEmpty()) {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = "Hapus",
                                    tint = palette.mutedText,
                                    modifier = Modifier
                                        .size(15.dp)
                                        .clickable { searchQuery = "" }
                                )
                            }
                        }

                        Spacer(Modifier.weight(1f))

                        // Toggle Glass / OLED Solid
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.surfaceBg)
                                .border(1.dp, palette.border, RoundedCornerShape(10.dp))
                                .padding(3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ModePill(
                                label = "Glass",
                                icon = Icons.Rounded.AutoAwesome,
                                selected = isGlassMode,
                                palette = palette,
                                onClick = {
                                    isGlassMode = true
                                    prefs.putBoolean("glass_mode", true)
                                }
                            )
                            ModePill(
                                label = "OLED",
                                icon = Icons.Rounded.DarkMode,
                                selected = !isGlassMode,
                                palette = palette,
                                onClick = {
                                    isGlassMode = false
                                    prefs.putBoolean("glass_mode", false)
                                }
                            )
                        }

                        Spacer(Modifier.width(8.dp))

                        TopIconButton(
                            icon = Icons.Rounded.Refresh,
                            tooltip = "Refresh",
                            palette = palette,
                            onClick = { reloadLibrary() }
                        )
                        TopIconButton(
                            icon = Icons.Rounded.FolderOpen,
                            tooltip = "Pilih Folder",
                            palette = palette,
                            onClick = {
                                chooseMusicFolder(musicFolder) { selected ->
                                    musicFolder = selected
                                    prefs.put("music_folder", selected.absolutePath)
                                }
                            }
                        )
                    }
                }
            }

            HorizontalDivider(thickness = 1.dp, color = palette.border)

            // Area tengah: Sidebar + Konten Utama
            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                // Sidebar kiri ala Finder / Apple Music
                Column(
                    modifier = Modifier
                        .width(210.dp)
                        .fillMaxHeight()
                        .background(palette.sidebarBg)
                        .padding(horizontal = 12.dp, vertical = 16.dp)
                ) {
                    Text(
                        text = "Music",
                        color = palette.primaryText,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.5).sp,
                        modifier = Modifier.padding(horizontal = 10.dp)
                    )
                    Text(
                        text = "Desktop Edition",
                        color = palette.mutedText,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp)
                    )

                    Spacer(Modifier.height(20.dp))

                    Text(
                        text = "PUSTAKA",
                        color = palette.mutedText,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.8.sp,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )

                    SidebarItem(
                        icon = Icons.Rounded.LibraryMusic,
                        label = "Semua Lagu",
                        selected = activeTab == AppTab.LIBRARY,
                        palette = palette,
                        onClick = { activeTab = AppTab.LIBRARY }
                    )
                    Spacer(Modifier.height(4.dp))
                    SidebarItem(
                        icon = Icons.Rounded.Lyrics,
                        label = "Lirik",
                        selected = activeTab == AppTab.LYRICS,
                        palette = palette,
                        onClick = { activeTab = AppTab.LYRICS }
                    )

                    Spacer(Modifier.weight(1f))

                    // Info folder aktif
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.surfaceBg)
                            .border(1.dp, palette.border, RoundedCornerShape(12.dp))
                            .padding(12.dp)
                    ) {
                        Text(
                            text = musicFolder.name.ifBlank { "Music" },
                            color = palette.primaryText,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (isScanning) "Memindai..." else "${tracks.size} lagu",
                            color = palette.secondaryText,
                            fontSize = 11.sp
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "Ganti Folder",
                            color = palette.primaryText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(palette.hoverBg)
                                .clickable {
                                    chooseMusicFolder(musicFolder) { selected ->
                                        musicFolder = selected
                                        prefs.put("music_folder", selected.absolutePath)
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .fillMaxHeight()
                        .background(palette.border)
                )

                // Konten kanan
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (activeTab) {
                        AppTab.LIBRARY -> LibraryView(
                            tracks = filteredTracks,
                            currentTrack = currentTrack,
                            isPlaying = isPlaying,
                            isScanning = isScanning,
                            palette = palette,
                            onSelectTrack = { playTrack(it) },
                            onEditTrack = { editingTrack = it },
                            onPickFolder = {
                                chooseMusicFolder(musicFolder) { selected ->
                                    musicFolder = selected
                                    prefs.put("music_folder", selected.absolutePath)
                                }
                            }
                        )

                        AppTab.LYRICS -> LyricsView(
                            track = currentTrack,
                            coverBitmap = activeCoverBitmap,
                            lines = lyricLines,
                            activeIndex = activeLyricIndex,
                            palette = palette,
                            onSeek = { audioPlayer.seekTo(it) }
                        )
                    }

                    // Toast mini melayang
                    if (statusMessage != null) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 14.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(palette.capsuleBg)
                                .border(1.dp, palette.border, RoundedCornerShape(20.dp))
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = statusMessage!!,
                                color = palette.primaryText,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }

            // Floating Capsule Player Bar ala iOS / Apple Music
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 12.dp)
            ) {
                FloatingCapsulePlayer(
                    track = currentTrack,
                    coverBitmap = activeCoverBitmap,
                    isPlaying = isPlaying,
                    positionMs = positionMs,
                    durationMs = effectiveDuration,
                    volume = volume,
                    isShuffle = isShuffle,
                    isRepeat = isRepeat,
                    isLyricsOpen = activeTab == AppTab.LYRICS,
                    palette = palette,
                    onTogglePlayPause = {
                        if (currentTrack == null && tracks.isNotEmpty()) {
                            playTrack(tracks.first())
                        } else {
                            audioPlayer.togglePlayPause()
                        }
                    },
                    onPrevious = { playPrevious() },
                    onNext = { playNext(fromAutoEnd = false) },
                    onToggleShuffle = { isShuffle = !isShuffle },
                    onToggleRepeat = { isRepeat = !isRepeat },
                    onSeek = { audioPlayer.seekTo(it) },
                    onVolumeChange = {
                        audioPlayer.setVolume(it)
                        if (it > 0.0) lastVolume = it
                        prefs.putDouble("volume", it)
                    },
                    onToggleMute = {
                        val target = if (volume > 0.0) 0.0 else lastVolume
                        audioPlayer.setVolume(target)
                        prefs.putDouble("volume", target)
                    },
                    onToggleLyrics = {
                        activeTab = if (activeTab == AppTab.LYRICS) AppTab.LIBRARY else AppTab.LYRICS
                    },
                    onEditCurrent = {
                        currentTrack?.let { editingTrack = it }
                    }
                )
            }
        }
    }

    // Dialog Edit Metadata (otomatis lepas lock Windows sebelum simpan!)
    editingTrack?.let { target ->
        EditMetadataDialog(
            track = target,
            palette = palette,
            onDismiss = { editingTrack = null },
            onSave = { newTitle, newArtist, newAlbum ->
                editingTrack = null
                scope.launch {
                    val isCurrent = currentTrack?.file?.absolutePath == target.file.absolutePath
                    if (isCurrent) {
                        audioPlayer.stopAndReleaseFile()
                        withContext(Dispatchers.IO) { delay(250) }
                    }
                    val result = withContext(Dispatchers.IO) {
                        DesktopMetadataEditor.updateMetadata(
                            file = target.file,
                            title = newTitle,
                            artist = newArtist,
                            album = newAlbum
                        )
                    }
                    if (result.isSuccess) {
                        val updated = withContext(Dispatchers.IO) {
                            DesktopMetadataEditor.readTrack(target.file)
                        }
                        tracks = tracks.map {
                            if (it.file.absolutePath == updated.file.absolutePath) updated else it
                        }
                        if (isCurrent) {
                            currentTrack = updated
                        }
                        showStatus("Metadata disimpan!")
                    } else {
                        showStatus("Gagal simpan: ${result.exceptionOrNull()?.message ?: "file dikunci"}")
                    }
                }
            }
        )
    }
}

@Composable
private fun MacTrafficLights(
    onClose: () -> Unit,
    onMinimize: () -> Unit,
    onToggleMaximize: () -> Unit
) {
    val groupInteraction = remember { MutableInteractionSource() }
    val isHovered by groupInteraction.collectIsHoveredAsState()

    Row(
        modifier = Modifier.hoverable(groupInteraction),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TrafficDot(color = Color(0xFFFF5F57), hovered = isHovered, onClick = onClose)
        TrafficDot(color = Color(0xFFFEBC2E), hovered = isHovered, onClick = onMinimize)
        TrafficDot(color = Color(0xFF28C840), hovered = isHovered, onClick = onToggleMaximize)
    }
}

@Composable
private fun TrafficDot(color: Color, hovered: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(12.dp)
            .clip(CircleShape)
            .background(if (hovered) color else color.copy(alpha = 0.88f))
            .clickable(onClick = onClick)
    )
}

@Composable
private fun ModePill(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    palette: AppPalette,
    onClick: () -> Unit
) {
    val bg by animateColorAsState(
        targetValue = if (selected) palette.accentBg else Color.Transparent,
        animationSpec = tween(180)
    )
    val fg = if (selected) palette.accentContent else palette.secondaryText
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(7.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(13.dp))
        Text(label, color = fg, fontSize = 11.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun TopIconButton(
    icon: ImageVector,
    tooltip: String,
    palette: AppPalette,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(RoundedCornerShape(8.dp))
            .hoverable(remember { MutableInteractionSource() })
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = tooltip, tint = palette.secondaryText, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun SidebarItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    palette: AppPalette,
    onClick: () -> Unit
) {
    val bg = if (selected) palette.selectedBg else Color.Transparent
    val fg = if (selected) palette.primaryText else palette.secondaryText
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(
            text = label,
            color = fg,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}

@Composable
private fun LibraryView(
    tracks: List<DesktopTrack>,
    currentTrack: DesktopTrack?,
    isPlaying: Boolean,
    isScanning: Boolean,
    palette: AppPalette,
    onSelectTrack: (DesktopTrack) -> Unit,
    onEditTrack: (DesktopTrack) -> Unit,
    onPickFolder: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 18.dp)
    ) {
        Text(
            text = "Semua Lagu",
            color = palette.primaryText,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.6).sp
        )
        Text(
            text = if (isScanning) "Lagi nyari lagu di foldermu..." else "${tracks.size} track siap diputer (.mp3, .m4a, .wav)",
            color = palette.secondaryText,
            fontSize = 12.sp
        )

        Spacer(Modifier.height(14.dp))

        if (tracks.isEmpty() && !isScanning) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = palette.mutedText,
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Belum ada lagu di folder ini",
                        color = palette.primaryText,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Pilih folder lain yang ada file MP3, M4A, atau WAV ya",
                        color = palette.secondaryText,
                        fontSize = 12.sp
                    )
                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = onPickFolder,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.accentBg,
                            contentColor = palette.accentContent
                        ),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Pilih Folder Musik", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        } else {
            // Header kolom ala macOS
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Spacer(Modifier.width(48.dp))
                Text("JUDUL", color = palette.mutedText, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1.4f))
                Text("ARTIS", color = palette.mutedText, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text("ALBUM", color = palette.mutedText, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(0.9f))
                Text("DURASI", color = palette.mutedText, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(54.dp))
                Spacer(Modifier.width(34.dp))
            }
            HorizontalDivider(thickness = 1.dp, color = palette.border)
            Spacer(Modifier.height(4.dp))

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                itemsIndexed(tracks, key = { _, t -> t.file.absolutePath }) { _, track ->
                    val isSelected = currentTrack?.file?.absolutePath == track.file.absolutePath
                    TrackRow(
                        track = track,
                        isSelected = isSelected,
                        isPlaying = isSelected && isPlaying,
                        palette = palette,
                        onClick = { onSelectTrack(track) },
                        onEdit = { onEditTrack(track) }
                    )
                }
            }
        }
    }
}

@Composable
private fun TrackRow(
    track: DesktopTrack,
    isSelected: Boolean,
    isPlaying: Boolean,
    palette: AppPalette,
    onClick: () -> Unit,
    onEdit: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val cover by produceState<ImageBitmap?>(null, track.file.absolutePath, track.coverBytes) {
        value = withContext(Dispatchers.Default) {
            decodeCoverBitmap(track.coverBytes)
        }
    }

    val bg = when {
        isSelected -> palette.selectedBg
        hovered -> palette.hoverBg
        else -> Color.Transparent
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .hoverable(interaction)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(palette.surfaceBg),
            contentAlignment = Alignment.Center
        ) {
            if (cover != null) {
                Image(
                    bitmap = cover!!,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = palette.mutedText,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Spacer(Modifier.width(12.dp))

        Row(
            modifier = Modifier.weight(1.4f).padding(end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isPlaying) {
                Icon(
                    Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = palette.primaryText,
                    modifier = Modifier.size(14.dp).padding(end = 4.dp)
                )
            }
            Text(
                text = track.title,
                color = palette.primaryText,
                fontSize = 13.sp,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (track.lrcFile != null) {
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "LRC",
                    color = palette.mutedText,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .border(1.dp, palette.border, RoundedCornerShape(4.dp))
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                )
            }
        }

        Text(
            text = track.artist,
            color = palette.secondaryText,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(end = 8.dp)
        )
        Text(
            text = track.album.ifBlank { "—" },
            color = palette.mutedText,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(0.9f).padding(end = 8.dp)
        )
        Text(
            text = LrcParser.formatTime(track.durationMs),
            color = palette.mutedText,
            fontSize = 12.sp,
            modifier = Modifier.width(54.dp)
        )
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(6.dp))
                .clickable(onClick = onEdit),
            contentAlignment = Alignment.Center
        ) {
            if (hovered || isSelected) {
                Icon(
                    Icons.Rounded.Edit,
                    contentDescription = "Edit Metadata",
                    tint = palette.secondaryText,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

@Composable
private fun LyricsView(
    track: DesktopTrack?,
    coverBitmap: ImageBitmap?,
    lines: List<LrcLine>,
    activeIndex: Int,
    palette: AppPalette,
    onSeek: (Long) -> Unit
) {
    val listState = rememberLazyListState()

    LaunchedEffect(activeIndex) {
        if (activeIndex >= 0 && lines.isNotEmpty()) {
            listState.animateScrollToItem((activeIndex - 2).coerceAtLeast(0))
        }
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp, vertical = 28.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Kiri: Cover Album besar ala Apple Music
        Column(
            modifier = Modifier.width(260.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(240.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(palette.surfaceBg)
                    .border(1.dp, palette.border, RoundedCornerShape(18.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (coverBitmap != null) {
                    Image(
                        bitmap = coverBitmap,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        Icons.Rounded.Album,
                        contentDescription = null,
                        tint = palette.mutedText,
                        modifier = Modifier.size(84.dp)
                    )
                }
            }
            Spacer(Modifier.height(18.dp))
            Text(
                text = track?.title ?: "Belum ada lagu diputar",
                color = palette.primaryText,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = track?.artist ?: "Pilih lagu dari Pustaka",
                color = palette.secondaryText,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(Modifier.width(40.dp))

        // Kanan: Lirik sinkron
        Box(modifier = Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.CenterStart) {
            if (lines.isEmpty()) {
                Column {
                    Text(
                        text = if (track == null) "Pilih lagu dulu buat lihat lirik" else "File lirik (.lrc) belum ketemu",
                        color = palette.primaryText,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Taruh file .lrc dengan nama persis sama di sebelah file lagumu ya",
                        color = palette.secondaryText,
                        fontSize = 13.sp
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(vertical = 80.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    itemsIndexed(lines) { index, line ->
                        val isActive = index == activeIndex
                        val color by animateColorAsState(
                            targetValue = if (isActive) palette.primaryText else palette.mutedText.copy(alpha = 0.7f),
                            animationSpec = tween(220)
                        )
                        Text(
                            text = line.text,
                            color = color,
                            fontSize = if (isActive) 24.sp else 20.sp,
                            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                            lineHeight = 32.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    alpha = if (isActive) 1f else 0.55f
                                }
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onSeek(line.timeMs) }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FloatingCapsulePlayer(
    track: DesktopTrack?,
    coverBitmap: ImageBitmap?,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    volume: Double,
    isShuffle: Boolean,
    isRepeat: Boolean,
    isLyricsOpen: Boolean,
    palette: AppPalette,
    onTogglePlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onToggleShuffle: () -> Unit,
    onToggleRepeat: () -> Unit,
    onSeek: (Long) -> Unit,
    onVolumeChange: (Double) -> Unit,
    onToggleMute: () -> Unit,
    onToggleLyrics: () -> Unit,
    onEditCurrent: () -> Unit
) {
    var isSeeking by remember { mutableStateOf(false) }
    var seekFraction by remember { mutableStateOf(0f) }

    val progressFraction = if (isSeeking) {
        seekFraction
    } else if (durationMs > 0L) {
        (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    val shape = RoundedCornerShape(22.dp)
    Surface(
        modifier = Modifier.fillMaxWidth().height(84.dp),
        shape = shape,
        color = palette.capsuleBg,
        border = BorderStroke(1.dp, palette.border)
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Kiri: Info lagu aktif
            Row(
                modifier = Modifier.width(250.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.surfaceBg),
                    contentAlignment = Alignment.Center
                ) {
                    if (coverBitmap != null) {
                        Image(
                            bitmap = coverBitmap,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = palette.mutedText,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track?.title ?: "Belum diputar",
                        color = palette.primaryText,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = track?.artist ?: "Pilih lagu di daftar",
                        color = palette.secondaryText,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (track != null) {
                    IconButton(onClick = onEditCurrent, modifier = Modifier.size(28.dp)) {
                        Icon(
                            Icons.Rounded.Edit,
                            contentDescription = "Edit Metadata",
                            tint = palette.mutedText,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            // Tengah: Kontrol + Seek bar
            Column(
                modifier = Modifier.weight(1f).padding(horizontal = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    IconButton(onClick = onToggleShuffle, modifier = Modifier.size(28.dp)) {
                        Icon(
                            Icons.Rounded.Shuffle,
                            contentDescription = "Shuffle",
                            tint = if (isShuffle) palette.primaryText else palette.mutedText,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    IconButton(onClick = onPrevious, modifier = Modifier.size(30.dp)) {
                        Icon(
                            Icons.Rounded.SkipPrevious,
                            contentDescription = "Previous",
                            tint = palette.primaryText,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(palette.accentBg)
                            .clickable(onClick = onTogglePlayPause),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = "Play/Pause",
                            tint = palette.accentContent,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    IconButton(onClick = onNext, modifier = Modifier.size(30.dp)) {
                        Icon(
                            Icons.Rounded.SkipNext,
                            contentDescription = "Next",
                            tint = palette.primaryText,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    IconButton(onClick = onToggleRepeat, modifier = Modifier.size(28.dp)) {
                        Icon(
                            Icons.Rounded.Repeat,
                            contentDescription = "Repeat",
                            tint = if (isRepeat) palette.primaryText else palette.mutedText,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().height(20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = LrcParser.formatTime(
                            if (isSeeking) (seekFraction * durationMs).toLong() else positionMs
                        ),
                        color = palette.mutedText,
                        fontSize = 10.sp,
                        modifier = Modifier.width(34.dp)
                    )
                    Slider(
                        value = progressFraction,
                        onValueChange = {
                            isSeeking = true
                            seekFraction = it
                        },
                        onValueChangeFinished = {
                            val targetMs = (seekFraction * durationMs).toLong()
                            onSeek(targetMs)
                            isSeeking = false
                        },
                        valueRange = 0f..1f,
                        enabled = durationMs > 0L,
                        colors = SliderDefaults.colors(
                            thumbColor = palette.primaryText,
                            activeTrackColor = palette.primaryText,
                            inactiveTrackColor = palette.border
                        ),
                        modifier = Modifier.weight(1f).height(18.dp)
                    )
                    Text(
                        text = LrcParser.formatTime(durationMs),
                        color = palette.mutedText,
                        fontSize = 10.sp,
                        modifier = Modifier.width(34.dp).padding(start = 4.dp)
                    )
                }
            }

            // Kanan: Lirik & Volume
            Row(
                modifier = Modifier.width(175.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End
            ) {
                IconButton(onClick = onToggleLyrics, modifier = Modifier.size(30.dp)) {
                    Icon(
                        Icons.Rounded.Lyrics,
                        contentDescription = "Lirik",
                        tint = if (isLyricsOpen) palette.primaryText else palette.mutedText,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(onClick = onToggleMute, modifier = Modifier.size(30.dp)) {
                    Icon(
                        if (volume <= 0.01) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                        contentDescription = "Volume",
                        tint = palette.secondaryText,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Slider(
                    value = volume.toFloat().coerceIn(0f, 1f),
                    onValueChange = { onVolumeChange(it.toDouble()) },
                    valueRange = 0f..1f,
                    colors = SliderDefaults.colors(
                        thumbColor = palette.primaryText,
                        activeTrackColor = palette.primaryText,
                        inactiveTrackColor = palette.border
                    ),
                    modifier = Modifier.width(92.dp).height(18.dp)
                )
            }
        }
    }
}

@Composable
private fun EditMetadataDialog(
    track: DesktopTrack,
    palette: AppPalette,
    onDismiss: () -> Unit,
    onSave: (title: String, artist: String, album: String) -> Unit
) {
    var title by remember(track) { mutableStateOf(track.title) }
    var artist by remember(track) { mutableStateOf(track.artist) }
    var album by remember(track) { mutableStateOf(track.album) }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = palette.primaryText.copy(alpha = 0.7f),
        unfocusedBorderColor = palette.border,
        focusedTextColor = palette.primaryText,
        unfocusedTextColor = palette.primaryText,
        focusedLabelColor = palette.secondaryText,
        unfocusedLabelColor = palette.mutedText,
        cursorColor = palette.primaryText
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF141418),
        shape = RoundedCornerShape(18.dp),
        title = {
            Text(
                text = "Edit Metadata",
                color = palette.primaryText,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Judul") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = artist,
                    onValueChange = { artist = it },
                    label = { Text("Artis") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = album,
                    onValueChange = { album = it },
                    label = { Text("Album") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(title, artist, album) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.accentBg,
                    contentColor = palette.accentContent
                ),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("Simpan", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal", color = palette.secondaryText)
            }
        }
    )
}
