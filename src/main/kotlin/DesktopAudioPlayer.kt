import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.ptr.DoubleByReference
import com.sun.jna.ptr.LongByReference
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

private interface MpvLibrary : Library {
    fun mpv_create(): Pointer?
    fun mpv_initialize(ctx: Pointer): Int
    fun mpv_command(ctx: Pointer, args: Array<String?>): Int
    fun mpv_set_option_string(ctx: Pointer, name: String, data: String): Int
    fun mpv_set_property_string(ctx: Pointer, name: String, data: String): Int
    fun mpv_get_property(ctx: Pointer, name: String, format: Int, data: Pointer): Int
    fun mpv_terminate_destroy(ctx: Pointer)

    companion object {
        const val MPV_FORMAT_FLAG = 3
        const val MPV_FORMAT_DOUBLE = 5
        const val MPV_FORMAT_INT64 = 4
    }
}

class DesktopAudioPlayer {
    private var mpvLib: MpvLibrary? = null
    private var mpvHandle: Pointer? = null
    private val mpvLock = Any()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var progressJob: Job? = null
    private var currentVolume = 1.0
    private var hasStartedPlayback = false
    private var endFired = false

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    private val _durationMs = MutableStateFlow(0L)
    val durationMs: StateFlow<Long> = _durationMs.asStateFlow()

    private val _currentFile = MutableStateFlow<File?>(null)
    val currentFile: StateFlow<File?> = _currentFile.asStateFlow()

    private val _volume = MutableStateFlow(1.0)
    val volume: StateFlow<Double> = _volume.asStateFlow()

    var onTrackEnded: (() -> Unit)? = null

    init {
        initMpv()
    }

    private fun resolveLibMpvPath(): String? {
        val candidates = listOf(
            File("libmpv-2.dll"),
            File(System.getProperty("user.dir"), "libmpv-2.dll"),
            File(System.getProperty("jpackage.app-path") ?: "", "../libmpv-2.dll"),
            File("native/libmpv-2.dll")
        )
        return candidates.firstOrNull { it.exists() && it.isFile }?.absolutePath
    }

    private fun initMpv() {
        synchronized(mpvLock) {
            val dllPath = resolveLibMpvPath()
            if (dllPath == null) {
                println("libmpv-2.dll tidak ditemukan!")
                return
            }

            runCatching {
                val lib = Native.load(dllPath, MpvLibrary::class.java)
                val ctx = lib.mpv_create() ?: error("mpv_create() gagal")

                // Pengaturan ringan & sinkron untuk spek desktop harian
                lib.mpv_set_option_string(ctx, "vo", "null") // Audio-only dulu sampai tab Video dipasang
                lib.mpv_set_option_string(ctx, "hwdec", "auto-safe")
                lib.mpv_set_option_string(ctx, "framedrop", "vo")
                lib.mpv_set_option_string(ctx, "hr-seek", "no")
                lib.mpv_set_option_string(ctx, "idle", "yes")
                lib.mpv_set_option_string(ctx, "keep-open", "no")

                val rc = lib.mpv_initialize(ctx)
                if (rc < 0) {
                    lib.mpv_terminate_destroy(ctx)
                    error("mpv_initialize() gagal dengan kode $rc")
                }

                mpvLib = lib
                mpvHandle = ctx
                setVolumeInternal(currentVolume)
            }.onFailure {
                println("Gagal memuat libmpv: ${it.message}")
            }
        }
    }

    fun loadAndPlay(file: File) {
        scope.launch {
            synchronized(mpvLock) {
                val lib = mpvLib ?: return@launch
                val ctx = mpvHandle ?: return@launch

                _currentFile.value = file
                _positionMs.value = 0L
                _durationMs.value = 0L
                hasStartedPlayback = false
                endFired = false

                lib.mpv_command(ctx, arrayOf("loadfile", file.absolutePath, "replace", null))
                lib.mpv_set_property_string(ctx, "pause", "no")
                _isPlaying.value = true
            }
            startProgressLoop()
        }
    }

    fun togglePlayPause() {
        synchronized(mpvLock) {
            val lib = mpvLib ?: return
            val ctx = mpvHandle ?: return
            val nextPaused = _isPlaying.value
            lib.mpv_set_property_string(ctx, "pause", if (nextPaused) "yes" else "no")
            _isPlaying.value = !nextPaused
        }
    }

    fun seekTo(ms: Long) {
        val safeMs = ms.coerceAtLeast(0L)
        synchronized(mpvLock) {
            val lib = mpvLib ?: return
            val ctx = mpvHandle ?: return
            val seconds = safeMs / 1000.0
            lib.mpv_command(ctx, arrayOf("seek", seconds.toString(), "absolute", null))
            _positionMs.value = safeMs
        }
    }

    fun setVolume(volume: Double) {
        val clamped = volume.coerceIn(0.0, 1.0)
        currentVolume = clamped
        _volume.value = clamped
        synchronized(mpvLock) {
            setVolumeInternal(clamped)
        }
    }

    private fun setVolumeInternal(clamped: Double) {
        val lib = mpvLib ?: return
        val ctx = mpvHandle ?: return
        val mpvVol = (clamped * 100.0).toInt().coerceIn(0, 100)
        lib.mpv_set_property_string(ctx, "volume", mpvVol.toString())
    }

    fun stopAndReleaseFile() {
        progressJob?.cancel()
        synchronized(mpvLock) {
            val lib = mpvLib
            val ctx = mpvHandle
            if (lib != null && ctx != null) {
                lib.mpv_command(ctx, arrayOf("stop", null))
            }
            _currentFile.value = null
            _isPlaying.value = false
            _positionMs.value = 0L
            _durationMs.value = 0L
            hasStartedPlayback = false
            endFired = false
        }
    }

    private fun startProgressLoop() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                var trackEnded = false
                synchronized(mpvLock) {
                    val lib = mpvLib ?: return@synchronized
                    val ctx = mpvHandle ?: return@synchronized

                    val posRef = DoubleByReference()
                    if (lib.mpv_get_property(ctx, "time-pos", MpvLibrary.MPV_FORMAT_DOUBLE, posRef.pointer) >= 0) {
                        val pos = (posRef.value * 1000.0).toLong().coerceAtLeast(0L)
                        _positionMs.value = pos
                        hasStartedPlayback = true
                    }

                    val durRef = DoubleByReference()
                    if (lib.mpv_get_property(ctx, "duration", MpvLibrary.MPV_FORMAT_DOUBLE, durRef.pointer) >= 0) {
                        val dur = (durRef.value * 1000.0).toLong().coerceAtLeast(0L)
                        if (dur > 0L) _durationMs.value = dur
                    }

                    val idleRef = LongByReference()
                    if (lib.mpv_get_property(ctx, "idle-active", MpvLibrary.MPV_FORMAT_FLAG, idleRef.pointer) >= 0) {
                        val isIdle = idleRef.value != 0L
                        if (hasStartedPlayback && isIdle && !endFired) {
                            endFired = true
                            _isPlaying.value = false
                            trackEnded = true
                        }
                    }
                }
                if (trackEnded) {
                    onTrackEnded?.invoke()
                }
                delay(200)
            }
        }
    }

    fun release() {
        progressJob?.cancel()
        scope.cancel()
        synchronized(mpvLock) {
            val lib = mpvLib
            val ctx = mpvHandle
            if (lib != null && ctx != null) {
                lib.mpv_terminate_destroy(ctx)
            }
            mpvHandle = null
            mpvLib = null
        }
    }
}
