package dev.ccpocket.app.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextRange

/** What the Enter key does in the chat composer. */
enum class EnterKeyAction {
    /** Not ours: the field handles the key (a newline on Android, the IME's own commit while composing). */
    PassThrough,

    /** Send the message (web and desktop). */
    Send,

    /** Insert a newline at the caret (Shift+Enter on web and desktop). */
    Newline,
}

/**
 * The composer's Enter rule, pure so it can be tested without a window. Web and desktop: Enter sends,
 * Shift+Enter is a newline. Android ([enterSends] false) keeps today's behaviour: Enter is a newline and the
 * send button sends. While an IME composition is live ([composing]: Turkish/dead-key accents, CJK) Enter
 * belongs to the IME (it commits the marked text), so it never sends. A held Ctrl/Alt/Meta is a shortcut,
 * not a send.
 */
fun enterKeyAction(
    isEnterDown: Boolean,
    shift: Boolean,
    ctrlAltMeta: Boolean,
    composing: Boolean,
    enterSends: Boolean,
): EnterKeyAction = when {
    !isEnterDown || !enterSends || composing || ctrlAltMeta -> EnterKeyAction.PassThrough
    shift -> EnterKeyAction.Newline
    else -> EnterKeyAction.Send
}

/**
 * Applies [enterKeyAction] to the composer field. [onSend] runs on a plain Enter; Shift+Enter writes a
 * newline into [composer] at the caret. A no-op modifier when [enterSends] is false.
 */
fun Modifier.composerEnterKey(composer: ComposerState, enterSends: Boolean, onSend: () -> Unit): Modifier =
    if (!enterSends) this else onPreviewKeyEvent { e: KeyEvent ->
        val action = enterKeyAction(
            isEnterDown = e.type == KeyEventType.KeyDown && (e.key == Key.Enter || e.key == Key.NumPadEnter),
            shift = e.isShiftPressed,
            ctrlAltMeta = e.isCtrlPressed || e.isAltPressed || e.isMetaPressed,
            composing = composer.composing,
            enterSends = true,
        )
        when (action) {
            EnterKeyAction.PassThrough -> false
            EnterKeyAction.Send -> { onSend(); true }
            EnterKeyAction.Newline -> {
                val sel = composer.selection
                composer.update(composer.text.replaceRange(sel.min, sel.max, "\n"), TextRange(sel.min + 1))
                true
            }
        }
    }
