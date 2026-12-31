import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import javafx.application.Platform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.Desktop
import java.awt.Dimension
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.File
import java.net.URI
import java.util.prefs.Preferences
import javax.imageio.ImageIO
import javax.swing.JFileChooser
import javax.swing.SwingUtilities
import javax.swing.UIManager
import kotlin.math.ceil

private val prefs: Preferences = Preferences.userRoot().node("music_player_desktop")
private val rawAvatarCache = mutableMapOf<String, BufferedImage?>()
private val avatarCache = mutableMapOf<String, ImageBitmap?>()

private const val APP_NAME = "Pemutar Musik"
private const val APP_VERSION = "1.0.0"
private const val URL_TRAKTEER = "https://trakteer.id/wtfjjdzewsmgrjlquktv"
private const val URL_GITHUB_DESKTOP = "https://github.com/HanifSuamiRyoo/MusicPlayer-Desktop"
private const val URL_GITHUB_ANDROID = "https://github.com/HanifSuamiRyoo/pemutar-musik"
private const val URL_GITHUB_ISSUES = "https://github.com/HanifSuamiRyoo/MusicPlayer-Desktop/issues/new"

private enum class AppTab {
    LIBRARY,
    LYRICS,
    ABOUT
}

private enum class RepeatMode {
    OFF,
    ALL,
    ONE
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
        capsuleBg = Color(0xDA1D1D26),
        surfaceBg = Color(0xFF20202A),
        hoverBg = Color(0x45FFFFFF),
        selectedBg = Color(0x38FFFFFF),
        selectedBorder = Color(0x75FFFFFF),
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
        hoverBg = Color(0xFF34343F),
        selectedBg = Color(0xFF292934),
        selectedBorder = Color(0xFF6A6A7A),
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

private fun areaAverageDownscale(src: BufferedImage, dstW: Int, dstH: Int): BufferedImage {
    val srcW = src.width
    val srcH = src.height
    if (srcW == dstW && srcH == dstH) return src
    if (srcW <= dstW && srcH <= dstH) {
        val out = BufferedImage(dstW, dstH, BufferedImage.TYPE_INT_ARGB)
        val g = out.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.drawImage(src, 0, 0, dstW, dstH, null)
        g.dispose()
        return out
    }

    val srcPixels = IntArray(srcW * srcH)
    src.getRGB(0, 0, srcW, srcH, srcPixels, 0, srcW)
    val dstPixels = IntArray(dstW * dstH)

    val scaleX = srcW.toDouble() / dstW
    val scaleY = srcH.toDouble() / dstH

    for (dy in 0 until dstH) {
        val y0 = dy * scaleY
        val y1 = (dy + 1) * scaleY
        val syStart = y0.toInt().coerceIn(0, srcH - 1)
        val syEnd = ceil(y1).toInt().coerceIn(syStart + 1, srcH)

        for (dx in 0 until dstW) {
            val x0 = dx * scaleX
            val x1 = (dx + 1) * scaleX
            val sxStart = x0.toInt().coerceIn(0, srcW - 1)
            val sxEnd = ceil(x1).toInt().coerceIn(sxStart + 1, srcW)

            var rSum = 0.0
            var gSum = 0.0
            var bSum = 0.0
            var aSum = 0.0
            var wSum = 0.0

            for (sy in syStart until syEnd) {
                val wy = (minOf(sy + 1.0, y1) - maxOf(sy.toDouble(), y0)).coerceAtLeast(0.0)
                if (wy == 0.0) continue
                val rowOffset = sy * srcW
                for (sx in sxStart until sxEnd) {
                    val wx = (minOf(sx + 1.0, x1) - maxOf(sx.toDouble(), x0)).coerceAtLeast(0.0)
                    val w = wx * wy
                    if (w == 0.0) continue
                    val argb = srcPixels[rowOffset + sx]
                    aSum += ((argb ushr 24) and 0xFF) * w
                    rSum += ((argb ushr 16) and 0xFF) * w
                    gSum += ((argb ushr 8) and 0xFF) * w
                    bSum += (argb and 0xFF) * w
                    wSum += w
                }
            }

            if (wSum > 0.0) {
                val a = (aSum / wSum).toInt().coerceIn(0, 255)
                val r = (rSum / wSum).toInt().coerceIn(0, 255)
                val g = (gSum / wSum).toInt().coerceIn(0, 255)
                val b = (bSum / wSum).toInt().coerceIn(0, 255)
                dstPixels[dy * dstW + dx] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
    }

    val out = BufferedImage(dstW, dstH, BufferedImage.TYPE_INT_ARGB)
    out.setRGB(0, 0, dstW, dstH, dstPixels, 0, dstW)
    return out
}

private fun applyMildSharpen(src: BufferedImage, amount: Float = 0.28f): BufferedImage {
    val w = src.width
    val h = src.height
    if (w < 3 || h < 3) return src
    val input = IntArray(w * h)
    src.getRGB(0, 0, w, h, input, 0, w)
    val output = input.copyOf()
    val center = 1f + 4f * amount
    val side = -amount

    for (y in 1 until h - 1) {
        for (x in 1 until w - 1) {
            val c = input[y * w + x]
            val n = input[(y - 1) * w + x]
            val s = input[(y + 1) * w + x]
            val l = input[y * w + (x - 1)]
            val r = input[y * w + (x + 1)]
            val a = (c ushr 24) and 0xFF
            val red = (center * ((c ushr 16) and 0xFF) +
                side * (((n ushr 16) and 0xFF) + ((s ushr 16) and 0xFF) + ((l ushr 16) and 0xFF) + ((r ushr 16) and 0xFF))).toInt().coerceIn(0, 255)
            val grn = (center * ((c ushr 8) and 0xFF) +
                side * (((n ushr 8) and 0xFF) + ((s ushr 8) and 0xFF) + ((l ushr 8) and 0xFF) + ((r ushr 8) and 0xFF))).toInt().coerceIn(0, 255)
            val blu = (center * (c and 0xFF) +
                side * ((n and 0xFF) + (s and 0xFF) + (l and 0xFF) + (r and 0xFF))).toInt().coerceIn(0, 255)
            output[y * w + x] = (a shl 24) or (red shl 16) or (grn shl 8) or blu
        }
    }

    val out = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
    out.setRGB(0, 0, w, h, output, 0, w)
    return out
}

private fun loadRawResourceImage(baseName: String): BufferedImage? {
    if (rawAvatarCache.containsKey(baseName)) return rawAvatarCache[baseName]
    val loader = Thread.currentThread().contextClassLoader
    var loaded: BufferedImage? = null
    if (loader != null) {
        val extensions = listOf("png", "jpg", "jpeg", "PNG", "JPG", "JPEG")
        for (ext in extensions) {
            val stream = loader.getResourceAsStream("$baseName.$ext") ?: continue
            val img = runCatching {
                stream.use { input -> ImageIO.read(input) }
            }.getOrNull()
            if (img != null) {
                loaded = img
                break
            }
        }
    }
    rawAvatarCache[baseName] = loaded
    return loaded
}

private fun loadResourceBitmap(baseName: String, targetPx: Int): ImageBitmap? {
    val safePx = targetPx.coerceAtLeast(32)
    val key = "$baseName@$safePx"
    if (avatarCache.containsKey(key)) return avatarCache[key]

    val raw = loadRawResourceImage(baseName)
    val bitmap = raw?.let { src ->
        val size = minOf(src.width, src.height)
        val x = (src.width - size) / 2
        val y = (src.height - size) / 2
        val square = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB).also { img ->
            val g = img.createGraphics()
            g.drawImage(src, 0, 0, size, size, x, y, x + size, y + size, null)
            g.dispose()
        }
        val downscaled = areaAverageDownscale(square, safePx, safePx)
        val sharpened = if (size > safePx) applyMildSharpen(downscaled, 0.28f) else downscaled
        sharpened.toComposeImageBitmap()
    }
    avatarCache[key] = bitmap
    return bitmap
}

private fun openExternalUrl(url: String, onError: (String) -> Unit) {
    runCatching {
        if (Desktop.isDesktopSupported()) {
            Desktop.getDesktop().browse(URI(url))
        } else {
            onError("Browser nggak kebuka otomatis")
        }
    }.onFailure {
        onError("Gagal buka tautan")
    }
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
            height = 650.dp,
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
            title = "$APP_NAME v$APP_VERSION",
            undecorated = false,
            transparent = false,
            resizable = true
        ) {
            LaunchedEffect(Unit) {
                window.minimumSize = Dimension(880, 560)
            }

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

    // Preload foto sesuai pixel asli layar (1:1) biar tajem banget & langsung nongol tanpa kedip
    val avatarSizeDp = 60.dp
    val avatarPx = with(LocalDensity.current) { avatarSizeDp.roundToPx() }
    val hanifAvatar = remember(avatarPx) { loadResourceBitmap("hanif", avatarPx) }
    val abyyAvatar = remember(avatarPx) { loadResourceBitmap("abyy", avatarPx) }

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
    var shuffledOrder by remember { mutableStateOf<List<String>>(emptyList()) }
    var playHistory by remember { mutableStateOf<List<String>>(emptyList()) }
    var repeatMode by remember { mutableStateOf(RepeatMode.OFF) }
    var lastVolume by remember { mutableStateOf(prefs.getDouble("volume", 0.85).coerceAtLeast(0.1)) }
    var editingTrack by remember { mutableStateOf<DesktopTrack?>(null) }

    var statusMessage by remember { mutableStateOf<String?>(null) }
    var isStatusVisible by remember { mutableStateOf(false) }
    var statusJob by remember { mutableStateOf<Job?>(null) }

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
        statusJob?.cancel()
        statusMessage = msg
        isStatusVisible = true
        statusJob = scope.launch {
            delay(2200)
            isStatusVisible = false
            delay(220)
            if (!isStatusVisible) statusMessage = null
        }
    }

    fun rebuildShuffledOrder(sourceTracks: List<DesktopTrack>, anchorPath: String? = null) {
        if (sourceTracks.isEmpty()) {
            shuffledOrder = emptyList()
            return
        }
        val pool = sourceTracks.map { it.file.absolutePath }.shuffled()
        shuffledOrder = if (anchorPath != null && pool.contains(anchorPath)) {
            listOf(anchorPath) + pool.filter { it != anchorPath }
        } else {
            pool
        }
    }

    fun reloadLibrary(folder: File = musicFolder) {
        scope.launch {
            isScanning = true
            val scanned = withContext(Dispatchers.IO) {
                DesktopMetadataEditor.scanFolder(folder)
            }
            tracks = scanned
            val validPaths = scanned.map { it.file.absolutePath }.toSet()
            playHistory = playHistory.filter { it in validPaths }
            if (isShuffle) {
                val kept = shuffledOrder.filter { it in validPaths }
                val added = scanned.map { it.file.absolutePath }.filter { it !in kept }.shuffled()
                shuffledOrder = kept + added
            }
            val curPath = currentTrack?.file?.absolutePath
            if (curPath != null) {
                currentTrack = scanned.find { it.file.absolutePath == curPath } ?: currentTrack
            }
            isScanning = false
        }
    }

    fun playTrack(track: DesktopTrack, pushToHistory: Boolean = true) {
        val prevPath = currentTrack?.file?.absolutePath
        if (pushToHistory && prevPath != null && prevPath != track.file.absolutePath) {
            playHistory = (playHistory + prevPath).takeLast(50)
        }
        currentTrack = track
        audioPlayer.loadAndPlay(track.file)
        scope.launch {
            val rawLrc = withContext(Dispatchers.IO) {
                DesktopMetadataEditor.readLrcText(track.lrcFile)
            }
            lyricLines = LrcParser.parse(rawLrc)
        }
    }

    fun toggleShuffle() {
        val nextState = !isShuffle
        isShuffle = nextState
        if (nextState) {
            rebuildShuffledOrder(tracks, anchorPath = currentTrack?.file?.absolutePath)
        }
    }

    fun playShuffledFrom(source: List<DesktopTrack>) {
        if (source.isEmpty()) return
        isShuffle = true
        rebuildShuffledOrder(source, anchorPath = null)
        val firstPath = shuffledOrder.firstOrNull()
        val firstTrack = source.find { it.file.absolutePath == firstPath } ?: source.random()
        playTrack(firstTrack)
    }

    fun playNext(fromAutoEnd: Boolean = false) {
        if (tracks.isEmpty()) return
        val current = currentTrack
        if (fromAutoEnd && repeatMode == RepeatMode.ONE && current != null) {
            audioPlayer.loadAndPlay(current.file)
            return
        }
        if (current == null) {
            val startTrack = if (isShuffle) {
                if (shuffledOrder.isEmpty()) rebuildShuffledOrder(tracks)
                tracks.find { it.file.absolutePath == shuffledOrder.firstOrNull() } ?: tracks.first()
            } else {
                tracks.first()
            }
            playTrack(startTrack)
            return
        }

        val orderedList = if (isShuffle) {
            val validFromOrder = shuffledOrder.mapNotNull { path ->
                tracks.find { it.file.absolutePath == path }
            }
            if (validFromOrder.isEmpty()) {
                rebuildShuffledOrder(tracks, anchorPath = current.file.absolutePath)
                shuffledOrder.mapNotNull { path -> tracks.find { it.file.absolutePath == path } }
                    .ifEmpty { tracks }
            } else {
                validFromOrder
            }
        } else {
            tracks
        }

        val idx = orderedList.indexOfFirst { it.file.absolutePath == current.file.absolutePath }
        val isLast = idx >= orderedList.lastIndex

        if (isLast && fromAutoEnd && repeatMode == RepeatMode.OFF) {
            return
        }

        val next = if (isLast && isShuffle) {
            val reshuffled = tracks.map { it.file.absolutePath }.shuffled()
            val adjusted = if (reshuffled.size > 1 && reshuffled.first() == current.file.absolutePath) {
                reshuffled.drop(1) + reshuffled.first()
            } else {
                reshuffled
            }
            shuffledOrder = adjusted
            tracks.find { it.file.absolutePath == adjusted.first() } ?: tracks.first()
        } else {
            orderedList[(idx + 1) % orderedList.size]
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
        if (current == null) {
            playTrack(tracks.first(), pushToHistory = false)
            return
        }

        if (isShuffle && playHistory.isNotEmpty()) {
            val prevPath = playHistory.last()
            playHistory = playHistory.dropLast(1)
            val prevTrack = tracks.find { it.file.absolutePath == prevPath }
            if (prevTrack != null) {
                playTrack(prevTrack, pushToHistory = false)
                return
            }
        }

        val orderedList = if (isShuffle && shuffledOrder.isNotEmpty()) {
            shuffledOrder.mapNotNull { path -> tracks.find { it.file.absolutePath == path } }
                .ifEmpty { tracks }
        } else {
            tracks
        }
        val idx = orderedList.indexOfFirst { it.file.absolutePath == current.file.absolutePath }
        val prev = orderedList[if (idx <= 0) orderedList.lastIndex else idx - 1]
        playTrack(prev, pushToHistory = false)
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
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (activeTab == AppTab.LIBRARY) {
                    Row(
                        modifier = Modifier
                            .width(230.dp)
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
                                    "Cari lagu...",
                                    color = palette.mutedText,
                                    fontSize = 12.sp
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
                }

                Spacer(Modifier.weight(1f))

                Row(verticalAlignment = Alignment.CenterVertically) {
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

                    if (activeTab == AppTab.LIBRARY) {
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
                }
            }

            HorizontalDivider(thickness = 1.dp, color = palette.border)

            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .width(214.dp)
                        .fillMaxHeight()
                        .background(palette.sidebarBg)
                        .padding(horizontal = 12.dp, vertical = 14.dp)
                ) {
                    Text(
                        text = APP_NAME,
                        color = palette.primaryText,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.5).sp,
                        modifier = Modifier.padding(horizontal = 10.dp)
                    )
                    Text(
                        text = "Desktop Edition • v$APP_VERSION",
                        color = palette.mutedText,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 1.dp)
                    )

                    Spacer(Modifier.height(12.dp))

                    // Area menu bisa scroll otomatis biar tombol Ganti Folder di bawah nggak pernah kejepit
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                    ) {
                        Text(
                            text = "PUSTAKA",
                            color = palette.mutedText,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.8.sp,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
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

                        Spacer(Modifier.height(10.dp))

                        Text(
                            text = "INFO",
                            color = palette.mutedText,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.8.sp,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )

                        SidebarItem(
                            icon = Icons.Rounded.Info,
                            label = "Tentang & Kredit",
                            selected = activeTab == AppTab.ABOUT,
                            palette = palette,
                            onClick = { activeTab = AppTab.ABOUT }
                        )
                    }

                    Spacer(Modifier.height(8.dp))

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.surfaceBg)
                            .border(1.dp, palette.border, RoundedCornerShape(12.dp))
                            .padding(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = musicFolder.name.ifBlank { "Music" },
                                color = palette.primaryText,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).padding(end = 6.dp)
                            )
                            Text(
                                text = if (isScanning) "..." else "${tracks.size} lagu",
                                color = palette.secondaryText,
                                fontSize = 10.sp,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        PillTextButton(
                            label = "Ganti Folder",
                            palette = palette,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 30.dp),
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
                            onPlayShuffle = { playShuffledFrom(filteredTracks) },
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

                        AppTab.ABOUT -> AboutView(
                            palette = palette,
                            hanifAvatar = hanifAvatar,
                            abyyAvatar = abyyAvatar,
                            avatarSize = avatarSizeDp,
                            onOpenUrl = { url ->
                                openExternalUrl(url) { err -> showStatus(err) }
                            }
                        )
                    }

