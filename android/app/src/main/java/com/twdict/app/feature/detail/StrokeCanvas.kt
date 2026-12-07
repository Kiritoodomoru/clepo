package com.twdict.app.feature.detail

import android.graphics.Matrix
import android.graphics.PathMeasure
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.dp
import androidx.core.graphics.PathParser
import com.twdict.app.core.db.HanziCharData
import kotlinx.coroutines.delay

/**
 * Lightweight native Jetpack Compose Canvas renderer for parsimonhi/animCJK
 * Taiwan Traditional stroke order (`graphicsZhHant.txt`, 1024x1024 coordinate space).
 *
 * Uses AndroidX PathParser + PathMeasure with zero third-party SVG or WebView dependencies.
 */
@Composable
fun StrokeCanvas(
    charData: HanziCharData,
    modifier: Modifier = Modifier,
) {
    val totalStrokes = charData.strokes.size
    var currentStrokeIndex by remember(charData.char) { mutableIntStateOf(0) }
    var isPlaying by remember(charData.char) { mutableStateOf(true) }
    val strokeProgress = remember(charData.char) { Animatable(0f) }

    // Pre-parse SVG paths & median paths once per character
    val parsedStrokes = remember(charData.char) {
        charData.strokes.map { pathData ->
            runCatching { PathParser.createPathFromPathData(pathData) }.getOrNull() ?: android.graphics.Path()
        }
    }

    val parsedMedians = remember(charData.char) {
        charData.medians.map { pts ->
            android.graphics.Path().apply {
                pts.forEachIndexed { idx, (x, y) ->
                    if (idx == 0) moveTo(x, y) else lineTo(x, y)
                }
            }
        }
    }

    LaunchedEffect(charData.char, isPlaying, currentStrokeIndex) {
        if (!isPlaying || totalStrokes == 0) return@LaunchedEffect

        strokeProgress.snapTo(0f)
        strokeProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 520, easing = LinearEasing),
        )
        delay(140L)

        if (currentStrokeIndex < totalStrokes - 1) {
            currentStrokeIndex += 1
        } else {
            // Pause briefly at completed character, then loop
            delay(900L)
            currentStrokeIndex = 0
        }
    }

    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val ghostStrokeColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)
    val completedStrokeColor = MaterialTheme.colorScheme.onSurface
    val activeStrokeColor = MaterialTheme.colorScheme.primary

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier,
    ) {
        Box(
            modifier = Modifier
                .size(220.dp)
                .aspectRatio(1f)
                .clip(MaterialTheme.shapes.medium)
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                .border(1.dp, gridColor, MaterialTheme.shapes.medium),
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val scale = size.minDimension / 1024f
                val matrix = Matrix().apply { setScale(scale, scale) }

                // Subtle 田字格 guide lines
                val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 10f))
                val midX = size.width / 2f
                val midY = size.height / 2f
                drawLine(gridColor, Offset(midX, 0f), Offset(midX, size.height), strokeWidth = 1.5f, pathEffect = dash)
                drawLine(gridColor, Offset(0f, midY), Offset(size.width, midY), strokeWidth = 1.5f, pathEffect = dash)

                // 1. Faint outline of all strokes
                parsedStrokes.forEach { rawPath ->
                    val scaled = android.graphics.Path()
                    rawPath.transform(matrix, scaled)
                    drawPath(path = scaled.asComposePath(), color = ghostStrokeColor)
                }

                // 2. Completed strokes prior to currentStrokeIndex
                for (i in 0 until currentStrokeIndex.coerceAtMost(totalStrokes)) {
                    val scaled = android.graphics.Path()
                    parsedStrokes[i].transform(matrix, scaled)
                    drawPath(path = scaled.asComposePath(), color = completedStrokeColor)
                }

                // 3. Active stroke animated smoothly along its median clipped to the stroke contour
                if (currentStrokeIndex in 0 until totalStrokes) {
                    val scaledContour = android.graphics.Path()
                    parsedStrokes[currentStrokeIndex].transform(matrix, scaledContour)
                    val contourCompose: Path = scaledContour.asComposePath()

                    val medianRaw = parsedMedians.getOrNull(currentStrokeIndex)
                    if (medianRaw != null) {
                        val scaledMedian = android.graphics.Path()
                        medianRaw.transform(matrix, scaledMedian)
                        val measure = PathMeasure(scaledMedian, false)
                        val partial = android.graphics.Path()
                        measure.getSegment(0f, measure.length * strokeProgress.value, partial, true)

                        clipPath(contourCompose) {
                            drawPath(
                                path = partial.asComposePath(),
                                color = activeStrokeColor,
                                style = Stroke(
                                    width = 160f * scale,
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round,
                                ),
                            )
                        }
                    } else {
                        drawPath(path = contourCompose, color = activeStrokeColor)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Playback controls
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Spacer(modifier = Modifier.weight(1f))

            IconButton(
                onClick = {
                    isPlaying = false
                    currentStrokeIndex = (currentStrokeIndex - 1).coerceAtLeast(0)
                },
                enabled = currentStrokeIndex > 0,
            ) {
                Icon(Icons.Default.SkipPrevious, contentDescription = "Previous stroke")
            }

            FilledTonalIconButton(
                onClick = { isPlaying = !isPlaying },
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = if (isPlaying) "Pause" else "Play",
                )
            }

            IconButton(
                onClick = {
                    isPlaying = false
                    currentStrokeIndex = (currentStrokeIndex + 1).coerceAtMost((totalStrokes - 1).coerceAtLeast(0))
                },
                enabled = currentStrokeIndex < totalStrokes - 1,
            ) {
                Icon(Icons.Default.SkipNext, contentDescription = "Next stroke")
            }

            IconButton(
                onClick = {
                    currentStrokeIndex = 0
                    isPlaying = true
                },
            ) {
                Icon(Icons.Default.Replay, contentDescription = "Replay")
            }

            Text(
                text = "${(currentStrokeIndex + 1).coerceAtMost(totalStrokes)} / $totalStrokes",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(modifier = Modifier.weight(1f))
        }
    }
}
