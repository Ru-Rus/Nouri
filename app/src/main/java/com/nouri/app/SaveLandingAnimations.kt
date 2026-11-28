package com.nouri.app

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * Pure Kotlin spec & resolver for all 7 PlateDiary 2.1 Save Landing Animations + Surprise Me.
 */
object LandingAnimationSpecs {

    data class Option(val id: String, val label: String, val subtitle: String)

    val concreteAnimations = listOf(
        LandingAnimation.CLASSIC_SNAP,
        LandingAnimation.LAZY_SUSAN,
        LandingAnimation.HOP_HOME,
        LandingAnimation.TABLECLOTH_PULL,
        LandingAnimation.SHEET_PEEL,
        LandingAnimation.PANCAKE_FLIP,
        LandingAnimation.CONFETTI_POP
    )

    val options = listOf(
        Option(LandingAnimation.CLASSIC_SNAP, "Classic Snap", "Clean pop onto the table"),
        Option(LandingAnimation.LAZY_SUSAN, "Lazy Susan", "Dishes orbit smoothly into place"),
        Option(LandingAnimation.HOP_HOME, "Hop Home", "Playful hops landing one by one"),
        Option(LandingAnimation.TABLECLOTH_PULL, "Tablecloth Pull", "Magician yank with a little wobble"),
        Option(LandingAnimation.SHEET_PEEL, "Sheet Peel", "Peels off like a sticker sheet"),
        Option(LandingAnimation.PANCAKE_FLIP, "Pancake Flip", "3D flip & bounce onto the plate"),
        Option(LandingAnimation.CONFETTI_POP, "Confetti Pop", "Bursts out with table confetti"),
        Option(LandingAnimation.SURPRISE_ME, "Surprise Me", "A fresh landing every snap")
    )

    fun labelFor(id: String): String =
        options.firstOrNull { it.id == id }?.label ?: "Classic Snap"

    fun resolveEffectiveAnimation(selected: String, randomIndex: Int = Random.nextInt(concreteAnimations.size)): String {
        if (selected == LandingAnimation.SURPRISE_ME) {
            return concreteAnimations[randomIndex.mod(concreteAnimations.size)]
        }
        return if (selected in concreteAnimations) selected else LandingAnimation.CLASSIC_SNAP
    }
}

/**
 * Full-screen tactile landing animation played right after tapping "Keep N saves".
 */
