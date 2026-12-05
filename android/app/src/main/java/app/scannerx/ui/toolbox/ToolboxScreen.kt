package app.scannerx.ui.toolbox

import androidx.compose.ui.res.stringResource
import app.scannerx.R
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMerge
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.DashboardCustomize
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.annotation.StringRes
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

enum class ToolGroup(@StringRes val title: Int, val tint: Color) {
    ORGANIZE(R.string.group_organize, Color(0xFF3B51E0)),
    PROTECT(R.string.group_protect, Color(0xFF0E8F7E)),
    CONVERT(R.string.group_convert, Color(0xFFD9771F)),
}

enum class Tool(@StringRes val title: Int, @StringRes val subtitle: Int, val icon: ImageVector, val group: ToolGroup, val multipleInputs: Boolean = false) {
    MERGE(R.string.tool_merge, R.string.tool_merge_summary, Icons.AutoMirrored.Rounded.CallMerge, ToolGroup.ORGANIZE, multipleInputs = true),
    SPLIT(R.string.tool_split, R.string.tool_split_summary, Icons.AutoMirrored.Rounded.CallSplit, ToolGroup.ORGANIZE),
    ORGANIZE(R.string.tool_organize, R.string.tool_organize_summary, Icons.Rounded.DashboardCustomize, ToolGroup.ORGANIZE),
    COMPRESS(R.string.tool_compress, R.string.tool_compress_summary, Icons.Rounded.Compress, ToolGroup.PROTECT),
    ENCRYPT(R.string.tool_encrypt, R.string.tool_encrypt_summary, Icons.Rounded.Lock, ToolGroup.PROTECT),
    DECRYPT(R.string.tool_decrypt, R.string.tool_decrypt_summary, Icons.Rounded.LockOpen, ToolGroup.PROTECT),
    WATERMARK(R.string.tool_watermark, R.string.tool_watermark_summary, Icons.Rounded.WaterDrop, ToolGroup.PROTECT),
    TO_IMAGES(R.string.tool_to_images, R.string.tool_to_images_summary, Icons.Rounded.Image, ToolGroup.CONVERT),
    FROM_IMAGES(R.string.tool_from_images, R.string.tool_from_images_summary, Icons.Rounded.PictureAsPdf, ToolGroup.CONVERT, multipleInputs = true),
    EXTRACT_TEXT(R.string.tool_extract_text, R.string.tool_extract_text_summary, Icons.Rounded.TextFields, ToolGroup.CONVERT),
}

@Composable
fun ToolboxScreen(onOpenTool: (Tool) -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(320.dp),
        modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 32.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(top = 16.dp, bottom = 8.dp)) {
                Text(stringResource(R.string.toolbox_title), style = MaterialTheme.typography.headlineLarge)
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Lock, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.toolbox_subtitle), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        items(ToolGroup.entries, key = { it.name }) { group ->
            Column {
                Text(
                    stringResource(group.title),
                    Modifier.padding(start = 4.dp, top = 12.dp, bottom = 8.dp),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLowest) {
                    Column {
                        val tools = Tool.entries.filter { it.group == group }
                        tools.forEachIndexed { index, tool ->
                            ToolRow(tool) { onOpenTool(tool) }
                            if (index < tools.lastIndex) {
                                Box(Modifier.padding(start = 76.dp).fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolRow(tool: Tool, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ToolIcon(tool, 44)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(tool.title), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(2.dp))
            Text(stringResource(tool.subtitle), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.outline)
    }
}

@Composable
fun ToolIcon(tool: Tool, size: Int) {
    Box(
        Modifier.size(size.dp).clip(RoundedCornerShape((size * 0.3f).dp)).background(tool.group.tint.copy(alpha = 0.13f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(tool.icon, null, Modifier.size((size * 0.52f).dp), tint = tool.group.tint)
    }
}
