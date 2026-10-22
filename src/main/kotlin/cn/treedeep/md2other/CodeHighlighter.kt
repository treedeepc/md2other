package cn.treedeep.md2other

import org.jsoup.nodes.Entities

/**
 * 轻量级代码词法高亮器，输出带 CSS 类名的安全 HTML。
 *
 * 不追求完整语法分析，只在导出场景下稳定区分注释、字符串、数字、关键字和函数名。
 */
internal class CodeHighlighter {
    fun highlight(source: String, language: String): String {
        val family = familyOf(language)
        if (family == Family.PLAIN) return Entities.escape(source)

        val keywords = keywordsFor(family)
        val output = StringBuilder(source.length)
        var index = 0
        while (index < source.length) {
            when {
                family.supportsBlockComments && source.startsWith("/*", index) ->
                    index = appendDelimited(source, index, index, "*/", "code-comment", output)

                family.supportsSlashComments && source.startsWith("//", index) -> {
                    val end = source.indexOf('\n', index).let { if (it < 0) source.length else it }
                    appendSpan(output, "code-comment", source.substring(index, end))
                    index = end
                }

                family == Family.SHELL && source[index] == '#' && isShellCommentStart(source, index) -> {
                    val end = source.indexOf('\n', index).let { if (it < 0) source.length else it }
                    appendSpan(output, "code-comment", source.substring(index, end))
                    index = end
                }

                source[index] == '"' || source[index] == '\'' || source[index] == '`' -> {
                    val delimiter = if (family == Family.KOTLIN && source.startsWith("\"\"\"", index)) {
                        "\"\"\""
                    } else {
                        source[index].toString()
                    }
                    val end = quotedEnd(source, index, delimiter)
                    val next = source.indexOfFirstNonWhitespace(end)
                    // JSON 中后面紧跟冒号的字符串视为对象键，其余字符串使用普通字符串颜色。
                    val css = if (family == Family.JSON && next < source.length && source[next] == ':') {
                        "code-key"
                    } else {
                        "code-string"
                    }
                    appendSpan(output, css, source.substring(index, end))
                    index = end
                }

                family == Family.KOTLIN && source[index] == '@' -> {
                    val end = identifierEnd(source, index + 1)
                    if (end > index + 1) {
                        appendSpan(output, "code-annotation", source.substring(index, end))
                        index = end
                    } else {
                        output.append('@')
                        index++
                    }
                }

                family == Family.SHELL && source[index] == '$' -> {
                    val end = variableEnd(source, index + 1)
                    appendSpan(output, "code-variable", source.substring(index, end))
                    index = end
                }

                source[index].isDigit() -> {
                    val end = numberEnd(source, index)
                    appendSpan(output, "code-number", source.substring(index, end))
                    index = end
                }

                source[index].isIdentifierStart() -> {
                    val end = identifierEnd(source, index)
                    val word = source.substring(index, end)
                    // 按关键字、字面量、函数调用、类型名的优先级选择样式。
                    val css = when {
                        word in keywords -> "code-keyword"
                        word == "true" || word == "false" || word == "null" -> "code-literal"
                        source.indexOfFirstNonWhitespace(end).let {
                            it < source.length && source[it] == '('
                        } -> "code-function"
                        word.first().isUpperCase() &&
                            word.drop(1).any(Char::isLowerCase) -> "code-type"
                        else -> null
                    }
                    if (css == null) {
                        output.append(Entities.escape(word))
                    } else {
                        appendSpan(output, css, word)
                    }
                    index = end
                }

                else -> {
                    output.append(Entities.escape(source[index].toString()))
                    index++
                }
            }
        }
        return output.toString()
    }

    private fun appendDelimited(
        source: String,
        contentStart: Int,
        openStart: Int,
        delimiter: String,
        css: String,
        output: StringBuilder,
    ): Int {
        val close = source.indexOf(delimiter, contentStart)
        val end = if (close < 0) source.length else close + delimiter.length
        appendSpan(output, css, source.substring(openStart, end))
        return end
    }

