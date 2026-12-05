package app.scannerx.ui.library

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.scannerx.R
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.scannerx.data.DocumentWithPages
import app.scannerx.data.ExportQuality
import app.scannerx.data.Settings
import app.scannerx.data.SortOrder
import app.scannerx.pdf.PageSize
import app.scannerx.repository
import app.scannerx.ui.common.EmptyState
import app.scannerx.ui.common.PageImage
import app.scannerx.ui.common.Paper
import app.scannerx.ui.common.formatDate
import app.scannerx.ui.common.rememberImportActions
import app.scannerx.ui.common.shareFiles
import kotlinx.coroutines.launch

@Composable
fun LibraryScreen(onOpenDocument: (String) -> Unit, onOpenSettings: () -> Unit) {
    val context = LocalContext.current
    val repository = context.repository
    val scope = rememberCoroutineScope()
    val documents by repository.documents().collectAsStateWithLifecycle(initialValue = null)
    val settings by repository.settings.flow.collectAsStateWithLifecycle(initialValue = Settings())
    val actions = rememberImportActions(documentId = null, onImported = onOpenDocument)

    var query by rememberSaveable { mutableStateOf("") }
    var renaming by remember { mutableStateOf<DocumentWithPages?>(null) }
    var deleting by remember { mutableStateOf<DocumentWithPages?>(null) }

    val visible = remember(documents, query, settings.sortOrder) {
        val filtered = documents.orEmpty().let { all -> if (query.isBlank()) all else all.filter { it.matches(query.trim()) } }
        when (settings.sortOrder) {
            SortOrder.UPDATED -> filtered.sortedByDescending { it.document.updatedAt }
            SortOrder.CREATED -> filtered.sortedByDescending { it.document.createdAt }
            SortOrder.TITLE -> filtered.sortedBy { it.document.title }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0),
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = actions.scan,
                icon = { Icon(Icons.Rounded.DocumentScanner, null) },
                text = { Text(stringResource(R.string.library_scan)) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = CircleShape,
                elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 4.dp, pressedElevation = 2.dp),
            )
        },
    ) { padding ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(152.dp),
            modifier = Modifier.fillMaxSize().padding(padding).windowInsetsPadding(WindowInsets.statusBars),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 112.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            item(key = "header", span = { GridItemSpan(maxLineSpan) }, contentType = "header") {
                Header(
                    query = query,
                    onQueryChange = { query = it },
                    sortOrder = settings.sortOrder,
                    onSort = { order -> scope.launch { repository.settings.update(settings.copy(sortOrder = order)) } },
                    onCamera = actions.camera,
                    onGallery = actions.gallery,
                    onFiles = actions.files,
                    onSettings = onOpenSettings,
                )
            }
            when {
                documents == null -> Unit
                documents!!.isEmpty() -> item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                    EmptyState(
                        icon = Icons.Rounded.DocumentScanner,
                        title = stringResource(R.string.library_empty_title),
                        modifier = Modifier.padding(top = 96.dp),
                    ) {
                        Button(onClick = actions.scan) { Text(stringResource(R.string.library_start_scan)) }
                    }
                }
                visible.isEmpty() -> item(key = "none", span = { GridItemSpan(maxLineSpan) }) {
                    EmptyState(Icons.Rounded.Search, stringResource(R.string.library_no_results_title), Modifier.padding(top = 96.dp))
                }
                else -> items(visible, key = { it.document.id }, contentType = { "document" }) { document ->
                    DocumentCard(
                        document = document,
                        modifier = Modifier.animateItem(),
                        onClick = { onOpenDocument(document.document.id) },
                        onRename = { renaming = document },
                        onShare = {
                            scope.launch {
                                runCatching { repository.exportPdf(document.document.id, ExportQuality.HIGH, PageSize.FIT, true) }
                                    .onSuccess { context.shareFiles(listOf(it)) }
                            }
                        },
                        onDelete = { deleting = document },
                    )
                }
            }
        }
    }

    renaming?.let { document ->
        RenameDialog(document.document.title, onDismiss = { renaming = null }) { title ->
            scope.launch { repository.rename(document.document.id, title) }
            renaming = null
        }
    }
    deleting?.let { document ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.library_delete_title)) },
            text = { Text(pluralStringResource(R.plurals.library_delete_message, document.pages.size, document.document.title, document.pages.size)) },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch { repository.deleteDocument(document.document.id) }
                    deleting = null
                }) { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@Composable
private fun Header(
    query: String,
    onQueryChange: (String) -> Unit,
    sortOrder: SortOrder,
    onSort: (SortOrder) -> Unit,
    onCamera: () -> Unit,
    onGallery: () -> Unit,
    onFiles: () -> Unit,
    onSettings: () -> Unit,
) {
    var sortMenu by remember { mutableStateOf(false) }
    var addMenu by remember { mutableStateOf(false) }
    Column(Modifier.padding(bottom = 4.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.library_title), style = MaterialTheme.typography.headlineLarge, modifier = Modifier.weight(1f))
            Box {
                IconButton(onClick = { sortMenu = true }) { Icon(Icons.AutoMirrored.Rounded.Sort, stringResource(R.string.library_sort)) }
                DropdownMenu(sortMenu, onDismissRequest = { sortMenu = false }, shape = MaterialTheme.shapes.medium) {
                    SortOrder.entries.forEach { order ->
                        DropdownMenuItem(
                            text = { Text(stringResource(order.title)) },
                            onClick = { onSort(order); sortMenu = false },
                            trailingIcon = { if (order == sortOrder) Icon(Icons.Rounded.Check, null, Modifier.size(18.dp)) },
                        )
                    }
                }
            }
            Box {
                IconButton(onClick = { addMenu = true }) { Icon(Icons.Rounded.Add, stringResource(R.string.library_import)) }
                DropdownMenu(addMenu, onDismissRequest = { addMenu = false }, shape = MaterialTheme.shapes.medium) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.import_camera)) }, leadingIcon = { Icon(Icons.Outlined.PhotoCamera, null) }, onClick = { addMenu = false; onCamera() })
                    DropdownMenuItem(text = { Text(stringResource(R.string.import_gallery)) }, leadingIcon = { Icon(Icons.Outlined.PhotoLibrary, null) }, onClick = { addMenu = false; onGallery() })
                    DropdownMenuItem(text = { Text(stringResource(R.string.import_files)) }, leadingIcon = { Icon(Icons.Outlined.FolderOpen, null) }, onClick = { addMenu = false; onFiles() })
                }
            }
            IconButton(onClick = onSettings) { Icon(Icons.Outlined.Settings, stringResource(R.string.settings_title)) }
        }
        Spacer(Modifier.height(14.dp))
        Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)) {
            Row(Modifier.padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Search, null, Modifier.size(19.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text(stringResource(R.string.library_search_hint), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Rounded.Close, stringResource(R.string.action_clear), Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DocumentCard(
    document: DocumentWithPages,
    modifier: Modifier,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    // 标题和日期也属于卡片的点击区域。
    Column(modifier.clip(MaterialTheme.shapes.small).combinedClickable(onClick = onClick, onLongClick = { menu = true })) {
        Box {
            Paper(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.76f)
                    .shadow(6.dp, RoundedCornerShape(10.dp), ambientColor = Color.Black.copy(alpha = 0.10f), spotColor = Color.Black.copy(alpha = 0.10f)),
                corner = 10,
            ) {
                document.ordered.firstOrNull()?.let { page ->
                    PageImage(page, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
                }
            }
            DropdownMenu(menu, onDismissRequest = { menu = false }, shape = MaterialTheme.shapes.medium) {
                DropdownMenuItem(text = { Text(stringResource(R.string.action_rename)) }, leadingIcon = { Icon(Icons.Outlined.DriveFileRenameOutline, null) }, onClick = { menu = false; onRename() })
                DropdownMenuItem(text = { Text(stringResource(R.string.library_share_pdf)) }, leadingIcon = { Icon(Icons.Outlined.Share, null) }, onClick = { menu = false; onShare() })
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) },
                    leadingIcon = { Icon(Icons.Outlined.Delete, null, tint = MaterialTheme.colorScheme.error) },
                    onClick = { menu = false; onDelete() },
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(document.document.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(3.dp))
        Text(
            pluralStringResource(R.plurals.page_count, document.pages.size, document.pages.size) + "  ·  " + formatDate(LocalContext.current, document.document.updatedAt),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun RenameDialog(current: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by remember { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.action_rename)) },
        text = { OutlinedTextField(text, { text = it }, singleLine = true, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) },
        confirmButton = { TextButton(onClick = { onConfirm(text) }, enabled = text.isNotBlank()) { Text(stringResource(R.string.action_done)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
