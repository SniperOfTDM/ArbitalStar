// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.library.components

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.sniperoftdm.arbitalstar.app.ArtworkLoader
import com.sniperoftdm.arbitalstar.library.model.Track
import com.sniperoftdm.arbitalstar.ui.common.ClayButton
import com.sniperoftdm.arbitalstar.ui.common.GlassCard
import com.sniperoftdm.arbitalstar.ui.common.segmentedRowShape
import com.sniperoftdm.arbitalstar.ui.library.LibrarySongRow
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import com.sniperoftdm.arbitalstar.ui.theme.adaptiveOnAccentColor
import com.sniperoftdm.arbitalstar.ui.viewmodel.LibrarySortChip

@Composable
internal fun SongsTabPane(
    tracks: List<Track>,
    isSearching: Boolean,
    selectedSort: LibrarySortChip,
    currentTrackId: Long?,
    isPlaying: Boolean,
    artworkLoader: ArtworkLoader,
    bottomPadding: Dp,
    onSelectSort: (LibrarySortChip) -> Unit,
    onPlaySong: (List<Track>, Int) -> Unit,
    onMoreTrack: (Track) -> Unit,
    onRescan: () -> Unit,
    onPickSelectedFiles: (List<Uri>) -> Unit
) {
    val context = LocalContext.current
    val hasFullAudioPermission = remember(tracks.size) {
        val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        ContextCompat.checkSelfPermission(context, perm) ==
            PackageManager.PERMISSION_GRANTED
    }
    val pickFilesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            uris.forEach { uri ->
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
            }
            onPickSelectedFiles(uris)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        if (!isSearching && !hasFullAudioPermission) {
            item(key = "partial_access_banner") {
                GlassCard(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    cornerRadius = 18.dp,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Partial / Selected Music Access",
                            color = GlassClayTokens.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Only files you pick can be played until full audio access is granted in App Settings.",
                            color = GlassClayTokens.TextSecondary,
                            fontSize = 12.sp,
                            lineHeight = 16.sp
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ClayButton(
                                onClick = { pickFilesLauncher.launch(arrayOf("audio/*")) },
                                isAccent = true,
                                cornerRadius = 999.dp,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = "Pick Audio Files",
                                    color = adaptiveOnAccentColor(),
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            ClayButton(
                                onClick = {
                                    val intent = Intent(
                                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.fromParts("package", context.packageName, null)
                                    )
                                    context.startActivity(intent)
                                },
                                cornerRadius = 999.dp,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = "App Settings",
                                    color = GlassClayTokens.TextPrimary,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
        }
        if (!isSearching) {
            item(key = "sort_chips") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp, bottom = 11.dp),
                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    val onAccentInk = adaptiveOnAccentColor()
                    LibrarySortChip.entries.forEach { chip ->
                        val active = chip == selectedSort
                        ClayButton(
                            onClick = { onSelectSort(chip) },
                            isAccent = active,
                            cornerRadius = if (active) 13.dp else 999.dp,
                            contentPadding = PaddingValues(horizontal = 15.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = chip.label,
                                color = if (active) onAccentInk else GlassClayTokens.TextSecondary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        if (tracks.isEmpty()) {
            item(key = "empty_songs") {
                LibraryEmptyState(
                    title = when {
                        isSearching -> "No matching songs"
                        !hasFullAudioPermission -> "Ready for selected audio files"
                        else -> "No audio files found"
                    },
                    subtitle = when {
                        isSearching -> "Try a different search term"
                        !hasFullAudioPermission -> "Tap Pick Audio Files to queue songs directly, or grant full audio access in App Settings."
                        else -> "Add music files to your device storage and tap Rescan, or pick individual files."
                    },
                    actionLabel = when {
                        isSearching -> null
                        !hasFullAudioPermission -> "Pick Audio Files"
                        else -> "Rescan Library"
                    },
                    onAction = when {
                        isSearching -> null
                        !hasFullAudioPermission -> { { pickFilesLauncher.launch(arrayOf("audio/*")) } }
                        else -> onRescan
                    }
                )
            }
        } else {
            itemsIndexed(
                items = tracks,
                key = { _, track -> track.id }
            ) { index, track ->
                LibrarySongRow(
                    track = track,
                    isCurrent = track.id == currentTrackId,
                    isPlaying = isPlaying,
                    artworkLoader = artworkLoader,
                    onClick = { onPlaySong(tracks, index) },
                    onMoreClick = { onMoreTrack(track) },
                    shape = segmentedRowShape(index, tracks.size)
                )
            }
        }
    }
}
