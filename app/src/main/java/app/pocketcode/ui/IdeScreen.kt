package app.pocketcode.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import app.pocketcode.IdeViewModel
import app.pocketcode.ui.theme.LocalVsColors
import app.pocketcode.ui.theme.PocketTheme
import kotlinx.coroutines.launch

/** The workbench: explorer, editor group with tabs, terminal panel and status bar. */
@Composable
fun IdeScreen(vm: IdeViewModel) {
    PocketTheme(vm.colors) {
        val colors = LocalVsColors.current
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .background(colors.titleBarBg)
                .systemBarsPadding()
                .imePadding(),
        ) {
            val wide = maxWidth >= 840.dp
            if (wide) {
                Row(Modifier.fillMaxSize()) {
                    ActivityBar(vm)
                    if (vm.explorerOpen) {
                        Box(Modifier.width(280.dp).fillMaxHeight()) {
                            ExplorerPane(vm, onOpened = {})
                        }
                    }
                    Workbench(vm, showExplorerButton = false, modifier = Modifier.weight(1f))
                }
            } else {
                PhoneLayout(vm)
            }
            SnackbarHost(
                vm.snackbar,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 32.dp),
            ) { data ->
                Snackbar(
                    containerColor = colors.widgetBg,
                    contentColor = colors.editorFg,
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(6.dp),
                ) { Text(data.visuals.message) }
            }
        }
        IdeDialogs(vm)
    }
}

@Composable
private fun PhoneLayout(vm: IdeViewModel) {
    val colors = LocalVsColors.current
    val drawer = rememberDrawerState(if (vm.explorerOpen) DrawerValue.Open else DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    LaunchedEffect(vm.explorerOpen) {
        if (vm.explorerOpen) drawer.open() else drawer.close()
    }
    LaunchedEffect(drawer) {
        snapshotFlow { drawer.currentValue }.collect { vm.explorerOpen = it == DrawerValue.Open }
    }
    BackHandler(enabled = vm.explorerOpen) { vm.explorerOpen = false }
    ModalNavigationDrawer(
        drawerState = drawer,
        gesturesEnabled = drawer.isOpen,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = colors.sideBarBg,
                drawerShape = RectangleShape,
                modifier = Modifier.width(300.dp),
            ) {
                ExplorerPane(vm, onOpened = { scope.launch { drawer.close() } })
            }
        },
    ) {
        Workbench(vm, showExplorerButton = true, modifier = Modifier.fillMaxSize())
    }
}

@Composable
private fun ActivityBar(vm: IdeViewModel) {
    val colors = LocalVsColors.current
    Column(Modifier.width(48.dp).fillMaxHeight().background(colors.activityBarBg)) {
        ToolButton(
            Codicon.FILES, "탐색기", { vm.explorerOpen = !vm.explorerOpen },
            tint = if (vm.explorerOpen) colors.activityBarFg else colors.activityBarInactiveFg,
            size = 48.dp, iconSize = 24.dp,
        )
        ToolButton(
            Codicon.TERMINAL, "터미널", { vm.panelOpen = !vm.panelOpen },
            tint = if (vm.panelOpen) colors.activityBarFg else colors.activityBarInactiveFg,
            size = 48.dp, iconSize = 24.dp,
        )
        Box(Modifier.weight(1f))
        ToolButton(
            Codicon.SETTINGS_GEAR, "설정", { vm.dialog = app.pocketcode.IdeDialog.Settings },
            tint = colors.activityBarInactiveFg, size = 48.dp, iconSize = 24.dp,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
private fun Workbench(vm: IdeViewModel, showExplorerButton: Boolean, modifier: Modifier) {
    val colors = LocalVsColors.current
    val density = LocalDensity.current
    BackHandler(enabled = vm.findOpen || vm.panelMaximized) {
        if (vm.findOpen) vm.findOpen = false else vm.panelMaximized = false
    }
    Column(modifier.background(colors.editorBg)) {
        TitleBar(vm, showExplorerButton) { vm.explorerOpen = !vm.explorerOpen }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val total = maxHeight
            Column(Modifier.fillMaxSize()) {
                val panelVisible = vm.panelOpen
                val maximized = panelVisible && vm.panelMaximized
                if (!maximized) {
                    EditorPane(vm, Modifier.weight(1f).fillMaxWidth())
                }
                if (panelVisible) {
                    if (!maximized) {
                        // Sash: drag to resize the panel.
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                                .background(colors.panelBg)
                                .draggable(
                                    orientation = Orientation.Vertical,
                                    state = rememberDraggableState { delta ->
                                        val deltaFraction = with(density) { delta.toDp() } / total
                                        vm.panelFraction = (vm.panelFraction - deltaFraction).coerceIn(0.15f, 0.85f)
                                    },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(Modifier.width(36.dp).height(3.dp).background(colors.panelBorder))
                        }
                    }
                    val panelModifier = if (maximized) Modifier.weight(1f) else Modifier.height(total * vm.panelFraction)
                    PanelPane(vm, panelModifier.fillMaxWidth())
                }
            }
        }
        if (vm.settings.symbolBar && WindowInsets.isImeVisible && vm.activeDoc != null && vm.activeDoc?.focused == true) {
            SymbolBar(vm)
        }
        StatusBar(vm)
    }
}
