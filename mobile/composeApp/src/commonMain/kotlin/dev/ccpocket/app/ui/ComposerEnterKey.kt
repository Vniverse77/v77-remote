package dev.ccpocket.app.ui

import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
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
 * One action per physical Enter press. Compose's common KeyEvent has no "repeat" flag, so a held key (the OS
 * auto-repeat sends KeyDown over and over) is told apart by state: a KeyDown while the key is already down is a
 * repeat. The flag is cleared by KeyUp, and also expires after [staleMs] without any event so a KeyUp lost to a
 * focus change can never leave Enter dead.
 */
class EnterPressGuard(private val now: () -> Long = { enterClockOrigin.elapsedNow().inWholeMilliseconds }, private val staleMs: Long = 1_000L) {
    private var down = false
    private var last = 0L

    /** True for the first KeyDown of a press; false for its auto-repeats. */
    fun firstDown(): Boolean {
        val t = now()
        val repeat = down && t - last < staleMs
        down = true; last = t
        return !repeat
    }

    fun up() { down = false }
}

private val enterClockOrigin = kotlin.time.TimeSource.Monotonic.markNow()

/**
 * The shared Enter modifier (composer and the waiting screen's field): Enter sends, Shift+Enter calls [onNewline],
 * an IME composition ([composing]) and Ctrl/Alt/Meta shortcuts pass through, and a held key acts once per press.
 * A no-op when [enterSends] is false.
 */
fun Modifier.enterSendsKey(enterSends: Boolean, composing: () -> Boolean, onNewline: () -> Unit, onSend: () -> Unit): Modifier =
    if (!enterSends) this else composed {
        val guard = remember { EnterPressGuard() }
        onPreviewKeyEvent { e: KeyEvent ->
            val isEnter = e.key == Key.Enter || e.key == Key.NumPadEnter
            if (isEnter && e.type == KeyEventType.KeyUp) { guard.up(); return@onPreviewKeyEvent false }
            val action = enterKeyAction(
                isEnterDown = e.type == KeyEventType.KeyDown && isEnter,
                shift = e.isShiftPressed,
                ctrlAltMeta = e.isCtrlPressed || e.isAltPressed || e.isMetaPressed,
                composing = composing(),
                enterSends = true,
            )
            if (action == EnterKeyAction.PassThrough) return@onPreviewKeyEvent false
            if (!guard.firstDown()) return@onPreviewKeyEvent true // auto-repeat of a press already handled: swallow it
            when (action) {
                EnterKeyAction.Send -> onSend()
                else -> onNewline()
            }
            true
        }
    }

/**
 * Applies [enterKeyAction] to the composer field. [onSend] runs on a plain Enter; Shift+Enter writes a
 * newline into [composer] at the caret. A no-op modifier when [enterSends] is false.
 */
fun Modifier.composerEnterKey(composer: ComposerState, enterSends: Boolean, onSend: () -> Unit): Modifier =
    enterSendsKey(enterSends, composing = { composer.composing }, onNewline = {
        val sel = composer.selection
        composer.update(composer.text.replaceRange(sel.min, sel.max, "\n"), TextRange(sel.min + 1))
    }, onSend = onSend)
