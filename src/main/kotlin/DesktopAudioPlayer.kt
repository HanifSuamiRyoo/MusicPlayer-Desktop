import javafx.application.Platform
import javafx.scene.media.Media
import javafx.scene.media.MediaPlayer
import javafx.util.Duration
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

class DesktopAudioPlayer {
    private var mediaPlayer: MediaPlayer? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var progressJob: Job? = null
    private var currentVolume = 1.0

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

    fun loadAndPlay(file: File) {
        Platform.runLater {
            disposeCurrentPlayer()
            val player = runCatching {
                val media = Media(file.toURI().toString())
                MediaPlayer(media)
            }.getOrElse {
                println("File audio nggak kebaca: ${it.message}")
                _isPlaying.value = false
                return@runLater
            }

            player.volume = currentVolume
            mediaPlayer = player
            _currentFile.value = file
            _positionMs.value = 0L

            player.setOnReady {
                val total = player.totalDuration?.toMillis() ?: 0.0
                _durationMs.value = if (total.isFinite()) total.toLong().coerceAtLeast(0L) else 0L
                player.play()
                _isPlaying.value = true
                startProgressLoop()
            }

            player.setOnEndOfMedia {
                _isPlaying.value = false
                onTrackEnded?.invoke()
            }

            player.setOnError {
                println("Gagal muter audio: ${player.error?.message}")
                _isPlaying.value = false
            }
        }
    }

    fun togglePlayPause() {
        Platform.runLater {
            val player = mediaPlayer ?: return@runLater
            if (player.status == MediaPlayer.Status.PLAYING) {
                player.pause()
                _isPlaying.value = false
            } else {
                player.play()
                _isPlaying.value = true
            }
        }
    }

    fun seekTo(ms: Long) {
        Platform.runLater {
            val safeMs = ms.coerceAtLeast(0L)
            mediaPlayer?.seek(Duration.millis(safeMs.toDouble()))
            _positionMs.value = safeMs
        }
    }

    fun setVolume(volume: Double) {
        val clamped = volume.coerceIn(0.0, 1.0)
        currentVolume = clamped
        _volume.value = clamped
        Platform.runLater {
            mediaPlayer?.volume = clamped
        }
    }

    fun stopAndReleaseFile() {
        Platform.runLater {
            disposeCurrentPlayer()
            _currentFile.value = null
            _isPlaying.value = false
            _positionMs.value = 0L
            _durationMs.value = 0L
        }
    }

    private fun startProgressLoop() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                Platform.runLater {
                    val player = mediaPlayer
                    if (player != null && player.status == MediaPlayer.Status.PLAYING) {
                        val current = player.currentTime?.toMillis() ?: 0.0
                        if (current.isFinite()) {
                            _positionMs.value = current.toLong().coerceAtLeast(0L)
                        }
                    }
                }
                delay(200)
            }
        }
    }

    private fun disposeCurrentPlayer() {
        progressJob?.cancel()
        mediaPlayer?.stop()
        mediaPlayer?.dispose()
        mediaPlayer = null
    }

    fun release() {
        scope.cancel()
        Platform.runLater {
            disposeCurrentPlayer()
        }
    }
}
