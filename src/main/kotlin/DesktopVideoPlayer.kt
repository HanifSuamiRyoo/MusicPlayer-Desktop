import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.ptr.DoubleByReference
import com.sun.jna.ptr.IntByReference
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.awt.Canvas
import java.awt.Color
import java.io.File
import javax.swing.SwingUtilities

private interface VideoMpvLibrary : Library {
    fun mpv_create(): Pointer?
    fun mpv_initialize(ctx: Pointer): Int
    fun mpv_command(ctx: Pointer, args: Array<String?>): Int
    fun mpv_set_option_string(ctx: Pointer, name: String, data: String): Int
    fun mpv_set_property_string(ctx: Pointer, name: String, data: String): Int
    fun mpv_get_property(ctx: Pointer, name: String, format: Int, data: Pointer): Int
    fun mpv_get_property_string(ctx: Pointer, name: String): Pointer?
    fun mpv_free(data: Pointer)
    fun mpv_terminate_destroy(ctx: Pointer)

    companion object {
        const val MPV_FORMAT_FLAG = 3
        const val MPV_FORMAT_INT64 = 4
        const val MPV_FORMAT_DOUBLE = 5
    }
}

data class VideoTrackItem(
    val file: File,
    val title: String,
    val extension: String,
    val sizeBytes: Long
)

data class MediaStreamTrack(
    val id: Int,
    val label: String,
    val selected: Boolean,
    val isExternal: Boolean = false
)

object DesktopVideoScanner {
    val supportedExtensions = setOf(
        "mp4", "mkv", "webm", "avi", "mov", "flv", "wmv", "m4v", "ts", "mpg", "mpeg", "3gp"
    )

    fun scanFolder(folder: File): List<VideoTrackItem> {
        if (!folder.exists() || !folder.isDirectory) return emptyList()
        return runCatching {
            folder.walkTopDown()
                .maxDepth(3)
                .filter { it.isFile && it.extension.lowercase() in supportedExtensions }
                .map { file ->
                    VideoTrackItem(
                        file = file,
                        title = file.nameWithoutExtension.ifBlank { file.name },
                        extension = file.extension.uppercase(),
                        sizeBytes = file.length()
                    )
                }
                .sortedBy { it.title.lowercase() }
                .toList()
        }.getOrDefault(emptyList())
    }
}

private class NativeVideoCanvas(
    private val onAttach: (Canvas) -> Unit,
    private val onDetach: () -> Unit
) : Canvas() {
    init {
        background = Color.BLACK
        isFocusable = true
        ignoreRepaint = true
    }

    override fun addNotify() {
        super.addNotify()
        SwingUtilities.invokeLater {
            if (isDisplayable) {
                onAttach(this)
            }
        }
    }

    override fun removeNotify() {
        onDetach()
        super.removeNotify()
    }
}

class DesktopVideoPlayer {
    private var mpvLib: VideoMpvLibrary? = null
    private var mpvHandle: Pointer? = null
    private var currentHwnd: Long = 0L
    private val mpvLock = Any()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var progressJob: Job? = null

    private var currentVolume = 0.85
    private var currentSpeed = 1.0
    private var pendingFile: File? = null
    private var hasStartedPlayback = false
    private var endFired = false
    private var tracksLoaded = false

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    private val _durationMs = MutableStateFlow(0L)
    val durationMs: StateFlow<Long> = _durationMs.asStateFlow()

    private val _currentFile = MutableStateFlow<File?>(null)
    val currentFile: StateFlow<File?> = _currentFile.asStateFlow()

    private val _volume = MutableStateFlow(0.85)
    val volume: StateFlow<Double> = _volume.asStateFlow()

    private val _speed = MutableStateFlow(1.0)
    val speed: StateFlow<Double> = _speed.asStateFlow()

    private val _audioTracks = MutableStateFlow<List<MediaStreamTrack>>(emptyList())
    val audioTracks: StateFlow<List<MediaStreamTrack>> = _audioTracks.asStateFlow()

    private val _subTracks = MutableStateFlow<List<MediaStreamTrack>>(emptyList())
    val subTracks: StateFlow<List<MediaStreamTrack>> = _subTracks.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    var onVideoEnded: (() -> Unit)? = null

    fun createCanvas(): Canvas = NativeVideoCanvas(
        onAttach = { attachCanvas(it) },
        onDetach = { detachCanvas() }
    )

    fun isAttached(): Boolean = synchronized(mpvLock) { mpvHandle != null }

