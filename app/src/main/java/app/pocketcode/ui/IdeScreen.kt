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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pocketcode.IdeViewModel
import app.pocketcode.settings.Settings
import app.pocketcode.ui.theme.LocalVsColors
import app.pocketcode.ui.theme.PocketTheme
import kotlinx.coroutines.launch

/**
 * How the editor and the terminal share the screen.
 *
 * - [switched]: one at a time, full size, with a 편집기/터미널 switcher (phones). Running a program
 *   shows the terminal; opening a file or tapping 편집기 goes back.
 * - otherwise split, VS Code style: the terminal panel below the editor, or beside it ([beside]) on
 *   wide landscape screens such as tablets.
 */
private data class PanelLayout(val switched: Boolean, val beside: Boolean)

@Composable
private fun panelLayout(mode: String): PanelLayout {
    // From the window size, not the space left over, so the layout does not flip when the keyboard opens.
    val config = LocalConfiguration.current
    val width = config.screenWidthDp
    val height = config.screenHeightDp
    val switched = when (mode) {
        Settings.LAYOUT_SPLIT -> false
        Settings.LAYOUT_SWITCH -> true
        else -> width < 600 || height < 480
    }
    return PanelLayout(switched, beside = !switched && width >= 900 && width > height * 1.2f)
}

