package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.minecraft.render.Schematic3DView
import com.example.minecraft.render.VoxelMeshData
import com.example.ui.components.HomeBuildingCharacterStage
import com.example.ui.theme.GmxDarkGreen
import com.example.ui.theme.LocalGmxColors
import com.example.viewmodel.MainUiState
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    uiState: MainUiState,
    onImportSchematicClick: () -> Unit,
    onStepLayer: (Int) -> Unit,
    onSetLayerByLayerMode: (Boolean) -> Unit,
    onToggleOverlay: () -> Unit,
    modifier: Modifier = Modifier
) {
    val extraColors = LocalGmxColors.current

    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // 1. Dark green top bar with white title text
        TopAppBar(
            title = {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = extraColors.topBarContent
                )
            },
            actions = {
                if (uiState.hasOverlayPermission && uiState.activeSchematic != null) {
                    IconButton(
                        onClick = onToggleOverlay,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("toggle_overlay_topbar_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PictureInPictureAlt,
                            contentDescription = stringResource(R.string.launch_overlay_desc),
                            tint = if (uiState.isOverlayRunning) {
                                Color(0xFF95D5B2)
                            } else {
                                extraColors.topBarContent
                            }
                        )
                    }
                }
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
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 2. Large, clear Import schematic button centered
            Button(
                onClick = onImportSchematicClick,
                enabled = !uiState.isImportingSchematic,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = GmxDarkGreen,
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .fillMaxWidth(0.86f)
                    .height(54.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("import_schematic_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.FileOpen,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.import_schematic),
                    style = MaterialTheme.typography.titleMedium
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Progress indicator while converting a schematic
            AnimatedVisibility(visible = uiState.isImportingSchematic) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = uiState.schematicProgressLabel.ifBlank {
                                stringResource(R.string.importing_schematic)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { uiState.schematicProgress.coerceIn(0.05f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                        )
                    }
                }
            }

            // 3. 3D Minecraft Schematic Viewer (occupies main flexible space)
            val schematic = uiState.activeSchematic
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                if (schematic == null) {
                    EmptySchematicViewerCard(
                        hasTexturePack = uiState.preferences.texturePackName != null,
                        homeAnimationEnabled = uiState.preferences.homeAnimationEnabled
                    )
                } else {
                    Interactive3DSchematicCard(
                        schematicName = schematic.fileName,
                        dimensionsText = "${schematic.width}×${schematic.height}×${schematic.length}",
                        meshData = uiState.mesh3DData,
                        isBuildingMesh = uiState.isRenderingLayer,
                        isLayerByLayerMode = uiState.isLayerByLayerMode,
                        showGrid = uiState.preferences.showBlockGrid,
                        blockSizeSettingPx = uiState.preferences.blockSizePx,
                        homeAnimationEnabled = uiState.preferences.homeAnimationEnabled,
                        onSetLayerByLayerMode = onSetLayerByLayerMode
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 4. Layer arrows with the layer number
            if (schematic != null) {
                val totalLayers = schematic.height.coerceAtLeast(1)
                val displayLayer = (uiState.currentLayer + 1).coerceIn(1, totalLayers)

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 2.dp,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        FilledTonalIconButton(
                            onClick = { onStepLayer(-1) },
                            enabled = uiState.currentLayer > 0 || !uiState.isLayerByLayerMode,
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ),
                            modifier = Modifier
                                .size(54.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("layer_down_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = stringResource(R.string.layer_down_desc),
                                modifier = Modifier.size(32.dp)
                            )
                        }

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        ) {
                            Text(
                                text = if (uiState.isLayerByLayerMode) {
                                    stringResource(R.string.layer_label_format, displayLayer, totalLayers)
                                } else {
                                    "Full 3D ($totalLayers layers)"
                                },
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontFamily = MaterialTheme.typography.labelMedium.fontFamily
                                ),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.testTag("layer_label")
                            )
                            Text(
                                text = if (uiState.isLayerByLayerMode) {
                                    "Y = ${uiState.currentLayer} · ${schematic.width}×${schematic.length}"
                                } else {
                                    "Drag to rotate · Pinch to zoom"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        FilledTonalIconButton(
                            onClick = { onStepLayer(1) },
                            enabled = uiState.currentLayer < totalLayers - 1 || !uiState.isLayerByLayerMode,
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ),
                            modifier = Modifier
                                .size(54.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("layer_up_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowUp,
                                contentDescription = stringResource(R.string.layer_up_desc),
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Layers,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Layer 0 / 0",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Interactive3DSchematicCard(
    schematicName: String,
    dimensionsText: String,
    meshData: VoxelMeshData?,
    isBuildingMesh: Boolean,
    isLayerByLayerMode: Boolean,
    showGrid: Boolean,
    blockSizeSettingPx: Int,
    homeAnimationEnabled: Boolean,
    onSetLayerByLayerMode: (Boolean) -> Unit
) {
    var zoomRatio by remember(schematicName) { mutableFloatStateOf(1f) }
    var hasCustomCamera by remember(schematicName) { mutableStateOf(false) }
    var resetSignal by remember { mutableIntStateOf(0) }

    val canvasBg = MaterialTheme.colorScheme.surface

    Card(
        modifier = Modifier
            .fillMaxSize()
            .testTag("layer_viewer_card"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f)
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // 3D viewport area
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                Schematic3DView(
                    meshData = meshData,
                    showGrid = showGrid,
                    backgroundColor = canvasBg,
                    blockSizeSettingPx = blockSizeSettingPx,
                    resetCameraSignal = resetSignal,
                    onCameraUpdated = { zoom, modified ->
                        zoomRatio = zoom
                        hasCustomCamera = modified
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("schematic_3d_surface")
                )

                if (isBuildingMesh) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                        tonalElevation = 4.dp,
                        modifier = Modifier.align(Alignment.Center)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = stringResource(R.string.rendering_layer),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }

                // Top HUD overlay inside 3D viewer: file badge + Layer/Full 3D toggle + zoom/reset
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth()
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.9f)
                    ) {
                        Text(
                            text = "$schematicName · $dimensionsText",
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .widthIn(max = 145.dp)
                                .padding(horizontal = 8.dp, vertical = 5.dp)
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        // Layer vs Full 3D mode switch
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.92f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                        ) {
                            Row(modifier = Modifier.padding(2.dp)) {
                                ModePillButton(
                                    label = stringResource(R.string.view_mode_layer),
                                    selected = isLayerByLayerMode,
                                    onClick = { onSetLayerByLayerMode(true) },
                                    modifier = Modifier.testTag("mode_layer_button")
                                )
                                ModePillButton(
                                    label = stringResource(R.string.view_mode_full_3d),
                                    selected = !isLayerByLayerMode,
                                    onClick = { onSetLayerByLayerMode(false) },
                                    modifier = Modifier.testTag("mode_full3d_button")
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.9f)
                        ) {
                            Text(
                                text = "${(zoomRatio * 100).roundToInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 5.dp)
                            )
                        }

                        if (hasCustomCamera) {
                            FilledTonalIconButton(
                                onClick = { resetSignal++ },
                                modifier = Modifier
                                    .size(36.dp)
                                    .testTag("reset_camera_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CenterFocusStrong,
                                    contentDescription = stringResource(R.string.reset_zoom_desc),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Compact GMX character builder stage at the bottom of the viewer card
            AnimatedVisibility(visible = homeAnimationEnabled) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("home_character_stage")
                ) {
                    HomeBuildingCharacterStage(enabled = homeAnimationEnabled)
                }
            }
        }
    }
}

@Composable
private fun ModePillButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (selected) GmxDarkGreen else Color.Transparent,
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun EmptySchematicViewerCard(
    hasTexturePack: Boolean,
    homeAnimationEnabled: Boolean
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f)
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_empty_schematic_1795824161391),
                contentDescription = "Layered voxel blueprint illustration",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(145.dp)
                    .clip(RoundedCornerShape(14.dp))
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = stringResource(R.string.empty_home_title),
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.empty_home_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            if (!hasTexturePack) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                ) {
                    Text(
                        text = stringResource(R.string.texture_pack_tip),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }
            AnimatedVisibility(visible = homeAnimationEnabled) {
                Column(modifier = Modifier.padding(top = 10.dp)) {
                    HomeBuildingCharacterStage(
                        enabled = homeAnimationEnabled,
                        modifier = Modifier.testTag("home_character_stage_empty")
                    )
                }
            }
        }
    }
}
