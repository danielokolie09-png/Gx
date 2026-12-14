package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.BlackBg
import com.example.ui.theme.DarkGreenBg
import com.example.ui.theme.GmxDarkGreen
import com.example.ui.theme.GridBg
import com.example.ui.theme.GridLineMajor
import com.example.ui.theme.LocalGmxColors
import com.example.ui.theme.WhiteBg
import com.example.viewmodel.MainUiState
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    uiState: MainUiState,
    onImportTexturePackClick: () -> Unit,
    onOverlayToggleChanged: (Boolean) -> Unit,
    onToggleOverlayNow: () -> Unit,
    onHomeAnimationChanged: (Boolean) -> Unit,
    onOverlayAnimationChanged: (Boolean) -> Unit,
    onThemeSelected: (AppThemeMode) -> Unit,
    onBlockSizeChanged: (Int) -> Unit,
    onShowGridChanged: (Boolean) -> Unit,
    onClearCacheClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val extraColors = LocalGmxColors.current
    val prefs = uiState.preferences

    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        TopAppBar(
            title = {
                Text(
                    text = stringResource(R.string.settings_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = extraColors.topBarContent
                )
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = extraColors.topBarContainer,
                titleContentColor = extraColors.topBarContent
            )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. Texture Pack
            SettingsSectionCard(
                icon = Icons.Rounded.FolderZip,
                title = stringResource(R.string.section_textures)
            ) {
                Text(
                    text = if (prefs.texturePackName != null) {
                        "${prefs.texturePackName} (${prefs.texturePackCount} textures)"
                    } else {
                        stringResource(R.string.texture_pack_none)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(12.dp))

                AnimatedVisibility(visible = uiState.isImportingTextures) {
                    Column(modifier = Modifier.padding(bottom = 12.dp)) {
                        Text(
                            text = uiState.textureProgressLabel.ifBlank {
                                stringResource(R.string.importing_textures)
                            },
                            style = MaterialTheme.typography.bodySmall
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { uiState.textureProgress.coerceIn(0.05f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                        )
                    }
                }

                Button(
                    onClick = onImportTexturePackClick,
                    enabled = !uiState.isImportingTextures,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = GmxDarkGreen,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("import_texture_pack_button")
                ) {
                    Text(
                        text = if (prefs.texturePackName != null) {
                            stringResource(R.string.texture_pack_swap_btn)
                        } else {
                            stringResource(R.string.texture_pack_import_btn)
                        }
                    )
                }
            }

            // 2. Display over other apps
            SettingsSectionCard(
                icon = Icons.Rounded.PictureInPictureAlt,
                title = stringResource(R.string.section_overlay)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = stringResource(R.string.overlay_title),
                            style = MaterialTheme.typography.titleSmall
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = stringResource(R.string.overlay_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = prefs.overlayEnabled && uiState.hasOverlayPermission,
                        onCheckedChange = onOverlayToggleChanged,
                        modifier = Modifier.testTag("overlay_permission_switch")
                    )
                }

                if (uiState.hasOverlayPermission) {
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = onToggleOverlayNow,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("overlay_launch_button")
                    ) {
                        Text(
                            text = if (uiState.isOverlayRunning) {
                                stringResource(R.string.overlay_stop_now)
                            } else {
                                stringResource(R.string.overlay_launch_now)
                            }
                        )
                    }
                }
            }

            // 3. Character Animations
            SettingsSectionCard(
                icon = Icons.Rounded.Animation,
                title = stringResource(R.string.section_animations)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = stringResource(R.string.home_anim_title),
                            style = MaterialTheme.typography.titleSmall
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = stringResource(R.string.home_anim_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = prefs.homeAnimationEnabled,
                        onCheckedChange = onHomeAnimationChanged,
                        modifier = Modifier.testTag("home_animation_switch")
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = stringResource(R.string.overlay_anim_title),
                            style = MaterialTheme.typography.titleSmall
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = stringResource(R.string.overlay_anim_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = prefs.overlayAnimationEnabled,
                        onCheckedChange = onOverlayAnimationChanged,
                        modifier = Modifier.testTag("overlay_animation_switch")
                    )
                }
            }

            // 4. App Theme (White, Black, Grid, Dark green)
            SettingsSectionCard(
                icon = Icons.Rounded.Palette,
                title = stringResource(R.string.section_appearance)
            ) {
                Text(
                    text = stringResource(R.string.app_theme_label),
                    style = MaterialTheme.typography.titleSmall
                )
                Spacer(modifier = Modifier.height(10.dp))

                val modes = AppThemeMode.entries
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ThemeChoiceChip(
                            mode = modes[0],
                            selected = prefs.themeMode == modes[0],
                            onClick = { onThemeSelected(modes[0]) },
                            modifier = Modifier.weight(1f)
                        )
                        ThemeChoiceChip(
                            mode = modes[1],
                            selected = prefs.themeMode == modes[1],
                            onClick = { onThemeSelected(modes[1]) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ThemeChoiceChip(
                            mode = modes[2],
                            selected = prefs.themeMode == modes[2],
                            onClick = { onThemeSelected(modes[2]) },
                            modifier = Modifier.weight(1f)
                        )
                        ThemeChoiceChip(
                            mode = modes[3],
                            selected = prefs.themeMode == modes[3],
                            onClick = { onThemeSelected(modes[3]) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // 4. Layer image size / zoom + Block grid
            SettingsSectionCard(
                icon = Icons.Rounded.ZoomIn,
                title = stringResource(R.string.section_rendering)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.block_size_label),
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = "${prefs.blockSizePx} px/block",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                Slider(
                    value = prefs.blockSizePx.toFloat(),
                    onValueChange = { onBlockSizeChanged(it.roundToInt()) },
                    valueRange = 8f..32f,
                    steps = 5,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("block_size_slider")
                )

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f).padding(end = 12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GridOn,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = stringResource(R.string.block_grid_label),
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = stringResource(R.string.block_grid_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Switch(
                        checked = prefs.showBlockGrid,
                        onCheckedChange = onShowGridChanged,
                        modifier = Modifier.testTag("block_grid_switch")
                    )
                }
            }

            // 5. Clear cache
            SettingsSectionCard(
                icon = Icons.Rounded.CleaningServices,
                title = stringResource(R.string.section_storage)
            ) {
                Text(
                    text = stringResource(R.string.clear_cache_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onClearCacheClick,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("clear_cache_button")
                ) {
                    Text(
                        text = "${stringResource(R.string.clear_cache_btn)} (${formatBytes(uiState.cacheSizeBytes)})"
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun SettingsSectionCard(
    icon: ImageVector,
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f)
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun ThemeChoiceChip(
    mode: AppThemeMode,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val swatchColor = when (mode) {
        AppThemeMode.WHITE -> WhiteBg
        AppThemeMode.BLACK -> BlackBg
        AppThemeMode.GRID -> GridBg
        AppThemeMode.DARK_GREEN -> DarkGreenBg
    }

    Surface(
        modifier = modifier
            .height(52.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag("theme_option_${mode.key}"),
        shape = RoundedCornerShape(12.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
        },
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
            }
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(swatchColor)
                    .then(
                        if (mode == AppThemeMode.GRID) {
                            Modifier.drawBehind {
                                drawLine(GridLineMajor, Offset(size.width / 2f, 0f), Offset(size.width / 2f, size.height), 1.5f)
                                drawLine(GridLineMajor, Offset(0f, size.height / 2f), Offset(size.width, size.height / 2f), 1.5f)
                            }
                        } else {
                            Modifier
                        }
                    )
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = mode.label,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Selected",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format("%.1f KB", kb)
    val mb = kb / 1024.0
    return String.format("%.1f MB", mb)
}