    private fun quotedEnd(source: String, start: Int, delimiter: String): Int {
        var index = start + delimiter.length
        while (index < source.length) {
            if (source.startsWith(delimiter, index)) return index + delimiter.length
            if (source[index] == '\\' && delimiter.length == 1) {
                index = (index + 2).coerceAtMost(source.length)
            } else {
                index++
            }
        }
        return source.length
    }

    private fun variableEnd(source: String, start: Int): Int {
        if (start >= source.length) return start
        if (source[start] == '{') {
            val end = source.indexOf('}', start)
            return if (end < 0) source.length else end + 1
        }
        return identifierEnd(source, start)
    }

    private fun numberEnd(source: String, start: Int): Int {
        var index = start
        while (index < source.length) {
            val char = source[index]
            if (!char.isLetterOrDigit() && char !in "._xX") break
            index++
        }
        return index
    }

    private fun identifierEnd(source: String, start: Int): Int {
        var index = start
        while (index < source.length && source[index].isIdentifierPart()) index++
        return index
    }

    private fun String.indexOfFirstNonWhitespace(start: Int): Int {
        var index = start
        while (index < length && this[index].isWhitespace()) index++
        return index
    }

    private fun isShellCommentStart(source: String, index: Int): Boolean {
        if (index == 0) return true
        val previous = source[index - 1]
        return previous.isWhitespace() || previous in ";|&("
    }

    private fun Char.isIdentifierStart(): Boolean =
        this == '_' || isLetter()

    private fun Char.isIdentifierPart(): Boolean =
        this == '_' || isLetterOrDigit()

    private fun appendSpan(output: StringBuilder, css: String, text: String) {
        output.append("<span class=\"").append(css).append("\">")
        output.append(Entities.escape(text))
        output.append("</span>")
    }

    private fun familyOf(language: String): Family = when (language.lowercase()) {
        // 同一语法家族复用规则，避免为每种别名单独实现。
        "kotlin", "kt", "kts" -> Family.KOTLIN
        "java" -> Family.JAVA
        "json", "json5" -> Family.JSON
        "bash", "sh", "shell", "zsh" -> Family.SHELL
        else -> Family.PLAIN
    }

    private fun keywordsFor(family: Family): Set<String> = when (family) {
        Family.KOTLIN -> KOTLIN_KEYWORDS
        Family.JAVA -> JAVA_KEYWORDS
        Family.JSON -> JSON_KEYWORDS
        Family.SHELL -> SHELL_KEYWORDS
        Family.PLAIN -> emptySet()
    }

    private enum class Family(
        val supportsSlashComments: Boolean,
        val supportsBlockComments: Boolean,
    ) {
        KOTLIN(true, true),
        JAVA(true, true),
        JSON(false, false),
        SHELL(false, false),
        PLAIN(false, false),
    }

    private companion object {
        val KOTLIN_KEYWORDS = setOf(
            "as", "break", "by", "catch", "class", "companion", "continue", "data",
            "do", "else", "enum", "finally", "for", "fun", "if", "import", "in",
            "inline", "interface", "internal", "is", "object", "override", "package",
            "private", "protected", "public", "return", "sealed", "suspend", "throw",
            "try", "val", "var", "when", "while",
        )
        val JAVA_KEYWORDS = setOf(
            "break", "case", "catch", "class", "continue", "default", "do", "else",
            "enum", "extends", "final", "finally", "for", "if", "implements", "import",
            "interface", "new", "package", "private", "protected", "public", "return",
            "static", "switch", "throw", "throws", "try", "void", "while",
        )
        val JSON_KEYWORDS = setOf("true", "false", "null")
        val SHELL_KEYWORDS = setOf(
            "case", "cd", "do", "done", "echo", "elif", "else", "esac", "exit",
            "export", "fi", "for", "function", "gradle", "gradlew", "if", "in",
            "local", "pwd", "return", "set", "then", "unset", "while",
        )
    }
}
