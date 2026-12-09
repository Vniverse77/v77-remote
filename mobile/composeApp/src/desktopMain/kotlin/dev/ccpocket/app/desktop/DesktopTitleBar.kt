package dev.ccpocket.app.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.window.WindowDraggableArea
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.FrameWindowScope
import dev.ccpocket.app.resources.Res
import dev.ccpocket.app.resources.shell_toggle_bottom_panel
import dev.ccpocket.app.resources.shell_toggle_main_panel
import dev.ccpocket.app.resources.shell_toggle_right_panel
import dev.ccpocket.app.resources.shell_window_close
import dev.ccpocket.app.resources.shell_window_maximize
import dev.ccpocket.app.resources.shell_window_minimize
import dev.ccpocket.app.resources.shell_window_restore
import dev.ccpocket.app.resources.tooltip_next_session
import dev.ccpocket.app.resources.tooltip_prev_session
import dev.ccpocket.app.resources.tooltip_toggle_sidebar
import dev.ccpocket.app.theme.Tok
import dev.ccpocket.app.ui.agentColorForId
import dev.ccpocket.app.ui.agentShortBadgeForId
import org.jetbrains.compose.resources.stringResource

/** Snapshot of what the integrated desktop title bar displays. Pure data so tests/screenshots drive it directly. */
@Immutable
data class DesktopTitleBarState(
    val sidebarCollapsed: Boolean = false,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val mainPanelOpen: Boolean = true,
    val bottomPanelOpen: Boolean = false,
    val rightPanelOpen: Boolean = false,
    val maximized: Boolean = false,
    val breadcrumbProject: String? = null,
    val breadcrumbTitle: String? = null,
    val breadcrumbAgentId: String? = null,
    val showNavControls: Boolean = true,
)

/**
 * Integrated desktop JVM title bar for the undecorated [Window].
 *
 * Uses Compose Desktop's [WindowDraggableArea] on the flexible center strip (with double-click to
 * maximize/restore), leaving interactive buttons and the outer window resize edges unobstructed.
 */
@Composable
fun FrameWindowScope.DesktopTitleBar(
    state: DesktopTitleBarState,
    onToggleSidebar: () -> Unit,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onToggleMainPanel: () -> Unit,
    onToggleBottomPanel: () -> Unit,
    onToggleRightPanel: () -> Unit,
    onMinimize: () -> Unit,
    onToggleMax: () -> Unit,
    onClose: () -> Unit,
) {
    DesktopTitleBarContent(
        state = state,
        onToggleSidebar = onToggleSidebar,
        onBack = onBack,
        onForward = onForward,
        onToggleMainPanel = onToggleMainPanel,
        onToggleBottomPanel = onToggleBottomPanel,
        onToggleRightPanel = onToggleRightPanel,
        onMinimize = onMinimize,
        onToggleMax = onToggleMax,
        onClose = onClose,
        dragArea = { content ->
            WindowDraggableArea(modifier = Modifier.weight(1f).fillMaxHeight()) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) { detectTapGestures(onDoubleTap = { onToggleMax() }) }
                        .testTag("desktop-titlebar-drag"),
                    contentAlignment = Alignment.CenterStart,
                    content = content,
                )
            }
        },
    )
}

/**
 * Pure presentation for the integrated desktop title bar. Used by [DesktopTitleBar] and directly by
 * headless UI tests and screenshot renders (where no [FrameWindowScope] exists).
 */