    private fun resolveLibMpvPath(): String? {
        val jpkg = System.getProperty("jpackage.app-path")
        val appDir = jpkg?.let { File(it).parentFile }
        val candidates = buildList {
            add(File("libmpv-2.dll"))
            add(File(System.getProperty("user.dir"), "libmpv-2.dll"))
            if (appDir != null) {
                add(File(appDir, "libmpv-2.dll"))
            }
            add(File("native/libmpv-2.dll"))
        }
        return candidates.firstOrNull { it.exists() && it.isFile }?.absolutePath
    }

    private fun getPropertyString(lib: VideoMpvLibrary, ctx: Pointer, name: String): String? {
        val ptr = lib.mpv_get_property_string(ctx, name) ?: return null
        return try {
            ptr.getString(0, "UTF-8")
        } finally {
            lib.mpv_free(ptr)
        }
    }

    fun attachCanvas(canvas: Canvas) {
        val hwnd = runCatching { Native.getComponentID(canvas) }.getOrDefault(0L)
        if (hwnd == 0L) return

        var fileToLoad: File? = null
        synchronized(mpvLock) {
            if (mpvHandle != null && currentHwnd == hwnd) return
            destroyHandleLocked()

            val dllPath = resolveLibMpvPath()
            if (dllPath == null) {
                _errorMessage.value = "libmpv-2.dll nggak ketemu di sebelah aplikasi"
                return
            }

            runCatching {
                val lib = Native.load(dllPath, VideoMpvLibrary::class.java)
                val ctx = lib.mpv_create() ?: error("mpv_create() gagal")

                lib.mpv_set_option_string(ctx, "wid", java.lang.Long.toUnsignedString(hwnd))
                lib.mpv_set_option_string(ctx, "vo", "gpu")
                lib.mpv_set_option_string(ctx, "hwdec", "auto-safe")
                lib.mpv_set_option_string(ctx, "framedrop", "vo")
                lib.mpv_set_option_string(ctx, "hr-seek", "no")
                lib.mpv_set_option_string(ctx, "osc", "no")
                lib.mpv_set_option_string(ctx, "osd-level", "0")
                lib.mpv_set_option_string(ctx, "input-default-bindings", "no")
                lib.mpv_set_option_string(ctx, "input-vo-keyboard", "no")
                lib.mpv_set_option_string(ctx, "force-window", "no")
                lib.mpv_set_option_string(ctx, "idle", "yes")
                lib.mpv_set_option_string(ctx, "keep-open", "no")
                lib.mpv_set_option_string(ctx, "sub-auto", "fuzzy")
                lib.mpv_set_option_string(ctx, "slang", "id,ind,en,eng")
                lib.mpv_set_option_string(ctx, "cursor-autohide", "1000")

                val rc = lib.mpv_initialize(ctx)
                if (rc < 0) {
                    lib.mpv_terminate_destroy(ctx)
                    error("mpv_initialize() gagal dengan kode $rc")
                }

                mpvLib = lib
                mpvHandle = ctx
                currentHwnd = hwnd
                _errorMessage.value = null
                setVolumeLocked(currentVolume)
                setSpeedLocked(currentSpeed)

                fileToLoad = pendingFile
                pendingFile = null
            }.onFailure {
                _errorMessage.value = "Gagal jalanin mesin video: ${it.message}"
            }
        }

        fileToLoad?.let { loadAndPlay(it) }
    }

    fun detachCanvas() {
        progressJob?.cancel()
        synchronized(mpvLock) {
            destroyHandleLocked()
            _isPlaying.value = false
            _positionMs.value = 0L
            _durationMs.value = 0L
            _audioTracks.value = emptyList()
            _subTracks.value = emptyList()
            hasStartedPlayback = false
            endFired = false
            tracksLoaded = false
        }
    }

    private fun destroyHandleLocked() {
        val lib = mpvLib
        val ctx = mpvHandle
        if (lib != null && ctx != null) {
            runCatching { lib.mpv_terminate_destroy(ctx) }
        }
        mpvHandle = null
        mpvLib = null
        currentHwnd = 0L
    }

