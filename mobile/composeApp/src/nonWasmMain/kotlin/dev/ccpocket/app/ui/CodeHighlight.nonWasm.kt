package dev.ccpocket.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import dev.ccpocket.app.theme.Tok
import dev.snipme.highlights.Highlights
import dev.snipme.highlights.model.BoldHighlight
import dev.snipme.highlights.model.ColorHighlight
import dev.snipme.highlights.model.SyntaxLanguage
import dev.snipme.highlights.model.SyntaxTheme

internal actual fun libraryHighlight(code: String, key: String): AnnotatedString? {
    val language = libraryLanguage(key) ?: return null
    return runCatching {
        val spans = Highlights.Builder()
            .code(code)
            .language(language)
            .theme(pocketSyntaxTheme())
            .build()
            .getHighlights()
        buildAnnotatedString {
            append(code)
            for (h in spans) {
                val start = h.location.start.coerceIn(0, code.length)
                val end = h.location.end.coerceIn(start, code.length)
                if (start >= end) continue
                when (h) {
                    is ColorHighlight -> addStyle(SpanStyle(color = Color(0xFF000000.toInt() or h.rgb)), start, end)
                    is BoldHighlight -> addStyle(SpanStyle(fontWeight = FontWeight.Bold), start, end)
                }
            }
        }
    }.getOrNull()
}

private fun rgb(c: Color) = c.toArgb() and 0xFFFFFF

private fun pocketSyntaxTheme() = SyntaxTheme(
    key = if (Tok.current.dark) "pocket-dark" else "pocket-light",
    code = rgb(Tok.tx2),
    keyword = rgb(Tok.accent),
    string = rgb(Tok.ok),
    literal = rgb(Tok.warn),
    comment = rgb(Tok.muted),
    metadata = rgb(Tok.info),
    multilineComment = rgb(Tok.muted),
    punctuation = rgb(Tok.tx2),
    mark = rgb(Tok.tx2),
)

private fun libraryLanguage(key: String): SyntaxLanguage? = when (key) {
    "c", "h" -> SyntaxLanguage.C
    "cpp", "c++", "cc", "cxx", "hpp", "objc", "objective-c", "m" -> SyntaxLanguage.CPP
    "dart" -> SyntaxLanguage.DART
    "java" -> SyntaxLanguage.JAVA
    "kotlin", "kt", "kts" -> SyntaxLanguage.KOTLIN
    "rust", "rs" -> SyntaxLanguage.RUST
    "csharp", "cs", "c#" -> SyntaxLanguage.CSHARP
    "coffeescript", "coffee" -> SyntaxLanguage.COFFEESCRIPT
    "javascript", "js", "jsx", "mjs", "cjs" -> SyntaxLanguage.JAVASCRIPT
    "perl", "pl" -> SyntaxLanguage.PERL
    "python", "py", "python3" -> SyntaxLanguage.PYTHON
    "ruby", "rb" -> SyntaxLanguage.RUBY
    "shell", "sh", "bash", "zsh", "shellscript", "console" -> SyntaxLanguage.SHELL
    "swift" -> SyntaxLanguage.SWIFT
    "typescript", "ts", "tsx" -> SyntaxLanguage.TYPESCRIPT
    "go", "golang" -> SyntaxLanguage.GO
    "php" -> SyntaxLanguage.PHP
    else -> null
}
