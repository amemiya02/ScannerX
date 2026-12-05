package app.scannerx.ui.document

import androidx.compose.ui.res.stringResource
import app.scannerx.R
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.scannerx.data.PageEntity
import app.scannerx.data.Pt
import app.scannerx.data.Quad
import app.scannerx.imaging.PageRenderer
import app.scannerx.repository
import app.scannerx.ui.common.toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

/** 拖动四个角调整裁剪区域。界面里显示的是按当前旋转摆正后的原图，保存时再换算回原图坐标。 */
@Composable
fun CropScreen(pageId: String, onDone: () -> Unit) {
    val context = LocalContext.current
    val repository = context.repository
    var page by remember { mutableStateOf<PageEntity?>(null) }
    var image by remember { mutableStateOf<ImageBitmap?>(null) }
    var quad by remember { mutableStateOf(Quad.FULL) }
    var dragging by remember { mutableIntStateOf(-1) }

    LaunchedEffect(pageId) {
        val loaded = repository.pageNow(pageId) ?: return@LaunchedEffect onDone()
        page = loaded
        quad = (loaded.pageQuad ?: Quad.FULL).rotated(loaded.quarterTurns)
        image = withContext(Dispatchers.Default) {
            PageRenderer.rotate(PageRenderer.decode(repository.store.source(loaded), 1800), loaded.quarterTurns).asImageBitmap()
        }
    }

    val accent = MaterialTheme.colorScheme.primary
    Box(Modifier.fillMaxSize().background(Color(0xFF0B0C10))) {
        image?.let { bitmap ->
            Canvas(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(start = 28.dp, end = 28.dp, top = 76.dp, bottom = 108.dp)
                    .pointerInput(bitmap) {
                        fun frame(): Rect = fit(bitmap, Size(size.width.toFloat(), size.height.toFloat()))
                        detectDragGestures(
                            onDragStart = { position ->
                                val rect = frame()
                                val distances = quad.points.map { hypot(rect.left + it.x * rect.width - position.x, rect.top + it.y * rect.height - position.y) }
                                val nearest = distances.indices.minBy { distances[it] }
                                dragging = if (distances[nearest] < 56.dp.toPx()) nearest else -1
                            },
                            onDragEnd = { dragging = -1 },
                            onDragCancel = { dragging = -1 },
                        ) { change, delta ->
                            if (dragging >= 0) {
                                change.consume()
                                val rect = frame()
                                val p = quad.points[dragging]
                                quad = quad.with(dragging, Pt((p.x + delta.x / rect.width).coerceIn(0f, 1f), (p.y + delta.y / rect.height).coerceIn(0f, 1f)))
                            }
                        }
                    },
            ) {
                val rect = fit(bitmap, size)
                drawImage(bitmap, dstOffset = IntOffset(rect.left.roundToInt(), rect.top.roundToInt()), dstSize = IntSize(rect.width.roundToInt(), rect.height.roundToInt()))
                val corners = quad.points.map { Offset(rect.left + it.x * rect.width, rect.top + it.y * rect.height) }
                val outline = Path().apply {
                    moveTo(corners[0].x, corners[0].y)
                    corners.drop(1).forEach { lineTo(it.x, it.y) }
                    close()
                }
                val dim = Path().apply {
                    fillType = PathFillType.EvenOdd
                    addRect(rect)
                    addPath(outline)
                }
                drawPath(dim, Color.Black.copy(alpha = 0.55f))
                drawPath(outline, accent, style = Stroke(2.dp.toPx()))
                corners.forEachIndexed { index, corner ->
                    val active = index == dragging
                    drawCircle(Color.White, (if (active) 15 else 11).dp.toPx(), corner)
                    drawCircle(accent, (if (active) 15 else 11).dp.toPx(), corner, style = Stroke(3.dp.toPx()))
                }
                if (dragging >= 0) loupe(bitmap, rect, corners[dragging], accent)
            }
        }

        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onDone) { Icon(Icons.Rounded.Close, stringResource(R.string.action_cancel), tint = Color.White) }
            Text(stringResource(R.string.page_crop), color = Color.White, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).padding(start = 4.dp))
            TextButton(onClick = { quad = Quad.FULL }) { Text(stringResource(R.string.crop_full), color = Color.White) }
        }
        Button(
            onClick = {
                val target = page ?: return@Button
                if (!quad.isConvex || quad.area < 0.01f) {
                    context.toast(R.string.crop_invalid)
                    return@Button
                }
                // 界面坐标是旋转后的，换算回原图坐标。
                val sourceQuad = quad.rotated(4 - target.quarterTurns)
                repository.scope.launch {
                    repository.busy(R.string.progress_processing) { repository.updatePage(target.id, sourceQuad, target.quarterTurns, target.pageFilter) }
                }
                onDone()
            },
            enabled = image != null,
            colors = ButtonDefaults.buttonColors(containerColor = accent),
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 28.dp),
        ) { Text(stringResource(R.string.action_done), Modifier.padding(horizontal = 28.dp, vertical = 4.dp)) }
    }
}

private fun fit(image: ImageBitmap, container: Size): Rect {
    val scale = min(container.width / image.width, container.height / image.height)
    val w = image.width * scale
    val h = image.height * scale
    return Rect(Offset((container.width - w) / 2, (container.height - h) / 2), Size(w, h))
}

/** 拖动时在上方显示放大镜，避免手指挡住边角。 */
private fun DrawScope.loupe(image: ImageBitmap, rect: Rect, corner: Offset, accent: Color) {
    val radius = 56.dp.toPx()
    val onLeft = corner.x > size.width / 2
    val center = Offset(if (onLeft) radius + 4.dp.toPx() else size.width - radius - 4.dp.toPx(), -radius * 0.2f)
    val zoom = 2.5f
    val scale = rect.width / image.width
    val sourceSize = (radius * 2 / (scale * zoom)).roundToInt().coerceAtLeast(1)
    val sourceX = ((corner.x - rect.left) / scale - sourceSize / 2f).roundToInt()
    val sourceY = ((corner.y - rect.top) / scale - sourceSize / 2f).roundToInt()
    val circle = Path().apply { addOval(Rect(center, radius)) }
    clipPath(circle) {
        drawRect(Color.Black, Offset(center.x - radius, center.y - radius), Size(radius * 2, radius * 2))
        // 源矩形可能越出图像边界：裁到图内，并按比例缩小目标矩形。
        val left = sourceX.coerceIn(0, image.width - 1)
        val top = sourceY.coerceIn(0, image.height - 1)
        val right = (sourceX + sourceSize).coerceIn(left + 1, image.width)
        val bottom = (sourceY + sourceSize).coerceIn(top + 1, image.height)
        val k = radius * 2 / sourceSize
        drawImage(
            image,
            srcOffset = IntOffset(left, top),
            srcSize = IntSize(right - left, bottom - top),
            dstOffset = IntOffset((center.x - radius + (left - sourceX) * k).roundToInt(), (center.y - radius + (top - sourceY) * k).roundToInt()),
            dstSize = IntSize(((right - left) * k).roundToInt(), ((bottom - top) * k).roundToInt()),
        )
    }
    drawCircle(Color.White, radius, center, style = Stroke(3.dp.toPx()))
    drawLine(accent, center.copy(x = center.x - 10.dp.toPx()), center.copy(x = center.x + 10.dp.toPx()), 2.dp.toPx())
    drawLine(accent, center.copy(y = center.y - 10.dp.toPx()), center.copy(y = center.y + 10.dp.toPx()), 2.dp.toPx())
}