@Composable
fun DesktopTitleBarContent(
    state: DesktopTitleBarState,
    onToggleSidebar: () -> Unit = {},
    onBack: () -> Unit = {},
    onForward: () -> Unit = {},
    onToggleMainPanel: () -> Unit = {},
    onToggleBottomPanel: () -> Unit = {},
    onToggleRightPanel: () -> Unit = {},
    onMinimize: () -> Unit = {},
    onToggleMax: () -> Unit = {},
    onClose: () -> Unit = {},
    dragArea: @Composable RowScope.(content: @Composable BoxScope.() -> Unit) -> Unit = { content ->
        Box(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .pointerInput(Unit) { detectTapGestures(onDoubleTap = { onToggleMax() }) }
                .testTag("desktop-titlebar-drag"),
            contentAlignment = Alignment.CenterStart,
            content = content,
        )
    },
) {
    Column(Modifier.fillMaxWidth().background(Tok.base).testTag("desktop-titlebar")) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(40.dp)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            // ── Left cluster: sidebar toggle · V77 Remote · back/forward ──
            Row(
                Modifier.then(
                    if (state.showNavControls && !state.sidebarCollapsed) Modifier.width(290.dp)
                    else Modifier,
                ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (state.showNavControls) {
                    TitleBarIconButton(
                        tooltip = stringResource(Res.string.tooltip_toggle_sidebar),
                        shortcut = "⌘\\",
                        active = state.sidebarCollapsed,
                        tag = "titlebar-toggle-sidebar",
                        onClick = onToggleSidebar,
                    ) { tint ->
                        SidebarToggleGlyph(color = tint, collapsed = state.sidebarCollapsed)
                    }
                    Spacer(Modifier.width(6.dp))
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        "V77",
                        color = Tok.tx,
                        fontFamily = Dk.ui,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        style = tightCenter(13.5.sp),
                    )
                    Text(
                        "Remote",
                        color = Tok.tx2,
                        fontFamily = Dk.ui,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Normal,
                        style = tightCenter(13.5.sp),
                    )
                }

                if (state.showNavControls) {
                    Spacer(Modifier.width(6.dp))
                    TitleBarIconButton(
                        tooltip = stringResource(Res.string.tooltip_prev_session),
                        shortcut = "⌘[",
                        enabled = state.canGoBack,
                        tag = "titlebar-back",
                        onClick = onBack,
                    ) { tint ->
                        NavArrowGlyph(left = true, color = tint)
                    }
                    TitleBarIconButton(
                        tooltip = stringResource(Res.string.tooltip_next_session),
                        shortcut = "⌘]",
                        enabled = state.canGoForward,
                        tag = "titlebar-forward",
                        onClick = onForward,
                    ) { tint ->
                        NavArrowGlyph(left = false, color = tint)
                    }
                }
            }

            // ── Draggable middle strip (+ optional quiet breadcrumb) ──
            dragArea {
                if (!state.breadcrumbTitle.isNullOrBlank()) {
                    Row(
                        Modifier.padding(start = 12.dp, end = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        state.breadcrumbAgentId?.takeIf { it.isNotBlank() }?.let { aid ->
                            TitleBarAgentPill(aid)
                        }
                        if (!state.breadcrumbProject.isNullOrBlank()) {
                            Text(
                                state.breadcrumbProject,
                                color = Tok.tx2,
                                fontFamily = Dk.ui,
                                fontSize = 12.5.sp,
                                style = tightCenter(12.5.sp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "/",
                                color = Tok.muted,
                                fontFamily = Dk.ui,
                                fontSize = 12.5.sp,
                                style = tightCenter(12.5.sp),
                            )
                        }
                        Text(
                            state.breadcrumbTitle,
                            color = Tok.tx,
                            fontFamily = Dk.ui,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            style = tightCenter(12.5.sp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            // ── Right cluster: panel toggles + KDE Breeze window controls ──
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                TitleBarIconButton(
                    tooltip = stringResource(Res.string.shell_toggle_main_panel),
                    active = state.mainPanelOpen,
                    tag = "titlebar-toggle-main",
                    onClick = onToggleMainPanel,
                ) { tint ->
                    MainPanelGlyph(color = tint)
                }
                TitleBarIconButton(
                    tooltip = stringResource(Res.string.shell_toggle_bottom_panel),
                    shortcut = "⌘J",
                    active = state.bottomPanelOpen,
                    tag = "titlebar-toggle-bottom",
                    onClick = onToggleBottomPanel,
                ) { tint ->
                    BottomPanelGlyph(color = tint)
                }
                TitleBarIconButton(
                    tooltip = stringResource(Res.string.shell_toggle_right_panel),
                    active = state.rightPanelOpen,
                    tag = "titlebar-toggle-right",
                    onClick = onToggleRightPanel,
                ) { tint ->
                    RightPanelGlyph(color = tint)
                }
            }

            Spacer(Modifier.width(10.dp))

            BreezeWindowControls(
                maximized = state.maximized,
                onMinimize = onMinimize,
                onToggleMax = onToggleMax,
                onClose = onClose,
            )
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Tok.hair.copy(alpha = 0.7f)))
    }
}

/**
 * KDE Breeze-style window controls: thin chevron down (minimize), thin chevron up (maximize/restore),
 * and thin X (close). Subtle neutral hover on min/max; muted warm red hover on close (no pink).
 */
@Composable
internal fun BreezeWindowControls(
    maximized: Boolean = false,
    onMinimize: () -> Unit,
    onToggleMax: () -> Unit,
    onClose: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        BreezeControlButton(
            description = stringResource(Res.string.shell_window_minimize),
            tag = "titlebar-minimize",
            isClose = false,
            onClick = onMinimize,
        ) { tint ->
            BreezeChevronGlyph(down = true, color = tint)
        }
        BreezeControlButton(
            description = stringResource(
                if (maximized) Res.string.shell_window_restore else Res.string.shell_window_maximize,
            ),
            tag = "titlebar-maximize",
            isClose = false,
            onClick = onToggleMax,
        ) { tint ->
            BreezeChevronGlyph(down = false, color = tint)
        }
        BreezeControlButton(
            description = stringResource(Res.string.shell_window_close),
            tag = "titlebar-close",
            isClose = true,
            onClick = onClose,
        ) { tint ->
            BreezeCloseGlyph(color = tint)
        }
    }
}

/** Muted warm red close-button hover tint (zero pink/magenta/rose/fuchsia). */
private val MutedCloseHoverBg = Color(0xFF7D2E27)
private val MutedCloseHoverFg = Color(0xFFF3E2E0)

@Composable
private fun BreezeControlButton(
    description: String,
    tag: String,
    isClose: Boolean,
    onClick: () -> Unit,
    glyph: @Composable (tint: Color) -> Unit,
) {
    val src = remember { MutableInteractionSource() }
    val hovered by src.collectIsHoveredAsState()
    val shape = RoundedCornerShape(6.dp)
    val bg = when {
        hovered && isClose -> MutedCloseHoverBg
        hovered -> Tok.raised
        else -> Color.Transparent
    }
    val tint = when {
        hovered && isClose -> MutedCloseHoverFg
        hovered -> Tok.tx
        else -> Tok.tx2
    }
    Box(
        Modifier
            .size(28.dp)
            .clip(shape)
            .background(bg)
            .hoverable(src)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description }
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        glyph(tint)
    }
}

@Composable
private fun TitleBarIconButton(
    tooltip: String,
    shortcut: String = "",
    enabled: Boolean = true,
    active: Boolean = false,
    tag: String,
    onClick: () -> Unit,
    glyph: @Composable (tint: Color) -> Unit,
) {
    val src = remember { MutableInteractionSource() }
    val hovered by src.collectIsHoveredAsState()
    val shape = RoundedCornerShape(7.dp)
    val bg = when {
        !enabled -> Color.Transparent
        active -> Tok.raised
        hovered -> Tok.raised.copy(alpha = 0.72f)
        else -> Color.Transparent
    }
    val tint = when {
        !enabled -> Tok.muted.copy(alpha = 0.45f)
        active || hovered -> Tok.tx
        else -> Tok.tx2
    }
    val cell = @Composable {
        Box(
            Modifier
                .size(28.dp)
                .clip(shape)
                .background(bg)
                .then(
                    if (active && enabled) Modifier.border(1.dp, Tok.hair.copy(alpha = 0.75f), shape)
                    else Modifier,
                )
                .hoverable(src)
                .then(if (enabled) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
                .semantics { contentDescription = tooltip }
                .testTag(tag),
            contentAlignment = Alignment.Center,
        ) {
            glyph(tint)
        }
    }
    if (!enabled) {
        cell()
    } else {
        DesktopTooltip(tooltip, shortcut) { cell() }
    }
}

@Composable
private fun TitleBarAgentPill(agentId: String) {
    val color = agentColorForId(agentId)
    val shape = RoundedCornerShape(4.dp)
    Box(
        Modifier
            .clip(shape)
            .background(color.copy(alpha = 0.16f))
            .padding(horizontal = 5.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            agentShortBadgeForId(agentId),
            color = color,
            fontFamily = Dk.mono,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold,
            style = tightCenter(9.5.sp),
            maxLines = 1,
        )
    }
}

// ── Thin-line vector glyphs (Canvas) ────────────────────────────────────────────────────────────

@Composable
private fun SidebarToggleGlyph(color: Color, collapsed: Boolean) {
    Canvas(Modifier.size(width = 15.dp, height = 13.dp)) {
        val s = 1.35.dp.toPx()
        val railX = 5.dp.toPx()
        if (collapsed) {
            drawRoundRect(
                color = color.copy(alpha = 0.22f),
                topLeft = Offset(s / 2, s / 2),
                size = Size(railX, size.height - s),
                cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx()),
            )
        }
        drawRoundRect(
            color = color,
            topLeft = Offset(s / 2, s / 2),
            size = Size(size.width - s, size.height - s),
            cornerRadius = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx()),
            style = Stroke(width = s),
        )
        drawLine(color, Offset(railX + s / 2, s / 2), Offset(railX + s / 2, size.height - s / 2), strokeWidth = s)
    }
}

