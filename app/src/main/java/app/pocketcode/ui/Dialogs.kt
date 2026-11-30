package app.pocketcode.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pocketcode.BuildConfig
import app.pocketcode.IdeDialog
import app.pocketcode.IdeViewModel
import app.pocketcode.ui.theme.LocalVsColors
import app.pocketcode.ui.theme.VsThemeId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun IdeDialogs(vm: IdeViewModel) {
    when (val d = vm.dialog) {
        null -> {}
        is IdeDialog.NameInput -> NameInputDialog(vm, d)
        is IdeDialog.Confirm -> ConfirmDialog(vm, d)
        is IdeDialog.UnsavedChanges -> UnsavedDialog(vm, d)
        IdeDialog.Settings -> SettingsDialog(vm)
        IdeDialog.GoToLine -> GoToLineDialog(vm)
        IdeDialog.About -> AboutDialog(vm)
        is IdeDialog.FolderChooser -> FolderChooserDialog(vm, d)
        is IdeDialog.QuickPick -> QuickPickDialog(vm, d.initial)
        IdeDialog.Packages -> PackagesView(vm)
    }
}

@Composable
private fun fieldColors() = LocalVsColors.current.let { c ->
    OutlinedTextFieldDefaults.colors(
        focusedTextColor = c.inputFg,
        unfocusedTextColor = c.inputFg,
        focusedContainerColor = c.inputBg,
        unfocusedContainerColor = c.inputBg,
        focusedBorderColor = c.focusBorder,
        unfocusedBorderColor = c.inputBorder,
        cursorColor = c.inputFg,
    )
}

@Composable
private fun NameInputDialog(vm: IdeViewModel, d: IdeDialog.NameInput) {
    val dot = d.initial.lastIndexOf('.').takeIf { it > 0 } ?: d.initial.length
    var value by remember { mutableStateOf(TextFieldValue(d.initial, TextRange(0, dot))) }
    val focus = remember { FocusRequester() }
    val confirm = {
        val name = value.text.trim()
        if (name.isNotEmpty()) {
            vm.dialog = null
            d.onConfirm(name)
        }
    }
    AlertDialog(
        onDismissRequest = { vm.dialog = null },
        title = { Text(d.title, fontSize = 17.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                d.message?.let {
                    Text(it, color = LocalVsColors.current.descriptionFg, fontSize = 12.sp, lineHeight = 16.sp)
                }
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    singleLine = true,
                    placeholder = { Text("예: main.py") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done, autoCorrectEnabled = false),
                    keyboardActions = KeyboardActions(onDone = { confirm() }),
                    colors = fieldColors(),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
            }
            LaunchedEffect(Unit) { focus.requestFocus() }
        },
        confirmButton = { TextButton(onClick = confirm) { Text(d.confirmLabel) } },
        dismissButton = { TextButton(onClick = { vm.dialog = null }) { Text("취소") } },
    )
}

@Composable
private fun ConfirmDialog(vm: IdeViewModel, d: IdeDialog.Confirm) {
    val colors = LocalVsColors.current
    AlertDialog(
        onDismissRequest = { vm.dialog = null },
        title = { Text(d.title, fontSize = 17.sp) },
        text = { Text(d.message, fontSize = 14.sp) },
        confirmButton = {
            TextButton(onClick = { vm.dialog = null; d.onConfirm() }) {
                Text(d.confirmLabel, color = if (d.destructive) colors.errorFg else colors.linkFg)
            }
        },
        dismissButton = { TextButton(onClick = { vm.dialog = null }) { Text("취소") } },
    )
}

@Composable
private fun UnsavedDialog(vm: IdeViewModel, d: IdeDialog.UnsavedChanges) {
    AlertDialog(
        onDismissRequest = { vm.dialog = null },
        title = { Text("'${d.doc.name}'의 변경 내용을 저장할까요?", fontSize = 16.sp) },
        text = { Text("저장하지 않으면 변경 내용이 사라져요.", fontSize = 14.sp) },
        confirmButton = {
            TextButton(onClick = {
                vm.dialog = null
                vm.save(d.doc) { d.then() }
            }) { Text("저장") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { vm.dialog = null; d.then() }) { Text("저장 안 함") }
                TextButton(onClick = { vm.dialog = null }) { Text("취소") }
            }
        },
    )
}