                    androidx.compose.animation.AnimatedVisibility(
                        visible = isStatusVisible && statusMessage != null,
                        enter = fadeIn(tween(180)) + slideInVertically(tween(180)) { -it / 2 },
                        exit = fadeOut(tween(180)) + slideOutVertically(tween(180)) { -it / 2 },
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .background(palette.capsuleBg)
                                .border(1.dp, palette.selectedBorder, RoundedCornerShape(20.dp))
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = statusMessage ?: "",
                                color = palette.primaryText,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }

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
                    repeatMode = repeatMode,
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
                    onToggleShuffle = { toggleShuffle() },
                    onToggleRepeat = {
                        repeatMode = when (repeatMode) {
                            RepeatMode.OFF -> RepeatMode.ALL
                            RepeatMode.ALL -> RepeatMode.ONE
                            RepeatMode.ONE -> RepeatMode.OFF
                        }
                    },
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

    val trackHeight = if (isHovered || isDragging) 5.dp else 3.dp
    val thumbSize = if (isHovered || isDragging) 13.dp else 9.dp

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

@Composable
private fun PillTextButton(
    label: String,
    palette: AppPalette,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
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

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .border(1.dp, if (hovered) palette.accentBg else palette.selectedBorder, RoundedCornerShape(8.dp))
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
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
    size: Dp = 34.dp,
    iconSize: Dp = 18.dp,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()

    val bg by animateColorAsState(
        targetValue = when {
            hovered -> palette.hoverBg
            active -> palette.accentBg.copy(alpha = 0.22f)
            else -> Color.Transparent
        },
        animationSpec = tween(120)
    )
    val tint = when {
        active || hovered -> palette.primaryText
        else -> palette.secondaryText.copy(alpha = 0.72f)
    }
    val borderColor = when {
        active -> palette.primaryText.copy(alpha = 0.75f)
        hovered -> palette.border
        else -> Color.Transparent
    }
    val buttonShape = RoundedCornerShape(8.dp)

    Box(
        modifier = Modifier
            .size(size)
            .clip(buttonShape)
            .background(bg)
            .border(
                width = if (active || hovered) 1.dp else 0.dp,
                color = borderColor,
                shape = buttonShape
            )
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(iconSize))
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
            .padding(horizontal = 10.dp, vertical = 7.dp),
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
            fontWeight = if (selected || hovered) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            softWrap = false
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
    onPlayShuffle: () -> Unit,
    onPickFolder: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 18.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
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
            }
            if (tracks.isNotEmpty()) {
                PillTextButton(
                    label = "Putar Acak",
                    icon = Icons.Rounded.Shuffle,
                    palette = palette,
                    onClick = onPlayShuffle
                )
            }
        }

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
                Text("JUDUL", color = palette.mutedText, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1.4f).padding(end = 12.dp))
                Text("ARTIS", color = palette.mutedText, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f).padding(end = 12.dp))
                Text("ALBUM", color = palette.mutedText, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(0.9f).padding(end = 12.dp))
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
                    filterQuality = FilterQuality.Medium,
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
            modifier = Modifier.weight(1.4f).padding(end = 12.dp),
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
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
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
            modifier = Modifier.weight(1f).padding(end = 12.dp)
        )
        Text(
            text = track.album.ifBlank { "—" },
            color = palette.mutedText,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(0.9f).padding(end = 12.dp)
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
                        filterQuality = FilterQuality.Medium,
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
private fun AboutView(
    palette: AppPalette,
    hanifAvatar: ImageBitmap?,
    abyyAvatar: ImageBitmap?,
    avatarSize: Dp,
    onOpenUrl: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(palette.surfaceBg)
                .border(1.dp, palette.border, RoundedCornerShape(16.dp))
                .padding(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.accentBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = palette.accentContent,
                    modifier = Modifier.size(28.dp)
                )
            }
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = APP_NAME,
                    color = palette.primaryText,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.5).sp
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Pemutar musik lokal offline yang ringan, minimalis, dan tanpa iklan — porting dari aplikasi Android ke Windows Desktop.",
                    color = palette.secondaryText,
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.surfaceBg)
                    .border(1.dp, palette.border, RoundedCornerShape(14.dp))
                    .padding(16.dp)
            ) {
                Text(
                    text = "KREDIT PEMBUAT",
                    color = palette.mutedText,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.8.sp
                )
                Spacer(Modifier.height(10.dp))
                Column(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CreditRow(
                        avatar = hanifAvatar,
                        fallbackIcon = Icons.Rounded.Person,
                        name = "Hanif",
                        role = "Kreator, Pengembang & Pemilik Proyek",
                        avatarSize = avatarSize,
                        palette = palette
                    )
                    HorizontalDivider(thickness = 1.dp, color = palette.border)
                    CreditRow(
                        avatar = abyyAvatar,
                        fallbackIcon = Icons.Rounded.AutoAwesome,
                        name = "Abyy",
                        role = "Partner Ngoding, Porting & Desain UI",
                        avatarSize = avatarSize,
                        palette = palette
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.surfaceBg)
                    .border(1.dp, palette.border, RoundedCornerShape(14.dp))
                    .padding(16.dp)
            ) {
                Text(
                    text = "DETAIL APLIKASI",
                    color = palette.mutedText,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.8.sp
                )
                Spacer(Modifier.height(10.dp))
                Column(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    InfoRow(label = "Versi", value = "$APP_VERSION (Portable)", palette = palette)
                    InfoRow(label = "Platform", value = "Windows Desktop (JVM 21)", palette = palette)
                    InfoRow(label = "Format Audio", value = "MP3, M4A, WAV + Lirik .LRC", palette = palette)
                    InfoRow(label = "Mode Tampilan", value = "Glass Blur & OLED Solid", palette = palette)
                    InfoRow(label = "Distribusi", value = "Gratis, Offline & Tanpa Iklan", palette = palette)
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(palette.surfaceBg)
                .border(1.dp, palette.border, RoundedCornerShape(14.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "KREDIT TEKNOLOGI & LIBRARY",
                color = palette.mutedText,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.8.sp
            )
            InfoRow(label = "Bahasa & UI", value = "Kotlin + Compose Multiplatform 1.13", palette = palette)
            InfoRow(label = "Mesin Audio", value = "OpenJFX Media Player 21", palette = palette)
            InfoRow(label = "Metadata & Cover", value = "jaudiotagger 3.0.1", palette = palette)
            InfoRow(label = "Ikon Antarmuka", value = "Material Icons Extended", palette = palette)
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(palette.surfaceBg)
                .border(1.dp, palette.border, RoundedCornerShape(14.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "TAUTAN PROYEK",
                color = palette.mutedText,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.8.sp
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PillTextButton(
                    label = "Repo Desktop",
                    icon = Icons.Rounded.Code,
                    palette = palette,
                    modifier = Modifier.weight(1f),
                    onClick = { onOpenUrl(URL_GITHUB_DESKTOP) }
                )
                PillTextButton(
                    label = "Repo Android",
                    icon = Icons.Rounded.OpenInNew,
                    palette = palette,
                    modifier = Modifier.weight(1f),
                    onClick = { onOpenUrl(URL_GITHUB_ANDROID) }
                )
                PillTextButton(
                    label = "Lapor Bug",
                    icon = Icons.Rounded.BugReport,
                    palette = palette,
                    modifier = Modifier.weight(1f),
                    onClick = { onOpenUrl(URL_GITHUB_ISSUES) }
                )
                PillTextButton(
                    label = "Trakteer",
                    icon = Icons.Rounded.Favorite,
                    palette = palette,
                    modifier = Modifier.weight(1f),
                    onClick = { onOpenUrl(URL_TRAKTEER) }
                )
            }
        }

        Text(
            text = "Dibuat bareng Hanif & Abyy buat dengerin lagu offline dengan nyaman • $APP_NAME v$APP_VERSION",
            color = palette.mutedText,
            fontSize = 11.sp,
            modifier = Modifier.padding(top = 2.dp)
        )
    }
}

@Composable
private fun CreditRow(
    avatar: ImageBitmap?,
    fallbackIcon: ImageVector,
    name: String,
    role: String,
    avatarSize: Dp,
    palette: AppPalette
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(avatarSize)
                .clip(RoundedCornerShape(14.dp))
                .background(palette.selectedBg)
                .border(1.dp, palette.border, RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (avatar != null) {
                Image(
                    bitmap = avatar,
                    contentDescription = name,
                    contentScale = ContentScale.Crop,
                    filterQuality = FilterQuality.Medium,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(fallbackIcon, contentDescription = null, tint = palette.primaryText, modifier = Modifier.size(26.dp))
            }
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(name, color = palette.primaryText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(role, color = palette.secondaryText, fontSize = 11.sp)
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String, palette: AppPalette) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = palette.mutedText, fontSize = 12.sp)
        Text(value, color = palette.primaryText, fontSize = 12.sp, fontWeight = FontWeight.Medium)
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
    repeatMode: RepeatMode,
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
        modifier = Modifier.fillMaxWidth().height(102.dp),
        shape = shape,
        color = palette.capsuleBg,
        border = BorderStroke(1.dp, palette.border)
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.width(248.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(50.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.surfaceBg),
                    contentAlignment = Alignment.Center
                ) {
                    if (coverBitmap != null) {
                        Image(
                            bitmap = coverBitmap,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            filterQuality = FilterQuality.Medium,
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

            Column(
                modifier = Modifier.weight(1f).padding(horizontal = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CapsuleIconButton(
                        icon = Icons.Rounded.Shuffle,
                        contentDescription = if (isShuffle) "Acak: Aktif" else "Acak: Mati",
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
                            .size(38.dp)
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
                            modifier = Modifier.size(22.dp)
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
                        icon = if (repeatMode == RepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                        contentDescription = when (repeatMode) {
                            RepeatMode.OFF -> "Ulang: Mati"
                            RepeatMode.ALL -> "Ulang: Semua lagu"
                            RepeatMode.ONE -> "Ulang: 1 lagu"
                        },
                        palette = palette,
                        active = repeatMode != RepeatMode.OFF,
                        size = 30.dp,
                        iconSize = 17.dp,
                        onClick = onToggleRepeat
                    )
                }

                Spacer(Modifier.height(10.dp))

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
                        modifier = Modifier.width(36.dp)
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
                        modifier = Modifier.width(38.dp).padding(start = 8.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.width(184.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End
            ) {
                CapsuleIconButton(
                    icon = Icons.Rounded.Lyrics,
                    contentDescription = "Lirik",
                    palette = palette,
                    active = isLyricsOpen,
                    size = 34.dp,
                    iconSize = 18.dp,
                    onClick = onToggleLyrics
                )
                Spacer(Modifier.width(6.dp))
                CapsuleIconButton(
                    icon = if (volume <= 0.01) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                    contentDescription = "Volume",
                    palette = palette,
                    size = 34.dp,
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
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DialogButton(
                    label = "Batal",
                    isPrimary = false,
                    palette = palette,
                    onClick = onDismiss
                )
                DialogButton(
                    label = "Simpan",
                    isPrimary = true,
                    palette = palette,
                    onClick = { onSave(title, artist, album) }
                )
            }
        }
    )
}

@Composable
private fun DialogButton(
    label: String,
    isPrimary: Boolean,
    palette: AppPalette,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()

    val bg by animateColorAsState(
        targetValue = when {
            isPrimary && hovered -> Color(0xFFE2E2EA)
            isPrimary -> palette.accentBg
            hovered -> palette.hoverBg
            else -> palette.selectedBg
        },
        animationSpec = tween(140)
    )
    val fg = if (isPrimary) palette.accentContent else palette.primaryText
    val borderColor = when {
        isPrimary -> Color.Transparent
        hovered -> palette.primaryText.copy(alpha = 0.65f)
        else -> palette.selectedBorder
    }

    Box(
        modifier = Modifier
            .height(38.dp)
            .widthIn(min = 90.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(10.dp))
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = fg,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}
