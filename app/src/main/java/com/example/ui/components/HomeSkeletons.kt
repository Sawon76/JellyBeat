package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalShadeTokens
import com.example.ui.theme.SquircleShape

/**
 * Shared synchronized shimmer brush for all Home screen skeleton placeholders.
 * Harmonizes with JellyBeat's dark & light frosted-glass themes.
 */
@Composable
fun rememberSkeletonShimmerBrush(): Brush {
    val tokens = LocalShadeTokens.current
    val transition = rememberInfiniteTransition(label = "homeSkeletonShimmer")
    val progress by transition.animateFloat(
        initialValue = -0.6f,
        targetValue = 1.6f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1250, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "homeSkeletonOffset"
    )

    val base = if (tokens.isDark) Color.White.copy(alpha = 0.065f) else tokens.bgElevated.copy(alpha = 0.72f)
    val highlight = if (tokens.isDark) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.85f)

    val startX = progress * 600f
    return Brush.linearGradient(
        colors = listOf(base, highlight, base),
        start = Offset(startX - 240f, 0f),
        end = Offset(startX + 240f, 220f)
    )
}

@Composable
private fun SkeletonBlock(
    brush: Brush,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 8.dp
) {
    Box(
        modifier = modifier
            .clip(SquircleShape(cornerRadius))
            .background(brush)
    )
}

@Composable
private fun SkeletonCircle(
    brush: Brush,
    size: Dp,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(brush)
    )
}

// ============================================================================
// Mobile Home Screen Skeletons (matches HomeScreen.kt layout 1:1)
// ============================================================================

@Composable
fun HomeDaylistCardSkeleton(
    artworkHeight: Dp,
    brush: Brush,
    modifier: Modifier = Modifier
) {
    val tokens = LocalShadeTokens.current
    val cardBg = if (tokens.isDark) Color.White.copy(alpha = 0.055f) else tokens.bgRaised.copy(alpha = 0.88f)
    val cardBorder = if (tokens.isDark) Color.White.copy(alpha = 0.10f) else tokens.hairlineDefault

    Surface(
        modifier = modifier,
        shape = SquircleShape(24.dp),
        color = cardBg,
        border = BorderStroke(1.dp, cardBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SkeletonBlock(
                brush = brush,
                cornerRadius = 18.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(artworkHeight)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp, end = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SkeletonBlock(brush = brush, cornerRadius = 6.dp, modifier = Modifier.width(116.dp).height(12.dp))
                    SkeletonBlock(brush = brush, cornerRadius = 8.dp, modifier = Modifier.fillMaxWidth(0.68f).height(20.dp))
                    SkeletonBlock(brush = brush, cornerRadius = 6.dp, modifier = Modifier.fillMaxWidth(0.42f).height(14.dp))
                }
                SkeletonCircle(brush = brush, size = 42.dp)
            }
        }
    }
}

@Composable
fun HomeMadeForYouSkeleton(
    sidePad: Dp,
    brush: Brush
) {
    val tokens = LocalShadeTokens.current
    val cardBg = if (tokens.isDark) Color.White.copy(alpha = 0.055f) else tokens.bgRaised.copy(alpha = 0.88f)
    val cardBorder = if (tokens.isDark) Color.White.copy(alpha = 0.10f) else tokens.hairlineDefault
    val dividerColor = if (tokens.isDark) Color.White.copy(alpha = 0.07f) else tokens.hairlineSubtle

    Column(modifier = Modifier.fillMaxWidth()) {
        SkeletonBlock(
            brush = brush,
            cornerRadius = 8.dp,
            modifier = Modifier
                .padding(start = sidePad, bottom = 12.dp)
                .width(136.dp)
                .height(20.dp)
        )
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = sidePad),
            shape = SquircleShape(22.dp),
            color = cardBg,
            border = BorderStroke(1.dp, cardBorder)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                repeat(3) { index ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SkeletonBlock(brush = brush, cornerRadius = 12.dp, modifier = Modifier.size(56.dp))
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            SkeletonBlock(
                                brush = brush,
                                cornerRadius = 6.dp,
                                modifier = Modifier
                                    .fillMaxWidth(if (index == 1) 0.58f else 0.72f)
                                    .height(16.dp)
                            )
                            SkeletonBlock(
                                brush = brush,
                                cornerRadius = 5.dp,
                                modifier = Modifier.width(68.dp).height(12.dp)
                            )
                        }
                        SkeletonCircle(brush = brush, size = 24.dp)
                        SkeletonCircle(brush = brush, size = 42.dp)
                    }
                    if (index < 2) {
                        HorizontalDivider(
                            color = dividerColor,
                            modifier = Modifier.padding(horizontal = 14.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun HomeArtistsRowSkeleton(
    sidePad: Dp,
    avatarSize: Dp,
    brush: Brush
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        SkeletonBlock(
            brush = brush,
            cornerRadius = 8.dp,
            modifier = Modifier
                .padding(start = sidePad, bottom = 12.dp)
                .width(172.dp)
                .height(20.dp)
        )
        LazyRow(
            userScrollEnabled = false,
            contentPadding = PaddingValues(horizontal = sidePad),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            items(5) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.width(avatarSize + 6.dp)
                ) {
                    SkeletonCircle(brush = brush, size = avatarSize)
                    Spacer(Modifier.height(7.dp))
                    SkeletonBlock(brush = brush, cornerRadius = 5.dp, modifier = Modifier.width(avatarSize - 8.dp).height(11.dp))
                }
            }
        }
    }
}