@Composable
private fun NavArrowGlyph(left: Boolean, color: Color) {
    Canvas(Modifier.size(13.dp)) {
        val s = 1.35.dp.toPx()
        val midY = size.height / 2f
        val startX = if (left) size.width - 2.dp.toPx() else 2.dp.toPx()
        val tipX = if (left) 2.5.dp.toPx() else size.width - 2.5.dp.toPx()
        val head = 3.2.dp.toPx()
        val headBackX = if (left) tipX + head else tipX - head
        drawLine(color, Offset(startX, midY), Offset(tipX, midY), strokeWidth = s, cap = StrokeCap.Round)
        drawLine(color, Offset(headBackX, midY - head), Offset(tipX, midY), strokeWidth = s, cap = StrokeCap.Round)
        drawLine(color, Offset(tipX, midY), Offset(headBackX, midY + head), strokeWidth = s, cap = StrokeCap.Round)
    }
}

/** Main/chat panel icon: rounded box with 3 thin horizontal content lines inside. */
@Composable
private fun MainPanelGlyph(color: Color) {
    Canvas(Modifier.size(14.dp)) {
        val s = 1.3.dp.toPx()
        drawRoundRect(
            color = color,
            topLeft = Offset(s / 2, s / 2),
            size = Size(size.width - s, size.height - s),
            cornerRadius = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx()),
            style = Stroke(width = s),
        )
        val x0 = 3.4.dp.toPx()
        val x1 = size.width - 3.4.dp.toPx()
        val ys = listOf(4.2.dp.toPx(), 7.dp.toPx(), 9.8.dp.toPx())
        ys.forEach { y ->
            drawLine(color, Offset(x0, y), Offset(x1, y), strokeWidth = s, cap = StrokeCap.Round)
        }
    }
}

