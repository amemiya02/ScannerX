package app.scannerx.ui

import androidx.compose.ui.res.stringResource
import app.scannerx.R
import app.scannerx.ui.update.UpdateDialog
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import app.scannerx.repository
import app.scannerx.ui.common.ProgressOverlay
import app.scannerx.ui.document.CropScreen
import app.scannerx.ui.document.DocumentScreen
import app.scannerx.ui.document.PageScreen
import app.scannerx.ui.document.TextScreen
import app.scannerx.ui.library.LibraryScreen
import app.scannerx.ui.settings.SettingsScreen
import app.scannerx.ui.toolbox.Tool
import app.scannerx.ui.toolbox.ToolScreen
import app.scannerx.ui.toolbox.ToolboxScreen
import kotlinx.serialization.Serializable

@Serializable object HomeRoute
@Serializable data class DocumentRoute(val id: String)
@Serializable data class PageRoute(val documentId: String, val pageId: String)
@Serializable data class CropRoute(val pageId: String)
@Serializable data class TextRoute(val documentId: String)
@Serializable data class ToolRoute(val tool: String)
@Serializable object SettingsRoute

@Composable
fun ScannerXRoot() {
    val navController = rememberNavController()
    val progress by LocalContext.current.repository.progress.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        NavHost(
            navController = navController,
            startDestination = HomeRoute,
            enterTransition = { slideInHorizontally(tween(280)) { it / 8 } + fadeIn(tween(220)) },
            exitTransition = { fadeOut(tween(140)) },
            popEnterTransition = { fadeIn(tween(220)) },
            popExitTransition = { slideOutHorizontally(tween(240)) { it / 8 } + fadeOut(tween(180)) },
        ) {
            composable<HomeRoute> { HomeScreen(navController) }
            composable<DocumentRoute> { entry ->
                val route = entry.toRoute<DocumentRoute>()
                DocumentScreen(
                    documentId = route.id,
                    onBack = navController::popBackStack,
                    onOpenPage = { navController.navigate(PageRoute(route.id, it)) },
                    onOpenText = { navController.navigate(TextRoute(route.id)) },
                )
            }
            composable<PageRoute> { entry ->
                val route = entry.toRoute<PageRoute>()
                PageScreen(
                    documentId = route.documentId,
                    initialPageId = route.pageId,
                    onBack = navController::popBackStack,
                    onCrop = { navController.navigate(CropRoute(it)) },
                )
            }
            composable<CropRoute> { entry -> CropScreen(entry.toRoute<CropRoute>().pageId, onDone = navController::popBackStack) }
            composable<TextRoute> { entry -> TextScreen(entry.toRoute<TextRoute>().documentId, onBack = navController::popBackStack) }
            composable<ToolRoute> { entry ->
                ToolScreen(
                    tool = Tool.valueOf(entry.toRoute<ToolRoute>().tool),
                    onBack = navController::popBackStack,
                    onOpenDocument = { id ->
                        navController.navigate(DocumentRoute(id)) { popUpTo(HomeRoute) }
                    },
                )
            }
            composable<SettingsRoute> { SettingsScreen(onBack = navController::popBackStack) }
        }
        ProgressOverlay(progress)
        UpdateDialog()
    }
}

@Composable
private fun HomeScreen(navController: NavHostController) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val itemColors = NavigationSuiteDefaults.itemColors(
        navigationBarItemColors = NavigationBarItemDefaults.colors(
            selectedIconColor = MaterialTheme.colorScheme.primary,
            selectedTextColor = MaterialTheme.colorScheme.primary,
            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
        navigationRailItemColors = NavigationRailItemDefaults.colors(
            selectedIconColor = MaterialTheme.colorScheme.primary,
            selectedTextColor = MaterialTheme.colorScheme.primary,
            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
        ),
    )
    NavigationSuiteScaffold(
        navigationSuiteItems = {
            item(
                selected = tab == 0,
                onClick = { tab = 0 },
                icon = { Icon(if (tab == 0) Icons.Rounded.Description else Icons.Outlined.Description, null) },
                label = { Text(stringResource(R.string.tab_documents)) },
                colors = itemColors,
            )
            item(
                selected = tab == 1,
                onClick = { tab = 1 },
                icon = { Icon(if (tab == 1) Icons.Rounded.GridView else Icons.Outlined.GridView, null) },
                label = { Text(stringResource(R.string.tab_toolbox)) },
                colors = itemColors,
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        if (tab == 0) {
            LibraryScreen(
                onOpenDocument = { navController.navigate(DocumentRoute(it)) },
                onOpenSettings = { navController.navigate(SettingsRoute) },
            )
        } else {
            ToolboxScreen(onOpenTool = { navController.navigate(ToolRoute(it.name)) })
        }
    }
}
