// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.library.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sniperoftdm.arbitalstar.ui.common.AppIcons
import com.sniperoftdm.arbitalstar.ui.common.ClayButton
import com.sniperoftdm.arbitalstar.ui.theme.ArbitalDisplayFont
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import com.sniperoftdm.arbitalstar.ui.theme.LocalArtworkPalette
import kotlinx.coroutines.delay

@Composable
internal fun LibraryTopHeader(
    searchExpanded: Boolean,
    searchQuery: String,
    accent: Color,
    onExpandSearch: () -> Unit,
    onQueryChange: (String) -> Unit,
    onClearQuery: () -> Unit,
    onCloseSearch: () -> Unit
) {
    val focusRequester = remember { FocusRequester() }
    val searchFieldState = rememberTextFieldState(initialText = searchQuery)

    LaunchedEffect(searchFieldState) {
        snapshotFlow { searchFieldState.text.toString() }.collect { text ->
            if (text != searchQuery) {
                onQueryChange(text)
            }
        }
    }

    LaunchedEffect(searchQuery) {
        if (searchFieldState.text.toString() != searchQuery) {
            searchFieldState.setTextAndPlaceCursorAtEnd(searchQuery)
        }
    }

    val titleAlpha by animateFloatAsState(
        targetValue = if (searchExpanded) 0f else 1f,
        animationSpec = tween(200),
        label = "libTitleAlpha"
    )

    LaunchedEffect(searchExpanded) {
        if (searchExpanded) {
            delay(80L)
            runCatching { focusRequester.requestFocus() }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 14.dp)
            .height(48.dp)
    ) {
        val expandedWidth = maxWidth
        val pillWidth by animateDpAsState(
            targetValue = if (searchExpanded) expandedWidth else 112.dp,
            animationSpec = spring(stiffness = 340f, dampingRatio = 0.78f),
            label = "searchPillWidth"
        )

        // Screen Title
        Text(
            text = "Library",
            color = GlassClayTokens.TextPrimary,
            fontFamily = ArbitalDisplayFont,
            fontSize = 30.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-0.8).sp,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .graphicsLayer {
                    alpha = titleAlpha
                    translationX = (1f - titleAlpha) * -20f
                }
        )

        // Expanding Glass Search Pill
        val pillShape = RoundedCornerShape(999.dp)
        Row(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .width(pillWidth)
                .height(44.dp)
                .clip(pillShape)
                .background(if (searchExpanded) Color(0xB812182E) else GlassClayTokens.GlassBg)
                .border(
                    width = 1.dp,
                    color = if (searchExpanded) accent.copy(alpha = 0.50f) else GlassClayTokens.GlassBorder,
                    shape = pillShape
                )
                .clickable(
                    enabled = !searchExpanded,
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onExpandSearch
                )
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AppIcons.Search(
                color = if (searchExpanded) accent else GlassClayTokens.TextSecondary,
                size = 18.dp
            )

            if (!searchExpanded) {
                Text(
                    text = "Search",
                    color = GlassClayTokens.TextSecondary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            } else {
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (searchQuery.isEmpty()) {
                        Text(
                            text = "Filter library...",
                            color = GlassClayTokens.TextMuted,
                            fontSize = 15.sp,
                            maxLines = 1
                        )
                    }
                    BasicTextField(
                        state = searchFieldState,
                        lineLimits = TextFieldLineLimits.SingleLine,
                        cursorBrush = SolidColor(accent),
                        textStyle = TextStyle(
                            color = GlassClayTokens.TextPrimary,
                            fontSize = 15.sp
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                    )
                }

                if (searchQuery.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(Color(0x1FFFFFFF))
                            .clickable {
                                searchFieldState.clearText()
                                onClearQuery()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        AppIcons.Close(color = GlassClayTokens.TextPrimary, size = 12.dp)
                    }
                }

                Text(
                    text = "Done",
                    color = accent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable {
                            searchFieldState.clearText()
                            onCloseSearch()
                        }
                        .padding(horizontal = 4.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
internal fun LibraryScanBanner(
    scannedCount: Int,
    accent: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(13.dp),
            strokeWidth = 1.8.dp,
            color = accent
        )
        Text(
            text = if (scannedCount > 0) {
                "Scanning library · $scannedCount tracks found..."
            } else {
                "Scanning local music library..."
            },
            color = accent.copy(alpha = 0.90f),
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
internal fun LibrarySegmentedTabs(
    tabs: List<String>,
    selectedIndex: Int,
    pageOffsetFraction: Float,
    accent: Color,
    onSelectTab: (Int) -> Unit
) {
    val containerShape = RoundedCornerShape(20.dp)
    val indicatorShape = RoundedCornerShape(15.dp)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp)
            .height(46.dp)
            .clip(containerShape)
            .background(Color(0x0EFFFFFF))
            .border(1.dp, GlassClayTokens.GlassBorder, containerShape)
            .padding(5.dp)
    ) {
        val tabWidth = maxWidth / tabs.size
        val continuousIndex = (selectedIndex + pageOffsetFraction).coerceIn(0f, (tabs.size - 1).toFloat())

        // Sliding Clay Indicator
        Box(
            modifier = Modifier
                .width(tabWidth)
                .fillMaxHeight()
                .graphicsLayer {
                    translationX = continuousIndex * tabWidth.toPx()
                }
                .clip(indicatorShape)
                .background(
                    Brush.linearGradient(
                        listOf(GlassClayTokens.ClayTop, GlassClayTokens.ClayBottom)
                    )
                )
                .border(1.dp, accent.copy(alpha = 0.34f), indicatorShape)
        )

        Row(modifier = Modifier.fillMaxSize()) {
            tabs.forEachIndexed { index, title ->
                val isSelected = index == selectedIndex
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(indicatorShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onSelectTab(index) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = title,
                        color = if (isSelected) accent else GlassClayTokens.TextSecondary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
internal fun LibraryEmptyState(
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    val accent = LocalArtworkPalette.current.accent

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 60.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        val iconShape = RoundedCornerShape(20.dp)
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(iconShape)
                .background(GlassClayTokens.GlassBg)
                .border(1.dp, GlassClayTokens.GlassBorder, iconShape),
            contentAlignment = Alignment.Center
        ) {
            AppIcons.Search(color = accent, size = 24.dp)
        }

        Text(
            text = title,
            color = GlassClayTokens.TextPrimary,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Text(
            text = subtitle,
            color = GlassClayTokens.TextMuted,
            fontSize = 13.sp,
            textAlign = TextAlign.Center
        )

        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(6.dp))
            ClayButton(
                onClick = onAction,
                isAccent = true,
                cornerRadius = 999.dp,
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp)
            ) {
                Text(
                    text = actionLabel,
                    color = GlassClayTokens.TextOnAccent,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF090A0F)
@Composable
private fun LibraryHeaderComponentsPreview() {
    Column {
        LibraryTopHeader(
            searchExpanded = false,
            searchQuery = "",
            accent = Color(0xFFEAB884),
            onExpandSearch = {},
            onQueryChange = {},
            onClearQuery = {},
            onCloseSearch = {}
        )
        LibrarySegmentedTabs(
            tabs = listOf("Songs", "Albums", "Artists", "Playlists", "Folders"),
            selectedIndex = 0,
            pageOffsetFraction = 0f,
            accent = Color(0xFFEAB884),
            onSelectTab = {}
        )
    }
}