/** The workbench: explorer, editor group with tabs, terminal panel and status bar. */
@Composable
fun IdeScreen(vm: IdeViewModel) {
    PocketTheme(vm.colors) {
        val colors = LocalVsColors.current
        val layout = panelLayout(vm.settings.layoutMode)
        SideEffect { vm.switchLayout = layout.switched }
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
                    Workbench(vm, layout, showExplorerButton = false, modifier = Modifier.weight(1f))
                }
            } else {
                PhoneLayout(vm, layout)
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
private fun PhoneLayout(vm: IdeViewModel, layout: PanelLayout) {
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
        Workbench(vm, layout, showExplorerButton = true, modifier = Modifier.fillMaxSize())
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
        ToolButton(
            Codicon.EXTENSIONS, "Python 패키지", { vm.dialog = app.pocketcode.IdeDialog.Packages },
            tint = colors.activityBarInactiveFg, size = 48.dp, iconSize = 24.dp,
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
private fun Workbench(vm: IdeViewModel, layout: PanelLayout, showExplorerButton: Boolean, modifier: Modifier) {
    val colors = LocalVsColors.current
    val showingTerminal = layout.switched && vm.panelOpen
    BackHandler(enabled = vm.findOpen || vm.panelMaximized || showingTerminal) {
        when {
            vm.findOpen -> vm.findOpen = false
            showingTerminal -> vm.panelOpen = false
            else -> vm.panelMaximized = false
        }
    }
    val imeVisible = WindowInsets.isImeVisible
    Column(modifier.background(colors.editorBg)) {
        TitleBar(vm, showExplorerButton, terminalMode = showingTerminal) { vm.explorerOpen = !vm.explorerOpen }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                layout.switched && vm.panelOpen -> PanelPane(vm, Modifier.fillMaxSize(), compact = true)
                layout.switched -> EditorPane(vm, Modifier.fillMaxSize())
                else -> SplitPanes(vm, layout.beside)
            }
        }
        val editing = imeVisible && !showingTerminal && vm.activeDoc?.focused == true
        if (editing) {
            // With the keyboard up only the cursor position stays, right above the symbol row.
            CursorPositionStrip(vm)
            if (vm.settings.symbolBar) SymbolBar(vm)
        }
        if (layout.switched && !imeVisible) ViewSwitcher(vm)
        if (!imeVisible) StatusBar(vm)
    }
}

/** "줄 12, 열 5" in a thin status-bar-colored strip, shown instead of the status bar while typing. */
@Composable
private fun CursorPositionStrip(vm: IdeViewModel) {
    val colors = LocalVsColors.current
    val doc = vm.activeDoc ?: return
    val sel = if (doc.selectedChars > 0) " · ${doc.selectedChars}자 선택" else ""
    Row(
        Modifier
            .fillMaxWidth()
            .height(20.dp)
            .background(colors.statusBarBg)
            .clickable { vm.dialog = app.pocketcode.IdeDialog.GoToLine }
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.End,
    ) {
        Text("줄 ${doc.cursorLine}, 열 ${doc.cursorColumn}$sel", color = colors.statusBarFg, fontSize = 11.sp, maxLines = 1)
    }
}

/** Editor and terminal together; the sash between them can be dragged. */
@Composable
private fun SplitPanes(vm: IdeViewModel, beside: Boolean) {
    val colors = LocalVsColors.current
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val total = if (beside) maxWidth else maxHeight
        val panelVisible = vm.panelOpen
        val maximized = panelVisible && vm.panelMaximized
        val sash = @Composable {
            Box(
                (if (beside) Modifier.fillMaxHeight().width(10.dp) else Modifier.fillMaxWidth().height(10.dp))
                    .background(colors.panelBg)
                    .draggable(
                        orientation = if (beside) Orientation.Horizontal else Orientation.Vertical,
                        state = rememberDraggableState { delta ->
                            val deltaFraction = with(density) { delta.toDp() } / total
                            vm.panelFraction = (vm.panelFraction - deltaFraction).coerceIn(0.15f, 0.85f)
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    (if (beside) Modifier.width(3.dp).height(36.dp) else Modifier.width(36.dp).height(3.dp))
                        .background(colors.panelBorder),
                )
            }
        }
        val content = @Composable { editorModifier: Modifier, panelModifier: Modifier ->
            if (!maximized) EditorPane(vm, editorModifier)
            if (panelVisible) {
                if (!maximized) sash()
                PanelPane(vm, panelModifier)
            }
        }
        if (beside) {
            Row(Modifier.fillMaxSize()) {
                content(
                    Modifier.weight(1f).fillMaxHeight(),
                    (if (maximized) Modifier.weight(1f) else Modifier.width(total * vm.panelFraction)).fillMaxHeight(),
                )
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                content(
                    Modifier.weight(1f).fillMaxWidth(),
                    (if (maximized) Modifier.weight(1f) else Modifier.height(total * vm.panelFraction)).fillMaxWidth(),
                )
            }
        }
    }
}

/** 편집기 | 터미널: which of the two fills the screen in the switched layout. */
@Composable
private fun ViewSwitcher(vm: IdeViewModel) {
    val colors = LocalVsColors.current
    val running = vm.runner.isRunning
    Row(
        Modifier
            .fillMaxWidth()
            .height(40.dp)
            .background(colors.panelBg)
            .drawBehind { drawLine(colors.panelBorder, Offset(0f, 0f), Offset(size.width, 0f), 1f) },
    ) {
        SwitcherTab(
            icon = Codicon.CODE,
            label = "편집기",
            detail = vm.activeDoc?.name,
            selected = !vm.panelOpen,
            modifier = Modifier.weight(1f),
        ) { vm.panelOpen = false }
        SwitcherTab(
            icon = Codicon.TERMINAL,
            label = "터미널",
            detail = when {
                running -> "실행 중"
                vm.runner.tabs.isNotEmpty() -> "${vm.runner.tabs.size}개"
                else -> null
            },
            selected = vm.panelOpen,
            highlight = running,
            modifier = Modifier.weight(1f),
        ) { vm.panelOpen = true }
    }
}

@Composable
private fun SwitcherTab(
    icon: Char,
    label: String,
    detail: String?,
    selected: Boolean,
    modifier: Modifier,
    highlight: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = LocalVsColors.current
    val fg = if (selected) colors.panelTitleActiveFg else colors.panelTitleInactiveFg
    Row(
        modifier
            .fillMaxHeight()
            .clickable(onClick = onClick)
            .drawBehind {
                if (selected) drawLine(colors.panelTitleActiveBorder, Offset(0f, 1f), Offset(size.width, 1f), 2.dp.toPx())
            }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
    ) {
        CodiconIcon(icon, tint = fg, size = 16.dp)
        Spacer(Modifier.width(6.dp))
        Text(label, color = fg, fontSize = 13.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1)
        if (detail != null) {
            Spacer(Modifier.width(6.dp))
            if (highlight) {
                Box(Modifier.width(6.dp).height(6.dp).background(RunningGreen, androidx.compose.foundation.shape.CircleShape))
                Spacer(Modifier.width(4.dp))
            }
            Text(
                detail,
                color = if (highlight) RunningGreen else colors.descriptionFg,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
    }
}

private val RunningGreen = androidx.compose.ui.graphics.Color(0xFF89D185)
