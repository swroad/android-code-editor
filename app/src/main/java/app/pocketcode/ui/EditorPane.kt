package app.pocketcode.ui

import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.pocketcode.IdeViewModel
import app.pocketcode.editor.EditorDocument
import app.pocketcode.editor.EditorFactory
import app.pocketcode.editor.LanguageId
import app.pocketcode.editor.MinimapView
import app.pocketcode.editor.PocketCodeEditor
import app.pocketcode.files.FsEntry
import app.pocketcode.ui.theme.LocalVsColors
import io.github.rosemoe.sora.widget.CodeEditor
import io.github.rosemoe.sora.widget.EditorSearcher

/** The editor group: the active document's editor, or the welcome page. */
@Composable
fun EditorPane(vm: IdeViewModel, modifier: Modifier = Modifier) {
    val colors = LocalVsColors.current
    val doc = vm.activeDoc
    Box(modifier.fillMaxSize().background(colors.editorBg)) {
        if (doc == null) {
            WelcomePage(vm)
        } else if (vm.editorReady) {
            key(doc.id) {
                EditorHost(vm, doc)
            }
            if (vm.findOpen) {
                FindWidget(vm, doc, Modifier.align(Alignment.TopEnd))
            }
        }
    }
}

@Composable
private fun EditorHost(vm: IdeViewModel, doc: EditorDocument) {
    val context = LocalContext.current
    val showMinimap = vm.settings.minimap
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = {
            val editor = doc.editor ?: EditorFactory.create(context, doc, vm.settings) { vm.onEdited(it) }.also { doc.editor = it }
            (editor.parent as? ViewGroup)?.removeView(editor)
            FrameLayout(context).apply {
                addView(editor, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            }
        },
        update = { frame -> syncMinimap(frame, doc, showMinimap) },
    )
    // Re-apply settings when they change while this editor is visible.
    val s = vm.settings
    LaunchedEffect(s.fontSize, s.tabSize, s.wordWrap, s.lineNumbers, s.insertSpaces, s.autoComplete, s.pinchZoom, s.stickyScroll, doc.readOnly) {
        doc.editor?.let { EditorFactory.applySettings(context, it, doc, vm.settings) }
    }
}

/** Adds or removes the minimap over the right edge of the editor. */
private fun syncMinimap(frame: FrameLayout, doc: EditorDocument, show: Boolean) {
    val editor = doc.editor as? PocketCodeEditor ?: return
    val existing = (0 until frame.childCount).map { frame.getChildAt(it) }.filterIsInstance<MinimapView>().firstOrNull()
    if (show && existing == null) {
        val width = (52 * frame.resources.displayMetrics.density).toInt()
        frame.addView(
            MinimapView(frame.context, editor),
            FrameLayout.LayoutParams(width, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.TOP or Gravity.END),
        )
    } else if (!show && existing != null) {
        frame.removeView(existing)
        editor.onDrawn = null
    }
}