@Composable
private fun GoToLineDialog(vm: IdeViewModel) {
    val doc = vm.activeDoc ?: run { vm.dialog = null; return }
    val lines = doc.content.lineCount
    var value by remember { mutableStateOf(TextFieldValue("")) }
    val focus = remember { FocusRequester() }
    val go = {
        val line = value.text.trim().toIntOrNull()
        if (line != null) {
            vm.dialog = null
            doc.editor?.let { ed ->
                val target = (line - 1).coerceIn(0, lines - 1)
                ed.setSelection(target, 0)
                ed.ensureSelectionVisible()
            }
        }
    }
    AlertDialog(
        onDismissRequest = { vm.dialog = null },
        title = { Text("줄로 이동", fontSize = 17.sp) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { v -> value = v.copy(text = v.text.filter { it.isDigit() }) },
                singleLine = true,
                placeholder = { Text("1 - $lines") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { go() }),
                colors = fieldColors(),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
            LaunchedEffect(Unit) { focus.requestFocus() }
        },
        confirmButton = { TextButton(onClick = go) { Text("이동") } },
        dismissButton = { TextButton(onClick = { vm.dialog = null }) { Text("취소") } },
    )
}

@Composable
private fun SettingsDialog(vm: IdeViewModel) {
    val s = vm.settings
    val colors = LocalVsColors.current
    AlertDialog(
        onDismissRequest = { vm.dialog = null },
        title = { Text("설정", fontSize = 18.sp) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SettingHeader("색 테마")
                for (theme in VsThemeId.entries) {
                    Row(
                        Modifier.fillMaxWidth().clickable { vm.setTheme(theme) }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CodiconIcon(if (s.themeId == theme.id) Codicon.CHECK else ' ', tint = colors.linkFg, size = 16.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(theme.displayName, fontSize = 14.sp)
                    }
                }
                SwitchSetting("주석을 회색으로", s.grayComments) { vm.setGrayComments(it) }
                SettingHeader("편집기")
                SliderSetting("글꼴 크기", s.fontSize, 9f..28f) { s.fontSize = it; vm.applyEditorSettings() }
                SwitchSetting("자동 줄 바꿈", s.wordWrap) { s.wordWrap = it; vm.applyEditorSettings() }
                SwitchSetting("줄 번호", s.lineNumbers) { s.lineNumbers = it; vm.applyEditorSettings() }
                SwitchSetting("공백으로 들여쓰기 (${s.tabSize}칸)", s.insertSpaces) { s.insertSpaces = it; vm.applyEditorSettings() }
                SwitchSetting("자동 완성", s.autoComplete) { s.autoComplete = it; vm.applyEditorSettings() }
                SwitchSetting("두 손가락으로 확대/축소", s.pinchZoom) { s.pinchZoom = it; vm.applyEditorSettings() }
                SwitchSetting("미니맵 (오른쪽 위 코드 전체 축소 보기)", s.minimap) { s.minimap = it }
                SwitchSetting("스크롤할 때 블록 첫 줄 위에 고정", s.stickyScroll) { s.stickyScroll = it; vm.applyEditorSettings() }
                SwitchSetting("키보드 위 기호 줄", s.symbolBar) { s.symbolBar = it }
                SwitchSetting("볼륨 버튼으로 커서 이동 (− 앞으로, + 뒤로)", s.volumeKeysMoveCursor) { s.volumeKeysMoveCursor = it }
                if (s.volumeKeysMoveCursor) {
                    SwitchSetting("볼륨 버튼 방향 반대로", s.volumeKeysReversed) { s.volumeKeysReversed = it }
                }
                SettingHeader("파일")
                SwitchSetting("자동 저장 (입력 후 1초)", s.autoSave) { s.autoSave = it }
                SettingHeader("터미널")
                SliderSetting("터미널 글꼴 크기", s.terminalFontSize, 8f..24f) { s.terminalFontSize = it }
                SettingHeader("화면")
                Text("편집기와 터미널 배치", fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
                for ((mode, label) in listOf(
                    app.pocketcode.settings.Settings.LAYOUT_AUTO to "자동 (휴대폰은 전환, 태블릿은 분할)",
                    app.pocketcode.settings.Settings.LAYOUT_SWITCH to "항상 전환 (한 번에 하나만 크게)",
                    app.pocketcode.settings.Settings.LAYOUT_SPLIT to "항상 분할 (편집기와 터미널을 함께)",
                )) {
                    Row(
                        Modifier.fillMaxWidth().clickable { s.layoutMode = mode }.padding(vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CodiconIcon(if (s.layoutMode == mode) Codicon.CHECK else ' ', tint = colors.linkFg, size = 16.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(label, fontSize = 14.sp)
                    }
                }
                SwitchSetting("화면 켜짐 유지", s.keepScreenOn) { s.keepScreenOn = it }
            }
        },
        confirmButton = { TextButton(onClick = { vm.dialog = null }) { Text("닫기") } },
    )
}

@Composable
private fun SettingHeader(text: String) {
    val colors = LocalVsColors.current
    Text(text, color = colors.linkFg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp, bottom = 2.dp))
}

@Composable
private fun SwitchSetting(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    val colors = LocalVsColors.current
    Row(Modifier.fillMaxWidth().clickable { onChange(!value) }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Switch(
            checked = value,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = colors.buttonBg, checkedThumbColor = colors.buttonFg),
        )
    }
}

@Composable
private fun SliderSetting(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    val colors = LocalVsColors.current
    Column {
        Text("$label: ${value.toInt()}", fontSize = 14.sp)
        Slider(
            value = value,
            onValueChange = { onChange(kotlin.math.round(it)) },
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = colors.buttonBg, activeTrackColor = colors.buttonBg),
        )
    }
}

