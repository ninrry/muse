package luzzr.muse.domain.model

/** A chapter-title rule that can be shipped in a read-along manifest. */
data class ReadAlongTocRule(
    val name: String,
    val pattern: String
)

data class ReadAlongHeading(
    val title: String,
    val ruleName: String
)

/**
 * Conservative, line-oriented chapter heading detection inspired by the
 * fallback rules used by Legado and Readest. Native EPUB nav/NCX remains the
 * primary source; this engine is only used when an EPUB does not provide one.
 */
object ReadAlongTocRuleEngine {
    private const val MAX_CUSTOM_RULES = 20
    private const val MAX_PATTERN_LENGTH = 200
    private const val MAX_CACHE_ENTRIES = 32
    private val CONSECUTIVE_QUANTIFIERS = Regex("""\+\+|\*\*|\+\*|\*\+|\?\?|\}\{""")
    private val NESTED_QUANTIFIER_GROUP = Regex(
        """\([^)]*(?:\+|\*|\{\s*\d*\s*,)[^)]*\)\s*(?:\+|\*|\{\s*\d+\s*,\s*\})"""
    )
    private val NESTED_ALT_GROUP = Regex(
        """\([^)]*\|[^)]*\)\s*(?:\+|\*|\{\s*\d+\s*,\s*\})"""
    )
    private val BACKREFERENCE_PATTERN = Regex("""\\[1-9]""")

    val defaultRules: List<ReadAlongTocRule> = listOf(
        ReadAlongTocRule(
            name = "中文章节",
            pattern = "^\\s*第[ 　零〇一二三四五六七八九十百千万0-9]+[章节回讲篇话](?:[：:、 　()（）0-9]*[^\\n-]{0,60})?\\s*$"
        ),
        ReadAlongTocRule(
            name = "中文序章与番外",
            pattern = "^\\s*(?:楔子|前言|简介|引言|序言|序章|总论|概论|后记|尾声|番外篇?|外传)(?:[：: 　][^\\n-]{0,60})?\\s*$"
        ),
        ReadAlongTocRule(
            name = "英文章节",
            pattern = "^\\s*(?:chapter|part|section|book|volume|act)\\s+(?:[0-9]+|[ivxlcdm]+)(?:[-：:. 　][^\\n-]{0,60})?\\s*$"
        ),
        ReadAlongTocRule(
            name = "多级数字标题",
            pattern = "^\\s*\\d+(?:\\.\\d+){1,3}[ 　.]?[^\\n]{1,80}\\s*$"
        ),
        ReadAlongTocRule(
            name = "英文序章",
            pattern = "^\\s*(?:prologue|epilogue|foreword|preface|introduction|afterword)(?:[-：:. 　][^\\n-]{0,60})?\\s*$"
        )
    )

    private val compiledDefaultRules: List<Pair<ReadAlongTocRule, Regex>> by lazy {
        defaultRules.mapNotNull { rule ->
            runCatching {
                rule to Regex(rule.pattern, setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE))
            }.getOrNull()
        }
    }

    private val customCacheLock = Any()
    private val customRulesCache = object : LinkedHashMap<List<String>, List<Pair<ReadAlongTocRule, Regex>>>(
        MAX_CACHE_ENTRIES + 1,
        0.75f,
        true
    ) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<List<String>, List<Pair<ReadAlongTocRule, Regex>>>?): Boolean =
            size > MAX_CACHE_ENTRIES
    }

    internal fun isSafePattern(pattern: String): Boolean {
        if (pattern.isBlank() || pattern.length > MAX_PATTERN_LENGTH) return false
        if (CONSECUTIVE_QUANTIFIERS.containsMatchIn(pattern)) return false
        if (NESTED_QUANTIFIER_GROUP.containsMatchIn(pattern)) return false
        if (NESTED_ALT_GROUP.containsMatchIn(pattern)) return false
        if (BACKREFERENCE_PATTERN.containsMatchIn(pattern)) return false
        return true
    }

    fun compile(customPatterns: List<String>): List<Pair<ReadAlongTocRule, Regex>> {
        if (customPatterns.isEmpty()) return compiledDefaultRules
        val normalized = customPatterns.asSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() && isSafePattern(it) }
            .take(MAX_CUSTOM_RULES)
            .toList()
        if (normalized.isEmpty()) return compiledDefaultRules

        synchronized(customCacheLock) {
            customRulesCache[normalized]?.let { return it }
        }

        val custom = normalized.mapIndexedNotNull { index, cleaned ->
            runCatching {
                ReadAlongTocRule("自定义规则 ${index + 1}", cleaned) to Regex(
                    cleaned,
                    setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE)
                )
            }.getOrNull()
        }
        if (custom.isEmpty()) return compiledDefaultRules

        synchronized(customCacheLock) {
            customRulesCache[normalized] = custom
        }
        return custom
    }

    fun match(title: String, customPatterns: List<String> = emptyList()): ReadAlongHeading? {
        val normalized = title.replace(Regex("\\s+"), " ").trim()
        if (normalized.isBlank()) return null
        val rule = compile(customPatterns).firstOrNull { (_, regex) -> regex.matches(normalized) }
        return rule?.first?.let { ReadAlongHeading(normalized, it.name) }
    }

    fun isLikelyHeading(title: String, tagName: String, customPatterns: List<String> = emptyList()): Boolean {
        val normalizedTag = tagName.lowercase()
        if (normalizedTag in setOf("h1", "h2")) return true
        return match(title, customPatterns) != null
    }
}
