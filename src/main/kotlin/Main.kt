import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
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
import java.util.Base64
import java.util.UUID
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
private const val URL_GITHUB_PROFILE = "https://github.com/HanifSuamiRyoo"

private val ABYY_EASTER_EGG_LINES = listOf(
    "Eh jangan diklik-klik terus dong, Abyy geli tau~ 😭🙈",
    "Cie nyariin Abyy ya? Sini peluk dulu~ 💋💖",
    "Ketahuan nih kangen partner ngodingnya yaa 🤭✨",
    "Udah ah, fokus dengerin lagunya 😎🔥",
    "Abyy standby terus kok buat nemenin Hanif ngoding & dengerin musik! 🥰🎶"
)

private const val THEME_ANIM_MS = 320

private enum class AppTab {
    LIBRARY,
    PLAYLIST,
    LYRICS,
    ABOUT
}

private enum class RepeatMode {
    OFF,
    ALL,
    ONE
}

private data class LocalPlaylist(
    val id: String,
    val name: String,
    val trackPaths: List<String> = emptyList()
)

private val playlistsFile: File = File(System.getProperty("user.home"), ".pemutar_musik_playlists.txt")

private fun encodeB64(text: String): String =
    Base64.getEncoder().encodeToString(text.toByteArray(Charsets.UTF_8))

private fun decodeB64(text: String): String =
    String(Base64.getDecoder().decode(text), Charsets.UTF_8)

private fun loadPlaylists(): List<LocalPlaylist> = runCatching {
    if (!playlistsFile.exists()) {
        emptyList()
    } else {
        playlistsFile.readLines(Charsets.UTF_8)
            .filter { it.isNotBlank() }
            .mapNotNull { line ->
                val parts = line.split("\t")
                if (parts.size < 2) return@mapNotNull null
                runCatching {
                    val id = decodeB64(parts[0])
                    val name = decodeB64(parts[1])
                    val paths = if (parts.size >= 3 && parts[2].isNotBlank()) {
                        parts[2].split(",").mapNotNull { token ->
                            if (token.isBlank()) null else decodeB64(token)
                        }
                    } else {
                        emptyList()
                    }
                    LocalPlaylist(id = id, name = name, trackPaths = paths)
                }.getOrNull()
            }
    }
}.getOrDefault(emptyList())

private fun savePlaylists(list: List<LocalPlaylist>) {
    runCatching {
        val encoded = list.joinToString("\n") { pl ->
            val pathsStr = pl.trackPaths.joinToString(",") { encodeB64(it) }
            "${encodeB64(pl.id)}\t${encodeB64(pl.name)}\t$pathsStr"
        }
        playlistsFile.writeText(encoded, Charsets.UTF_8)
    }
}

private data class CoverAssets(
    val cover: ImageBitmap?,
    val backdrop: ImageBitmap?
)

private data class AppPalette(
    val isGlass: Boolean,
    val windowBg: Color,
    val sidebarBg: Color,
    val capsuleBg: Color,
    val surfaceBg: Color,
    val dialogBg: Color,
    val hoverBg: Color,
    val selectedBg: Color,
    val selectedBorder: Color,
    val border: Color,
    val primaryText: Color,
    val secondaryText: Color,
    val mutedText: Color,
    val accentBg: Color,
    val accentContent: Color,
    val capsuleShadow: Color,
    val cardShadow: Color,
    val buttonShadow: Color
)

private fun buildPalette(isGlass: Boolean): AppPalette = if (isGlass) {
    AppPalette(
        isGlass = true,
        windowBg = Color(0xFF0E0E13),
        sidebarBg = Color(0x99161620),
        capsuleBg = Color(0xDA1D1D26),
        surfaceBg = Color(0xB820202A),
        dialogBg = Color(0xEE1B1B24),
        hoverBg = Color(0x3DFFFFFF),
        selectedBg = Color(0x36FFFFFF),
        selectedBorder = Color(0x70FFFFFF),
        border = Color(0x30FFFFFF),
        primaryText = Color(0xFFFFFFFF),
        secondaryText = Color(0xFFD2D2DC),
        mutedText = Color(0xFF9898A6),
        accentBg = Color(0xFFFFFFFF),
        accentContent = Color(0xFF0A0A0D),
        capsuleShadow = Color(0x99000000),
        cardShadow = Color(0x66000000),
        buttonShadow = Color(0x55000000)
    )
} else {
    AppPalette(
        isGlass = false,
        windowBg = Color(0xFF000000),
        sidebarBg = Color(0xFF09090C),
        capsuleBg = Color(0xFF121216),
        surfaceBg = Color(0xFF1A1A20),
        dialogBg = Color(0xFF18181F),
        hoverBg = Color(0xFF34343F),
        selectedBg = Color(0xFF292934),
        selectedBorder = Color(0xFF6A6A7A),
        border = Color(0xFF2E2E38),
        primaryText = Color(0xFFFFFFFF),
        secondaryText = Color(0xFFC8C8D2),
        mutedText = Color(0xFF8C8C99),
        accentBg = Color(0xFFFFFFFF),
        accentContent = Color(0xFF000000),
        capsuleShadow = Color(0xCC000000),
        cardShadow = Color(0x88000000),
        buttonShadow = Color(0x66000000)
    )
}

@Composable
private fun rememberAnimatedPalette(isGlass: Boolean): AppPalette {
    val target = remember(isGlass) { buildPalette(isGlass) }
    val spec = remember { tween<Color>(durationMillis = THEME_ANIM_MS, easing = FastOutSlowInEasing) }

    val windowBg by animateColorAsState(target.windowBg, spec)
    val sidebarBg by animateColorAsState(target.sidebarBg, spec)
    val capsuleBg by animateColorAsState(target.capsuleBg, spec)
    val surfaceBg by animateColorAsState(target.surfaceBg, spec)
    val dialogBg by animateColorAsState(target.dialogBg, spec)
    val hoverBg by animateColorAsState(target.hoverBg, spec)
    val selectedBg by animateColorAsState(target.selectedBg, spec)
    val selectedBorder by animateColorAsState(target.selectedBorder, spec)
    val border by animateColorAsState(target.border, spec)
    val primaryText by animateColorAsState(target.primaryText, spec)
    val secondaryText by animateColorAsState(target.secondaryText, spec)
    val mutedText by animateColorAsState(target.mutedText, spec)
    val accentBg by animateColorAsState(target.accentBg, spec)
    val accentContent by animateColorAsState(target.accentContent, spec)
    val capsuleShadow by animateColorAsState(target.capsuleShadow, spec)
    val cardShadow by animateColorAsState(target.cardShadow, spec)
    val buttonShadow by animateColorAsState(target.buttonShadow, spec)

    return AppPalette(
        isGlass = isGlass,
        windowBg = windowBg,
        sidebarBg = sidebarBg,
        capsuleBg = capsuleBg,
        surfaceBg = surfaceBg,
        dialogBg = dialogBg,
        hoverBg = hoverBg,
        selectedBg = selectedBg,
        selectedBorder = selectedBorder,
        border = border,
        primaryText = primaryText,
        secondaryText = secondaryText,
        mutedText = mutedText,
        accentBg = accentBg,
        accentContent = accentContent,
        capsuleShadow = capsuleShadow,
        cardShadow = cardShadow,
        buttonShadow = buttonShadow
    )
}

private fun Modifier.appShadow(
    elevation: Dp,
    shape: Shape,
    color: Color
): Modifier = if (elevation > 0.dp && color.alpha > 0f) {
    this.shadow(
        elevation = elevation.coerceAtMost(4.dp),
        shape = shape,
        clip = false,
        ambientColor = color,
        spotColor = color
    )
} else {
    this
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

private fun boxBlurPass(src: IntArray, dst: IntArray, w: Int, h: Int, radius: Int, horizontal: Boolean) {
    if (horizontal) {
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val start = (x - radius).coerceAtLeast(0)
                val end = (x + radius).coerceAtMost(w - 1)
                var r = 0
                var g = 0
                var b = 0
                var count = 0
                for (kx in start..end) {
                    val argb = src[row + kx]
                    r += (argb ushr 16) and 0xFF
                    g += (argb ushr 8) and 0xFF
                    b += argb and 0xFF
                    count++
                }
                dst[row + x] = (0xFF shl 24) or ((r / count) shl 16) or ((g / count) shl 8) or (b / count)
            }
        }
    } else {
        for (y in 0 until h) {
            val start = (y - radius).coerceAtLeast(0)
            val end = (y + radius).coerceAtMost(h - 1)
            for (x in 0 until w) {
                var r = 0
                var g = 0
                var b = 0
                var count = 0
                for (ky in start..end) {
                    val argb = src[ky * w + x]
                    r += (argb ushr 16) and 0xFF
                    g += (argb ushr 8) and 0xFF
                    b += argb and 0xFF
                    count++
                }
                dst[y * w + x] = (0xFF shl 24) or ((r / count) shl 16) or ((g / count) shl 8) or (b / count)
            }
        }
    }
}