@Composable
private fun AboutDialog(vm: IdeViewModel) {
    AlertDialog(
        onDismissRequest = { vm.dialog = null },
        title = { Text("Pocket Code ${BuildConfig.VERSION_NAME}", fontSize = 17.sp) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("안드로이드에서 C, Java, Python, JavaScript를 실행하고 HTML/CSS를 편집하는 코드 에디터예요.", fontSize = 14.sp)
                Text("포함된 오픈 소스:", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "• Sora Editor (LGPL-2.1)\n• VS Code 문법·테마·Codicons (MIT, CC BY 4.0)\n• CPython 3.13 (PSF) – Chaquopy 빌드\n" +
                        "• TinyCC (LGPL-2.1)\n• QuickJS-ng (MIT)\n• Eclipse ECJ (EPL-2.0)\n• D8/R8 (BSD-3)\n• Termux terminal-emulator/view (Apache-2.0)",
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                )
            }
        },
        confirmButton = { TextButton(onClick = { vm.dialog = null }) { Text("닫기") } },
    )
}

@Composable
private fun FolderChooserDialog(vm: IdeViewModel, d: IdeDialog.FolderChooser) {
    val colors = LocalVsColors.current
    var dir by remember { mutableStateOf(d.start.takeIf { it.isDirectory } ?: d.start.parentFile ?: File("/")) }
    var entries by remember { mutableStateOf<List<File>>(emptyList()) }
    LaunchedEffect(dir) {
        entries = withContext(Dispatchers.IO) {
            (dir.listFiles() ?: emptyArray()).filter { it.isDirectory && !it.name.startsWith(".") }.sortedBy { it.name.lowercase() }
        }
    }
    AlertDialog(
        onDismissRequest = { vm.dialog = null },
        title = { Text(d.title, fontSize = 17.sp) },
        text = {
            Column {
                Text(dir.absolutePath, color = colors.descriptionFg, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.padding(4.dp))
                LazyColumn(Modifier.heightIn(max = 340.dp).fillMaxWidth().background(colors.inputBg)) {
                    dir.parentFile?.let { parent ->
                        item {
                            FolderRow(Codicon.ARROW_UP, "..") { dir = parent }
                        }
                    }
                    items(entries, key = { it.absolutePath }) { f ->
                        FolderRow(Codicon.FOLDER, f.name) { dir = f }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                vm.dialog = null
                d.onChosen(dir)
            }) { Text("이 폴더 선택") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = {
                    vm.dialog = IdeDialog.NameInput("새 폴더", "", "만들기") { name ->
                        val created = File(dir, name)
                        created.mkdirs()
                        vm.dialog = d.copy(start = created)
                    }
                }) { Text("새 폴더") }
                TextButton(onClick = { vm.dialog = null }) { Text("취소") }
            }
        },
    )
}

@Composable
private fun FolderRow(icon: Char, name: String, onClick: () -> Unit) {
    val colors = LocalVsColors.current
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CodiconIcon(icon, tint = colors.sideBarFg, size = 16.dp)
        Spacer(Modifier.width(10.dp))
        Text(name, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
