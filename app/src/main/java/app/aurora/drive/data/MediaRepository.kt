package app.aurora.drive.data

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import androidx.core.app.NotificationManagerCompat
import app.aurora.drive.service.MediaNotificationListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class MediaState(
    val hasAccess: Boolean = false,
    val title: String? = null,
    val artist: String? = null,
    val art: Bitmap? = null,
    val isPlaying: Boolean = false,
    val appPackage: String? = null,
) {
    val hasSession: Boolean get() = appPackage != null
}

/**
 * Observa a sessão de mídia ativa (Spotify, YouTube Music, player local...) e expõe
 * título, artista, capa e controles. Deve ser usado na thread principal.
 */
class MediaRepository(private val context: Context) {

    private val msm = context.getSystemService(MediaSessionManager::class.java)
    private val listenerComponent = ComponentName(context, MediaNotificationListener::class.java)

    private val _state = MutableStateFlow(MediaState())
    val state: StateFlow<MediaState> = _state.asStateFlow()

    private var controller: MediaController? = null
    private var registered = false

    private val controllerCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            publish()
            // TODO: se OUTRO app começar a tocar enquanto este está tocando, ainda não trocamos.
            if (state?.state != PlaybackState.STATE_PLAYING) repick()
        }

        override fun onMetadataChanged(metadata: MediaMetadata?) = publish()
        override fun onSessionDestroyed() = repick()
    }

    private val sessionsListener =
        MediaSessionManager.OnActiveSessionsChangedListener { list -> bind(pick(list.orEmpty())) }

    /** Chame ao abrir o app e sempre que ele voltar ao primeiro plano. */
    fun refresh() {
        val granted = NotificationManagerCompat.getEnabledListenerPackages(context)
            .contains(context.packageName)
        try {
            if (granted && !registered) {
                msm.addOnActiveSessionsChangedListener(sessionsListener, listenerComponent)
                registered = true
            } else if (!granted && registered) {
                msm.removeOnActiveSessionsChangedListener(sessionsListener)
                registered = false
                bind(null)
            }
            if (granted) repick()
        } catch (_: SecurityException) {
            registered = false
        }
        _state.update { it.copy(hasAccess = granted) }
    }

    fun stop() {
        controller?.unregisterCallback(controllerCallback)
        controller = null
        if (registered) {
            runCatching { msm.removeOnActiveSessionsChangedListener(sessionsListener) }
            registered = false
        }
    }

    fun play() = controller?.transportControls?.play()
    fun pause() = controller?.transportControls?.pause()
    fun next() = controller?.transportControls?.skipToNext()
    fun previous() = controller?.transportControls?.skipToPrevious()
    fun togglePlayPause() = if (_state.value.isPlaying) pause() else play()

    private fun repick() {
        val sessions = runCatching { msm.getActiveSessions(listenerComponent) }.getOrDefault(emptyList())
        bind(pick(sessions))
    }

    /** Prefere a sessão que está tocando; senão, a mais recente. */
    private fun pick(list: List<MediaController>): MediaController? =
        list.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: list.firstOrNull()

    private fun bind(next: MediaController?) {
        if (next?.sessionToken == controller?.sessionToken) {
            publish()
            return
        }
        controller?.unregisterCallback(controllerCallback)
        controller = next
        next?.registerCallback(controllerCallback)
        publish()
    }

    private fun publish() {
        val c = controller
        if (c == null) {
            _state.update {
                it.copy(title = null, artist = null, art = null, isPlaying = false, appPackage = null)
            }
            return
        }
        val md = c.metadata
        val art = md?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: md?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: md?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        _state.update {
            it.copy(
                title = md?.getString(MediaMetadata.METADATA_KEY_TITLE),
                artist = md?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                    ?: md?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST),
                art = art,
                isPlaying = c.playbackState?.state == PlaybackState.STATE_PLAYING,
                appPackage = c.packageName,
            )
        }
    }
}