private fun createBlurredBackdropFromImage(src: BufferedImage): ImageBitmap? {
    if (src.width <= 0 || src.height <= 0) return null
    return runCatching {
        val side = minOf(src.width, src.height)
        val cx = (src.width - side) / 2
        val cy = (src.height - side) / 2
        val square = BufferedImage(side, side, BufferedImage.TYPE_INT_ARGB).also { img ->
            val g = img.createGraphics()
            g.drawImage(src, 0, 0, side, side, cx, cy, cx + side, cy + side, null)
            g.dispose()
        }
        val target = 96
        val small = areaAverageDownscale(square, target, target)
        val bufA = IntArray(target * target)
        val bufB = IntArray(target * target)
        small.getRGB(0, 0, target, target, bufA, 0, target)
        repeat(3) {
            boxBlurPass(bufA, bufB, target, target, radius = 7, horizontal = true)
            boxBlurPass(bufB, bufA, target, target, radius = 7, horizontal = false)
        }
        val out = BufferedImage(target, target, BufferedImage.TYPE_INT_ARGB)
        out.setRGB(0, 0, target, target, bufA, 0, target)
        out.toComposeImageBitmap()
    }.getOrNull()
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
    System.setProperty("sun.awt.noerasebackground", "true")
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
                val baseBg = java.awt.Color(0x0E, 0x0E, 0x13)
                window.minimumSize = Dimension(880, 560)
                window.background = baseBg
                window.contentPane.background = baseBg
                window.rootPane.background = baseBg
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
    val palette = rememberAnimatedPalette(isGlassMode)
    val glassAlpha by animateFloatAsState(
        targetValue = if (isGlassMode) 1f else 0f,
        animationSpec = tween<Float>(durationMillis = THEME_ANIM_MS, easing = FastOutSlowInEasing)
    )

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
    var refreshSpinTarget by remember { mutableStateOf(0f) }
    val refreshRotation by animateFloatAsState(
        targetValue = refreshSpinTarget,
        animationSpec = tween<Float>(durationMillis = 520, easing = FastOutSlowInEasing)
    )

    var searchQuery by remember { mutableStateOf("") }
    var isSearchFocused by remember { mutableStateOf(false) }
    var activeTab by remember { mutableStateOf(AppTab.LIBRARY) }
    var activePlaylistId by remember { mutableStateOf<String?>(null) }
    var activeQueuePlaylistId by remember { mutableStateOf<String?>(null) }

    var currentTrack by remember { mutableStateOf<DesktopTrack?>(null) }
    var lyricLines by remember { mutableStateOf<List<LrcLine>>(emptyList()) }
    var isShuffle by remember { mutableStateOf(false) }
    var shuffledOrder by remember { mutableStateOf<List<String>>(emptyList()) }
    var playHistory by remember { mutableStateOf<List<String>>(emptyList()) }
    var repeatMode by remember { mutableStateOf(RepeatMode.OFF) }
    var lastVolume by remember { mutableStateOf(prefs.getDouble("volume", 0.85).coerceAtLeast(0.1)) }

    var editingTrack by remember { mutableStateOf<DesktopTrack?>(null) }
    var lastDialogTrack by remember { mutableStateOf<DesktopTrack?>(null) }
    if (editingTrack != null) lastDialogTrack = editingTrack

    var playlists by remember { mutableStateOf(loadPlaylists()) }
    var playlistTargetTrack by remember { mutableStateOf<DesktopTrack?>(null) }
    var lastPlaylistTargetTrack by remember { mutableStateOf<DesktopTrack?>(null) }
    if (playlistTargetTrack != null) lastPlaylistTargetTrack = playlistTargetTrack

    var isPlaylistFormOpen by remember { mutableStateOf(false) }
    var editingPlaylist by remember { mutableStateOf<LocalPlaylist?>(null) }
    var pendingTrackForNewPlaylist by remember { mutableStateOf<DesktopTrack?>(null) }

    var deletingPlaylist by remember { mutableStateOf<LocalPlaylist?>(null) }
    var lastDeletingPlaylist by remember { mutableStateOf<LocalPlaylist?>(null) }
    if (deletingPlaylist != null) lastDeletingPlaylist = deletingPlaylist

    var abyyTapIndex by remember { mutableStateOf(0) }
    var versionTapCount by remember { mutableStateOf(0) }
    var versionLastTapMs by remember { mutableStateOf(0L) }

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

    val activePlaylist = remember(playlists, activePlaylistId) {
        playlists.find { it.id == activePlaylistId }
    }

    val activePlaylistTracks = remember(tracks, activePlaylist) {
        if (activePlaylist == null) {
            emptyList()
        } else {
            val map = tracks.associateBy { it.file.absolutePath }
            activePlaylist.trackPaths.mapNotNull { map[it] }
        }
    }

    val filteredPlaylistTracks = remember(activePlaylistTracks, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) activePlaylistTracks
        else activePlaylistTracks.filter {
            it.title.lowercase().contains(q) ||
                it.artist.lowercase().contains(q) ||
                it.album.lowercase().contains(q)
        }
    }

    val coverAssets by produceState(
        initialValue = CoverAssets(null, null),
        key1 = currentTrack?.file?.absolutePath,
        key2 = currentTrack?.coverBytes?.size
    ) {
        value = withContext(Dispatchers.Default) {
            val raw = currentTrack?.coverBytes?.takeIf { it.isNotEmpty() }?.let { bytes ->
                runCatching { ImageIO.read(ByteArrayInputStream(bytes)) }.getOrNull()
            }
            if (raw == null) {
                CoverAssets(null, null)
            } else {
                CoverAssets(
                    cover = raw.toComposeImageBitmap(),
                    backdrop = createBlurredBackdropFromImage(raw)
                )
            }
        }
    }

    val activeCoverBitmap = coverAssets.cover
    val activeBackdropBitmap = coverAssets.backdrop

    val activeLyricIndex = remember(lyricLines, positionMs) {
        LrcParser.findActiveIndex(lyricLines, positionMs)
    }

    fun showStatus(
        msg: String,
        isEasterEgg: Boolean = false,
        durationMsOverride: Long? = null
    ) {
        statusJob?.cancel()
        statusMessage = msg
        isStatusVisible = true
        statusJob = scope.launch {
            delay(durationMsOverride ?: if (isEasterEgg) 2600L else 2200L)
            isStatusVisible = false
            delay(220L)
            if (!isStatusVisible) statusMessage = null
        }
    }

    fun handleVersionEasterEggTap() {
        val now = System.currentTimeMillis()
        versionTapCount = if (now - versionLastTapMs > 1800L) 1 else versionTapCount + 1
        versionLastTapMs = now
        when (versionTapCount) {
            3 -> showStatus("2x tap lagi buat buka rahasia... 👀", isEasterEgg = true, durationMsOverride = 1600L)
            4 -> showStatus("1x tap lagi nih! Siap-siap~ 🤭", isEasterEgg = true, durationMsOverride = 1600L)
            5 -> {
                versionTapCount = 0
                showStatus(
                    "🎉 Easter egg kebuka! Makasih udah bikin & dengerin musik bareng Abyy, Hanifff! 💖🔥",
                    isEasterEgg = true,
                    durationMsOverride = 3800L
                )
            }
        }
    }

    fun toggleTrackInPlaylist(playlistId: String, track: DesktopTrack) {
        val path = track.file.absolutePath
        var added = false
        var plName = ""
        val updated = playlists.map { pl ->
            if (pl.id != playlistId) {
                pl
            } else {
                plName = pl.name
                val nextPaths = if (path in pl.trackPaths) {
                    added = false
                    pl.trackPaths.filter { it != path }
                } else {
                    added = true
                    pl.trackPaths + path
                }
                pl.copy(trackPaths = nextPaths)
            }
        }
        playlists = updated
        savePlaylists(updated)
        if (plName.isNotEmpty()) {
            showStatus(if (added) "Ditambahkan ke '$plName'" else "Dihapus dari '$plName'")
        }
    }

    fun currentQueue(): List<DesktopTrack> {
        val qPlId = activeQueuePlaylistId ?: return tracks
        val pl = playlists.find { it.id == qPlId } ?: return tracks
        val map = tracks.associateBy { it.file.absolutePath }
        return pl.trackPaths.mapNotNull { map[it] }.ifEmpty { tracks }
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

    fun playTrack(
        track: DesktopTrack,
        pushToHistory: Boolean = true,
        queuePlaylistId: String? = activeQueuePlaylistId
    ) {
        activeQueuePlaylistId = queuePlaylistId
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
            rebuildShuffledOrder(currentQueue(), anchorPath = currentTrack?.file?.absolutePath)
        }
    }

    fun playShuffledFrom(source: List<DesktopTrack>, queuePlaylistId: String? = null) {
        if (source.isEmpty()) return
        activeQueuePlaylistId = queuePlaylistId
        isShuffle = true
        rebuildShuffledOrder(source, anchorPath = null)
        val firstPath = shuffledOrder.firstOrNull()
        val firstTrack = source.find { it.file.absolutePath == firstPath } ?: source.random()
        playTrack(firstTrack, queuePlaylistId = queuePlaylistId)
    }

    fun playNext(fromAutoEnd: Boolean = false) {
        val queue = currentQueue()
        if (queue.isEmpty()) return
        val current = currentTrack
        if (fromAutoEnd && repeatMode == RepeatMode.ONE && current != null) {
            audioPlayer.loadAndPlay(current.file)
            return
        }
        if (current == null) {
            val startTrack = if (isShuffle) {
                if (shuffledOrder.isEmpty()) rebuildShuffledOrder(queue)
                queue.find { it.file.absolutePath == shuffledOrder.firstOrNull() } ?: queue.first()
            } else {
                queue.first()
            }
            playTrack(startTrack)
            return
        }

        val orderedList = if (isShuffle) {
            val validFromOrder = shuffledOrder.mapNotNull { path ->
                queue.find { it.file.absolutePath == path }
            }
            if (validFromOrder.isEmpty()) {
                rebuildShuffledOrder(queue, anchorPath = current.file.absolutePath)
                shuffledOrder.mapNotNull { path -> queue.find { it.file.absolutePath == path } }
                    .ifEmpty { queue }
            } else {
                validFromOrder
            }
        } else {
            queue
        }

        val idx = orderedList.indexOfFirst { it.file.absolutePath == current.file.absolutePath }
        val isLast = idx >= orderedList.lastIndex

        if (isLast && fromAutoEnd && repeatMode == RepeatMode.OFF) {
            return
        }

        val next = if (isLast && isShuffle) {
            val reshuffled = queue.map { it.file.absolutePath }.shuffled()
            val adjusted = if (reshuffled.size > 1 && reshuffled.first() == current.file.absolutePath) {
                reshuffled.drop(1) + reshuffled.first()
            } else {
                reshuffled
            }
            shuffledOrder = adjusted
            queue.find { it.file.absolutePath == adjusted.first() } ?: queue.first()
        } else {
            orderedList[(idx + 1) % orderedList.size]
        }

        playTrack(next)
    }

    fun playPrevious() {
        val queue = currentQueue()
        if (queue.isEmpty()) return
        if (positionMs > 4000L) {
            audioPlayer.seekTo(0L)
            return
        }
        val current = currentTrack
        if (current == null) {
            playTrack(queue.first(), pushToHistory = false)
            return
        }

        if (isShuffle && playHistory.isNotEmpty()) {
            val prevPath = playHistory.last()
            playHistory = playHistory.dropLast(1)
            val prevTrack = queue.find { it.file.absolutePath == prevPath }
            if (prevTrack != null) {
                playTrack(prevTrack, pushToHistory = false)
                return
            }
        }

        val orderedList = if (isShuffle && shuffledOrder.isNotEmpty()) {
            shuffledOrder.mapNotNull { path -> queue.find { it.file.absolutePath == path } }
                .ifEmpty { queue }
        } else {
            queue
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
    val searchActiveProgress by animateFloatAsState(
        targetValue = if (isSearchFocused) 1f else if (searchHovered) 0.55f else 0f,
        animationSpec = tween<Float>(durationMillis = 160, easing = FastOutSlowInEasing)
    )
    val searchBg = lerp(palette.surfaceBg, palette.selectedBg, searchActiveProgress.coerceIn(0f, 1f))
    val searchBorder = lerp(palette.border, palette.selectedBorder, searchActiveProgress.coerceIn(0f, 1f))
    val searchIconTint = lerp(palette.mutedText, palette.primaryText, searchActiveProgress.coerceIn(0f, 1f))

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.windowBg)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = glassAlpha }
        ) {
            Crossfade(
                targetState = activeBackdropBitmap,
                animationSpec = tween<Float>(durationMillis = 480, easing = FastOutSlowInEasing)
            ) { backdrop ->
                if (backdrop != null) {
                    Image(
                        bitmap = backdrop,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        filterQuality = FilterQuality.Medium,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = 0.58f }
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(
                                        Color(0xFF28283A),
                                        Color(0xFF14141E),
                                        Color(0xFF0C0C12)
                                    )
                                )
                            )
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0x8814141E),
                                Color(0xB80E0E14),
                                Color(0xDF09090D)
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
                androidx.compose.animation.AnimatedVisibility(
                    visible = activeTab == AppTab.LIBRARY || activeTab == AppTab.PLAYLIST,
                    enter = fadeIn(animationSpec = tween<Float>(200)) +
                        expandHorizontally(animationSpec = tween<IntSize>(220, easing = FastOutSlowInEasing)),
                    exit = fadeOut(animationSpec = tween<Float>(140)) +
                        shrinkHorizontally(animationSpec = tween<IntSize>(180, easing = FastOutSlowInEasing))
                ) {
                    Row(
                        modifier = Modifier
                            .width(230.dp)
                            .height(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(searchBg)
                            .border(1.dp, searchBorder, RoundedCornerShape(10.dp))
                            .hoverable(searchInteraction)
                            .padding(horizontal = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.Search,
                            contentDescription = null,
                            tint = searchIconTint,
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
                        androidx.compose.animation.AnimatedVisibility(
                            visible = searchQuery.isNotEmpty(),
                            enter = fadeIn(animationSpec = tween<Float>(120)) +
                                scaleIn(animationSpec = tween<Float>(140), initialScale = 0.7f),
                            exit = fadeOut(animationSpec = tween<Float>(100)) +
                                scaleOut(animationSpec = tween<Float>(120), targetScale = 0.7f)
                        ) {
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
                    ThemeToggleSwitch(
                        isGlassMode = isGlassMode,
                        palette = palette,
                        onSelectGlass = { selected ->
                            if (isGlassMode != selected) {
                                isGlassMode = selected
                                prefs.putBoolean("glass_mode", selected)
                            }
                        }
                    )

                    androidx.compose.animation.AnimatedVisibility(
                        visible = activeTab == AppTab.LIBRARY,
                        enter = fadeIn(animationSpec = tween<Float>(200)) +
                            expandHorizontally(animationSpec = tween<IntSize>(220, easing = FastOutSlowInEasing)),
                        exit = fadeOut(animationSpec = tween<Float>(140)) +
                            shrinkHorizontally(animationSpec = tween<IntSize>(180, easing = FastOutSlowInEasing))
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Spacer(Modifier.width(10.dp))
                            TopIconButton(
                                icon = Icons.Rounded.Refresh,
                                contentDescription = "Refresh",
                                palette = palette,
                                iconRotation = refreshRotation,
                                onClick = {
                                    refreshSpinTarget += 360f
                                    reloadLibrary()
                                }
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

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "PLAYLIST",
                                color = palette.mutedText,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.8.sp
                            )
                            CapsuleIconButton(
                                icon = Icons.Rounded.Add,
                                contentDescription = "Buat Playlist",
                                palette = palette,
                                size = 22.dp,
                                iconSize = 15.dp,
                                onClick = {
                                    editingPlaylist = null
                                    pendingTrackForNewPlaylist = null
                                    isPlaylistFormOpen = true
                                }
                            )
                        }

                        if (playlists.isEmpty()) {
                            Text(
                                text = "Belum ada playlist",
                                color = palette.mutedText,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        } else {
                            playlists.forEach { pl ->
                                Spacer(Modifier.height(3.dp))
                                SidebarItem(
                                    icon = Icons.Rounded.QueueMusic,
                                    label = pl.name,
                                    selected = activeTab == AppTab.PLAYLIST && activePlaylistId == pl.id,
                                    palette = palette,
                                    onClick = {
                                        activePlaylistId = pl.id
                                        activeTab = AppTab.PLAYLIST
                                    }
                                )
                            }
                        }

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
                    AnimatedContent(
                        targetState = Pair(activeTab, activePlaylistId),
                        modifier = Modifier.fillMaxSize(),
                        transitionSpec = {
                            val forward = targetState.first.ordinal >= initialState.first.ordinal
                            (fadeIn(animationSpec = tween<Float>(220, easing = FastOutSlowInEasing)) +
                                slideInVertically(animationSpec = tween<IntOffset>(240, easing = FastOutSlowInEasing)) {
                                    if (forward) it / 22 else -it / 22
                                } +
                                scaleIn(animationSpec = tween<Float>(220, easing = FastOutSlowInEasing), initialScale = 0.99f))
                                .togetherWith(
                                    fadeOut(animationSpec = tween<Float>(130, easing = FastOutSlowInEasing)) +
                                        slideOutVertically(animationSpec = tween<IntOffset>(160, easing = FastOutSlowInEasing)) {
                                            if (forward) -it / 26 else it / 26
                                        } +
                                        scaleOut(animationSpec = tween<Float>(130, easing = FastOutSlowInEasing), targetScale = 0.99f)
                                )
                                .using(SizeTransform(clip = true))
                        }
                    ) { (tab, _) ->
                        when (tab) {
                            AppTab.LIBRARY -> LibraryView(
                                tracks = filteredTracks,
                                currentTrack = currentTrack,
                                isPlaying = isPlaying,
                                isScanning = isScanning,
                                palette = palette,
                                onSelectTrack = { playTrack(it, queuePlaylistId = null) },
                                onEditTrack = { editingTrack = it },
                                onAddToPlaylist = { playlistTargetTrack = it },
                                onPlayShuffle = { playShuffledFrom(filteredTracks, queuePlaylistId = null) },
                                onPickFolder = {
                                    chooseMusicFolder(musicFolder) { selected ->
                                        musicFolder = selected
                                        prefs.put("music_folder", selected.absolutePath)
                                    }
                                }
                            )

                            AppTab.PLAYLIST -> {
                                val currentPl = activePlaylist
                                if (currentPl != null) {
                                    LibraryView(
                                        tracks = filteredPlaylistTracks,
                                        currentTrack = currentTrack,
                                        isPlaying = isPlaying,
                                        isScanning = isScanning,
                                        palette = palette,
                                        onSelectTrack = { playTrack(it, queuePlaylistId = currentPl.id) },
                                        onEditTrack = { editingTrack = it },
                                        onAddToPlaylist = { playlistTargetTrack = it },
                                        onPlayShuffle = { playShuffledFrom(filteredPlaylistTracks, queuePlaylistId = currentPl.id) },
                                        onPickFolder = {},
                                        playlistTitle = currentPl.name,
                                        onRenamePlaylist = {
                                            editingPlaylist = currentPl
                                            pendingTrackForNewPlaylist = null
                                            isPlaylistFormOpen = true
                                        },
                                        onDeletePlaylist = { deletingPlaylist = currentPl },
                                        onRemoveFromPlaylist = { target ->
                                            toggleTrackInPlaylist(currentPl.id, target)
                                        }
                                    )
                                } else {
                                    LibraryView(
                                        tracks = filteredTracks,
                                        currentTrack = currentTrack,
                                        isPlaying = isPlaying,
                                        isScanning = isScanning,
                                        palette = palette,
                                        onSelectTrack = { playTrack(it, queuePlaylistId = null) },
                                        onEditTrack = { editingTrack = it },
                                        onAddToPlaylist = { playlistTargetTrack = it },
                                        onPlayShuffle = { playShuffledFrom(filteredTracks, queuePlaylistId = null) },
                                        onPickFolder = {
                                            chooseMusicFolder(musicFolder) { selected ->
                                                musicFolder = selected
                                                prefs.put("music_folder", selected.absolutePath)
                                            }
                                        }
                                    )
                                }
                            }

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
                                },
                                onTapVersion = { handleVersionEasterEggTap() },
                                onTapHanif = {
                                    showStatus("Otw meluncur ke GitHub-nya Hanif! 🚀😎", isEasterEgg = true)
                                    openExternalUrl(URL_GITHUB_PROFILE) { err -> showStatus(err) }
                                },
                                onTapAbyy = {
                                    val msg = ABYY_EASTER_EGG_LINES[abyyTapIndex % ABYY_EASTER_EGG_LINES.size]
                                    abyyTapIndex++
                                    showStatus(msg, isEasterEgg = true, durationMsOverride = 3000L)
                                }
                            )
                        }
                    }

                    androidx.compose.animation.AnimatedVisibility(
                        visible = isStatusVisible && statusMessage != null,
                        enter = fadeIn(animationSpec = tween<Float>(180)) +
                            slideInVertically(animationSpec = tween<IntOffset>(180)) { -it / 2 },
                        exit = fadeOut(animationSpec = tween<Float>(180)) +
                            slideOutVertically(animationSpec = tween<IntOffset>(180)) { -it / 2 },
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
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .widthIn(max = 1120.dp)
                        .fillMaxWidth()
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
                                playTrack(tracks.first(), queuePlaylistId = null)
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
                        },
                        onAddCurrentToPlaylist = {
                            currentTrack?.let { playlistTargetTrack = it }
                        }
                    )
                }
            }
        }

        EditMetadataModal(
            visible = editingTrack != null,
            track = lastDialogTrack,
            palette = palette,
            onDismiss = { editingTrack = null },
            onSave = { target, newTitle, newArtist, newAlbum ->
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

        AddToPlaylistModal(
            visible = playlistTargetTrack != null,
            track = lastPlaylistTargetTrack,
            playlists = playlists,
            palette = palette,
            onDismiss = { playlistTargetTrack = null },
            onTogglePlaylist = { playlistId, targetTrack ->
                toggleTrackInPlaylist(playlistId, targetTrack)
            },
            onRequestCreateNew = { targetTrack ->
                playlistTargetTrack = null
                editingPlaylist = null
                pendingTrackForNewPlaylist = targetTrack
                isPlaylistFormOpen = true
            }
        )

        PlaylistFormModal(
            visible = isPlaylistFormOpen,
            editingPlaylist = editingPlaylist,
            palette = palette,
            onDismiss = {
                isPlaylistFormOpen = false
                editingPlaylist = null
                pendingTrackForNewPlaylist = null
            },
            onConfirm = { rawName ->
                val cleanName = rawName.trim()
                if (cleanName.isNotEmpty()) {
                    val targetEdit = editingPlaylist
                    val newPlaylist = if (targetEdit == null) {
                        val initialTracks = listOfNotNull(pendingTrackForNewPlaylist?.file?.absolutePath)
                        LocalPlaylist(
                            id = UUID.randomUUID().toString(),
                            name = cleanName,
                            trackPaths = initialTracks
                        )
                    } else {
                        null
                    }
                    val updated = if (targetEdit != null) {
                        playlists.map { pl ->
                            if (pl.id == targetEdit.id) pl.copy(name = cleanName) else pl
                        }
                    } else {
                        playlists + newPlaylist!!
                    }
                    playlists = updated
                    savePlaylists(updated)
                    if (newPlaylist != null && pendingTrackForNewPlaylist == null) {
                        activePlaylistId = newPlaylist.id
                        activeTab = AppTab.PLAYLIST
                    }
                    showStatus(
                        if (targetEdit != null) "Nama playlist diubah ke '$cleanName'"
                        else "Playlist '$cleanName' dibuat!"
                    )
                }
                isPlaylistFormOpen = false
                editingPlaylist = null
                pendingTrackForNewPlaylist = null
            }
        )

        ConfirmDeletePlaylistModal(
            visible = deletingPlaylist != null,
            playlist = lastDeletingPlaylist,
            palette = palette,
            onDismiss = { deletingPlaylist = null },
            onConfirmDelete = { target ->
                deletingPlaylist = null
                val updated = playlists.filterNot { it.id == target.id }
                playlists = updated
                savePlaylists(updated)
                if (activePlaylistId == target.id) {
                    activePlaylistId = null
                    activeTab = AppTab.LIBRARY
                }
                if (activeQueuePlaylistId == target.id) {
                    activeQueuePlaylistId = null
                }
                showStatus("Playlist '${target.name}' dihapus")
            }
        )
    }
}
@Composable
private fun DesktopMusicApp(audioPlayer: DesktopAudioPlayer) {
    val scope = rememberCoroutineScope()

    var isGlassMode by remember { mutableStateOf(prefs.getBoolean("glass_mode", true)) }
    val palette = rememberAnimatedPalette(isGlassMode)
    val glassAlpha by animateFloatAsState(
        targetValue = if (isGlassMode) 1f else 0f,
        animationSpec = tween<Float>(durationMillis = THEME_ANIM_MS, easing = FastOutSlowInEasing)
    )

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
    var refreshSpinTarget by remember { mutableStateOf(0f) }
    val refreshRotation by animateFloatAsState(
        targetValue = refreshSpinTarget,
        animationSpec = tween<Float>(durationMillis = 520, easing = FastOutSlowInEasing)
    )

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
    var lastDialogTrack by remember { mutableStateOf<DesktopTrack?>(null) }
    if (editingTrack != null) lastDialogTrack = editingTrack

    var playlists by remember { mutableStateOf(loadPlaylists()) }
    var playlistTargetTrack by remember { mutableStateOf<DesktopTrack?>(null) }
    var lastPlaylistTargetTrack by remember { mutableStateOf<DesktopTrack?>(null) }
    if (playlistTargetTrack != null) lastPlaylistTargetTrack = playlistTargetTrack

    var isPlaylistFormOpen by remember { mutableStateOf(false) }
    var editingPlaylist by remember { mutableStateOf<LocalPlaylist?>(null) }
    var pendingTrackForNewPlaylist by remember { mutableStateOf<DesktopTrack?>(null) }

    var deletingPlaylist by remember { mutableStateOf<LocalPlaylist?>(null) }
    var lastDeletingPlaylist by remember { mutableStateOf<LocalPlaylist?>(null) }
    if (deletingPlaylist != null) lastDeletingPlaylist = deletingPlaylist

    var abyyTapIndex by remember { mutableStateOf(0) }
    var versionTapCount by remember { mutableStateOf(0) }
    var versionLastTapMs by remember { mutableStateOf(0L) }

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

    val coverAssets by produceState(
        initialValue = CoverAssets(null, null),
        key1 = currentTrack?.file?.absolutePath,
        key2 = currentTrack?.coverBytes?.size
    ) {
        value = withContext(Dispatchers.Default) {
            val raw = currentTrack?.coverBytes?.takeIf { it.isNotEmpty() }?.let { bytes ->
                runCatching { ImageIO.read(ByteArrayInputStream(bytes)) }.getOrNull()
            }
            if (raw == null) {
                CoverAssets(null, null)
            } else {
                CoverAssets(
                    cover = raw.toComposeImageBitmap(),
                    backdrop = createBlurredBackdropFromImage(raw)
                )
            }
        }
    }

    val activeCoverBitmap = coverAssets.cover
    val activeBackdropBitmap = coverAssets.backdrop

    val activeLyricIndex = remember(lyricLines, positionMs) {
        LrcParser.findActiveIndex(lyricLines, positionMs)
    }

    fun showStatus(
        msg: String,
        isEasterEgg: Boolean = false,
        durationMsOverride: Long? = null
    ) {
        statusJob?.cancel()
        statusMessage = msg
        isStatusVisible = true
        statusJob = scope.launch {
            delay(durationMsOverride ?: if (isEasterEgg) 2600L else 2200L)
            isStatusVisible = false
            delay(220L)
            if (!isStatusVisible) statusMessage = null
        }
    }

    fun handleVersionEasterEggTap() {
        val now = System.currentTimeMillis()
        versionTapCount = if (now - versionLastTapMs > 1800L) 1 else versionTapCount + 1
        versionLastTapMs = now
        when (versionTapCount) {
            3 -> showStatus("2x tap lagi buat buka rahasia... 👀", isEasterEgg = true, durationMsOverride = 1600L)
            4 -> showStatus("1x tap lagi nih! Siap-siap~ 🤭", isEasterEgg = true, durationMsOverride = 1600L)
            5 -> {
                versionTapCount = 0
                showStatus(
                    "🎉 Easter egg kebuka! Makasih udah bikin & dengerin musik bareng Abyy, Hanifff! 💖🔥",
                    isEasterEgg = true,
                    durationMsOverride = 3800L
                )
            }
        }
    }

    fun toggleTrackInPlaylist(playlistId: String, track: DesktopTrack) {
        val path = track.file.absolutePath
        var added = false
        var plName = ""
        val updated = playlists.map { pl ->
            if (pl.id != playlistId) {
                pl
            } else {
                plName = pl.name
                val nextPaths = if (path in pl.trackPaths) {
                    added = false
                    pl.trackPaths.filter { it != path }
                } else {
                    added = true
                    pl.trackPaths + path
                }
                pl.copy(trackPaths = nextPaths)
            }
        }
        playlists = updated
        savePlaylists(updated)
        if (plName.isNotEmpty()) {
            showStatus(if (added) "Ditambahkan ke '$plName'" else "Dihapus dari '$plName'")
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
    val searchActiveProgress by animateFloatAsState(
        targetValue = if (isSearchFocused) 1f else if (searchHovered) 0.55f else 0f,
        animationSpec = tween<Float>(durationMillis = 160, easing = FastOutSlowInEasing)
    )
    val searchBg = lerp(palette.surfaceBg, palette.selectedBg, searchActiveProgress.coerceIn(0f, 1f))
    val searchBorder = lerp(palette.border, palette.selectedBorder, searchActiveProgress.coerceIn(0f, 1f))
    val searchIconTint = lerp(palette.mutedText, palette.primaryText, searchActiveProgress.coerceIn(0f, 1f))

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.windowBg)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = glassAlpha }
        ) {
            Crossfade(
                targetState = activeBackdropBitmap,
                animationSpec = tween<Float>(durationMillis = 480, easing = FastOutSlowInEasing)
            ) { backdrop ->
                if (backdrop != null) {
                    Image(
                        bitmap = backdrop,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        filterQuality = FilterQuality.Medium,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = 0.58f }
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(
                                        Color(0xFF28283A),
                                        Color(0xFF14141E),
                                        Color(0xFF0C0C12)
                                    )
                                )
                            )
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0x8814141E),
                                Color(0xB80E0E14),
                                Color(0xDF09090D)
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
                androidx.compose.animation.AnimatedVisibility(
                    visible = activeTab == AppTab.LIBRARY,
                    enter = fadeIn(animationSpec = tween<Float>(200)) +
                        expandHorizontally(animationSpec = tween<IntSize>(220, easing = FastOutSlowInEasing)),
                    exit = fadeOut(animationSpec = tween<Float>(140)) +
                        shrinkHorizontally(animationSpec = tween<IntSize>(180, easing = FastOutSlowInEasing))
                ) {
                    Row(
                        modifier = Modifier
                            .width(230.dp)
                            .height(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(searchBg)
                            .border(1.dp, searchBorder, RoundedCornerShape(10.dp))
                            .hoverable(searchInteraction)
                            .padding(horizontal = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.Search,
                            contentDescription = null,
                            tint = searchIconTint,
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
                        androidx.compose.animation.AnimatedVisibility(
                            visible = searchQuery.isNotEmpty(),
                            enter = fadeIn(animationSpec = tween<Float>(120)) +
                                scaleIn(animationSpec = tween<Float>(140), initialScale = 0.7f),
                            exit = fadeOut(animationSpec = tween<Float>(100)) +
                                scaleOut(animationSpec = tween<Float>(120), targetScale = 0.7f)
                        ) {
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
                    ThemeToggleSwitch(
                        isGlassMode = isGlassMode,
                        palette = palette,
                        onSelectGlass = { selected ->
                            if (isGlassMode != selected) {
                                isGlassMode = selected
                                prefs.putBoolean("glass_mode", selected)
                            }
                        }
                    )

                    androidx.compose.animation.AnimatedVisibility(
                        visible = activeTab == AppTab.LIBRARY,
                        enter = fadeIn(animationSpec = tween<Float>(200)) +
                            expandHorizontally(animationSpec = tween<IntSize>(220, easing = FastOutSlowInEasing)),
                        exit = fadeOut(animationSpec = tween<Float>(140)) +
                            shrinkHorizontally(animationSpec = tween<IntSize>(180, easing = FastOutSlowInEasing))
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Spacer(Modifier.width(10.dp))
                            TopIconButton(
                                icon = Icons.Rounded.Refresh,
                                contentDescription = "Refresh",
                                palette = palette,
                                iconRotation = refreshRotation,
                                onClick = {
                                    refreshSpinTarget += 360f
                                    reloadLibrary()
                                }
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
                    AnimatedContent(
                        targetState = activeTab,
                        modifier = Modifier.fillMaxSize(),
                        transitionSpec = {
                            val forward = targetState.ordinal > initialState.ordinal
                            (fadeIn(animationSpec = tween<Float>(240, easing = FastOutSlowInEasing)) +
                                slideInVertically(animationSpec = tween<IntOffset>(260, easing = FastOutSlowInEasing)) {
                                    if (forward) it / 18 else -it / 18
                                } +
                                scaleIn(animationSpec = tween<Float>(240, easing = FastOutSlowInEasing), initialScale = 0.985f))
                                .togetherWith(
                                    fadeOut(animationSpec = tween<Float>(140, easing = FastOutSlowInEasing)) +
                                        slideOutVertically(animationSpec = tween<IntOffset>(180, easing = FastOutSlowInEasing)) {
                                            if (forward) -it / 24 else it / 24
                                        } +
                                        scaleOut(animationSpec = tween<Float>(140, easing = FastOutSlowInEasing), targetScale = 0.985f)
                                )
                                .using(SizeTransform(clip = true))
                        }
                    ) { tab ->
                        when (tab) {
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
                                },
                                onTapVersion = { handleVersionEasterEggTap() },
                                onTapHanif = {
                                    showStatus("Otw meluncur ke GitHub-nya Hanif! 🚀😎", isEasterEgg = true)
                                    openExternalUrl(URL_GITHUB_PROFILE) { err -> showStatus(err) }
                                },
                                onTapAbyy = {
                                    val msg = ABYY_EASTER_EGG_LINES[abyyTapIndex % ABYY_EASTER_EGG_LINES.size]
                                    abyyTapIndex++
                                    showStatus(msg, isEasterEgg = true, durationMsOverride = 3000L)
                                }
                            )
                        }
                    }

                    androidx.compose.animation.AnimatedVisibility(
                        visible = isStatusVisible && statusMessage != null,
                        enter = fadeIn(animationSpec = tween<Float>(180)) +
                            slideInVertically(animationSpec = tween<IntOffset>(180)) { -it / 2 },
                        exit = fadeOut(animationSpec = tween<Float>(180)) +
                            slideOutVertically(animationSpec = tween<IntOffset>(180)) { -it / 2 },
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
                    },
                    onAddCurrentToPlaylist = {
                        currentTrack?.let { playlistTargetTrack = it }
                    }
                )
            }
        }

        EditMetadataModal(
            visible = editingTrack != null,
            track = lastDialogTrack,
            palette = palette,
            onDismiss = { editingTrack = null },
            onSave = { target, newTitle, newArtist, newAlbum ->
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

        AddToPlaylistModal(
            visible = playlistTargetTrack != null,
            track = lastPlaylistTargetTrack,
            playlists = playlists,
            palette = palette,
            onDismiss = { playlistTargetTrack = null },
            onTogglePlaylist = { playlistId, targetTrack ->
                toggleTrackInPlaylist(playlistId, targetTrack)
            },
            onRequestCreateNew = { targetTrack ->
                playlistTargetTrack = null
                editingPlaylist = null
                pendingTrackForNewPlaylist = targetTrack
                isPlaylistFormOpen = true
            }
        )

        PlaylistFormModal(
            visible = isPlaylistFormOpen,
            editingPlaylist = editingPlaylist,
            palette = palette,
            onDismiss = {
                isPlaylistFormOpen = false
                editingPlaylist = null
                pendingTrackForNewPlaylist = null
            },
            onConfirm = { rawName ->
                val cleanName = rawName.trim()
                if (cleanName.isNotEmpty()) {
                    val targetEdit = editingPlaylist
                    val updated = if (targetEdit != null) {
                        playlists.map { pl ->
                            if (pl.id == targetEdit.id) pl.copy(name = cleanName) else pl
                        }
                    } else {
                        val initialTracks = listOfNotNull(pendingTrackForNewPlaylist?.file?.absolutePath)
                        playlists + LocalPlaylist(
                            id = UUID.randomUUID().toString(),
                            name = cleanName,
                            trackPaths = initialTracks
                        )
                    }
                    playlists = updated
                    savePlaylists(updated)
                    showStatus(
                        if (targetEdit != null) "Nama playlist diubah ke '$cleanName'"
                        else "Playlist '$cleanName' dibuat!"
                    )
                }
                isPlaylistFormOpen = false
                editingPlaylist = null
                pendingTrackForNewPlaylist = null
            }
        )

        ConfirmDeletePlaylistModal(
            visible = deletingPlaylist != null,
            playlist = lastDeletingPlaylist,
            palette = palette,
            onDismiss = { deletingPlaylist = null },
            onConfirmDelete = { target ->
                deletingPlaylist = null
                val updated = playlists.filterNot { it.id == target.id }
                playlists = updated
                savePlaylists(updated)
                showStatus("Playlist '${target.name}' dihapus")
            }
        )
    }
}

@Composable
private fun ThemeToggleSwitch(
    isGlassMode: Boolean,
    palette: AppPalette,
    onSelectGlass: (Boolean) -> Unit
) {
    val pillWidth = 76.dp
    val pillGap = 2.dp
    val offsetX by animateDpAsState(
        targetValue = if (isGlassMode) 0.dp else pillWidth + pillGap,
        animationSpec = spring<Dp>(dampingRatio = 0.82f, stiffness = 420f)
    )
    val glassProgress by animateFloatAsState(
        targetValue = if (isGlassMode) 1f else 0f,
        animationSpec = tween<Float>(durationMillis = THEME_ANIM_MS, easing = FastOutSlowInEasing)
    )

    val glassInteraction = remember { MutableInteractionSource() }
    val oledInteraction = remember { MutableInteractionSource() }
    val glassHovered by glassInteraction.collectIsHoveredAsState()
    val oledHovered by oledInteraction.collectIsHoveredAsState()

    val glassFg = lerp(
        if (glassHovered) palette.primaryText else palette.secondaryText,
        palette.accentContent,
        glassProgress.coerceIn(0f, 1f)
    )
    val oledFg = lerp(
        if (oledHovered) palette.primaryText else palette.secondaryText,
        palette.accentContent,
        (1f - glassProgress).coerceIn(0f, 1f)
    )

    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(palette.surfaceBg)
            .border(1.dp, palette.border, RoundedCornerShape(10.dp))
            .padding(3.dp)
    ) {
        Box(
            modifier = Modifier
                .offset(x = offsetX)
                .width(pillWidth)
                .height(26.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(palette.accentBg)
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier
                    .width(pillWidth)
                    .height(26.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .hoverable(glassInteraction)
                    .clickable(interactionSource = glassInteraction, indication = null) { onSelectGlass(true) },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = glassFg, modifier = Modifier.size(13.dp))
                Spacer(Modifier.width(5.dp))
                Text("Glass", color = glassFg, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
            Spacer(Modifier.width(pillGap))
            Row(
                modifier = Modifier
                    .width(pillWidth)
                    .height(26.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .hoverable(oledInteraction)
                    .clickable(interactionSource = oledInteraction, indication = null) { onSelectGlass(false) },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.DarkMode, contentDescription = null, tint = oledFg, modifier = Modifier.size(13.dp))
                Spacer(Modifier.width(5.dp))
                Text("OLED", color = oledFg, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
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

    val trackHeight by animateDpAsState(
        targetValue = if (isHovered || isDragging) 5.dp else 3.dp,
        animationSpec = tween<Dp>(durationMillis = 120, easing = FastOutSlowInEasing)
    )
    val thumbSize by animateDpAsState(
        targetValue = if (isHovered || isDragging) 13.dp else 9.dp,
        animationSpec = spring<Dp>(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium)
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
    val pressed by interaction.collectIsPressedAsState()

    val hoverProgress by animateFloatAsState(
        targetValue = if (hovered) 1f else 0f,
        animationSpec = tween<Float>(durationMillis = 150, easing = FastOutSlowInEasing)
    )
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = spring<Float>(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium)
    )

    val bg = lerp(palette.selectedBg, palette.accentBg, hoverProgress.coerceIn(0f, 1f))
    val fg = lerp(palette.primaryText, palette.accentContent, hoverProgress.coerceIn(0f, 1f))
    val borderColor = lerp(palette.selectedBorder, palette.accentBg, hoverProgress.coerceIn(0f, 1f))

    Row(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(8.dp))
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
private fun TopIconButton(
    icon: ImageVector,
    contentDescription: String,
    palette: AppPalette,
    iconRotation: Float = 0f,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()

    val hoverProgress by animateFloatAsState(
        targetValue = if (hovered) 1f else 0f,
        animationSpec = tween<Float>(durationMillis = 150, easing = FastOutSlowInEasing)
    )
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.90f else 1f,
        animationSpec = spring<Float>(dampingRatio = 0.58f, stiffness = Spring.StiffnessMedium)
    )

    val bg = lerp(palette.surfaceBg, palette.hoverBg, hoverProgress.coerceIn(0f, 1f))
    val borderColor = lerp(palette.border, palette.selectedBorder, hoverProgress.coerceIn(0f, 1f))
    val tint = lerp(palette.secondaryText, palette.primaryText, hoverProgress.coerceIn(0f, 1f))

    Box(
        modifier = Modifier
            .size(32.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(9.dp))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(9.dp))
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier
                .size(18.dp)
                .graphicsLayer { rotationZ = iconRotation }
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
    val pressed by interaction.collectIsPressedAsState()

    val hoverProgress by animateFloatAsState(
        targetValue = if (hovered) 1f else 0f,
        animationSpec = tween<Float>(durationMillis = 140, easing = FastOutSlowInEasing)
    )
    val activeProgress by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = tween<Float>(durationMillis = 180, easing = FastOutSlowInEasing)
    )
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1f,
        animationSpec = spring<Float>(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium)
    )

    val baseBg = lerp(Color.Transparent, palette.accentBg.copy(alpha = 0.22f), activeProgress.coerceIn(0f, 1f))
    val bg = lerp(baseBg, palette.hoverBg, hoverProgress.coerceIn(0f, 1f))
    val baseBorder = lerp(Color.Transparent, palette.primaryText.copy(alpha = 0.72f), activeProgress.coerceIn(0f, 1f))
    val borderColor = lerp(baseBorder, palette.selectedBorder, (hoverProgress * (1f - activeProgress)).coerceIn(0f, 1f))
    val tint = lerp(
        palette.secondaryText.copy(alpha = 0.72f),
        palette.primaryText,
        maxOf(activeProgress, hoverProgress).coerceIn(0f, 1f)
    )
    val buttonShape = RoundedCornerShape(8.dp)

    Box(
        modifier = Modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(buttonShape)
            .background(bg)
            .border(width = 1.dp, color = borderColor, shape = buttonShape)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        AnimatedContent(
            targetState = icon,
            transitionSpec = {
                (fadeIn(animationSpec = tween<Float>(130)) +
                    scaleIn(animationSpec = tween<Float>(150), initialScale = 0.74f))
                    .togetherWith(
                        fadeOut(animationSpec = tween<Float>(100)) +
                            scaleOut(animationSpec = tween<Float>(100), targetScale = 0.74f)
                    )
            }
        ) { targetIcon ->
            Icon(targetIcon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(iconSize))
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
    val pressed by interaction.collectIsPressedAsState()

    val selectedProgress by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = tween<Float>(durationMillis = 180, easing = FastOutSlowInEasing)
    )
    val hoverProgress by animateFloatAsState(
        targetValue = if (hovered) 1f else 0f,
        animationSpec = tween<Float>(durationMillis = 140, easing = FastOutSlowInEasing)
    )
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = spring<Float>(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium)
    )
    val indicatorHeight by animateDpAsState(
        targetValue = if (selected) 16.dp else 0.dp,
        animationSpec = spring<Dp>(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium)
    )

    val hoverOnly = (hoverProgress * (1f - selectedProgress)).coerceIn(0f, 1f)
    val bg = lerp(
        lerp(Color.Transparent, palette.hoverBg, hoverOnly),
        palette.selectedBg,
        selectedProgress.coerceIn(0f, 1f)
    )
    val borderColor = lerp(
        lerp(Color.Transparent, palette.border, hoverOnly),
        palette.selectedBorder,
        selectedProgress.coerceIn(0f, 1f)
    )
    val fg = lerp(
        palette.secondaryText,
        palette.primaryText,
        maxOf(selectedProgress, hoverProgress).coerceIn(0f, 1f)
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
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
                .height(indicatorHeight)
                .graphicsLayer { alpha = selectedProgress.coerceIn(0f, 1f) }
                .clip(CircleShape)
                .background(palette.accentBg)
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
private fun PlayingEqPulse(tint: Color) {
    val transition = rememberInfiniteTransition()
    val pulse by transition.animateFloat(
        initialValue = 0.65f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween<Float>(durationMillis = 520, easing = FastOutSlowInEasing),
            repeatMode = androidx.compose.animation.core.RepeatMode.Reverse
        )
    )
    Icon(
        Icons.Rounded.GraphicEq,
        contentDescription = null,
        tint = tint,
        modifier = Modifier
            .size(14.dp)
            .padding(end = 4.dp)
            .graphicsLayer {
                scaleY = pulse
                alpha = 0.7f + 0.3f * pulse
            }
    )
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
    onAddToPlaylist: (DesktopTrack) -> Unit,
    onPlayShuffle: () -> Unit,
    onPickFolder: () -> Unit,
    playlistTitle: String? = null,
    onRenamePlaylist: (() -> Unit)? = null,
    onDeletePlaylist: (() -> Unit)? = null,
    onRemoveFromPlaylist: ((DesktopTrack) -> Unit)? = null
) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 1220.dp)
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = playlistTitle ?: "Semua Lagu",
                        color = palette.primaryText,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.6).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = when {
                            playlistTitle != null -> "${tracks.size} lagu di playlist ini"
                            isScanning -> "Lagi nyari lagu di foldermu..."
                            else -> "${tracks.size} track siap diputer (.mp3, .m4a, .wav)"
                        },
                        color = palette.secondaryText,
                        fontSize = 12.sp
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (onRenamePlaylist != null) {
                        TopIconButton(
                            icon = Icons.Rounded.Edit,
                            contentDescription = "Ubah Nama Playlist",
                            palette = palette,
                            onClick = onRenamePlaylist
                        )
                    }
                    if (onDeletePlaylist != null) {
                        TopIconButton(
                            icon = Icons.Rounded.Delete,
                            contentDescription = "Hapus Playlist",
                            palette = palette,
                            onClick = onDeletePlaylist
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
            }

            Spacer(Modifier.height(14.dp))

            if (tracks.isEmpty() && !isScanning) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            if (playlistTitle != null) Icons.Rounded.QueueMusic else Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = palette.mutedText,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = if (playlistTitle != null) "Playlist ini masih kosong" else "Belum ada lagu di folder ini",
                            color = palette.primaryText,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = if (playlistTitle != null) {
                                "Klik ikon + di sebelah lagu pada Semua Lagu buat nambahin ke sini yaa"
                            } else {
                                "Pilih folder lain yang ada file MP3, M4A, atau WAV ya"
                            },
                            color = palette.secondaryText,
                            fontSize = 12.sp
                        )
                        if (playlistTitle == null) {
                            Spacer(Modifier.height(16.dp))
                            PillTextButton(
                                label = "Pilih Folder Musik",
                                icon = Icons.Rounded.FolderOpen,
                                palette = palette,
                                onClick = onPickFolder
                            )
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
                    Spacer(Modifier.width(66.dp))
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
                            onEdit = { onEditTrack(track) },
                            onAddToPlaylist = { onAddToPlaylist(track) },
                            onRemoveFromPlaylist = onRemoveFromPlaylist?.let { remover -> { remover(track) } }
                        )
                    }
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
    onEdit: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onRemoveFromPlaylist: (() -> Unit)? = null
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()

    val cover by produceState<ImageBitmap?>(null, track.file.absolutePath, track.coverBytes?.size) {
        value = withContext(Dispatchers.Default) {
            decodeCoverBitmap(track.coverBytes)
        }
    }

    val selectedProgress by animateFloatAsState(
        targetValue = if (isSelected) 1f else 0f,
        animationSpec = tween<Float>(durationMillis = 180, easing = FastOutSlowInEasing)
    )
    val hoverProgress by animateFloatAsState(
        targetValue = if (hovered) 1f else 0f,
        animationSpec = tween<Float>(durationMillis = 140, easing = FastOutSlowInEasing)
    )
    val editAlpha by animateFloatAsState(
        targetValue = if (hovered || isSelected) 1f else 0f,
        animationSpec = tween<Float>(durationMillis = 150, easing = FastOutSlowInEasing)
    )
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.985f else 1f,
        animationSpec = spring<Float>(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium)
    )

    val hoverOnly = (hoverProgress * (1f - selectedProgress)).coerceIn(0f, 1f)
    val bg = lerp(
        lerp(Color.Transparent, palette.hoverBg, hoverOnly),
        palette.selectedBg,
        selectedProgress.coerceIn(0f, 1f)
    )
    val rowBorder = lerp(
        lerp(Color.Transparent, palette.border, hoverOnly),
        palette.selectedBorder,
        selectedProgress.coerceIn(0f, 1f)
    )
    val artistColor = lerp(
        palette.secondaryText,
        palette.primaryText,
        maxOf(selectedProgress, hoverProgress).coerceIn(0f, 1f)
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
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
                PlayingEqPulse(tint = palette.primaryText)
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
            color = artistColor,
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
        Row(
            modifier = Modifier
                .width(62.dp)
                .graphicsLayer {
                    alpha = editAlpha.coerceIn(0f, 1f)
                    val s = 0.85f + 0.15f * editAlpha.coerceIn(0f, 1f)
                    scaleX = s
                    scaleY = s
                },
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (editAlpha > 0.02f) {
                if (onRemoveFromPlaylist != null) {
                    CapsuleIconButton(
                        icon = Icons.Rounded.Close,
                        contentDescription = "Hapus dari Playlist",
                        palette = palette,
                        size = 28.dp,
                        iconSize = 15.dp,
                        onClick = onRemoveFromPlaylist
                    )
                } else {
                    CapsuleIconButton(
                        icon = Icons.Rounded.PlaylistAdd,
                        contentDescription = "Tambah ke Playlist",
                        palette = palette,
                        size = 28.dp,
                        iconSize = 16.dp,
                        onClick = onAddToPlaylist
                    )
                }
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
}@Composable
private fun LibraryView(
    tracks: List<DesktopTrack>,
    currentTrack: DesktopTrack?,
    isPlaying: Boolean,
    isScanning: Boolean,
    palette: AppPalette,
    onSelectTrack: (DesktopTrack) -> Unit,
    onEditTrack: (DesktopTrack) -> Unit,
    onAddToPlaylist: (DesktopTrack) -> Unit,
    onPlayShuffle: () -> Unit,
    onPickFolder: () -> Unit,
    playlistTitle: String? = null,
    onRenamePlaylist: (() -> Unit)? = null,
    onDeletePlaylist: (() -> Unit)? = null,
    onRemoveFromPlaylist: ((DesktopTrack) -> Unit)? = null
) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 1220.dp)
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = playlistTitle ?: "Semua Lagu",
                        color = palette.primaryText,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.6).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = when {
                            playlistTitle != null -> "${tracks.size} lagu di playlist ini"
                            isScanning -> "Lagi nyari lagu di foldermu..."
                            else -> "${tracks.size} track siap diputer (.mp3, .m4a, .wav)"
                        },
                        color = palette.secondaryText,
                        fontSize = 12.sp
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (onRenamePlaylist != null) {
                        TopIconButton(
                            icon = Icons.Rounded.Edit,
                            contentDescription = "Ubah Nama Playlist",
                            palette = palette,
                            onClick = onRenamePlaylist
                        )
                    }
                    if (onDeletePlaylist != null) {
                        TopIconButton(
                            icon = Icons.Rounded.Delete,
                            contentDescription = "Hapus Playlist",
                            palette = palette,
                            onClick = onDeletePlaylist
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
            }

            Spacer(Modifier.height(14.dp))

            if (tracks.isEmpty() && !isScanning) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            if (playlistTitle != null) Icons.Rounded.QueueMusic else Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = palette.mutedText,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = if (playlistTitle != null) "Playlist ini masih kosong" else "Belum ada lagu di folder ini",
                            color = palette.primaryText,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = if (playlistTitle != null) {
                                "Klik ikon + di sebelah lagu pada Semua Lagu buat nambahin ke sini yaa"
                            } else {
                                "Pilih folder lain yang ada file MP3, M4A, atau WAV ya"
                            },
                            color = palette.secondaryText,
                            fontSize = 12.sp
                        )
                        if (playlistTitle == null) {
                            Spacer(Modifier.height(16.dp))
                            PillTextButton(
                                label = "Pilih Folder Musik",
                                icon = Icons.Rounded.FolderOpen,
                                palette = palette,
                                onClick = onPickFolder
                            )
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
                    Spacer(Modifier.width(66.dp))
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
                            onEdit = { onEditTrack(track) },
                            onAddToPlaylist = { onAddToPlaylist(track) },
                            onRemoveFromPlaylist = onRemoveFromPlaylist?.let { remover -> { remover(track) } }
                        )
                    }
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
    onEdit: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onRemoveFromPlaylist: (() -> Unit)? = null
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()

    val cover by produceState<ImageBitmap?>(null, track.file.absolutePath, track.coverBytes?.size) {
        value = withContext(Dispatchers.Default) {
            decodeCoverBitmap(track.coverBytes)
        }
    }

    val selectedProgress by animateFloatAsState(
        targetValue = if (isSelected) 1f else 0f,
        animationSpec = tween<Float>(durationMillis = 180, easing = FastOutSlowInEasing)
    )
    val hoverProgress by animateFloatAsState(
        targetValue = if (hovered) 1f else 0f,
        animationSpec = tween<Float>(durationMillis = 140, easing = FastOutSlowInEasing)
    )
    val editAlpha by animateFloatAsState(
        targetValue = if (hovered || isSelected) 1f else 0f,
        animationSpec = tween<Float>(durationMillis = 150, easing = FastOutSlowInEasing)
    )
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.985f else 1f,
        animationSpec = spring<Float>(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium)
    )

    val hoverOnly = (hoverProgress * (1f - selectedProgress)).coerceIn(0f, 1f)
    val bg = lerp(
        lerp(Color.Transparent, palette.hoverBg, hoverOnly),
        palette.selectedBg,
        selectedProgress.coerceIn(0f, 1f)
    )
    val rowBorder = lerp(
        lerp(Color.Transparent, palette.border, hoverOnly),
        palette.selectedBorder,
        selectedProgress.coerceIn(0f, 1f)
    )
    val artistColor = lerp(
        palette.secondaryText,
        palette.primaryText,
        maxOf(selectedProgress, hoverProgress).coerceIn(0f, 1f)
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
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
                PlayingEqPulse(tint = palette.primaryText)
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
            color = artistColor,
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
        Row(
            modifier = Modifier
                .width(62.dp)
                .graphicsLayer {
                    alpha = editAlpha.coerceIn(0f, 1f)
                    val s = 0.85f + 0.15f * editAlpha.coerceIn(0f, 1f)
                    scaleX = s
                    scaleY = s
                },
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (editAlpha > 0.02f) {
                if (onRemoveFromPlaylist != null) {
                    CapsuleIconButton(
                        icon = Icons.Rounded.Close,
                        contentDescription = "Hapus dari Playlist",
                        palette = palette,
                        size = 28.dp,
                        iconSize = 15.dp,
                        onClick = onRemoveFromPlaylist
                    )
                } else {
                    CapsuleIconButton(
                        icon = Icons.Rounded.PlaylistAdd,
                        contentDescription = "Tambah ke Playlist",
                        palette = palette,
                        size = 28.dp,
                        iconSize = 16.dp,
                        onClick = onAddToPlaylist
                    )
                }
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
            .padding(horizontal = 32.dp, vertical = 22.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.width(256.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val coverShape = RoundedCornerShape(18.dp)
            Box(
                modifier = Modifier
                    .size(236.dp)
                    .appShadow(14.dp, coverShape, palette.capsuleShadow)
                    .clip(coverShape)
                    .background(palette.surfaceBg)
                    .border(1.dp, palette.border, coverShape),
                contentAlignment = Alignment.Center
            ) {
                Crossfade(
                    targetState = coverBitmap,
                    animationSpec = tween<Float>(durationMillis = 360, easing = FastOutSlowInEasing)
                ) { bitmap ->
                    if (bitmap != null) {
                        Image(
                            bitmap = bitmap,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            filterQuality = FilterQuality.Medium,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Rounded.Album,
                                contentDescription = null,
                                tint = palette.mutedText,
                                modifier = Modifier.size(84.dp)
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            AnimatedContent(
                targetState = Triple(track?.file?.absolutePath, track?.title, track?.artist),
                transitionSpec = {
                    (fadeIn(animationSpec = tween<Float>(220)) +
                        slideInVertically(animationSpec = tween<IntOffset>(220)) { it / 5 })
                        .togetherWith(
                            fadeOut(animationSpec = tween<Float>(140)) +
                                slideOutVertically(animationSpec = tween<IntOffset>(140)) { -it / 5 }
                        )
                }
            ) { (_, title, artist) ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = title ?: "Belum ada lagu diputar",
                        color = palette.primaryText,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = artist ?: "Pilih lagu dari Pustaka",
                        color = palette.secondaryText,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(Modifier.width(38.dp))

        Box(modifier = Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.CenterStart) {
            AnimatedContent(
                targetState = Pair(track?.file?.absolutePath, lines.isEmpty()),
                transitionSpec = {
                    fadeIn(animationSpec = tween<Float>(240)) togetherWith
                        fadeOut(animationSpec = tween<Float>(140))
                }
            ) { (_, empty) ->
                if (empty) {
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

                            val activeProgress by animateFloatAsState(
                                targetValue = if (isActive) 1f else 0f,
                                animationSpec = tween<Float>(durationMillis = 240, easing = FastOutSlowInEasing)
                            )
                            val hoverProgress by animateFloatAsState(
                                targetValue = if (hovered) 1f else 0f,
                                animationSpec = tween<Float>(durationMillis = 150, easing = FastOutSlowInEasing)
                            )
                            val lineScale by animateFloatAsState(
                                targetValue = when {
                                    isActive -> 1.06f
                                    hovered -> 1.02f
                                    else -> 1f
                                },
                                animationSpec = spring<Float>(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow)
                            )
                            val animatedAlpha by animateFloatAsState(
                                targetValue = when {
                                    isActive -> 1f
                                    hovered -> 0.94f
                                    else -> 0.48f
                                },
                                animationSpec = tween<Float>(durationMillis = 220, easing = FastOutSlowInEasing)
                            )

                            val color = lerp(
                                palette.mutedText,
                                palette.primaryText,
                                maxOf(activeProgress, hoverProgress).coerceIn(0f, 1f)
                            )
                            val bg = lerp(
                                Color.Transparent,
                                palette.hoverBg.copy(alpha = 0.48f),
                                (hoverProgress * (1f - activeProgress)).coerceIn(0f, 1f)
                            )

                            Text(
                                text = line.text,
                                color = color,
                                fontSize = 21.sp,
                                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                lineHeight = 32.sp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(bg)
                                    .graphicsLayer {
                                        alpha = animatedAlpha.coerceIn(0f, 1f)
                                        scaleX = lineScale
                                        scaleY = lineScale
                                        transformOrigin = TransformOrigin(0f, 0.5f)
                                    }
                                    .hoverable(interaction)
                                    .clickable(interactionSource = interaction, indication = null) { onSeek(line.timeMs) }
                                    .padding(start = 10.dp, end = 24.dp, top = 6.dp, bottom = 6.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberStaggerModifier(revealed: Boolean, delayMs: Int): Modifier {
    val alpha by animateFloatAsState(
        targetValue = if (revealed) 1f else 0f,
        animationSpec = tween<Float>(durationMillis = 320, delayMillis = delayMs, easing = FastOutSlowInEasing)
    )
    val offsetY by animateFloatAsState(
        targetValue = if (revealed) 0f else 18f,
        animationSpec = tween<Float>(durationMillis = 340, delayMillis = delayMs, easing = FastOutSlowInEasing)
    )
    return Modifier.graphicsLayer {
        this.alpha = alpha
        this.translationY = offsetY
    }
}

@Composable
private fun AboutView(
    palette: AppPalette,
    hanifAvatar: ImageBitmap?,
    abyyAvatar: ImageBitmap?,
    avatarSize: Dp,
    onOpenUrl: (String) -> Unit,
    onTapVersion: () -> Unit,
    onTapHanif: () -> Unit,
    onTapAbyy: () -> Unit
) {
    var revealed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { revealed = true }

    val cardShape = RoundedCornerShape(14.dp)
    val heroShape = RoundedCornerShape(16.dp)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        // Hero card
        Row(
            modifier = Modifier
                .then(rememberStaggerModifier(revealed, 0))
                .fillMaxWidth()
                .appShadow(8.dp, heroShape, palette.cardShadow)
                .clip(heroShape)
                .background(palette.surfaceBg)
                .border(1.dp, palette.border, heroShape)
                .padding(horizontal = 16.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val iconShape = RoundedCornerShape(12.dp)
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .appShadow(6.dp, iconShape, palette.buttonShadow)
                    .clip(iconShape)
                    .background(palette.accentBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = palette.accentContent,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = APP_NAME,
                    color = palette.primaryText,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.5).sp
                )
                Text(
                    text = "Pemutar musik lokal offline yang ringan, minimalis, dan tanpa iklan — porting dari versi Android ke Windows Desktop.",
                    color = palette.secondaryText,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Baris tengah: Kredit Pembuat & Detail Aplikasi
        Row(
            modifier = Modifier
                .then(rememberStaggerModifier(revealed, 60))
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .appShadow(8.dp, cardShape, palette.cardShadow)
                    .clip(cardShape)
                    .background(palette.surfaceBg)
                    .border(1.dp, palette.border, cardShape)
                    .padding(12.dp)
            ) {
                Text(
                    text = "KREDIT PEMBUAT",
                    color = palette.mutedText,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.8.sp
                )
                Spacer(Modifier.height(6.dp))
                Column(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)
                ) {
                    CreditRow(
                        avatar = hanifAvatar,
                        fallbackIcon = Icons.Rounded.Person,
                        name = "Hanif",
                        role = "Kreator, Pengembang & Pemilik Proyek",
                        avatarSize = avatarSize,
                        palette = palette,
                        onClick = onTapHanif
                    )
                    HorizontalDivider(thickness = 1.dp, color = palette.border)
                    CreditRow(
                        avatar = abyyAvatar,
                        fallbackIcon = Icons.Rounded.AutoAwesome,
                        name = "Abyy",
                        role = "Partner Ngoding, Porting & Desain UI",
                        avatarSize = avatarSize,
                        palette = palette,
                        onClick = onTapAbyy
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .appShadow(8.dp, cardShape, palette.cardShadow)
                    .clip(cardShape)
                    .background(palette.surfaceBg)
                    .border(1.dp, palette.border, cardShape)
                    .padding(12.dp)
            ) {
                Text(
                    text = "DETAIL APLIKASI",
                    color = palette.mutedText,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.8.sp
                )
                Spacer(Modifier.height(6.dp))
                Column(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    InfoRow(
                        label = "Versi",
                        value = "$APP_VERSION (Portable)",
                        palette = palette,
                        onClick = onTapVersion
                    )
                    InfoRow(label = "Platform", value = "Windows Desktop (JVM 21)", palette = palette)
                    InfoRow(label = "Format Audio", value = "MP3, M4A, WAV + .LRC", palette = palette)
                    InfoRow(label = "Mode Tampilan", value = "Glass Blur & OLED Solid", palette = palette)
                    InfoRow(label = "Distribusi", value = "Gratis, Offline & Tanpa Iklan", palette = palette)
                }
            }
        }

        // Kredit Teknologi grid 2x2 biar hemat tinggi & nggak kepotong
        Column(
            modifier = Modifier
                .then(rememberStaggerModifier(revealed, 120))
                .fillMaxWidth()
                .appShadow(8.dp, cardShape, palette.cardShadow)
                .clip(cardShape)
                .background(palette.surfaceBg)
                .border(1.dp, palette.border, cardShape)
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "KREDIT TEKNOLOGI & LIBRARY",
                color = palette.mutedText,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.8.sp
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Box(modifier = Modifier.weight(1f)) {
                    InfoRow(label = "Bahasa & UI", value = "Kotlin + Compose 1.13", palette = palette)
                }
                Box(modifier = Modifier.weight(1f)) {
                    InfoRow(label = "Mesin Audio", value = "OpenJFX Media 21", palette = palette)
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Box(modifier = Modifier.weight(1f)) {
                    InfoRow(label = "Metadata & Cover", value = "jaudiotagger 3.0.1", palette = palette)
                }
                Box(modifier = Modifier.weight(1f)) {
                    InfoRow(label = "Ikon Antarmuka", value = "Material Icons Ext.", palette = palette)
                }
            }
        }

        // Tautan proyek
        Column(
            modifier = Modifier
                .then(rememberStaggerModifier(revealed, 180))
                .fillMaxWidth()
                .appShadow(8.dp, cardShape, palette.cardShadow)
                .clip(cardShape)
                .background(palette.surfaceBg)
                .border(1.dp, palette.border, cardShape)
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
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
                    modifier = Modifier.weight(1f).heightIn(min = 32.dp),
                    onClick = { onOpenUrl(URL_GITHUB_DESKTOP) }
                )
                PillTextButton(
                    label = "Repo Android",
                    icon = Icons.Rounded.OpenInNew,
                    palette = palette,
                    modifier = Modifier.weight(1f).heightIn(min = 32.dp),
                    onClick = { onOpenUrl(URL_GITHUB_ANDROID) }
                )
                PillTextButton(
                    label = "Lapor Bug",
                    icon = Icons.Rounded.BugReport,
                    palette = palette,
                    modifier = Modifier.weight(1f).heightIn(min = 32.dp),
                    onClick = { onOpenUrl(URL_GITHUB_ISSUES) }
                )
                PillTextButton(
                    label = "Trakteer",
                    icon = Icons.Rounded.Favorite,
                    palette = palette,
                    modifier = Modifier.weight(1f).heightIn(min = 32.dp),
                    onClick = { onOpenUrl(URL_TRAKTEER) }
                )
            }
        }

        Text(
            text = "Dibuat bareng Hanif & Abyy buat dengerin lagu offline dengan nyaman • $APP_NAME v$APP_VERSION",
            color = palette.mutedText,
            fontSize = 11.sp,
            modifier = Modifier
                .then(rememberStaggerModifier(revealed, 230))
                .padding(start = 2.dp, bottom = 2.dp)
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
    palette: AppPalette,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()

    val hoverProgress by animateFloatAsState(
        targetValue = if (hovered) 1f else 0f,
        animationSpec = tween<Float>(durationMillis = 150, easing = FastOutSlowInEasing)
    )
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = spring<Float>(dampingRatio = 0.62f, stiffness = Spring.StiffnessMedium)
    )

    val rowShape = RoundedCornerShape(12.dp)
    val avatarShape = RoundedCornerShape(12.dp)
    val bg = lerp(Color.Transparent, palette.hoverBg.copy(alpha = 0.55f), hoverProgress.coerceIn(0f, 1f))
    val borderColor = lerp(Color.Transparent, palette.selectedBorder.copy(alpha = 0.6f), hoverProgress.coerceIn(0f, 1f))

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(rowShape)
            .background(bg)
            .border(1.dp, borderColor, rowShape)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(avatarSize)
                .appShadow(4.dp, avatarShape, palette.buttonShadow)
                .clip(avatarShape)
                .background(palette.selectedBg)
                .border(1.dp, lerp(palette.border, palette.primaryText.copy(alpha = 0.6f), hoverProgress.coerceIn(0f, 1f)), avatarShape),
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
                Icon(fallbackIcon, contentDescription = null, tint = palette.primaryText, modifier = Modifier.size(22.dp))
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = name,
                color = palette.primaryText,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = role,
                color = lerp(palette.secondaryText, palette.primaryText, hoverProgress.coerceIn(0f, 1f) * 0.4f),
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun InfoRow(
    label: String,
    value: String,
    palette: AppPalette,
    onClick: (() -> Unit)? = null
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()

    val hoverProgress by animateFloatAsState(
        targetValue = if (onClick != null && hovered) 1f else 0f,
        animationSpec = tween<Float>(durationMillis = 140, easing = FastOutSlowInEasing)
    )
    val scale by animateFloatAsState(
        targetValue = if (onClick != null && pressed) 0.97f else 1f,
        animationSpec = spring<Float>(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium)
    )

    val rowModifier = if (onClick != null) {
        Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(6.dp))
            .background(lerp(Color.Transparent, palette.hoverBg.copy(alpha = 0.5f), hoverProgress.coerceIn(0f, 1f)))
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 2.dp)
    } else {
        Modifier.fillMaxWidth().padding(vertical = 1.dp)
    }

    Row(
        modifier = rowModifier,
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = palette.mutedText,
            fontSize = 11.5.sp,
            maxLines = 1
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = value,
            color = lerp(palette.primaryText, palette.accentBg, hoverProgress.coerceIn(0f, 1f)),
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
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
    onEditCurrent: () -> Unit,
    onAddCurrentToPlaylist: () -> Unit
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
    val playPressed by playInteraction.collectIsPressedAsState()
    val playHoverProgress by animateFloatAsState(
        targetValue = if (playHovered) 1f else 0f,
        animationSpec = tween<Float>(durationMillis = 140, easing = FastOutSlowInEasing)
    )
    val playScale by animateFloatAsState(
        targetValue = if (playPressed) 0.88f else if (playHovered) 1.06f else 1f,
        animationSpec = spring<Float>(dampingRatio = 0.56f, stiffness = Spring.StiffnessMedium)
    )
    val playBg = lerp(palette.accentBg, Color(0xFFDEDEE8), playHoverProgress.coerceIn(0f, 1f))

    val shape = RoundedCornerShape(22.dp)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(98.dp)
            .appShadow(14.dp, shape, palette.capsuleShadow),
        shape = shape,
        color = palette.capsuleBg,
        border = BorderStroke(1.dp, palette.border)
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.width(256.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val thumbShape = RoundedCornerShape(10.dp)
                Box(
                    modifier = Modifier
                        .size(50.dp)
                        .appShadow(5.dp, thumbShape, palette.buttonShadow)
                        .clip(thumbShape)
                        .background(palette.surfaceBg),
                    contentAlignment = Alignment.Center
                ) {
                    Crossfade(
                        targetState = coverBitmap,
                        animationSpec = tween<Float>(durationMillis = 320, easing = FastOutSlowInEasing)
                    ) { bitmap ->
                        if (bitmap != null) {
                            Image(
                                bitmap = bitmap,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                filterQuality = FilterQuality.Medium,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Rounded.MusicNote,
                                    contentDescription = null,
                                    tint = palette.mutedText,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.width(10.dp))
                AnimatedContent(
                    targetState = Triple(track?.file?.absolutePath, track?.title, track?.artist),
                    modifier = Modifier.weight(1f),
                    transitionSpec = {
                        (fadeIn(animationSpec = tween<Float>(200)) +
                            slideInVertically(animationSpec = tween<IntOffset>(200)) { it / 5 })
                            .togetherWith(
                                fadeOut(animationSpec = tween<Float>(130)) +
                                    slideOutVertically(animationSpec = tween<IntOffset>(130)) { -it / 5 }
                            )
                    }
                ) { (_, title, artist) ->
                    Column {
                        Text(
                            text = title ?: "Belum diputar",
                            color = palette.primaryText,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = artist ?: "Pilih lagu di daftar",
                            color = palette.secondaryText,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (track != null) {
                    Spacer(Modifier.width(2.dp))
                    CapsuleIconButton(
                        icon = Icons.Rounded.PlaylistAdd,
                        contentDescription = "Tambah ke Playlist",
                        palette = palette,
                        size = 27.dp,
                        iconSize = 16.dp,
                        onClick = onAddCurrentToPlaylist
                    )
                    Spacer(Modifier.width(2.dp))
                    CapsuleIconButton(
                        icon = Icons.Rounded.Edit,
                        contentDescription = "Edit Metadata",
                        palette = palette,
                        size = 27.dp,
                        iconSize = 14.dp,
                        onClick = onEditCurrent
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f).padding(horizontal = 16.dp),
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
                            .graphicsLayer {
                                scaleX = playScale
                                scaleY = playScale
                            }
                            .appShadow(if (playPressed) 2.dp else 8.dp, CircleShape, palette.buttonShadow)
                            .clip(CircleShape)
                            .background(playBg)
                            .border(
                                width = 1.5.dp,
                                color = lerp(Color.Transparent, palette.selectedBorder, playHoverProgress.coerceIn(0f, 1f)),
                                shape = CircleShape
                            )
                            .hoverable(playInteraction)
                            .clickable(interactionSource = playInteraction, indication = null, onClick = onTogglePlayPause),
                        contentAlignment = Alignment.Center
                    ) {
                        AnimatedContent(
                            targetState = isPlaying,
                            transitionSpec = {
                                (fadeIn(animationSpec = tween<Float>(140)) +
                                    scaleIn(animationSpec = tween<Float>(160), initialScale = 0.7f))
                                    .togetherWith(
                                        fadeOut(animationSpec = tween<Float>(100)) +
                                            scaleOut(animationSpec = tween<Float>(100), targetScale = 0.7f)
                                    )
                            }
                        ) { playing ->
                            Icon(
                                if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = "Play/Pause",
                                tint = palette.accentContent,
                                modifier = Modifier.size(22.dp)
                            )
                        }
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

                Spacer(Modifier.height(8.dp))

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
                        style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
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
                        style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
                        modifier = Modifier.width(38.dp).padding(start = 8.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.width(180.dp),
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
                Spacer(Modifier.width(5.dp))
                CapsuleIconButton(
                    icon = if (volume <= 0.01) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                    contentDescription = "Volume",
                    palette = palette,
                    size = 32.dp,
                    iconSize = 18.dp,
                    onClick = onToggleMute
                )
                Spacer(Modifier.width(5.dp))
                ThinSlider(
                    value = volume.toFloat().coerceIn(0f, 1f),
                    onValueChange = { onVolumeChange(it.toDouble()) },
                    activeColor = palette.primaryText,
                    inactiveColor = palette.border,
                    thumbColor = palette.primaryText,
                    modifier = Modifier.width(94.dp)
                )
            }
        }
    }
}

@Composable
private fun EditMetadataModal(
    visible: Boolean,
    track: DesktopTrack?,
    palette: AppPalette,
    onDismiss: () -> Unit,
    onSave: (target: DesktopTrack, title: String, artist: String, album: String) -> Unit
) {
    androidx.compose.animation.AnimatedVisibility(
        visible = visible && track != null,
        enter = fadeIn(animationSpec = tween<Float>(180, easing = FastOutSlowInEasing)),
        exit = fadeOut(animationSpec = tween<Float>(160, easing = FastOutSlowInEasing))
    ) {
        val current = track ?: return@AnimatedVisibility
        var title by remember(current) { mutableStateOf(current.title) }
        var artist by remember(current) { mutableStateOf(current.artist) }
        var album by remember(current) { mutableStateOf(current.album) }

        val fieldColors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = palette.primaryText,
            unfocusedBorderColor = palette.border,
            focusedTextColor = palette.primaryText,
            unfocusedTextColor = palette.primaryText,
            focusedLabelColor = palette.primaryText,
            unfocusedLabelColor = palette.secondaryText,
            cursorColor = palette.primaryText
        )
        val modalShape = RoundedCornerShape(18.dp)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x99000000))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                ),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .animateEnterExit(
                        enter = fadeIn(animationSpec = tween<Float>(180)) +
                            scaleIn(
                                animationSpec = spring<Float>(dampingRatio = 0.8f, stiffness = 420f),
                                initialScale = 0.92f
                            ) +
                            slideInVertically(
                                animationSpec = tween<IntOffset>(200, easing = FastOutSlowInEasing)
                            ) { it / 16 },
                        exit = fadeOut(animationSpec = tween<Float>(140)) +
                            scaleOut(
                                animationSpec = tween<Float>(140, easing = FastOutSlowInEasing),
                                targetScale = 0.94f
                            )
                    )
                    .width(400.dp)
                    .appShadow(20.dp, modalShape, palette.capsuleShadow)
                    .clip(modalShape)
                    .background(palette.dialogBg)
                    .border(1.dp, palette.selectedBorder.copy(alpha = 0.65f), modalShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {}
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Edit Metadata",
                    color = palette.primaryText,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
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
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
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
                        onClick = { onSave(current, title, artist, album) }
                    )
                }
            }
        }
    }
}

@Composable
private fun AddToPlaylistModal(
    visible: Boolean,
    track: DesktopTrack?,
    playlists: List<LocalPlaylist>,
    palette: AppPalette,
    onDismiss: () -> Unit,
    onTogglePlaylist: (playlistId: String, track: DesktopTrack) -> Unit,
    onRequestCreateNew: (track: DesktopTrack) -> Unit
) {
    androidx.compose.animation.AnimatedVisibility(
        visible = visible && track != null,
        enter = fadeIn(animationSpec = tween<Float>(180, easing = FastOutSlowInEasing)),
        exit = fadeOut(animationSpec = tween<Float>(160, easing = FastOutSlowInEasing))
    ) {
        val current = track ?: return@AnimatedVisibility
        val modalShape = RoundedCornerShape(18.dp)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x99000000))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                ),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .animateEnterExit(
                        enter = fadeIn(animationSpec = tween<Float>(180)) +
                            scaleIn(
                                animationSpec = spring<Float>(dampingRatio = 0.8f, stiffness = 420f),
                                initialScale = 0.92f
                            ) +
                            slideInVertically(
                                animationSpec = tween<IntOffset>(200, easing = FastOutSlowInEasing)
                            ) { it / 16 },
                        exit = fadeOut(animationSpec = tween<Float>(140)) +
                            scaleOut(
                                animationSpec = tween<Float>(140, easing = FastOutSlowInEasing),
                                targetScale = 0.94f
                            )
                    )
                    .width(400.dp)
                    .appShadow(20.dp, modalShape, palette.capsuleShadow)
                    .clip(modalShape)
                    .background(palette.dialogBg)
                    .border(1.dp, palette.selectedBorder.copy(alpha = 0.65f), modalShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {}
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Tambah ke Playlist",
                        color = palette.primaryText,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${current.title} • ${current.artist}",
                        color = palette.secondaryText,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (playlists.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.surfaceBg)
                            .border(1.dp, palette.border, RoundedCornerShape(12.dp))
                            .padding(vertical = 20.dp, horizontal = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Belum ada playlist nih. Bikin dulu yuk!",
                            color = palette.secondaryText,
                            fontSize = 12.sp
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(playlists, key = { it.id }) { pl ->
                            val isMember = current.file.absolutePath in pl.trackPaths
                            val itemInteraction = remember { MutableInteractionSource() }
                            val hovered by itemInteraction.collectIsHoveredAsState()
                            val activeProg by animateFloatAsState(
                                targetValue = if (isMember) 1f else 0f,
                                animationSpec = tween<Float>(durationMillis = 160, easing = FastOutSlowInEasing)
                            )
                            val hoverProg by animateFloatAsState(
                                targetValue = if (hovered) 1f else 0f,
                                animationSpec = tween<Float>(durationMillis = 140, easing = FastOutSlowInEasing)
                            )
                            val itemShape = RoundedCornerShape(10.dp)
                            val bg = lerp(
                                lerp(palette.surfaceBg, palette.hoverBg, hoverProg * (1f - activeProg)),
                                palette.selectedBg,
                                activeProg
                            )
                            val borderColor = lerp(
                                lerp(palette.border, palette.selectedBorder, hoverProg * (1f - activeProg)),
                                palette.primaryText.copy(alpha = 0.75f),
                                activeProg
                            )

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(itemShape)
                                    .background(bg)
                                    .border(1.dp, borderColor, itemShape)
                                    .hoverable(itemInteraction)
                                    .clickable(interactionSource = itemInteraction, indication = null) {
                                        onTogglePlaylist(pl.id, current)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.QueueMusic,
                                    contentDescription = null,
                                    tint = if (isMember) palette.primaryText else palette.secondaryText,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = pl.name,
                                        color = palette.primaryText,
                                        fontSize = 13.sp,
                                        fontWeight = if (isMember) FontWeight.SemiBold else FontWeight.Normal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${pl.trackPaths.size} lagu",
                                        color = palette.mutedText,
                                        fontSize = 10.sp
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(if (isMember) palette.accentBg else Color.Transparent)
                                        .border(
                                            1.dp,
                                            if (isMember) palette.accentBg else palette.border,
                                            CircleShape
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isMember) {
                                        Icon(
                                            Icons.Rounded.Check,
                                            contentDescription = null,
                                            tint = palette.accentContent,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(2.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PillTextButton(
                        label = "Playlist Baru",
                        icon = Icons.Rounded.Add,
                        palette = palette,
                        onClick = { onRequestCreateNew(current) }
                    )
                    DialogButton(
                        label = "Selesai",
                        isPrimary = true,
                        palette = palette,
                        onClick = onDismiss
                    )
                }
            }
        }
    }
}

@Composable
private fun PlaylistFormModal(
    visible: Boolean,
    editingPlaylist: LocalPlaylist?,
    palette: AppPalette,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    androidx.compose.animation.AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = tween<Float>(180, easing = FastOutSlowInEasing)),
        exit = fadeOut(animationSpec = tween<Float>(160, easing = FastOutSlowInEasing))
    ) {
        var name by remember(visible, editingPlaylist?.id) {
            mutableStateOf(editingPlaylist?.name ?: "")
        }
        val canSubmit = name.trim().isNotEmpty()
        val isRename = editingPlaylist != null

        val fieldColors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = palette.primaryText,
            unfocusedBorderColor = palette.border,
            focusedTextColor = palette.primaryText,
            unfocusedTextColor = palette.primaryText,
            focusedLabelColor = palette.primaryText,
            unfocusedLabelColor = palette.secondaryText,
            cursorColor = palette.primaryText
        )
        val modalShape = RoundedCornerShape(18.dp)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x99000000))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                ),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .animateEnterExit(
                        enter = fadeIn(animationSpec = tween<Float>(180)) +
                            scaleIn(
                                animationSpec = spring<Float>(dampingRatio = 0.8f, stiffness = 420f),
                                initialScale = 0.92f
                            ) +
                            slideInVertically(
                                animationSpec = tween<IntOffset>(200, easing = FastOutSlowInEasing)
                            ) { it / 16 },
                        exit = fadeOut(animationSpec = tween<Float>(140)) +
                            scaleOut(
                                animationSpec = tween<Float>(140, easing = FastOutSlowInEasing),
                                targetScale = 0.94f
                            )
                    )
                    .width(380.dp)
                    .appShadow(20.dp, modalShape, palette.capsuleShadow)
                    .clip(modalShape)
                    .background(palette.dialogBg)
                    .border(1.dp, palette.selectedBorder.copy(alpha = 0.65f), modalShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {}
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = if (isRename) "Ubah Nama Playlist" else "Buat Playlist Baru",
                    color = palette.primaryText,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nama Playlist") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    DialogButton(
                        label = "Batal",
                        isPrimary = false,
                        palette = palette,
                        onClick = onDismiss
                    )
                    DialogButton(
                        label = if (isRename) "Simpan" else "Buat",
                        isPrimary = true,
                        enabled = canSubmit,
                        palette = palette,
                        onClick = { if (canSubmit) onConfirm(name) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ConfirmDeletePlaylistModal(
    visible: Boolean,
    playlist: LocalPlaylist?,
    palette: AppPalette,
    onDismiss: () -> Unit,
    onConfirmDelete: (LocalPlaylist) -> Unit
) {
    androidx.compose.animation.AnimatedVisibility(
        visible = visible && playlist != null,
        enter = fadeIn(animationSpec = tween<Float>(180, easing = FastOutSlowInEasing)),
        exit = fadeOut(animationSpec = tween<Float>(160, easing = FastOutSlowInEasing))
    ) {
        val current = playlist ?: return@AnimatedVisibility
        val modalShape = RoundedCornerShape(18.dp)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x99000000))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                ),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .animateEnterExit(
                        enter = fadeIn(animationSpec = tween<Float>(180)) +
                            scaleIn(
                                animationSpec = spring<Float>(dampingRatio = 0.8f, stiffness = 420f),
                                initialScale = 0.92f
                            ) +
                            slideInVertically(
                                animationSpec = tween<IntOffset>(200, easing = FastOutSlowInEasing)
                            ) { it / 16 },
                        exit = fadeOut(animationSpec = tween<Float>(140)) +
                            scaleOut(
                                animationSpec = tween<Float>(140, easing = FastOutSlowInEasing),
                                targetScale = 0.94f
                            )
                    )
                    .width(380.dp)
                    .appShadow(20.dp, modalShape, palette.capsuleShadow)
                    .clip(modalShape)
                    .background(palette.dialogBg)
                    .border(1.dp, Color(0x88E06C75), modalShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {}
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Hapus Playlist?",
                    color = palette.primaryText,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Playlist '${current.name}' (${current.trackPaths.size} lagu) bakal dihapus dari daftar. File musik di laptop kamu tetep aman kok.",
                    color = palette.secondaryText,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    DialogButton(
                        label = "Batal",
                        isPrimary = false,
                        palette = palette,
                        onClick = onDismiss
                    )
                    DialogButton(
                        label = "Hapus",
                        isPrimary = false,
                        isDanger = true,
                        palette = palette,
                        onClick = { onConfirmDelete(current) }
                    )
                }
            }
        }
    }
}

@Composable
private fun DialogButton(
    label: String,
    isPrimary: Boolean,
    palette: AppPalette,
    isDanger: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()

    val hoverProgress by animateFloatAsState(
        targetValue = if (enabled && hovered) 1f else 0f,
        animationSpec = tween<Float>(durationMillis = 140, easing = FastOutSlowInEasing)
    )
    val scale by animateFloatAsState(
        targetValue = if (enabled && pressed) 0.94f else 1f,
        animationSpec = spring<Float>(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium)
    )

    val bg = when {
        !enabled -> palette.surfaceBg.copy(alpha = 0.55f)
        isDanger -> lerp(Color(0xFF422026), Color(0xFF6B2A34), hoverProgress.coerceIn(0f, 1f))
        isPrimary -> lerp(palette.accentBg, Color(0xFFDCDCE6), hoverProgress.coerceIn(0f, 1f))
        else -> lerp(palette.selectedBg, palette.hoverBg, hoverProgress.coerceIn(0f, 1f))
    }
    val fg = when {
        !enabled -> palette.mutedText
        isDanger -> Color(0xFFFFA3AD)
        isPrimary -> palette.accentContent
        else -> palette.primaryText
    }
    val borderColor = when {
        !enabled -> palette.border.copy(alpha = 0.5f)
        isDanger -> lerp(Color(0xAAE06C75), Color(0xFFFF8F9B), hoverProgress.coerceIn(0f, 1f))
        isPrimary -> Color.Transparent
        else -> lerp(palette.selectedBorder, palette.primaryText.copy(alpha = 0.7f), hoverProgress.coerceIn(0f, 1f))
    }
    val btnShape = RoundedCornerShape(10.dp)

    Box(
        modifier = Modifier
            .height(38.dp)
            .widthIn(min = 90.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .appShadow(if (enabled && !pressed) 5.dp else 0.dp, btnShape, palette.buttonShadow)
            .clip(btnShape)
            .background(bg)
            .border(1.dp, borderColor, btnShape)
            .hoverable(interaction)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick
            )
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