/** Bottom panel icon: rounded box with a horizontal divider line near the bottom. */
@Composable
private fun BottomPanelGlyph(color: Color) {
    Canvas(Modifier.size(14.dp)) {
        val s = 1.3.dp.toPx()
        drawRoundRect(
            color = color,
            topLeft = Offset(s / 2, s / 2),
            size = Size(size.width - s, size.height - s),
            cornerRadius = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx()),
            style = Stroke(width = s),
        )
        val divY = size.height * 0.66f
        drawLine(color, Offset(s / 2, divY), Offset(size.width - s / 2, divY), strokeWidth = s)
    }
}

/** Right side panel icon: rounded box with a vertical divider line on the right third. */
@Composable
private fun RightPanelGlyph(color: Color) {
    Canvas(Modifier.size(14.dp)) {
        val s = 1.3.dp.toPx()
        drawRoundRect(
            color = color,
            topLeft = Offset(s / 2, s / 2),
            size = Size(size.width - s, size.height - s),
            cornerRadius = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx()),
            style = Stroke(width = s),
        )
        val divX = size.width * 0.66f
        drawLine(color, Offset(divX, s / 2), Offset(divX, size.height - s / 2), strokeWidth = s)
    }
}

/** KDE Breeze chevron: down = minimize, up = maximize/restore. */
@Composable
private fun BreezeChevronGlyph(down: Boolean, color: Color) {
    Canvas(Modifier.size(width = 11.dp, height = 7.dp)) {
        val s = 1.4.dp.toPx()
        val padX = 1.dp.toPx()
        val topY = 1.dp.toPx()
        val botY = size.height - 1.dp.toPx()
        val midX = size.width / 2f
        val yEdge = if (down) topY else botY
        val yTip = if (down) botY else topY
        val path = androidx.compose.ui.graphics.Path().apply {
            moveTo(padX, yEdge)
            lineTo(midX, yTip)
            lineTo(size.width - padX, yEdge)
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = s, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

/** KDE Breeze thin X close icon. */
@Composable
private fun BreezeCloseGlyph(color: Color) {
    Canvas(Modifier.size(10.dp)) {
        val s = 1.4.dp.toPx()
        val p = 1.dp.toPx()
        drawLine(color, Offset(p, p), Offset(size.width - p, size.height - p), strokeWidth = s, cap = StrokeCap.Round)
        drawLine(color, Offset(size.width - p, p), Offset(p, size.height - p), strokeWidth = s, cap = StrokeCap.Round)
    }
}
