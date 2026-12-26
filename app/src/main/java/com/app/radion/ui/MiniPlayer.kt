package com.app.radion.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.app.radion.data.Channel
import com.app.radion.data.ChannelType
import com.app.radion.data.freqText
import com.app.radion.ui.theme.RadionColors
import com.app.radion.ui.theme.RadionType

/** 화면 하단에 고정된 미니 플레이어 바. 전체 폭 + 상단 구분선, 네비게이션 바 영역까지 배경이 채워진다. */
@Composable
fun MiniPlayer(
    channel: Channel?,
    isPlaying: Boolean,
    isBuffering: Boolean,
    onTogglePlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(RadionColors.Surface2, RadionColors.Surface)))
            // 배경만으로는 터치가 막히지 않아, 이름을 누르면 뒤에 가려진 목록의 채널이 선택된다.
            // 아무 동작 없는 pointerInput이라도 있으면 바가 터치를 받아 목록으로 새지 않는다
            .pointerInput(Unit) {},
    ) {
        // 상단 구분선
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(RadionColors.Line),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            // 주파수 배지
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(RadionColors.Bg)
                    .background(
                        Brush.radialGradient(
                            listOf(RadionColors.Amber.copy(alpha = 0.28f), RadionColors.Amber.copy(alpha = 0f)),
                            center = Offset(15f, 13f),
                            radius = 40f,
                        ),
                    )
                    .border(1.dp, RadionColors.Line, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                val badgePrefix = if (channel?.type == ChannelType.VIDEO) "📺" else "FM"
                Text(
                    text = "$badgePrefix\n${channel?.freqText ?: "--.-"}",
                    style = RadionType.FreqBadge.copy(textAlign = TextAlign.Center),
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = channel?.let { it.name + if (it.type == ChannelType.VIDEO) " 보이는 라디오" else "" }
                        ?: "채널을 선택하세요",
                    style = RadionType.PlayerTitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 2.dp),
                ) {
                    LiveDot(active = isPlaying)
                    val status = when {
                        isBuffering -> "연결 중"
                        isPlaying -> "재생 중"
                        else -> "대기 중"
                    }
                    Text(
                        text = channel?.let { "${it.freqText} MHz · $status" } ?: status,
                        style = RadionType.MonoStatus,
                        modifier = Modifier.padding(start = 5.dp),
                    )
                }
            }

            // 재생/일시정지 버튼
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(RadionColors.Amber)
                    .clickable(onClick = onTogglePlay),
                contentAlignment = Alignment.Center,
            ) {
                if (isPlaying) {
                    PauseIcon(color = RadionColors.PlayIconDark, modifier = Modifier.size(19.dp))
                } else {
                    PlayIcon(color = RadionColors.PlayIconDark, modifier = Modifier.size(19.dp))
                }
            }
        }
    }
}

/** 재생 상태 점. 재생 중이면 앰버, 아니면 회색. 점멸 애니메이션 없음(상시 리드로우 방지). */
@Composable
private fun LiveDot(active: Boolean) {
    Box(
        modifier = Modifier
            .size(6.dp)
            .drawBehind {
                drawCircle(if (active) RadionColors.Needle else RadionColors.Muted)
            },
    )
}
