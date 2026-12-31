import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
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
    val selectedBorder: Color,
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
        windowBg = Color(0xFF0E0E13),
        sidebarBg = Color(0x99161620),
        capsuleBg = Color(0xD81D1D26),
        surfaceBg = Color(0xFF20202A),
        hoverBg = Color(0x42FFFFFF),
        selectedBg = Color(0x36FFFFFF),
        selectedBorder = Color(0x70FFFFFF),
        border = Color(0x33FFFFFF),
        primaryText = Color(0xFFFFFFFF),
        secondaryText = Color(0xFFD2D2DC),
        mutedText = Color(0xFF9898A6),
        accentBg = Color(0xFFFFFFFF),
        accentContent = Color(0xFF0A0A0D)
    )
} else {
    AppPalette(
        isGlass = false,
        windowBg = Color(0xFF000000),
        sidebarBg = Color(0xFF09090C),
        capsuleBg = Color(0xFF121216),
        surfaceBg = Color(0xFF1A1A20),
        hoverBg = Color(0xFF32323C),
        selectedBg = Color(0xFF282832),
        selectedBorder = Color(0xFF60606E),
        border = Color(0xFF2E2E38),
        primaryText = Color(0xFFFFFFFF),
        secondaryText = Color(0xFFC8C8D2),
        mutedText = Color(0xFF8C8C99),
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
            height = 680.dp,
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
            undecorated = false,
            transparent = false,
            resizable = true
        ) {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    background = Color.Black,
                    surface = Color(0xFF141418),
                    primary = Color.White,
                    onPrimary = Color.Black,
                    onBackground = Color.White,
                    onSurface = Color.White
                )
            ) {
                DesktopMusicApp(audioPlayer = audioPlayer)
            }
        }
    }
}

@Composable
private fun DesktopMusicApp(audioPlayer: DesktopAudioPlayer) {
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
    var isSearchFocused by remember { mutableStateOf(false) }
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
            isShuffle && tracks.size > 1 ->
                tracks.filter { it.file.absolutePath != current?.file?.absolutePath }.random()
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

    val effectiveDuration = if (durationMs > 0L) durationMs else (currentTrack?.durationMs ?: 0L)
    val searchInteraction = remember { MutableInteractionSource() }
    val searchHovered by searchInteraction.collectIsHoveredAsState()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.windowBg)
    ) {
        // Latar blur album pas mode Glass aktif
        if (palette.isGlass) {
            if (activeCoverBitmap != null) {
                Image(
                    bitmap = activeCoverBitmap!!,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .blur(76.dp)
                        .alpha(0.30f)
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0x9914141D),
                                Color(0xCC0D0D12),
                                Color(0xE809090D)
                            )
                        )
                    )
            )
        }

        Column(modifier = Modifier.fillMaxSize()) {
            // Toolbar atas (di bawah title bar Windows bawaan)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Kolom pencarian dengan highlight jelas saat hover/fokus
                Row(
                    modifier = Modifier
                        .widthIn(min = 240.dp, max = 400.dp)
                        .weight(1f, fill = false)
                        .height(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (searchHovered || isSearchFocused) palette.selectedBg else palette.surfaceBg)
                        .border(
                            width = 1.dp,
                            color = if (isSearchFocused) palette.selectedBorder
                            else if (searchHovered) palette.primaryText.copy(alpha = 0.45f)
                            else palette.border,
                            shape = RoundedCornerShape(10.dp)
                        )
                        .hoverable(searchInteraction)
                        .padding(horizontal = 11.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.Search,
                        contentDescription = null,
                        tint = if (isSearchFocused || searchHovered) palette.primaryText else palette.mutedText,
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
                        BasicTextField(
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
                            cursorBrush = SolidColor(palette.primaryText),
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged { isSearchFocused = it.isFocused }
                        )
                    }
                    if (searchQuery.isNotEmpty()) {
                        CapsuleIconButton(
                            icon = Icons.Rounded.Close,
                            contentDescription = "Hapus",
                            palette = palette,
                            size = 20.dp,
                            iconSize = 14.dp,
                            onClick = { searchQuery = "" }
                        )
                    }
                }

                Spacer(Modifier.weight(1f))

                // Toggle Glass / OLED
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
                    Spacer(Modifier.width(2.dp))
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

                Spacer(Modifier.width(10.dp))

                TopIconButton(
                    icon = Icons.Rounded.Refresh,
                    contentDescription = "Refresh",
                    palette = palette,
                    onClick = { reloadLibrary() }
                )
                Spacer(Modifier.width(4.dp))
                TopIconButton(
                    icon = Icons.Rounded.FolderOpen,
                    contentDescription = "Pilih Folder",
                    palette = palette,
                    onClick = {
                        chooseMusicFolder(musicFolder) { selected ->
                            musicFolder = selected
                            prefs.put("music_folder", selected.absolutePath)
                        }
                    }
                )
            }

            HorizontalDivider(thickness = 1.dp, color = palette.border)

            // Area tengah: Sidebar + Konten Utama
            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                // Sidebar kiri
                Column(
                    modifier = Modifier
                        .width(214.dp)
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
                    Spacer(Modifier.height(6.dp))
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
                        Spacer(Modifier.height(10.dp))
                        PillTextButton(
                            label = "Ganti Folder",
                            palette = palette,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                chooseMusicFolder(musicFolder) { selected ->
                                    musicFolder = selected
                                    prefs.put("music_folder", selected.absolutePath)
                                }
                            }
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

                    if (statusMessage != null) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 14.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(palette.capsuleBg)
                                .border(1.dp, palette.selectedBorder, RoundedCornerShape(20.dp))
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

            // Floating Capsule Player Bar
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
private fun ThinSlider(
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

    val trackHeight = if (isHovered || isDragging) 6.dp else 4.dp
    val thumbSize = if (isHovered || isDragging) 14.dp else 10.dp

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
        val availableTrack = maxWidth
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
            val thumbOffset = ((availableTrack - thumbSize) * clamped).coerceAtLeast(0.dp)
            Box(
                modifier = Modifier
                    .offset(x = thumbOffset)
                    .size(thumbSize)
                    .clip(CircleShape)
                    .background(thumbColor)
                    .border(1.dp, Color(0x66000000), CircleShape)
            )
        }
    }
}

