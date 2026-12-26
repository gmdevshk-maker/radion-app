package com.app.radion.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.util.UnstableApi
import com.app.radion.data.Channel
import com.app.radion.data.ChannelRepository
import com.app.radion.data.ChannelType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 보지도 듣지도 않는 데이터를 받지 않게 한다. 세션에는 [sessionPlayer]를 물려야 한다.
 *
 * - 백그라운드에서 영상 채널을 [VIDEO_TO_AUDIO_DELAY_MS] 넘게 들으면 소리 전용 스트림으로 바꾼다.
 *   영상 트랙만 꺼서는 소리와 한 파일에 섞인 영상까지 그대로 내려받는다(실측 477 vs 204kbps).
 *   앱으로 돌아오면 화면(MainViewModel)이 영상으로 되돌린다.
 * - 일시정지가 [PAUSE_RELEASE_DELAY_MS]를 넘으면 연결을 끊는다. 라이브라 멈춰 있어도
 *   재생목록을 계속 받아 온다. 주소의 토큰이 만료됐을 수 있어 다시 재생할 때 새로 발급받는다.
 *
 * 최근 앱에서 화면을 밀어내도 재생은 이어지므로 화면이 아니라 서비스에서 돌린다.
 */
@OptIn(UnstableApi::class)
class StreamSaver(
    private val player: Player,
    private val channelRepo: ChannelRepository,
    private val scope: CoroutineScope,
) : Player.Listener {

    private var toAudioJob: Job? = null
    private var releaseJob: Job? = null
    private var refreshJob: Job? = null

    /** 연결을 끊어 둔 항목. 이대로 다시 준비하면 만료된 주소를 쓰게 된다 */
    private var releasedItem: MediaItem? = null

    /**
     * 알림·이어폰 버튼은 화면을 거치지 않고 곧바로 `prepare()`를 부른다.
     * 연결을 끊어 둔 항목이면 여기서 가로채 새 주소로 바꿔 준비한다.
     */
    val sessionPlayer: Player = object : ForwardingPlayer(player) {
        override fun prepare() {
            val item = releasedItem
            if (item != null && item == player.currentMediaItem) refreshAndPrepare(item) else super.prepare()
        }

        /**
         * 알림을 밀어 지우면 Media3가 이 정지 명령을 보낸다. 항목이 남아 있으면 정지하면서 알림을
         * 다시 올리는데, 시스템이 지우는 것과 순서가 엇갈리면 지운 알림이 되살아난다.
         * 항목까지 비우면 띄울 내용이 없어 사라진다. ([releaseAfterPause]는 알림을 남겨야 하므로
         * 여기를 거치지 않고 원래 플레이어를 멈춘다)
         */
        override fun stop() {
            clearMediaItems()
            super.stop()
        }
    }

    init {
        player.addListener(this)
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) = update()
    override fun onPlaybackStateChanged(playbackState: Int) = update()
    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = update()
    override fun onTrackSelectionParametersChanged(parameters: TrackSelectionParameters) = update()

    private fun update() {
        val active = player.currentMediaItem != null && player.playbackState != Player.STATE_IDLE
        toAudioJob = toAudioJob.runWhile(active && player.playWhenReady && isVideoHidden()) { switchToAudio() }
        releaseJob = releaseJob.runWhile(active && !player.playWhenReady) { releaseAfterPause() }
    }

    /** 조건이 맞는 동안 작업을 하나만 띄워 두고, 어긋나면 취소한다. */
    private fun Job?.runWhile(condition: Boolean, block: suspend () -> Unit): Job? = when {
        !condition -> {
            this?.cancel()
            null
        }
        this?.isActive == true -> this
        else -> scope.launch { block() }
    }

    /** 영상이 섞인 스트림을 받으면서 영상은 꺼 둔 상태(= 앱이 백그라운드). */
    private fun isVideoHidden(): Boolean =
        player.currentMediaItem?.isVideoStream == true &&
            C.TRACK_TYPE_VIDEO in player.trackSelectionParameters.disabledTrackTypes

    private suspend fun switchToAudio() {
        while (true) {
            delay(VIDEO_TO_AUDIO_DELAY_MS)
            val item = player.currentMediaItem ?: return
            // 못 받으면 듣던 스트림을 그대로 두고 다음 차례에 다시 시도한다
            val audioItem = freshItem(item, wantVideo = false) ?: continue
            if (player.currentMediaItem?.mediaId != item.mediaId) return
            player.setMediaItem(audioItem)
            player.prepare()
            return
        }
    }

    private suspend fun releaseAfterPause() {
        delay(PAUSE_RELEASE_DELAY_MS)
        player.stop()
        releasedItem = player.currentMediaItem
    }

    private fun refreshAndPrepare(item: MediaItem) {
        if (refreshJob?.isActive == true) return
        refreshJob = scope.launch {
            val fresh = freshItem(item, wantVideo = item.isVideoStream && !isVideoHidden())
            // 주소를 받는 사이에 화면에서 다른 채널을 틀었으면 건드리지 않는다
            if (player.currentMediaItem != item || player.playbackState != Player.STATE_IDLE) return@launch
            releasedItem = null
            // 새 주소를 못 받았으면 예전 주소라도 시도한다. 그마저 안 되면 화면의 오류 처리가 받는다
            fresh?.let { player.setMediaItem(it) }
            player.prepare()
        }
    }

    /** 같은 채널의 주소를 새로 발급받은 항목. 실패하면 null. */
    private suspend fun freshItem(item: MediaItem, wantVideo: Boolean): MediaItem? = try {
        channelRepo.loadChannels().firstOrNull { it.id == item.mediaId }?.let { channel ->
            streamItem(channel, resolveUrl(channel, wantVideo), wantVideo)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private suspend fun resolveUrl(channel: Channel, wantVideo: Boolean): String =
        if (channel.type == ChannelType.VIDEO && !wantVideo) {
            channelRepo.resolveAudioFallbackUrl(channel)
        } else {
            channelRepo.resolveStreamUrl(channel)
        }

    private companion object {
        const val VIDEO_TO_AUDIO_DELAY_MS = 60_000L
        const val PAUSE_RELEASE_DELAY_MS = 180_000L
    }
}
