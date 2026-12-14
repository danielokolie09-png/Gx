package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.PI
import kotlin.math.sin

object GmxCharacterPalette {
    val SkinGreen = Color(0xFF3E9C5C)
    val SkinHighlight = Color(0xFF52B788)
    val HairDarkGreen = Color(0xFF143A22)
    val ShirtDarkGreen = Color(0xFF1B4D2E)
    val PantsForest = Color(0xFF163D25)
    val Outline = Color(0xFF0A2013)
    val EyeWhite = Color(0xFFF6FBF8)
    val EyePupil = Color(0xFF0D1E14)
    val LogoMint = Color(0xFFD8F3DC)
    val BlockGrassTop = Color(0xFF5DBE52)
    val BlockDirt = Color(0xFF8B5A3C)
    val BlockDirtShade = Color(0xFF6B4229)
}

/**
 * Compact 5-second repeating building animation for the Home screen:
 * 1. GMX character walks into the scene carrying a Minecraft block.
 * 2. Places the block on the ground.
 * 3. Steps back and looks at the block (with an occasional blink).
 * Pauses automatically when lifecycle is not STARTED/RESUMED or when disabled.
 */
@Composable
fun HomeBuildingCharacterStage(
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    if (!enabled) return

    val lifecycleOwner = LocalLifecycleOwner.current
    var isLifecycleActive by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, _ ->
            isLifecycleActive = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (!isLifecycleActive) return

    val transition = rememberInfiniteTransition(label = "gmx_home_builder")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 5000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "home_build_phase"
    )

    val textMeasurer = rememberTextMeasurer()

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(64.dp)
    ) {
        val w = size.width
        val h = size.height
        val groundY = h - 6.dp.toPx()
        val unit = (h * 0.085f).coerceIn(2.5f, 5.5f)

        // Subtle voxel ground baseline
        drawLine(
            color = GmxCharacterPalette.SkinHighlight.copy(alpha = 0.45f),
            start = Offset(12.dp.toPx(), groundY),
            end = Offset(w - 12.dp.toPx(), groundY),
            strokeWidth = 2f
        )

        val startX = w * 0.14f
        val buildSpotX = w * 0.62f
        val stepBackX = w * 0.44f
        val blockTargetX = buildSpotX + unit * 3.5f

        var charX: Float
        var legSwing = 0f
        var armCarry = 0f
        var facingRight = true
        var lookOffsetX = 1f
        var blockPlaced = false
        var blockAlpha = 1f
        var blockPos = Offset.Zero
        var isBlinking = false
        var charAlpha = 1f

        when {
            // Phase 1: Walk into scene carrying block (0.00 -> 0.34)
            phase < 0.34f -> {
                val t = phase / 0.34f
                charX = startX + (buildSpotX - startX) * t
                legSwing = sin(t * PI * 6).toFloat() * 24f
                armCarry = 1f
                facingRight = true
                lookOffsetX = 0.8f
                charAlpha = (t * 4f).coerceIn(0f, 1f)
                blockPos = Offset(charX + unit * 2.4f, groundY - unit * 6.5f)
            }
            // Phase 2: Place the block (0.34 -> 0.50)
            phase < 0.50f -> {
                val t = (phase - 0.34f) / 0.16f
                charX = buildSpotX
                armCarry = 1f - t * 0.5f
                facingRight = true
                lookOffsetX = 1.1f
                val startB = Offset(charX + unit * 2.4f, groundY - unit * 6.5f)
                val endB = Offset(blockTargetX, groundY - unit * 3.2f)
                blockPos = Offset(
                    startB.x + (endB.x - startB.x) * t,
                    startB.y + (endB.y - startB.y) * t
                )
                blockPlaced = t > 0.85f
            }
            // Phase 3: Step back and look at placed block (0.50 -> 0.84)
            phase < 0.84f -> {
                val t = (phase - 0.50f) / 0.34f
                val moveT = (t / 0.45f).coerceIn(0f, 1f)
                charX = buildSpotX + (stepBackX - buildSpotX) * moveT
                legSwing = if (moveT < 1f) sin(moveT * PI * 3).toFloat() * 18f else 0f
                armCarry = 0f
                facingRight = true // keeps looking toward the placed block!
                lookOffsetX = 1.3f
                blockPlaced = true
                blockPos = Offset(blockTargetX, groundY - unit * 3.2f)
                isBlinking = t in 0.65f..0.73f
            }
            // Phase 4: Fade/reset smoothly before next 5s loop (0.84 -> 1.00)
            else -> {
                val t = (phase - 0.84f) / 0.16f
                charX = stepBackX
                armCarry = 0f
                blockPlaced = true
                blockPos = Offset(blockTargetX, groundY - unit * 3.2f)
                blockAlpha = (1f - t).coerceIn(0f, 1f)
                charAlpha = (1f - t).coerceIn(0f, 1f)
                lookOffsetX = 1.2f
            }
        }

        // Draw Minecraft block (either carried or placed on ground)
        drawMiniMinecraftBlock(
            topLeft = blockPos,
            blockSize = unit * 3.2f,
            alpha = blockAlpha * charAlpha
        )

        // Draw GMX blocky character
        drawGmxCharacter(
            centerX = charX,
            groundY = groundY,
            unit = unit,
            legSwingDeg = legSwing,
            armRaiseFraction = armCarry,
            lookOffsetX = lookOffsetX,
            isBlinking = isBlinking,
            alpha = charAlpha,
            textMeasurer = textMeasurer
        )
    }
}

