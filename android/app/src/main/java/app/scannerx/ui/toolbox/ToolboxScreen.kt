package app.scannerx.ui.toolbox

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.CallMerge
import androidx.compose.material.icons.automirrored.outlined.CallSplit
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.DashboardCustomize
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.scannerx.R

enum class ToolGroup(@StringRes val title: Int) {
    ORGANIZE(R.string.group_organize),
    PROTECT(R.string.group_protect),
    CONVERT(R.string.group_convert),
}

enum class Tool(@StringRes val title: Int, val icon: ImageVector, val group: ToolGroup, val multipleInputs: Boolean = false) {
    MERGE(R.string.tool_merge, Icons.AutoMirrored.Outlined.CallMerge, ToolGroup.ORGANIZE, multipleInputs = true),
    SPLIT(R.string.tool_split, Icons.AutoMirrored.Outlined.CallSplit, ToolGroup.ORGANIZE),
    ORGANIZE(R.string.tool_organize, Icons.Outlined.DashboardCustomize, ToolGroup.ORGANIZE),
    COMPRESS(R.string.tool_compress, Icons.Outlined.Compress, ToolGroup.PROTECT),
    ENCRYPT(R.string.tool_encrypt, Icons.Outlined.Lock, ToolGroup.PROTECT),
    DECRYPT(R.string.tool_decrypt, Icons.Outlined.LockOpen, ToolGroup.PROTECT),
    WATERMARK(R.string.tool_watermark, Icons.Outlined.WaterDrop, ToolGroup.PROTECT),
    TO_IMAGES(R.string.tool_to_images, Icons.Outlined.Image, ToolGroup.CONVERT),
    FROM_IMAGES(R.string.tool_from_images, Icons.Outlined.PictureAsPdf, ToolGroup.CONVERT, multipleInputs = true),
    EXTRACT_TEXT(R.string.tool_extract_text, Icons.Outlined.TextFields, ToolGroup.CONVERT),
}

@Composable
fun ToolboxScreen(onOpenTool: (Tool) -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp),
        modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 32.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Text(stringResource(R.string.toolbox_title), Modifier.padding(top = 12.dp, bottom = 4.dp), style = MaterialTheme.typography.headlineLarge)
        }
        ToolGroup.entries.forEach { group ->
            item(key = "group-${group.name}", span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    stringResource(group.title),
                    Modifier.padding(start = 2.dp, top = 18.dp, bottom = 2.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(Tool.entries.filter { it.group == group }, key = { "tool-${it.name}" }) { tool ->
                ToolTile(tool) { onOpenTool(tool) }
            }
        }
    }
}

@Composable
private fun ToolTile(tool: Tool, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .clickable(onClick = onClick)
            .padding(16.dp),
    ) {
        ToolIcon(tool, 36)
        Spacer(Modifier.height(22.dp))
        Text(stringResource(tool.title), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), maxLines = 2)
    }
}

@Composable
fun ToolIcon(tool: Tool, size: Int) {
    Box(
        Modifier.size(size.dp).clip(RoundedCornerShape((size * 0.3f).dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = androidx.compose.ui.Alignment.Center,
    ) {
        Icon(tool.icon, null, Modifier.size((size * 0.56f).dp), tint = MaterialTheme.colorScheme.onSurface)
    }
}