    fun loadAndPlay(file: File) {
        _errorMessage.value = null
        _currentFile.value = file
        _positionMs.value = 0L
        _durationMs.value = 0L
        _audioTracks.value = emptyList()
        _subTracks.value = emptyList()
        hasStartedPlayback = false
        endFired = false
        tracksLoaded = false

        scope.launch {
            var started = false
            synchronized(mpvLock) {
                val lib = mpvLib
                val ctx = mpvHandle
                if (lib == null || ctx == null) {
                    pendingFile = file
                    return@launch
                }
                lib.mpv_command(ctx, arrayOf("loadfile", file.absolutePath, "replace", null))
                lib.mpv_set_property_string(ctx, "pause", "no")
                setSpeedLocked(currentSpeed)
                _isPlaying.value = true
                started = true
            }
            if (started) {
                startProgressLoop()
            }
        }
    }

    fun togglePlayPause() {
        val activeFile = _currentFile.value
        synchronized(mpvLock) {
            val lib = mpvLib ?: return
            val ctx = mpvHandle ?: return
            val idleRef = IntByReference()
            val isIdle = lib.mpv_get_property(
                ctx, "idle-active", VideoMpvLibrary.MPV_FORMAT_FLAG, idleRef.pointer
            ) >= 0 && idleRef.value != 0

            if (isIdle && activeFile != null) {
                loadAndPlay(activeFile)
                return
            }

            val nextPaused = _isPlaying.value
            lib.mpv_set_property_string(ctx, "pause", if (nextPaused) "yes" else "no")
            _isPlaying.value = !nextPaused
        }
    }

    fun pause() {
        synchronized(mpvLock) {
            val lib = mpvLib ?: return
            val ctx = mpvHandle ?: return
            if (_isPlaying.value) {
                lib.mpv_set_property_string(ctx, "pause", "yes")
                _isPlaying.value = false
            }
        }
    }

    fun seekTo(ms: Long) {
        val safeMs = ms.coerceAtLeast(0L)
        synchronized(mpvLock) {
            val lib = mpvLib ?: return
            val ctx = mpvHandle ?: return
            lib.mpv_command(ctx, arrayOf("seek", (safeMs / 1000.0).toString(), "absolute", null))
            _positionMs.value = safeMs
        }
    }

    fun seekRelative(deltaMs: Long) {
        synchronized(mpvLock) {
            val lib = mpvLib ?: return
            val ctx = mpvHandle ?: return
            lib.mpv_command(ctx, arrayOf("seek", (deltaMs / 1000.0).toString(), "relative", null))
            val est = (_positionMs.value + deltaMs).coerceIn(0L, _durationMs.value.coerceAtLeast(0L))
            _positionMs.value = est
        }
    }

    fun setVolume(volume: Double) {
        val clamped = volume.coerceIn(0.0, 1.0)
        currentVolume = clamped
        _volume.value = clamped
        synchronized(mpvLock) {
            setVolumeLocked(clamped)
        }
    }

    private fun setVolumeLocked(clamped: Double) {
        val lib = mpvLib ?: return
        val ctx = mpvHandle ?: return
        val mpvVol = (clamped * 100.0).toInt().coerceIn(0, 100)
        lib.mpv_set_property_string(ctx, "volume", mpvVol.toString())
    }

    fun setSpeed(speed: Double) {
        val clamped = speed.coerceIn(0.25, 3.0)
        currentSpeed = clamped
        _speed.value = clamped
        synchronized(mpvLock) {
            setSpeedLocked(clamped)
        }
    }

    private fun setSpeedLocked(clamped: Double) {
        val lib = mpvLib ?: return
        val ctx = mpvHandle ?: return
        lib.mpv_set_property_string(ctx, "speed", clamped.toString())
    }

    fun selectAudioTrack(id: Int) {
        synchronized(mpvLock) {
            val lib = mpvLib ?: return
            val ctx = mpvHandle ?: return
            lib.mpv_set_property_string(ctx, "aid", id.toString())
            refreshTracksLocked(lib, ctx)
        }
    }

    fun selectSubtitleTrack(id: Int?) {
        synchronized(mpvLock) {
            val lib = mpvLib ?: return
            val ctx = mpvHandle ?: return
            lib.mpv_set_property_string(ctx, "sid", id?.toString() ?: "no")
            refreshTracksLocked(lib, ctx)
        }
    }

    fun addExternalSubtitle(file: File) {
        if (!file.exists() || !file.isFile) return
        synchronized(mpvLock) {
            val lib = mpvLib ?: return
            val ctx = mpvHandle ?: return
            lib.mpv_command(ctx, arrayOf("sub-add", file.absolutePath, "select", null))
            tracksLoaded = false
        }
        scope.launch {
            delay(250)
            synchronized(mpvLock) {
                val lib = mpvLib ?: return@synchronized
                val ctx = mpvHandle ?: return@synchronized
                refreshTracksLocked(lib, ctx)
            }
        }
    }