@Composable
private fun FindWidget(vm: IdeViewModel, doc: EditorDocument, modifier: Modifier) {
    val colors = LocalVsColors.current
    val editor = doc.editor ?: return
    var query by rememberSaveable { mutableStateOf("") }
    var replacement by rememberSaveable { mutableStateOf("") }
    var caseSensitive by rememberSaveable { mutableStateOf(false) }
    var wholeWord by rememberSaveable { mutableStateOf(false) }
    var regex by rememberSaveable { mutableStateOf(false) }
    var counter by remember { mutableIntStateOf(0) }
    val focus = remember { FocusRequester() }

    fun search() {
        val searcher = editor.searcher
        if (query.isEmpty()) {
            searcher.stopSearch()
        } else {
            val type = when {
                regex -> EditorSearcher.SearchOptions.TYPE_REGULAR_EXPRESSION
                wholeWord -> EditorSearcher.SearchOptions.TYPE_WHOLE_WORD
                else -> EditorSearcher.SearchOptions.TYPE_NORMAL
            }
            try {
                searcher.search(query, EditorSearcher.SearchOptions(type, !caseSensitive))
            } catch (e: Exception) {
                searcher.stopSearch()
            }
        }
        counter++
    }

    LaunchedEffect(query, caseSensitive, wholeWord, regex) { search() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    DisposableEffect(editor) {
        onDispose { editor.searcher.stopSearch() }
    }

    Column(
        modifier
            .padding(top = 4.dp, end = 8.dp, start = 8.dp)
            .widthIn(max = 460.dp)
            .background(colors.widgetBg, RoundedCornerShape(4.dp))
            .border(1.dp, colors.widgetBorder, RoundedCornerShape(4.dp))
            .padding(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ToolButton(
                if (vm.findReplaceOpen) Codicon.CHEVRON_DOWN else Codicon.CHEVRON_RIGHT, "바꾸기 펼치기",
                { vm.findReplaceOpen = !vm.findReplaceOpen }, size = 28.dp, enabled = !doc.readOnly,
            )
            FindField(query, { query = it }, "찾기", Modifier.weight(1f).focusRequester(focus), onEnter = {
                editor.searcher.takeIf { it.hasQuery() }?.gotoNext(); counter++
            }) {
                ToolButton(Codicon.CASE_SENSITIVE, "대/소문자 구분", { caseSensitive = !caseSensitive }, size = 24.dp, iconSize = 14.dp, active = caseSensitive)
                ToolButton(Codicon.WHOLE_WORD, "단어 단위로", { wholeWord = !wholeWord }, size = 24.dp, iconSize = 14.dp, active = wholeWord)
                ToolButton(Codicon.REGEX, "정규식 사용", { regex = !regex }, size = 24.dp, iconSize = 14.dp, active = regex)
            }
            val searcher = editor.searcher
            @Suppress("UNUSED_EXPRESSION") counter
            val total = if (searcher.hasQuery()) runCatching { searcher.matchedPositionCount }.getOrDefault(0) else 0
            val current = if (searcher.hasQuery()) runCatching { searcher.currentMatchedPositionIndex }.getOrDefault(-1) else -1
            Text(
                when {
                    query.isEmpty() -> ""
                    total == 0 -> "결과 없음"
                    current >= 0 -> "${current + 1}/$total"
                    else -> "${total}개"
                },
                color = if (query.isNotEmpty() && total == 0) colors.errorFg else colors.descriptionFg,
                fontSize = 12.sp,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            ToolButton(Codicon.ARROW_UP, "이전 찾기", { if (searcher.hasQuery()) searcher.gotoPrevious(); counter++ }, size = 28.dp)
            ToolButton(Codicon.ARROW_DOWN, "다음 찾기", { if (searcher.hasQuery()) searcher.gotoNext(); counter++ }, size = 28.dp)
            ToolButton(Codicon.CLOSE, "닫기", { vm.findOpen = false }, size = 28.dp)
        }
        if (vm.findReplaceOpen && !doc.readOnly) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.width(28.dp))
                FindField(replacement, { replacement = it }, "바꾸기", Modifier.weight(1f), onEnter = {
                    if (editor.searcher.hasQuery()) runCatching { editor.searcher.replaceCurrentMatch(replacement) }
                    counter++
                })
                ToolButton(Codicon.REPLACE, "바꾸기", {
                    if (editor.searcher.hasQuery()) runCatching { editor.searcher.replaceCurrentMatch(replacement) }
                    counter++
                }, size = 28.dp)
                ToolButton(Codicon.REPLACE_ALL, "모두 바꾸기", {
                    if (editor.searcher.hasQuery()) runCatching { editor.searcher.replaceAll(replacement) { counter++ } }
                    counter++
                }, size = 28.dp)
            }
        }
    }
}

@Composable
private fun FindField(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier,
    onEnter: () -> Unit,
    trailing: @Composable () -> Unit = {},
) {
    val colors = LocalVsColors.current
    Row(
        modifier
            .padding(horizontal = 2.dp, vertical = 2.dp)
            .height(30.dp)
            .background(colors.inputBg, RoundedCornerShape(3.dp))
            .border(1.dp, colors.inputBorder, RoundedCornerShape(3.dp))
            .padding(start = 6.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) Text(placeholder, color = colors.inputPlaceholderFg, fontSize = 13.sp)
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = TextStyle(color = colors.inputFg, fontSize = 13.sp),
                cursorBrush = SolidColor(colors.inputFg),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onEnter() }),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        trailing()
    }
}

