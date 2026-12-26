package com.app.radion.playback

import androidx.core.os.bundleOf
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.app.radion.data.Channel
import com.app.radion.data.freqText

private const val EXTRA_IS_VIDEO = "com.app.radion.IS_VIDEO"

/**
 * 채널의 재생 항목을 만든다.
 *
 * 영상 채널도 소리 전용 스트림으로 틀 때가 있어(미송출 폴백, 백그라운드 절약)
 * 지금 무엇을 받고 있는지 항목 자체에 [isVideo]로 적어 둔다 — 화면과 서비스가 함께 본다.
 */
fun streamItem(channel: Channel, url: String, isVideo: Boolean): MediaItem =
    MediaItem.Builder()
        .setMediaId(channel.id)
        .setUri(url)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(channel.name)
                .setArtist("${channel.freqText} MHz")
                .setExtras(bundleOf(EXTRA_IS_VIDEO to isVideo))
                .build(),
        )
        .build()

/** 영상이 섞인 스트림을 받는 항목인지. */
val MediaItem.isVideoStream: Boolean
    get() = mediaMetadata.extras?.getBoolean(EXTRA_IS_VIDEO) == true