@Composable
fun HomeTrackShelfSkeleton(
    sidePad: Dp,
    cardSize: Dp,
    itemSpacing: Dp,
    brush: Brush,
    titleWidth: Dp = 152.dp
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        SkeletonBlock(
            brush = brush,
            cornerRadius = 8.dp,
            modifier = Modifier
                .padding(start = sidePad, bottom = 12.dp)
                .width(titleWidth)
                .height(20.dp)
        )
        LazyRow(
            userScrollEnabled = false,
            contentPadding = PaddingValues(horizontal = sidePad),
            horizontalArrangement = Arrangement.spacedBy(itemSpacing)
        ) {
            items(4) { idx ->
                Column(modifier = Modifier.width(cardSize)) {
                    SkeletonBlock(brush = brush, cornerRadius = 16.dp, modifier = Modifier.size(cardSize))
                    Spacer(Modifier.height(8.dp))
                    SkeletonBlock(
                        brush = brush,
                        cornerRadius = 5.dp,
                        modifier = Modifier.fillMaxWidth(if (idx % 2 == 0) 0.82f else 0.68f).height(14.dp)
                    )
                    Spacer(Modifier.height(5.dp))
                    SkeletonBlock(
                        brush = brush,
                        cornerRadius = 5.dp,
                        modifier = Modifier.fillMaxWidth(0.54f).height(11.dp)
                    )
                }
            }
        }
    }
}

// ============================================================================
// Large-Screen Home Skeletons (matches LargeScreenHomeContent.kt layout 1:1)
// ============================================================================

@Composable
fun LargeScreenHeroSplitSkeleton(
    brush: Brush,
    modifier: Modifier = Modifier
) {
    val tokens = LocalShadeTokens.current
    val cardBg = if (tokens.isDark) Color.White.copy(alpha = 0.055f) else tokens.bgRaised.copy(alpha = 0.88f)
    val cardBorder = if (tokens.isDark) Color.White.copy(alpha = 0.10f) else tokens.hairlineDefault

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(216.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Left: Playlist of the day skeleton
        Surface(
            shape = SquircleShape(20.dp),
            color = cardBg,
            border = BorderStroke(1.dp, cardBorder),
            modifier = Modifier
                .weight(0.38f)
                .fillMaxHeight()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    SkeletonBlock(brush = brush, cornerRadius = 5.dp, modifier = Modifier.width(96.dp).height(11.dp))
                    SkeletonBlock(brush = brush, cornerRadius = 6.dp, modifier = Modifier.width(142.dp).height(17.dp))
                }
                SkeletonBlock(brush = brush, cornerRadius = 18.dp, modifier = Modifier.size(126.dp))
            }
        }

        // Right: Spotlight player skeleton
        Surface(
            shape = SquircleShape(20.dp),
            color = cardBg,
            border = BorderStroke(1.dp, cardBorder),
            modifier = Modifier
                .weight(0.62f)
                .fillMaxHeight()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(14.dp)
            ) {
                Column(
                    modifier = Modifier.align(Alignment.TopStart),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SkeletonBlock(brush = brush, cornerRadius = 5.dp, modifier = Modifier.width(120.dp).height(11.dp))
                    SkeletonBlock(brush = brush, cornerRadius = 7.dp, modifier = Modifier.width(180.dp).height(22.dp))
                }
                SkeletonCircle(brush = brush, size = 48.dp, modifier = Modifier.align(Alignment.Center))
                SkeletonBlock(
                    brush = brush,
                    cornerRadius = 4.dp,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(5.dp)
                )
            }
        }
    }
}

@Composable
fun LargeScreenPlaylistRowSkeleton(
    brush: Brush
) {
    val tokens = LocalShadeTokens.current
    val cardBg = if (tokens.isDark) Color.White.copy(alpha = 0.055f) else tokens.bgRaised.copy(alpha = 0.88f)
    val cardBorder = if (tokens.isDark) Color.White.copy(alpha = 0.10f) else tokens.hairlineDefault

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SkeletonBlock(brush = brush, cornerRadius = 7.dp, modifier = Modifier.width(130.dp).height(18.dp))
        LazyRow(
            userScrollEnabled = false,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            items(5) {
                Surface(
                    shape = SquircleShape(18.dp),
                    color = cardBg,
                    border = BorderStroke(1.dp, cardBorder),
                    modifier = Modifier.width(172.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SkeletonBlock(
                            brush = brush,
                            cornerRadius = 12.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                        )
                        SkeletonBlock(brush = brush, cornerRadius = 5.dp, modifier = Modifier.fillMaxWidth(0.75f).height(14.dp))
                        SkeletonBlock(brush = brush, cornerRadius = 5.dp, modifier = Modifier.fillMaxWidth(0.92f).height(11.dp))
                        SkeletonBlock(brush = brush, cornerRadius = 5.dp, modifier = Modifier.fillMaxWidth(0.55f).height(11.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun LargeScreenSongShelfSkeleton(
    brush: Brush,
    titleWidth: Dp = 148.dp
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SkeletonBlock(brush = brush, cornerRadius = 7.dp, modifier = Modifier.width(titleWidth).height(18.dp))
        LazyRow(
            userScrollEnabled = false,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            items(6) { idx ->
                Column(modifier = Modifier.width(142.dp)) {
                    SkeletonBlock(brush = brush, cornerRadius = 14.dp, modifier = Modifier.size(138.dp))
                    Spacer(Modifier.height(7.dp))
                    SkeletonBlock(
                        brush = brush,
                        cornerRadius = 5.dp,
                        modifier = Modifier.fillMaxWidth(if (idx % 2 == 0) 0.80f else 0.65f).height(14.dp)
                    )
                    Spacer(Modifier.height(5.dp))
                    SkeletonBlock(brush = brush, cornerRadius = 5.dp, modifier = Modifier.fillMaxWidth(0.52f).height(11.dp))
                }
            }
        }
    }
}
