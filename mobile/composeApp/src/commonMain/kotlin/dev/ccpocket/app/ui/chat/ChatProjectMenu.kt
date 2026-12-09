package dev.ccpocket.app.ui.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ccpocket.app.resources.Res
import dev.ccpocket.app.resources.chat_project_add_script
import dev.ccpocket.app.resources.chat_project_host_local
import dev.ccpocket.app.resources.chat_project_init_git
import dev.ccpocket.app.resources.chat_project_menu_cd
import dev.ccpocket.app.resources.chat_project_open_folder
import dev.ccpocket.app.theme.Metric
import dev.ccpocket.app.theme.Tok
import dev.ccpocket.app.theme.tightCenter
import dev.ccpocket.app.ui.LocalWideLayout
import org.jetbrains.compose.resources.stringResource

const val CHAT_PROJECT_MENU_BTN_TAG = "chat-project-menu-btn"
const val CHAT_PROJECT_MENU_CARD_TAG = "chat-project-menu-card"

/** Two-letter uppercase monogram for a project folder name (e.g. "v77-remote" -> "VR", "scratchpad" -> "SC"). */
internal fun projectInitials(name: String): String {
    val clean = name.trim()
    if (clean.isEmpty()) return "PR"
    val parts = clean.split('-', '_', ' ', '.').filter { it.isNotEmpty() }
    val letters = if (parts.size >= 2) {
        "${parts[0].first()}${parts[1].first()}"
    } else {
        clean.filter { it.isLetterOrDigit() }.take(2)
    }
    return letters.uppercase().ifEmpty { clean.take(2).uppercase() }
}

/** Compact project badge shown at the start of the chat header breadcrumb. */
@Composable
fun ProjectInitialsBadge(projectName: String, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier
            .size(22.dp)
            .clip(shape)
            .background(Tok.raised)
            .border(1.dp, Tok.hair, shape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            projectInitials(projectName),
            color = Tok.accent,
            fontFamily = FontFamily.Monospace,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold,
            style = tightCenter(9.5.sp),
            maxLines = 1,
        )
    }
}

/**
 * Header trigger + popover menu for project-level actions:
 * host name header, "Open folder" stub, "Add project script" stub, divider, "Initialize Git" stub.
 */
@Composable
fun ChatProjectMenuButton(
    hostName: String?,
    onStubAction: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val wide = LocalWideLayout.current
    val resolvedHost = hostName?.trim()?.takeIf { it.isNotEmpty() }
        ?: stringResource(Res.string.chat_project_host_local)
    val menuDesc = stringResource(Res.string.chat_project_menu_cd)
    val openFolderLabel = stringResource(Res.string.chat_project_open_folder)
    val addScriptLabel = stringResource(Res.string.chat_project_add_script)
    val initGitLabel = stringResource(Res.string.chat_project_init_git)

    Box(modifier) {
        if (wide) {
            val pillShape = RoundedCornerShape(8.dp)
            Row(
                Modifier
                    .heightIn(min = 34.dp)
                    .clip(pillShape)
                    .background(if (expanded) Tok.raised else Tok.surface)
                    .border(1.dp, if (expanded) Tok.accent.copy(alpha = 0.5f) else Tok.hair, pillShape)
                    .clickable(role = Role.Button) { expanded = !expanded }
                    .testTag(CHAT_PROJECT_MENU_BTN_TAG)
                    .semantics { contentDescription = menuDesc }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(Icons.Rounded.Computer, null, tint = Tok.tx2, modifier = Modifier.size(14.dp))
                Text(
                    resolvedHost,
                    color = Tok.tx,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    style = tightCenter(12.5.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 120.dp),
                )
                Icon(Icons.Rounded.KeyboardArrowDown, null, tint = Tok.muted, modifier = Modifier.size(15.dp))
            }
        } else {
            Box(
                Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button) { expanded = !expanded }
                    .testTag(CHAT_PROJECT_MENU_BTN_TAG)
                    .semantics { contentDescription = menuDesc },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Outlined.FolderOpen,
                    contentDescription = null,
                    tint = if (expanded) Tok.accent else Tok.tx2,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = Tok.surface,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, Tok.hair),
        ) {
            ChatProjectMenuCard(
                hostName = resolvedHost,
                onOpenFolder = { expanded = false; onStubAction(openFolderLabel) },
                onAddScript = { expanded = false; onStubAction(addScriptLabel) },
                onInitGit = { expanded = false; onStubAction(initGitLabel) },
                framed = false,
            )
        }
    }
}

/**
 * The project menu body itself — hosted inside [DropdownMenu] on click, or standalone in previews/screenshots.
 */
@Composable
fun ChatProjectMenuCard(
    hostName: String,
    onOpenFolder: () -> Unit,
    onAddScript: () -> Unit,
    onInitGit: () -> Unit,
    modifier: Modifier = Modifier,
    framed: Boolean = true,
) {
    val shape = RoundedCornerShape(14.dp)
    val frameMod = if (framed) {
        modifier
            .widthIn(min = 230.dp, max = 264.dp)
            .clip(shape)
            .background(Tok.surface)
            .border(1.dp, Tok.hair, shape)
            .padding(vertical = 6.dp)
    } else {
        modifier
            .widthIn(min = 230.dp, max = 264.dp)
            .padding(vertical = 2.dp)
    }
    Column(frameMod.testTag(CHAT_PROJECT_MENU_CARD_TAG)) {
        // Host header row
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(Icons.Rounded.Computer, null, tint = Tok.tx2, modifier = Modifier.size(16.dp))
            Text(
                hostName,
                color = Tok.tx,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium,
                style = tightCenter(13.5.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(Icons.Outlined.Folder, null, tint = Tok.muted, modifier = Modifier.size(16.dp))
        }

        ProjectMenuRow(
            icon = Icons.Outlined.FolderOpen,
            label = stringResource(Res.string.chat_project_open_folder),
            trailingChevron = true,
            onClick = onOpenFolder,
        )
        ProjectMenuRow(
            icon = Icons.Rounded.Add,
            label = stringResource(Res.string.chat_project_add_script),
            trailingChevron = false,
            onClick = onAddScript,
        )

        Box(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp)
                .height(1.dp)
                .background(Tok.hair),
        )

        ProjectMenuRow(
            icon = Icons.Rounded.AccountTree,
            label = stringResource(Res.string.chat_project_init_git),
            trailingChevron = false,
            onClick = onInitGit,
        )
    }
}

@Composable
private fun ProjectMenuRow(
    icon: ImageVector,
    label: String,
    trailingChevron: Boolean,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 38.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(icon, null, tint = Tok.tx2, modifier = Modifier.size(16.dp))
        Text(
            label,
            color = Tok.tx,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Normal,
            style = tightCenter(13.5.sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (trailingChevron) {
            Spacer(Modifier.width(4.dp))
            Icon(Icons.Rounded.KeyboardArrowDown, null, tint = Tok.muted, modifier = Modifier.size(15.dp))
        }
    }
}
