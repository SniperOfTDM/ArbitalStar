// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.maxLengthReject
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.sniperoftdm.arbitalstar.library.model.Playlist
import com.sniperoftdm.arbitalstar.library.model.Track
import com.sniperoftdm.arbitalstar.ui.common.AppIcons
import com.sniperoftdm.arbitalstar.ui.common.ClayButton
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import com.sniperoftdm.arbitalstar.ui.theme.LocalArtworkPalette

/**
 * Glass popover dialog for song actions (Play next, Add to queue, Add to playlist).
 */
@Composable
fun SongContextMenuDialog(
    track: Track,
    playlists: List<Playlist>,
    onDismiss: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: (Playlist) -> Unit,
    onCreatePlaylistWithTrack: () -> Unit
) {
    val accent = LocalArtworkPalette.current.accent
    var pickingPlaylist by remember(track.id) { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val cardShape = RoundedCornerShape(24.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth(0.84f)
                .clip(cardShape)
                .background(Color(0xEB12182C))
                .border(1.dp, GlassClayTokens.GlassBorderStrong, cardShape)
                .padding(14.dp)
        ) {
            // Header
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            ) {
                Text(
                    text = if (pickingPlaylist) "Add to playlist" else track.title,
                    color = GlassClayTokens.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (pickingPlaylist) track.title else track.artistName,
                    color = GlassClayTokens.TextMuted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp)
                    .height(1.dp)
                    .background(Color(0x18FFFFFF))
            )

            if (!pickingPlaylist) {
                ContextActionRow(
                    label = "Play next",
                    icon = { AppIcons.QueueNext(color = accent, size = 18.dp) },
                    onClick = {
                        onPlayNext()
                        onDismiss()
                    }
                )
                ContextActionRow(
                    label = "Add to queue",
                    icon = { AppIcons.Plus(color = accent, size = 18.dp) },
                    onClick = {
                        onAddToQueue()
                        onDismiss()
                    }
                )
                ContextActionRow(
                    label = "Add to playlist",
                    icon = { AppIcons.PlaylistAdd(color = accent, size = 18.dp) },
                    onClick = { pickingPlaylist = true }
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp)
                ) {
                    item(key = "create_new") {
                        ContextActionRow(
                            label = "New playlist…",
                            icon = { AppIcons.Plus(color = accent, size = 18.dp) },
                            onClick = {
                                onDismiss()
                                onCreatePlaylistWithTrack()
                            }
                        )
                    }
                    items(playlists, key = { it.id }) { pl ->
                        ContextActionRow(
                            label = pl.name,
                            subtitle = "${pl.trackCount} ${if (pl.trackCount == 1) "track" else "tracks"}",
                            icon = { AppIcons.MusicNote(color = accent, size = 17.dp) },
                            onClick = {
                                onAddToPlaylist(pl)
                                onDismiss()
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ContextActionRow(
    label: String,
    icon: @Composable () -> Unit,
    onClick: () -> Unit,
    subtitle: String? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        icon()
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                color = GlassClayTokens.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    color = GlassClayTokens.TextMuted,
                    fontSize = 11.5.sp
                )
            }
        }
    }
}

/**
 * Glass + Clay modal dialog for creating a new Room playlist.
 */
@Composable
fun NewPlaylistDialog(
    onDismiss: () -> Unit,
    onCreate: (String) -> Unit
) {
    val accent = LocalArtworkPalette.current.accent
    val nameState = rememberTextFieldState()
    val focusRequester = remember { FocusRequester() }
    val currentText = nameState.text.toString()

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val cardShape = RoundedCornerShape(26.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth(0.86f)
                .clip(cardShape)
                .background(Color(0xF012182C))
                .border(1.dp, GlassClayTokens.GlassBorderStrong, cardShape)
                .padding(22.dp)
        ) {
            Text(
                text = "New Playlist",
                color = GlassClayTokens.TextPrimary,
                fontSize = 19.sp,
                fontWeight = FontWeight.ExtraBold
            )

            Spacer(Modifier.height(14.dp))

            val inputShape = RoundedCornerShape(15.dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(inputShape)
                    .background(Color(0x0FFFFFFF))
                    .border(
                        width = 1.dp,
                        color = if (currentText.isNotBlank()) accent.copy(alpha = 0.65f) else GlassClayTokens.GlassBorderStrong,
                        shape = inputShape
                    )
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (currentText.isEmpty()) {
                    Text(
                        text = "Midnight Drive...",
                        color = GlassClayTokens.TextMuted,
                        fontSize = 15.sp
                    )
                }
                BasicTextField(
                    state = nameState,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    inputTransformation = InputTransformation.maxLengthReject(40),
                    cursorBrush = SolidColor(accent),
                    textStyle = TextStyle(
                        color = GlassClayTokens.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    onKeyboardAction = {
                        val trimmed = nameState.text.toString().trim()
                        if (trimmed.isNotEmpty()) {
                            onCreate(trimmed)
                            onDismiss()
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                )
            }

            Spacer(Modifier.height(18.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ClayButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                    cornerRadius = 15.dp,
                    contentPadding = PaddingValues(vertical = 11.dp)
                ) {
                    Text(
                        text = "Cancel",
                        color = GlassClayTokens.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                ClayButton(
                    onClick = {
                        val trimmed = nameState.text.toString().trim()
                        if (trimmed.isNotEmpty()) {
                            onCreate(trimmed)
                            onDismiss()
                        }
                    },
                    enabled = currentText.isNotBlank(),
                    isAccent = true,
                    modifier = Modifier.weight(1f),
                    cornerRadius = 15.dp,
                    contentPadding = PaddingValues(vertical = 11.dp)
                ) {
                    Text(
                        text = "Create",
                        color = GlassClayTokens.TextOnAccent,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