@Composable
private fun PillTextButton(
    label: String,
    palette: AppPalette,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()

    val bg by animateColorAsState(
        targetValue = if (hovered) palette.accentBg else palette.selectedBg,
        animationSpec = tween(140)
    )
    val fg by animateColorAsState(
        targetValue = if (hovered) palette.accentContent else palette.primaryText,
        animationSpec = tween(140)
    )

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .border(1.dp, if (hovered) palette.accentBg else palette.selectedBorder, RoundedCornerShape(8.dp))
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = fg, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun ModePill(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    palette: AppPalette,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()

    val bg by animateColorAsState(
        targetValue = when {
            selected -> palette.accentBg
            hovered -> palette.hoverBg
            else -> Color.Transparent
        },
        animationSpec = tween(150)
    )
    val fg = when {
        selected -> palette.accentContent
        hovered -> palette.primaryText
        else -> palette.secondaryText
    }
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(7.dp))
            .background(bg)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(13.dp))
        Text(label, color = fg, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun TopIconButton(
    icon: ImageVector,
    contentDescription: String,
    palette: AppPalette,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()

    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(if (hovered) palette.hoverBg else palette.surfaceBg)
            .border(1.dp, if (hovered) palette.selectedBorder else palette.border, RoundedCornerShape(9.dp))
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon,
            contentDescription = contentDescription,
            tint = if (hovered) palette.primaryText else palette.secondaryText,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun CapsuleIconButton(
    icon: ImageVector,
    contentDescription: String,
    palette: AppPalette,
    active: Boolean = false,
    size: androidx.compose.ui.unit.Dp = 32.dp,
    iconSize: androidx.compose.ui.unit.Dp = 18.dp,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()

    val bg = when {
        hovered -> palette.hoverBg
        active -> palette.selectedBg
        else -> Color.Transparent
    }
    val tint = when {
        active || hovered -> palette.primaryText
        else -> palette.secondaryText
    }

    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(bg)
            .border(
                width = if (active || hovered) 1.dp else 0.dp,
                color = if (active) palette.selectedBorder else if (hovered) palette.border else Color.Transparent,
                shape = CircleShape
            )
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(iconSize))
            if (active) {
                Spacer(Modifier.height(1.dp))
                Box(
                    modifier = Modifier
                        .size(3.dp)
                        .clip(CircleShape)
                        .background(palette.primaryText)
                )
            }
        }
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
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()

    val bg by animateColorAsState(
        targetValue = when {
            selected -> palette.selectedBg
            hovered -> palette.hoverBg
            else -> Color.Transparent
        },
        animationSpec = tween(140)
    )
    val borderColor = when {
        selected -> palette.selectedBorder
        hovered -> palette.border
        else -> Color.Transparent
    }
    val fg = if (selected || hovered) palette.primaryText else palette.secondaryText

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
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(16.dp)
                .clip(CircleShape)
                .background(if (selected) palette.accentBg else Color.Transparent)
        )
        Spacer(Modifier.width(8.dp))
        Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(
            text = label,
            color = fg,
            fontSize = 13.sp,
            fontWeight = if (selected || hovered) FontWeight.SemiBold else FontWeight.Normal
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
                    Spacer(Modifier.height(16.dp))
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
            Spacer(Modifier.height(6.dp))

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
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
    val rowBorder = when {
        isSelected -> palette.selectedBorder
        hovered -> palette.border
        else -> Color.Transparent
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .border(1.dp, rowBorder, RoundedCornerShape(10.dp))
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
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
                fontWeight = if (isSelected || hovered) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (track.lrcFile != null) {
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "LRC",
                    color = palette.secondaryText,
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
            color = if (hovered || isSelected) palette.primaryText else palette.secondaryText,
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
            color = palette.secondaryText,
            fontSize = 12.sp,
            modifier = Modifier.width(54.dp)
        )
        Box(modifier = Modifier.width(30.dp), contentAlignment = Alignment.Center) {
            if (hovered || isSelected) {
                CapsuleIconButton(
                    icon = Icons.Rounded.Edit,
                    contentDescription = "Edit Metadata",
                    palette = palette,
                    size = 28.dp,
                    iconSize = 15.dp,
                    onClick = onEdit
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
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    itemsIndexed(lines) { index, line ->
                        val isActive = index == activeIndex
                        val interaction = remember { MutableInteractionSource() }
                        val hovered by interaction.collectIsHoveredAsState()

                        val color by animateColorAsState(
                            targetValue = when {
                                isActive || hovered -> palette.primaryText
                                else -> palette.mutedText.copy(alpha = 0.85f)
                            },
                            animationSpec = tween(180)
                        )
                        Text(
                            text = line.text,
                            color = color,
                            fontSize = if (isActive) 24.sp else 20.sp,
                            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                            lineHeight = 32.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (hovered) palette.hoverBg.copy(alpha = 0.6f) else Color.Transparent)
                                .graphicsLayer {
                                    alpha = when {
                                        isActive -> 1f
                                        hovered -> 0.95f
                                        else -> 0.6f
                                    }
                                }
                                .hoverable(interaction)
                                .clickable(interactionSource = interaction, indication = null) { onSeek(line.timeMs) }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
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

    val playInteraction = remember { MutableInteractionSource() }
    val playHovered by playInteraction.collectIsHoveredAsState()

    val shape = RoundedCornerShape(22.dp)
    Surface(
        modifier = Modifier.fillMaxWidth().height(86.dp),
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
                modifier = Modifier.width(248.dp),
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
                    CapsuleIconButton(
                        icon = Icons.Rounded.Edit,
                        contentDescription = "Edit Metadata",
                        palette = palette,
                        size = 28.dp,
                        iconSize = 15.dp,
                        onClick = onEditCurrent
                    )
                }
            }

            // Tengah: Kontrol + Seek bar tipis
            Column(
                modifier = Modifier.weight(1f).padding(horizontal = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CapsuleIconButton(
                        icon = Icons.Rounded.Shuffle,
                        contentDescription = "Shuffle",
                        palette = palette,
                        active = isShuffle,
                        size = 30.dp,
                        iconSize = 17.dp,
                        onClick = onToggleShuffle
                    )
                    CapsuleIconButton(
                        icon = Icons.Rounded.SkipPrevious,
                        contentDescription = "Previous",
                        palette = palette,
                        size = 32.dp,
                        iconSize = 22.dp,
                        onClick = onPrevious
                    )
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(if (playHovered) Color(0xFFE2E2EA) else palette.accentBg)
                            .border(
                                width = if (playHovered) 2.dp else 0.dp,
                                color = if (playHovered) palette.selectedBorder else Color.Transparent,
                                shape = CircleShape
                            )
                            .hoverable(playInteraction)
                            .clickable(interactionSource = playInteraction, indication = null, onClick = onTogglePlayPause),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = "Play/Pause",
                            tint = palette.accentContent,
                            modifier = Modifier.size(23.dp)
                        )
                    }
                    CapsuleIconButton(
                        icon = Icons.Rounded.SkipNext,
                        contentDescription = "Next",
                        palette = palette,
                        size = 32.dp,
                        iconSize = 22.dp,
                        onClick = onNext
                    )
                    CapsuleIconButton(
                        icon = Icons.Rounded.Repeat,
                        contentDescription = "Repeat",
                        palette = palette,
                        active = isRepeat,
                        size = 30.dp,
                        iconSize = 17.dp,
                        onClick = onToggleRepeat
                    )
                }

                Spacer(Modifier.height(2.dp))

                Row(
                    modifier = Modifier.fillMaxWidth().height(22.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = LrcParser.formatTime(
                            if (isSeeking) (seekFraction * durationMs).toLong() else positionMs
                        ),
                        color = palette.secondaryText,
                        fontSize = 10.sp,
                        modifier = Modifier.width(34.dp)
                    )
                    ThinSlider(
                        value = progressFraction,
                        onValueChange = {
                            isSeeking = true
                            seekFraction = it
                        },
                        onValueChangeFinished = { finalFraction ->
                            onSeek((finalFraction * durationMs).toLong())
                            isSeeking = false
                        },
                        enabled = durationMs > 0L,
                        activeColor = palette.primaryText,
                        inactiveColor = palette.border,
                        thumbColor = palette.primaryText,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = LrcParser.formatTime(durationMs),
                        color = palette.secondaryText,
                        fontSize = 10.sp,
                        modifier = Modifier.width(36.dp).padding(start = 8.dp)
                    )
                }
            }

            // Kanan: Lirik & Volume tipis
            Row(
                modifier = Modifier.width(182.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End
            ) {
                CapsuleIconButton(
                    icon = Icons.Rounded.Lyrics,
                    contentDescription = "Lirik",
                    palette = palette,
                    active = isLyricsOpen,
                    size = 32.dp,
                    iconSize = 18.dp,
                    onClick = onToggleLyrics
                )
                Spacer(Modifier.width(4.dp))
                CapsuleIconButton(
                    icon = if (volume <= 0.01) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                    contentDescription = "Volume",
                    palette = palette,
                    size = 32.dp,
                    iconSize = 18.dp,
                    onClick = onToggleMute
                )
                Spacer(Modifier.width(6.dp))
                ThinSlider(
                    value = volume.toFloat().coerceIn(0f, 1f),
                    onValueChange = { onVolumeChange(it.toDouble()) },
                    activeColor = palette.primaryText,
                    inactiveColor = palette.border,
                    thumbColor = palette.primaryText,
                    modifier = Modifier.width(96.dp)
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
        focusedBorderColor = palette.primaryText,
        unfocusedBorderColor = palette.border,
        focusedTextColor = palette.primaryText,
        unfocusedTextColor = palette.primaryText,
        focusedLabelColor = palette.primaryText,
        unfocusedLabelColor = palette.secondaryText,
        cursorColor = palette.primaryText
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF1A1A22),
        tonalElevation = 0.dp,
        shape = RoundedCornerShape(16.dp),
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
            PillTextButton(
                label = "Batal",
                palette = palette,
                onClick = onDismiss
            )
        }
    )
}
