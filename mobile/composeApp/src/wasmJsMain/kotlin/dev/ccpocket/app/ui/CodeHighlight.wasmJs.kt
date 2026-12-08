package dev.ccpocket.app.ui

import androidx.compose.ui.text.AnnotatedString

private val CLikeKeywords = setOf(
    "fun", "val", "var", "class", "object", "interface", "enum", "sealed", "data", "return", "if", "else",
    "when", "switch", "case", "for", "while", "do", "break", "continue", "try", "catch", "finally", "throw",
    "import", "package", "public", "private", "protected", "internal", "override", "abstract", "final",
    "static", "const", "let", "function", "async", "await", "export", "default", "from", "new", "this",
    "super", "true", "false", "null", "nil", "void", "struct", "impl", "fn", "pub", "mod", "use", "match",
    "mut", "type", "go", "defer", "func", "chan", "select", "suspend", "expect", "actual", "companion",
)
private val PyKeywords = setOf(
    "def", "class", "return", "if", "elif", "else", "for", "while", "break", "continue", "try", "except",
    "finally", "raise", "import", "from", "as", "with", "yield", "lambda", "pass", "in", "is", "not",
    "and", "or", "True", "False", "None", "async", "await",
)
private val ShKeywords = setOf(
    "if", "then", "else", "elif", "fi", "for", "in", "do", "done", "while", "case", "esac", "function",
    "export", "local", "return", "exit", "set", "true", "false",
)

private val CLIKE_SPEC = FallbackSpec(CLikeKeywords, false, listOf("//"), "/*" to "*/")
private val PY_SPEC = FallbackSpec(PyKeywords, false, listOf("#"), null)
private val SH_SPEC = FallbackSpec(ShKeywords, false, listOf("#"), null)

internal actual fun libraryHighlight(code: String, key: String): AnnotatedString? {
    val spec = when (key) {
        "kotlin", "kt", "kts", "java", "c", "h", "cpp", "c++", "cc", "hpp", "js", "javascript", "jsx",
        "ts", "typescript", "tsx", "rust", "rs", "go", "golang", "swift", "dart", "cs", "csharp", "php" -> CLIKE_SPEC
        "python", "py", "python3", "ruby", "rb" -> PY_SPEC
        "sh", "bash", "zsh", "shell", "shellscript" -> SH_SPEC
        else -> return null
    }
    return runCatching { fallbackHighlight(code, spec) }.getOrNull()
}
