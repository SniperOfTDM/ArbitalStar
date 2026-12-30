// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.permission

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.ActivityCompat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.sniperoftdm.arbitalstar.ui.common.AmbientGradientBackground
import com.sniperoftdm.arbitalstar.ui.common.AppIcons
import com.sniperoftdm.arbitalstar.ui.common.ClayButton
import com.sniperoftdm.arbitalstar.ui.common.GlassCard
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import com.sniperoftdm.arbitalstar.ui.theme.LocalArtworkPalette

/**
 * Gates full MediaStore library access behind READ_MEDIA_AUDIO (API 33+) or
 * READ_EXTERNAL_STORAGE (API <= 32), while gracefully supporting:
 * - Returning from System App Settings without restarting the app
 * - Android 14+ partial / selected music files mode via the system document picker
 */
@Composable
fun AudioPermissionGate(
    onPermissionGranted: () -> Unit,
    onContinueLimited: () -> Unit = onPermissionGranted,
    onPickSelectedAudioUris: (List<Uri>) -> Unit = {},
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val permission = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
    }

    fun checkGranted(): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    val prefs = remember(context) {
        context.applicationContext.getSharedPreferences("arbital_permission_gate", Context.MODE_PRIVATE)
    }
    val hostActivity = remember(context) { context.findActivity() }
    fun checkPermanentlyDenied(): Boolean {
        if (checkGranted()) return false
        val askedBefore = prefs.getBoolean("asked_$permission", false)
        if (!askedBefore) return false
        val activity = hostActivity ?: return true
        return !ActivityCompat.shouldShowRequestPermissionRationale(activity, permission)
    }

    var isGranted by remember { mutableStateOf(checkGranted()) }
    var allowLimitedMode by remember { mutableStateOf(false) }
    var deniedOnce by remember { mutableStateOf(prefs.getBoolean("asked_$permission", false) && !isGranted) }
    var permanentlyDenied by remember { mutableStateOf(checkPermanentlyDenied()) }

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        prefs.edit().putBoolean("asked_$permission", true).apply()
        isGranted = granted
        if (!granted) {
            deniedOnce = true
            permanentlyDenied = checkPermanentlyDenied()
        } else {
            permanentlyDenied = false
        }
    }

    val audioPicker = rememberLauncherForActivityResult(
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
            allowLimitedMode = true
            onPickSelectedAudioUris(uris)
        }
    }

    // Re-check immediately when returning from system App Settings (zero restart needed)
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val nowGranted = checkGranted()
                if (nowGranted != isGranted) {
                    isGranted = nowGranted
                }
                permanentlyDenied = checkPermanentlyDenied()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(isGranted, allowLimitedMode) {
        if (isGranted) {
            onPermissionGranted()
        } else if (allowLimitedMode) {
            onContinueLimited()
        }
    }

    if (isGranted || allowLimitedMode) {
        content()
    } else {
        val openSettingsAction: () -> Unit = {
            val intent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.packageName, null)
            )
            runCatching { context.startActivity(intent) }
        }
        PermissionRequestScreen(
            showSettingsFallback = deniedOnce || permanentlyDenied,
            permanentlyDenied = permanentlyDenied,
            onRequestPermission = {
                if (permanentlyDenied) {
                    openSettingsAction()
                } else {
                    launcher.launch(permission)
                }
            },
            onPickSelectedFiles = { audioPicker.launch(arrayOf("audio/*")) },
            onOpenSettings = openSettingsAction
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
private fun PermissionRequestScreen(
    showSettingsFallback: Boolean,
    permanentlyDenied: Boolean,
    onRequestPermission: () -> Unit,
    onPickSelectedFiles: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val accent = LocalArtworkPalette.current.accent

    Box(modifier = Modifier.fillMaxSize()) {
        AmbientGradientBackground()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 28.dp,
                contentPadding = PaddingValues(26.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    val iconShape = RoundedCornerShape(24.dp)
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(iconShape)
                            .background(
                                Brush.linearGradient(
                                    listOf(GlassClayTokens.ClayFocusedTop, GlassClayTokens.ClayFocusedBottom)
                                )
                            )
                            .border(1.dp, accent.copy(alpha = 0.45f), iconShape),
                        contentAlignment = Alignment.Center
                    ) {
                        AppIcons.MusicNote(color = accent, size = 34.dp)
                    }

                    Text(
                        text = "Allow Audio Access",
                        color = GlassClayTokens.TextPrimary,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )

                    Text(
                        text = "ArbitalStar needs permission to read your local music library for lossless playback, 5-band EQ, and 8D HRTF spatial audio.",
                        color = GlassClayTokens.TextSecondary,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        textAlign = TextAlign.Center
                    )

                    Spacer(Modifier.height(6.dp))

                    ClayButton(
                        onClick = onRequestPermission,
                        isAccent = true,
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(vertical = 14.dp)
                    ) {
                        Text(
                            text = if (permanentlyDenied) "Open App Settings" else "Grant Audio Access",
                            color = GlassClayTokens.TextOnAccent,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    ClayButton(
                        onClick = onPickSelectedFiles,
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(vertical = 12.dp)
                    ) {
                        Text(
                            text = "Select Specific Audio Files",
                            color = GlassClayTokens.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    if (showSettingsFallback && !permanentlyDenied) {
                        ClayButton(
                            onClick = onOpenSettings,
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(vertical = 12.dp)
                        ) {
                            Text(
                                text = "Open App Settings",
                                color = GlassClayTokens.TextSecondary,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}