@Composable
fun SaveLandingOverlay(
    cutouts: List<DetectedCutout>,
    selectedAnimation: String,
    placeLabel: String?,
    onFinished: () -> Unit
) {
    val effective = remember(selectedAnimation) {
        LandingAnimationSpecs.resolveEffectiveAnimation(selectedAnimation)
    }
    val progress = remember { Animatable(0f) }

    LaunchedEffect(effective, cutouts.size) {
        val duration = when (effective) {
            LandingAnimation.CLASSIC_SNAP -> 520
            LandingAnimation.LAZY_SUSAN -> 950
            LandingAnimation.HOP_HOME -> 900
            LandingAnimation.TABLECLOTH_PULL -> 850
            LandingAnimation.SHEET_PEEL -> 880
            LandingAnimation.PANCAKE_FLIP -> 860
            LandingAnimation.CONFETTI_POP -> 950
            else -> 650
        }
        if (effective == LandingAnimation.CLASSIC_SNAP) {
            progress.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium))
        } else {
            progress.animateTo(1f, tween(durationMillis = duration, easing = FastOutSlowInEasing))
        }
        delay(240)
        onFinished()
    }

    val p = progress.value
    val cobalt = MaterialTheme.colorScheme.primary
    val warmPaper = MaterialTheme.colorScheme.background
    val clothColor = MaterialTheme.colorScheme.primaryContainer

    Surface(Modifier.fillMaxSize(), color = warmPaper.copy(alpha = 0.96f)) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val widthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
            val heightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)

            // Tablecloth Pull backdrop: linen yanks horizontally off-screen
            if (effective == LandingAnimation.TABLECLOTH_PULL) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .offset { IntOffset((p * widthPx * 1.15f).roundToInt(), 0) }
                        .background(clothColor)
                )
            }

            // Confetti Pop particles
            if (effective == LandingAnimation.CONFETTI_POP) {
                val confettiColors = listOf(cobalt, Color(0xFFFF6B6B), Color(0xFFFFB703), Color(0xFF2A9D8F), Color(0xFF9B5DE5))
                Canvas(Modifier.fillMaxSize()) {
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    for (i in 0 until 28) {
                        val angle = (i * 137.5) * PI / 180.0
                        val radius = (size.minDimension * 0.48f) * p * (0.55f + (i % 5) * 0.12f)
                        val x = cx + (cos(angle) * radius).toFloat()
                        val y = cy + (sin(angle) * radius).toFloat() + (p * p * 120f)
                        drawCircle(
                            color = confettiColors[i % confettiColors.size].copy(alpha = (1f - p * 0.65f).coerceIn(0f, 1f)),
                            radius = 7f + (i % 4) * 3f,
                            center = Offset(x, y)
                        )
                    }
                }
            }

            cutouts.forEachIndexed { idx, cutout ->
                val count = cutouts.size.coerceAtLeast(1)
                val itemDelay = (idx.toFloat() / count) * 0.35f
                val t = ((p - itemDelay) / (1f - itemDelay)).coerceIn(0f, 1f)

                val targetX = cutout.box.centerX.coerceIn(0.18f, 0.82f) * widthPx
                val targetY = cutout.box.centerY.coerceIn(0.22f, 0.74f) * heightPx

                var drawX = targetX
                var drawY = targetY
                var scale = 1f
                var rotZ = 0f
                var rotX = 0f
                var alpha = t.coerceIn(0f, 1f)

                when (effective) {
                    LandingAnimation.CLASSIC_SNAP -> {
                        scale = 0.65f + 0.35f * t
                    }
                    LandingAnimation.LAZY_SUSAN -> {
                        val orbitAngle = (1f - t) * 180f * (PI / 180.0)
                        val dx = targetX - widthPx * 0.5f
                        val dy = targetY - heightPx * 0.5f
                        drawX = widthPx * 0.5f + (dx * cos(orbitAngle) - dy * sin(orbitAngle)).toFloat()
                        drawY = heightPx * 0.5f + (dx * sin(orbitAngle) + dy * cos(orbitAngle)).toFloat()
                        rotZ = (1f - t) * 180f
                    }
                    LandingAnimation.HOP_HOME -> {
                        val arcHeight = sin(t * PI).toFloat() * 190f
                        drawX = targetX - (1f - t) * 140f
                        drawY = targetY - arcHeight + (1f - t) * 260f
                        scale = 0.7f + 0.3f * t
                    }
                    LandingAnimation.TABLECLOTH_PULL -> {
                        alpha = 1f
                        rotZ = sin(p * PI * 5f + idx).toFloat() * (1f - p) * 14f
                        scale = 1f + sin(p * PI).toFloat() * 0.06f
                    }
                    LandingAnimation.SHEET_PEEL -> {
                        drawX = targetX - (1f - t) * 180f
                        drawY = targetY - (1f - t) * 140f
                        rotZ = -(1f - t) * 28f
                        scale = 0.55f + 0.45f * t
                    }
                    LandingAnimation.PANCAKE_FLIP -> {
                        rotX = (1f - t) * 360f
                        drawY = targetY - sin(t * PI).toFloat() * 210f
                        scale = 0.8f + 0.2f * t
                    }
                    LandingAnimation.CONFETTI_POP -> {
                        drawX = widthPx * 0.5f + (targetX - widthPx * 0.5f) * t
                        drawY = heightPx * 0.5f + (targetY - heightPx * 0.5f) * t
                        scale = 0.2f + 0.8f * t
                        rotZ = (1f - t) * (if (idx % 2 == 0) 24f else -24f)
                    }
                }

                val stickerDp = 128.dp
                Image(
                    bitmap = cutout.thumbnail.asImageBitmap(),
                    contentDescription = cutout.name.ifBlank { "Saved dish" },
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                (drawX - 64.dp.toPx()).roundToInt(),
                                (drawY - 64.dp.toPx()).roundToInt()
                            )
                        }
                        .size(stickerDp)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            rotationZ = rotZ
                            rotationX = rotX
                            this.alpha = alpha
                            cameraDistance = 12f * density
                        }
                )
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 52.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Kept ${cutouts.size} ${if (cutouts.size == 1) "save" else "saves"}",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = cobalt
                )
                Text(
                    text = listOfNotNull(
                        placeLabel?.takeIf { it.isNotBlank() },
                        LandingAnimationSpecs.labelFor(effective)
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFF475569)
                )
            }
        }
    }
}