/** Shown when no editor is open, like VS Code's Welcome page. */
@Composable
private fun WelcomePage(vm: IdeViewModel) {
    val colors = LocalVsColors.current
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 28.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("Pocket Code", color = colors.editorFg, fontSize = 30.sp, fontWeight = FontWeight.Light)
        Text("C · Java · Python · JavaScript · HTML/CSS", color = colors.descriptionFg, fontSize = 14.sp)
        if (!vm.hasStorageAccess) {
            Spacer(Modifier.height(16.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(colors.widgetBg, RoundedCornerShape(6.dp))
                    .border(1.dp, colors.widgetBorder, RoundedCornerShape(6.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("기기의 파일을 열고 바로 저장하려면", color = colors.editorFg, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "'모든 파일 접근'을 허용하면 Pydroid처럼 기기의 폴더를 열고, 원래 파일에 저장하고, 그 폴더에서 바로 실행할 수 있어요.",
                    color = colors.descriptionFg, fontSize = 13.sp, lineHeight = 18.sp,
                )
                app.pocketcode.ui.VsButton("권한 허용", { vm.actions?.requestStorageAccess() }, icon = Codicon.LOCK)
            }
        }
        Spacer(Modifier.height(22.dp))
        Text("시작", color = colors.editorFg, fontSize = 17.sp)
        WelcomeLink(Codicon.NEW_FILE, "새 파일...") { vm.newFileIn(null) }
        WelcomeLink(Codicon.GO_TO_FILE, "파일 열기...") { vm.actions?.pickFile() }
        WelcomeLink(Codicon.FOLDER_OPENED, "폴더 열기...") { vm.actions?.pickFolder() }
        WelcomeLink(Codicon.FILES, "탐색기 보기") { vm.explorerOpen = true }
        WelcomeLink(Codicon.TERMINAL_BASH, "셸 터미널 열기") { vm.runner.newShell() }

        val recent = vm.settings.recentFiles.take(6)
        if (recent.isNotEmpty()) {
            Spacer(Modifier.height(18.dp))
            Text("최근 항목", color = colors.editorFg, fontSize = 17.sp)
            for (key in recent) {
                val path = if (key.startsWith(FsEntry.KEY_FILE)) key.removePrefix(FsEntry.KEY_FILE)
                else android.net.Uri.decode(key.removePrefix(FsEntry.KEY_SAF)).substringAfterLast(':')
                val name = path.substringAfterLast('/')
                Row(
                    Modifier.fillMaxWidth().clickable { vm.openRecent(key) }.padding(vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(name, color = colors.linkFg, fontSize = 14.sp, maxLines = 1)
                    Spacer(Modifier.width(10.dp))
                    Text(path.substringBeforeLast('/'), color = colors.descriptionFg, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        Text("실행", color = colors.editorFg, fontSize = 17.sp)
        Text(
            "파일을 열고 위쪽의 ▶ 버튼을 누르면 아래 터미널에서 실행돼요. 입력(input, scanf, Scanner, prompt)은 터미널을 눌러 바로 치거나, 입력 칸에 적고 보내면 돼요. HTML 파일은 ▶ 대신 미리보기로 열려요.",
            color = colors.descriptionFg,
            fontSize = 13.sp,
            lineHeight = 19.sp,
        )
        Text(
            "지원: ${LanguageId.entries.filter { it.runnable }.joinToString(", ") { it.displayName }}",
            color = colors.descriptionFg,
            fontSize = 12.sp,
        )
    }
}

@Composable
private fun WelcomeLink(icon: Char, text: String, onClick: () -> Unit) {
    val colors = LocalVsColors.current
    Row(
        Modifier.clickable(onClick = onClick).padding(vertical = 6.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CodiconIcon(icon, tint = colors.linkFg, size = 16.dp)
        Spacer(Modifier.width(8.dp))
        Text(text, color = colors.linkFg, fontSize = 14.sp)
    }
}

/** Runs [block] on the active editor, if any. */
fun IdeViewModel.withEditor(block: (CodeEditor) -> Unit) {
    activeDoc?.editor?.let(block)
}
