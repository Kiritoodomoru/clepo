package com.twdict.app.feature.search

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Pleco-style offline Hanzi handwriting draw board.
 *
 * Captures finger strokes on a high-contrast canvas, recognizes Traditional Hanzi
 * candidates in real time, and auto-searches when a suggestion is tapped.
 */
@Composable
fun HandwritingDrawBoardSheet(
    state: HandwritingState,
    currentQuery: String,
    onStrokesChanged: (List<List<Pair<Float, Float>>>) -> Unit,
    onSelectHanzi: (String) -> Unit,
    onBackspaceQuery: () -> Unit,
    onDismiss: () -> Unit,
) {
    val completedStrokes = remember { mutableStateListOf<List<Pair<Float, Float>>>() }
    var activeStroke by remember { mutableStateOf<List<Pair<Float, Float>>>(emptyList()) }

    val canvasBg = Color(0xFF121417)
    val gridColor = Color(0xFF2B3038)
    val strokeColor = Color(0xFFF5F7FA)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Surface(
                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = false) {},
            ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            // Drawing Canvas Area
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(330.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(canvasBg)
                    .border(1.dp, gridColor, RoundedCornerShape(16.dp))
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()
                            val currentPoints = mutableListOf(down.position.x to down.position.y)
                            activeStroke = currentPoints.toList()

                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                    ?: event.changes.firstOrNull()
                                    ?: break

                                if (!change.pressed) {
                                    change.consume()
                                    break
                                }
                                change.consume()
                                val last = currentPoints.last()
                                val dx = change.position.x - last.first
                                val dy = change.position.y - last.second
                                if (dx * dx + dy * dy >= 4f) {
                                    currentPoints.add(change.position.x to change.position.y)
                                    activeStroke = currentPoints.toList()
                                }
                            }

                            if (currentPoints.isNotEmpty()) {
                                completedStrokes.add(currentPoints.toList())
                                activeStroke = emptyList()
                                onStrokesChanged(completedStrokes.toList())
                            }
                        }
                    },
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val dash = PathEffect.dashPathEffect(floatArrayOf(12f, 12f), 0f)

                    // Subtle Tianzige (田) guide lines
                    drawLine(
                        color = gridColor,
                        start = Offset(w / 2f, 0f),
                        end = Offset(w / 2f, h),
                        strokeWidth = 1.5f,
                        pathEffect = dash,
                    )
                    drawLine(
                        color = gridColor,
                        start = Offset(0f, h / 2f),
                        end = Offset(w, h / 2f),
                        strokeWidth = 1.5f,
                        pathEffect = dash,
                    )

                    val strokeStyle = Stroke(
                        width = 10.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    )

                    fun drawStrokeList(points: List<Pair<Float, Float>>) {
                        if (points.isEmpty()) return
                        if (points.size == 1) {
                            drawCircle(
                                color = strokeColor,
                                radius = 5.dp.toPx(),
                                center = Offset(points[0].first, points[0].second),
                            )
                            return
                        }
                        val path = Path().apply {
                            moveTo(points[0].first, points[0].second)
                            for (i in 1 until points.size) {
                                val prev = points[i - 1]
                                val curr = points[i]
                                quadraticTo(
                                    prev.first,
                                    prev.second,
                                    (prev.first + curr.first) / 2f,
                                    (prev.second + curr.second) / 2f,
                                )
                            }
                            lineTo(points.last().first, points.last().second)
                        }
                        drawPath(path = path, color = strokeColor, style = strokeStyle)
                    }

                    for (stroke in completedStrokes) {
                        drawStrokeList(stroke)
                    }
                    if (activeStroke.isNotEmpty()) {
                        drawStrokeList(activeStroke)
                    }
                }

                // Undo last stroke button (top-right, Pleco style)
                if (completedStrokes.isNotEmpty()) {
                    FilledTonalIconButton(
                        onClick = {
                            if (completedStrokes.isNotEmpty()) {
                                completedStrokes.removeAt(completedStrokes.lastIndex)
                                onStrokesChanged(completedStrokes.toList())
                            }
                        },
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = Color(0xFF262B33),
                            contentColor = Color.White,
                        ),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(10.dp)
                            .size(40.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Undo,
                            contentDescription = "Undo last stroke",
                        )
                    }
                }

                // Subtle hint at the bottom of the canvas
                Text(
                    text = if (completedStrokes.isEmpty()) {
                        if (state.isReady) {
                            "Draw a Traditional Hanzi\nTap a suggestion below to search"
                        } else {
                            "Loading handwriting templates…"
                        }
                    } else {
                        "Tap a suggestion below to auto-search"
                    },
                    color = Color(0xFF7D8590),
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 10.dp),
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Bottom Pleco-style suggestion bar + Backspace/Clear + DONE
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LazyRow(
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (state.suggestions.isEmpty()) {
                        item(key = "placeholder") {
                            Text(
                                text = if (completedStrokes.isEmpty()) "Suggestions appear here" else "No match",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp),
                            )
                        }
                    } else {
                        itemsIndexed(
                            items = state.suggestions,
                            key = { idx, ch -> "${idx}_$ch" },
                        ) { index, hanzi ->
                            val isTop = index == 0
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (isTop) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                                modifier = Modifier
                                    .height(50.dp)
                                    .clickable {
                                        completedStrokes.clear()
                                        activeStroke = emptyList()
                                        onStrokesChanged(emptyList())
                                        onSelectHanzi(hanzi)
                                    },
                            ) {
                                Box(
                                    modifier = Modifier.padding(horizontal = 14.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = hanzi,
                                        fontSize = 28.sp,
                                        fontWeight = if (isTop) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isTop) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))

                // Clear canvas (or backspace search query when canvas is already clear)
                FilledTonalIconButton(
                    onClick = {
                        if (completedStrokes.isNotEmpty() || activeStroke.isNotEmpty()) {
                            completedStrokes.clear()
                            activeStroke = emptyList()
                            onStrokesChanged(emptyList())
                        } else if (currentQuery.isNotEmpty()) {
                            onBackspaceQuery()
                        }
                    },
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Backspace,
                        contentDescription = "Clear canvas or backspace",
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                Button(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    modifier = Modifier.height(48.dp),
                ) {
                    Text("DONE", fontWeight = FontWeight.SemiBold)
                }
            }
        }
            }
        }
    }
}
