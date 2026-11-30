package app.pocketcode.ui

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.pocketcode.IdeViewModel
import app.pocketcode.packages.PyPackages
import app.pocketcode.packages.PyPiInfo
import app.pocketcode.packages.Suggestion
import app.pocketcode.ui.theme.LocalVsColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** What a PyPI search shows: nothing yet, looking, a result, not found, or a network problem. */
private sealed class Lookup {
    data object Idle : Lookup()
    data object Searching : Lookup()
    data class Found(val info: PyPiInfo) : Lookup()
    data class NotFound(val name: String) : Lookup()
    data class Failed(val message: String) : Lookup()
}

/**
 * Python packages, laid out like VS Code's Extensions view: a search box for PyPI, the installed
 * packages, and suggestions. Installing runs pip in a terminal tab; the button shows progress.
 */
@Composable
fun PackagesView(vm: IdeViewModel) {
    val colors = LocalVsColors.current
    var query by remember { mutableStateOf("") }
    var lookup by remember { mutableStateOf<Lookup>(Lookup.Idle) }
    LaunchedEffect(Unit) { vm.refreshPackages() }
    // Look the typed name up on PyPI once typing pauses.
    LaunchedEffect(query) {
        val q = query.trim()
        if (q.isEmpty()) {
            lookup = Lookup.Idle
            return@LaunchedEffect
        }
        delay(600)
        lookup = Lookup.Searching
        lookup = try {
            withContext(Dispatchers.IO) { PyPackages.lookup(q) }?.let { Lookup.Found(it) } ?: Lookup.NotFound(q)
        } catch (e: Exception) {
            Lookup.Failed(e.message ?: e.javaClass.simpleName)
        }
    }

    Dialog(onDismissRequest = { vm.dialog = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(colors.sideBarBg).systemBarsPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 720.dp).fillMaxSize()) {
                Row(Modifier.fillMaxWidth().height(44.dp).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    CodiconIcon(Codicon.EXTENSIONS, tint = colors.sideBarFg, size = 18.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Python 패키지", color = colors.sideBarFg, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    ToolButton(Codicon.TERMINAL, "pip 출력 보기", { vm.showPipOutput() }, size = 40.dp, iconSize = 18.dp)
                    ToolButton(Codicon.REFRESH, "새로 고침", { vm.refreshPackages() }, size = 40.dp, iconSize = 18.dp)
                    ToolButton(Codicon.CLOSE, "닫기", { vm.dialog = null }, size = 40.dp, iconSize = 18.dp)
                }
                SearchBox(query) { query = it }
                LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                    if (query.isNotBlank()) {
                        item { Header("PyPI 검색") }
                        item { LookupResult(vm, lookup) }
                        val q = query.trim().lowercase()
                        val matches = (PyPackages.suggestions + PyPackages.androidBuildSuggestions)
                            .filter { it.name.contains(q) || it.description.lowercase().contains(q) }
                        if (matches.isNotEmpty()) {
                            item { Header("추천 중에서") }
                            items(matches, key = { "m:" + it.name }) { SuggestionCard(vm, it) }
                        }
                    } else {
                        val installed = vm.installedPackages.toList()
                        item { Header("설치됨 (${installed.size})") }
                        if (installed.isEmpty()) {
                            item {
                                Text(
                                    "아직 설치한 패키지가 없어요. 아래 추천에서 고르거나 위에서 이름으로 찾아보세요. " +
                                        "터미널(셸)에서 pip install 이름 으로 설치해도 여기에 나와요.",
                                    color = colors.descriptionFg, fontSize = 12.sp, lineHeight = 17.sp,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                                )
                            }
                        }
                        items(installed, key = { "i:" + it.name }) { p ->
                            PackageCard(
                                vm, p.name, p.summary.ifBlank { "설명 없음" },
                                version = p.version,
                                badge = if (p.requested) null else "다른 패키지가 함께 설치함",
                                installed = true,
                            )
                        }
                        item { Header("추천 (어디서나 설치돼요)") }
                        items(PyPackages.suggestions, key = { "s:" + it.name }) { SuggestionCard(vm, it) }
                        item { Header("안드로이드용 빌드가 필요한 패키지") }
                        item { AndroidIndexSwitch(vm) }
                        items(PyPackages.androidBuildSuggestions, key = { "a:" + it.name }) { SuggestionCard(vm, it) }
                        item { Spacer(Modifier.height(24.dp)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchBox(query: String, onChange: (String) -> Unit) {
    val colors = LocalVsColors.current
    Box(
        Modifier
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .fillMaxWidth()
            .background(colors.inputBg, RoundedCornerShape(3.dp))
            .border(1.dp, colors.inputBorder, RoundedCornerShape(3.dp))
            .padding(horizontal = 8.dp, vertical = 9.dp),
    ) {
        if (query.isEmpty()) Text("PyPI에서 패키지 이름으로 찾기 (예: requests)", color = colors.inputPlaceholderFg, fontSize = 14.sp)
        BasicTextField(
            value = query,
            onValueChange = onChange,
            singleLine = true,
            textStyle = TextStyle(color = colors.inputFg, fontSize = 14.sp),
            cursorBrush = SolidColor(colors.inputFg),
            keyboardOptions = KeyboardOptions(
                imeAction = ImeAction.Search,
                autoCorrectEnabled = false,
                capitalization = KeyboardCapitalization.None,
            ),
            keyboardActions = KeyboardActions(onSearch = {}),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun Header(text: String) {
    SectionLabel(text, Modifier.padding(top = 14.dp, bottom = 4.dp))
}

@Composable
private fun LookupResult(vm: IdeViewModel, lookup: Lookup) {
    val colors = LocalVsColors.current
    when (lookup) {
        Lookup.Idle, Lookup.Searching -> Text(
            "찾는 중...", color = colors.descriptionFg, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
        )
        is Lookup.NotFound -> Text(
            "PyPI에 '${lookup.name}' 패키지가 없어요. 이름을 정확히 입력해 주세요 (PyPI는 이름으로만 찾을 수 있어요).",
            color = colors.descriptionFg, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
        )
        is Lookup.Failed -> Text(
            "PyPI에 연결하지 못했어요: ${lookup.message}", color = colors.errorFg, fontSize = 13.sp,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
        )
        is Lookup.Found -> {
            val info = lookup.info
            val installed = vm.installedPackages.firstOrNull { PyPackages.normalize(it.name) == PyPackages.normalize(info.name) }
            PackageCard(
                vm, info.name, info.summary.ifBlank { "설명 없음" },
                version = installed?.version ?: info.version,
                latest = info.version.takeIf { installed != null && installed.version != it },
                badge = if (info.pureWheel) null else "C 코드가 있어요: 안드로이드용 빌드가 없으면 설치가 안 될 수 있어요",
                installed = installed != null,
                homePage = info.homePage,
            )
        }
    }
}

@Composable
private fun SuggestionCard(vm: IdeViewModel, s: Suggestion) {
    PackageCard(
        vm, s.name, s.description,
        version = vm.installedPackages.firstOrNull { PyPackages.normalize(it.name) == PyPackages.normalize(s.name) }?.version,
        badge = if (s.needsAndroidBuild) "실험 중: 설치는 되지만 불러오기(import)가 아직 안 될 수 있어요" else null,
        installed = vm.isInstalled(s.name),
    )
}

@Composable
private fun AndroidIndexSwitch(vm: IdeViewModel) {
    val colors = LocalVsColors.current
    Row(
        Modifier.fillMaxWidth().clickable { vm.settings.pipAndroidIndex = !vm.settings.pipAndroidIndex }.padding(horizontal = 14.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("안드로이드용 빌드 저장소(Chaquopy) 함께 쓰기", color = colors.sideBarFg, fontSize = 13.sp)
            Text(
                "C 코드가 든 패키지는 휴대폰에서 컴파일할 수 없어서, 미리 안드로이드용으로 빌드해 둔 저장소에서 받아요. " +
                    "저장소에 없는 패키지나 버전은 설치되지 않아요. 켜면 모든 설치가 이 저장소도 함께 확인해요(느릴 수 있어요). 아직 실험 중이에요.",
                color = colors.descriptionFg, fontSize = 11.sp, lineHeight = 15.sp,
            )
        }
        Switch(
            checked = vm.settings.pipAndroidIndex,
            onCheckedChange = { vm.settings.pipAndroidIndex = it },
            colors = SwitchDefaults.colors(checkedTrackColor = colors.buttonBg, checkedThumbColor = colors.buttonFg),
        )
    }
}

/** One package, like an entry in VS Code's extension list. */
@Composable
private fun PackageCard(
    vm: IdeViewModel,
    name: String,
    description: String,
    version: String?,
    badge: String?,
    installed: Boolean,
    latest: String? = null,
    homePage: String? = null,
) {
    val colors = LocalVsColors.current
    val uri = LocalUriHandler.current
    val busy = vm.packageBusy[PyPackages.normalize(name)]
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = homePage != null) { homePage?.let { runCatching { uri.openUri(it) } } }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            Modifier.size(38.dp).background(colors.inputBg, RoundedCornerShape(6.dp)),
            contentAlignment = Alignment.Center,
        ) {
            CodiconIcon(Codicon.PACKAGE, tint = if (installed) colors.linkFg else colors.iconFg, size = 22.dp)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, color = colors.sideBarFg, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (version != null) {
                    Spacer(Modifier.width(6.dp))
                    Text("v$version", color = colors.descriptionFg, fontSize = 12.sp, maxLines = 1)
                }
                if (installed) {
                    Spacer(Modifier.width(4.dp))
                    CodiconIcon(Codicon.VERIFIED, tint = colors.linkFg, size = 13.dp)
                }
            }
            Text(description, color = colors.descriptionFg, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (badge != null) {
                Text(badge, color = WarningColor, fontSize = 11.sp, lineHeight = 15.sp, modifier = Modifier.padding(top = 2.dp))
            }
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                when {
                    busy != null -> {
                        CodiconIcon(Codicon.LOADING, tint = colors.linkFg, size = 14.dp)
                        Text(busy, color = colors.linkFg, fontSize = 12.sp)
                        Text(
                            "출력 보기", color = colors.linkFg, fontSize = 12.sp,
                            modifier = Modifier.clickable { vm.showPipOutput() }.padding(4.dp),
                        )
                    }
                    installed -> {
                        if (latest != null) VsSmallButton("v$latest(으)로 업데이트") { vm.installPackage(name, upgrade = true) }
                        VsSmallButton("제거", secondary = true) { vm.uninstallPackage(name) }
                    }
                    else -> VsSmallButton("설치") { vm.installPackage(name) }
                }
            }
        }
    }
}

@Composable
private fun VsSmallButton(text: String, secondary: Boolean = false, onClick: () -> Unit) {
    val colors = LocalVsColors.current
    Text(
        text,
        color = if (secondary) colors.buttonSecondaryFg else colors.buttonFg,
        fontSize = 12.sp,
        maxLines = 1,
        modifier = Modifier
            .background(if (secondary) colors.buttonSecondaryBg else colors.buttonBg, RoundedCornerShape(3.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

private val WarningColor = Color(0xFFCCA700)
