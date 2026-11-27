package app.pocketcode.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pocketcode.ui.theme.LocalVsColors

/** A square icon button like the ones in VS Code's toolbars. */
@Composable
fun ToolButton(
    icon: Char,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = LocalVsColors.current.iconFg,
    enabled: Boolean = true,
    size: Dp = 36.dp,
    iconSize: Dp = 16.dp,
    active: Boolean = false,
    onLongClick: (() -> Unit)? = null,
) {
    val colors = LocalVsColors.current
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(5.dp))
            .then(if (active) Modifier.background(colors.inputOptionActiveBg) else Modifier)
            .combinedClickable(
                interactionSource = interaction,
                indication = ripple(bounded = true),
                enabled = enabled,
                onClickLabel = contentDescription,
                onLongClick = onLongClick,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        CodiconIcon(icon, tint = if (enabled) tint else tint.copy(alpha = 0.35f), size = iconSize)
    }
}

/** Primary button in VS Code style. */
@Composable
fun VsButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, secondary: Boolean = false, icon: Char? = null) {
    val colors = LocalVsColors.current
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(if (secondary) colors.buttonSecondaryBg else colors.buttonBg)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            CodiconIcon(icon, tint = if (secondary) colors.buttonSecondaryFg else colors.buttonFg, size = 14.dp)
            Box(Modifier.size(8.dp))
        }
        Text(
            text,
            color = if (secondary) colors.buttonSecondaryFg else colors.buttonFg,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Uppercase section label as in VS Code's side bar. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier, trailing: @Composable RowScope.() -> Unit = {}) {
    val colors = LocalVsColors.current
    Row(
        modifier = modifier.padding(start = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text.uppercase(),
            color = colors.sideBarTitleFg,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.6.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        trailing()
    }
}

class MenuEntry(
    val label: String,
    val icon: Char? = null,
    val shortcut: String? = null,
    val enabled: Boolean = true,
    val dividerBefore: Boolean = false,
    val destructive: Boolean = false,
    val onClick: () -> Unit,
)

/** A dropdown menu styled like VS Code's context menus. */
@Composable
fun VsMenu(expanded: Boolean, onDismiss: () -> Unit, entries: List<MenuEntry>, offset: DpOffset = DpOffset(0.dp, 0.dp)) {
    val colors = LocalVsColors.current
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        offset = offset,
        containerColor = colors.menuBg,
        modifier = Modifier.border(1.dp, colors.menuBorder, RoundedCornerShape(6.dp)),
    ) {
        for (entry in entries) {
            if (entry.dividerBefore) HorizontalDivider(color = colors.menuBorder, modifier = Modifier.padding(vertical = 4.dp))
            DropdownMenuItem(
                text = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            entry.label,
                            fontSize = 13.sp,
                            color = if (entry.destructive) colors.errorFg else colors.menuFg,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (entry.shortcut != null) {
                            Box(Modifier.size(width = 24.dp, height = 1.dp))
                            Text(entry.shortcut, fontSize = 12.sp, color = colors.descriptionFg)
                        }
                    }
                },
                leadingIcon = entry.icon?.let { ic -> { CodiconIcon(ic, tint = colors.menuFg, size = 16.dp) } },
                enabled = entry.enabled,
                onClick = {
                    onDismiss()
                    entry.onClick()
                },
                colors = MenuDefaults.itemColors(textColor = colors.menuFg),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp),
                modifier = Modifier.padding(vertical = 0.dp),
            )
        }
    }
}