private fun DrawScope.drawMiniMinecraftBlock(
    topLeft: Offset,
    blockSize: Float,
    alpha: Float
) {
    if (alpha <= 0.02f) return
    // Dirt base
    drawRect(
        color = GmxCharacterPalette.BlockDirt.copy(alpha = alpha),
        topLeft = topLeft,
        size = Size(blockSize, blockSize)
    )
    // Grass top cap
    drawRect(
        color = GmxCharacterPalette.BlockGrassTop.copy(alpha = alpha),
        topLeft = topLeft,
        size = Size(blockSize, blockSize * 0.34f)
    )
    // Pixel highlight notch
    drawRect(
        color = GmxCharacterPalette.BlockDirtShade.copy(alpha = alpha),
        topLeft = Offset(topLeft.x + blockSize * 0.55f, topLeft.y + blockSize * 0.52f),
        size = Size(blockSize * 0.25f, blockSize * 0.25f)
    )
    // Crisp block border
    drawRect(
        color = GmxCharacterPalette.Outline.copy(alpha = alpha),
        topLeft = topLeft,
        size = Size(blockSize, blockSize),
        style = Stroke(width = 1.5f)
    )
}

private fun DrawScope.drawGmxCharacter(
    centerX: Float,
    groundY: Float,
    unit: Float,
    legSwingDeg: Float,
    armRaiseFraction: Float,
    lookOffsetX: Float,
    isBlinking: Boolean,
    alpha: Float,
    textMeasurer: TextMeasurer
) {
    if (alpha <= 0.02f) return
    val legW = unit * 1.4f
    val legH = unit * 3.1f
    val bodyW = unit * 3.4f
    val bodyH = unit * 3.6f
    val headSize = unit * 3.4f
    val armW = unit * 1.2f
    val armH = unit * 3.2f

    val hipY = groundY - legH
    val shoulderY = hipY - bodyH
    val headTopY = shoulderY - headSize

    // Back leg
    rotate(degrees = -legSwingDeg, pivot = Offset(centerX, hipY)) {
        drawRect(
            color = GmxCharacterPalette.PantsForest.copy(alpha = alpha),
            topLeft = Offset(centerX - legW * 0.9f, hipY),
            size = Size(legW, legH)
        )
        drawRect(
            color = GmxCharacterPalette.Outline.copy(alpha = alpha),
            topLeft = Offset(centerX - legW * 0.9f, hipY),
            size = Size(legW, legH),
            style = Stroke(width = 1.2f)
        )
    }

    // Front leg
    rotate(degrees = legSwingDeg, pivot = Offset(centerX, hipY)) {
        drawRect(
            color = GmxCharacterPalette.SkinGreen.copy(alpha = alpha),
            topLeft = Offset(centerX - legW * 0.1f, hipY),
            size = Size(legW, legH)
        )
        drawRect(
            color = GmxCharacterPalette.Outline.copy(alpha = alpha),
            topLeft = Offset(centerX - legW * 0.1f, hipY),
            size = Size(legW, legH),
            style = Stroke(width = 1.2f)
        )
    }

    // Torso (dark green with GMX logo on chest)
    val torsoLeft = centerX - bodyW * 0.5f
    drawRoundRect(
        color = GmxCharacterPalette.ShirtDarkGreen.copy(alpha = alpha),
        topLeft = Offset(torsoLeft, shoulderY),
        size = Size(bodyW, bodyH),
        cornerRadius = CornerRadius(1.5f, 1.5f)
    )
    drawRect(
        color = GmxCharacterPalette.Outline.copy(alpha = alpha),
        topLeft = Offset(torsoLeft, shoulderY),
        size = Size(bodyW, bodyH),
        style = Stroke(width = 1.3f)
    )

    // GMX chest emblem
    val logoLayout = textMeasurer.measure(
        text = "GMX",
        style = TextStyle(
            fontSize = (unit * 1.35f).toSp().let { if (it.value < 5f) 5.sp else it },
            fontWeight = FontWeight.ExtraBold,
            color = GmxCharacterPalette.LogoMint.copy(alpha = alpha)
        )
    )
    drawText(
        textLayoutResult = logoLayout,
        topLeft = Offset(
            centerX - logoLayout.size.width * 0.5f,
            shoulderY + (bodyH - logoLayout.size.height) * 0.5f
        )
    )

    // Blocky Head
    val headLeft = centerX - headSize * 0.5f
    drawRect(
        color = GmxCharacterPalette.SkinGreen.copy(alpha = alpha),
        topLeft = Offset(headLeft, headTopY),
        size = Size(headSize, headSize)
    )
    // Hair / cap band
    drawRect(
        color = GmxCharacterPalette.HairDarkGreen.copy(alpha = alpha),
        topLeft = Offset(headLeft, headTopY),
        size = Size(headSize, headSize * 0.28f)
    )
    drawRect(
        color = GmxCharacterPalette.Outline.copy(alpha = alpha),
        topLeft = Offset(headLeft, headTopY),
        size = Size(headSize, headSize),
        style = Stroke(width = 1.3f)
    )

    // Eyes
    val eyeY = headTopY + headSize * 0.46f
    val eyeW = unit * 0.72f
    val eyeH = if (isBlinking) unit * 0.16f else unit * 0.65f
    val leftEyeX = centerX - headSize * 0.28f + lookOffsetX * unit * 0.16f
    val rightEyeX = centerX + headSize * 0.08f + lookOffsetX * unit * 0.16f

    if (isBlinking) {
        drawRect(
            color = GmxCharacterPalette.Outline.copy(alpha = alpha),
            topLeft = Offset(leftEyeX, eyeY + unit * 0.25f),
            size = Size(eyeW, eyeH)
        )
        drawRect(
            color = GmxCharacterPalette.Outline.copy(alpha = alpha),
            topLeft = Offset(rightEyeX, eyeY + unit * 0.25f),
            size = Size(eyeW, eyeH)
        )
    } else {
        drawRect(
            color = GmxCharacterPalette.EyeWhite.copy(alpha = alpha),
            topLeft = Offset(leftEyeX, eyeY),
            size = Size(eyeW, eyeH)
        )
        drawRect(
            color = GmxCharacterPalette.EyeWhite.copy(alpha = alpha),
            topLeft = Offset(rightEyeX, eyeY),
            size = Size(eyeW, eyeH)
        )
        val pupilW = eyeW * 0.55f
        val pupilShift = if (lookOffsetX >= 0f) eyeW - pupilW else 0f
        drawRect(
            color = GmxCharacterPalette.EyePupil.copy(alpha = alpha),
            topLeft = Offset(leftEyeX + pupilShift, eyeY),
            size = Size(pupilW, eyeH)
        )
        drawRect(
            color = GmxCharacterPalette.EyePupil.copy(alpha = alpha),
            topLeft = Offset(rightEyeX + pupilShift, eyeY),
            size = Size(pupilW, eyeH)
        )
    }

    // Carrying / resting arm
    val armAngle = -armRaiseFraction * 65f + (if (armRaiseFraction == 0f) legSwingDeg * 0.4f else 0f)
    rotate(degrees = armAngle, pivot = Offset(centerX, shoulderY + unit * 0.5f)) {
        drawRect(
            color = GmxCharacterPalette.SkinHighlight.copy(alpha = alpha),
            topLeft = Offset(centerX - armW * 0.25f, shoulderY + unit * 0.2f),
            size = Size(armW, armH)
        )
        drawRect(
            color = GmxCharacterPalette.Outline.copy(alpha = alpha),
            topLeft = Offset(centerX - armW * 0.25f, shoulderY + unit * 0.2f),
            size = Size(armW, armH),
            style = Stroke(width = 1.2f)
        )
    }
}