    private fun refreshTracksLocked(lib: VideoMpvLibrary, ctx: Pointer) {
        val count = getPropertyString(lib, ctx, "track-list/count")?.toIntOrNull() ?: 0
        val audios = mutableListOf<MediaStreamTrack>()
        val subs = mutableListOf<MediaStreamTrack>()

        for (i in 0 until count) {
            val type = getPropertyString(lib, ctx, "track-list/$i/type") ?: continue
            if (type != "audio" && type != "sub") continue
            val id = getPropertyString(lib, ctx, "track-list/$i/id")?.toIntOrNull() ?: continue
            val title = getPropertyString(lib, ctx, "track-list/$i/title")?.takeIf { it.isNotBlank() }
            val lang = getPropertyString(lib, ctx, "track-list/$i/lang")?.takeIf { it.isNotBlank() }
            val codec = getPropertyString(lib, ctx, "track-list/$i/codec")?.takeIf { it.isNotBlank() }
            val selected = getPropertyString(lib, ctx, "track-list/$i/selected") == "yes"
            val isExternal = getPropertyString(lib, ctx, "track-list/$i/external") == "yes"

            val parts = buildList {
                if (title != null) add(title)
                if (lang != null) add(lang.uppercase())
                if (isExternal) add("Eksternal") else if (codec != null) add(codec.uppercase())
            }
            val label = parts.joinToString(" • ").ifBlank {
                if (type == "audio") "Audio #$id" else "Subtitle #$id"
            }

            val item = MediaStreamTrack(
                id = id,
                label = label,
                selected = selected,
                isExternal = isExternal
            )
            if (type == "audio") audios.add(item) else subs.add(item)
        }

        _audioTracks.value = audios
        _subTracks.value = subs
        if (count > 0) tracksLoaded = true
    }

    fun stopAndRelease() {
        progressJob?.cancel()
        synchronized(mpvLock) {
            val lib = mpvLib
            val ctx = mpvHandle
            if (lib != null && ctx != null) {
                runCatching { lib.mpv_command(ctx, arrayOf("stop", null)) }
            }
            pendingFile = null
            _currentFile.value = null
            _isPlaying.value = false
            _positionMs.value = 0L
            _durationMs.value = 0L
            _audioTracks.value = emptyList()
            _subTracks.value = emptyList()
            hasStartedPlayback = false
            endFired = false
            tracksLoaded = false
        }
    }

    private fun startProgressLoop() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                var ended = false
                synchronized(mpvLock) {
                    val lib = mpvLib ?: return@synchronized
                    val ctx = mpvHandle ?: return@synchronized

                    val posRef = DoubleByReference()
                    if (lib.mpv_get_property(
                            ctx, "time-pos", VideoMpvLibrary.MPV_FORMAT_DOUBLE, posRef.pointer
                        ) >= 0
                    ) {
                        val pos = (posRef.value * 1000.0).toLong().coerceAtLeast(0L)
                        _positionMs.value = pos
                        hasStartedPlayback = true
                    }

                    val durRef = DoubleByReference()
                    if (lib.mpv_get_property(
                            ctx, "duration", VideoMpvLibrary.MPV_FORMAT_DOUBLE, durRef.pointer
                        ) >= 0
                    ) {
                        val dur = (durRef.value * 1000.0).toLong().coerceAtLeast(0L)
                        if (dur > 0L) {
                            _durationMs.value = dur
                            if (!tracksLoaded) {
                                refreshTracksLocked(lib, ctx)
                            }
                        }
                    }

                    val pauseRef = IntByReference()
                    if (lib.mpv_get_property(
                            ctx, "pause", VideoMpvLibrary.MPV_FORMAT_FLAG, pauseRef.pointer
                        ) >= 0
                    ) {
                        _isPlaying.value = pauseRef.value == 0
                    }

                    val idleRef = IntByReference()
                    if (lib.mpv_get_property(
                            ctx, "idle-active", VideoMpvLibrary.MPV_FORMAT_FLAG, idleRef.pointer
                        ) >= 0
                    ) {
                        val isIdle = idleRef.value != 0
                        if (hasStartedPlayback && isIdle && !endFired) {
                            endFired = true
                            _isPlaying.value = false
                            ended = true
                        }
                    }
                }
                if (ended) {
                    onVideoEnded?.invoke()
                }
                delay(200)
            }
        }
    }

    fun release() {
        detachCanvas()
        scope.cancel()
    }
}
