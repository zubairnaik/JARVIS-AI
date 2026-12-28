package com.jarvis.assistant.voice

object WakePhraseMatcher {

    data class MatchResult(
        val matched: Boolean,
        val trailingCommand: String = ""
    )

    private val defaultAliases = listOf(
        "hey jarvis",
        "ok jarvis",
        "hi jarvis",
        "hello jarvis",
        "jarvis",
        "हे जार्विस",
        "जार्विस",
        "सुनो जार्विस"
    )

    fun match(transcript: String, configuredPhrase: String): MatchResult {
        val cleaned = transcript.trim()
        if (cleaned.isEmpty()) return MatchResult(false)

        val lower = cleaned.lowercase()
        val candidates = buildList {
            val custom = configuredPhrase.trim().lowercase()
            if (custom.isNotBlank()) add(custom)
            addAll(defaultAliases)
        }.distinct().sortedByDescending { it.length }

        for (phrase in candidates) {
            val idx = lower.indexOf(phrase)
            if (idx >= 0) {
                val beforeOk = idx == 0 || !lower[idx - 1].isLetterOrDigit()
                val afterPos = idx + phrase.length
                val afterOk = afterPos >= lower.length || !lower[afterPos].isLetterOrDigit()
                if (beforeOk && afterOk) {
                    val trailing = cleaned.substring(afterPos)
                        .trim(' ', ',', '.', ':', '-', '!', '?')
                    return MatchResult(matched = true, trailingCommand = trailing)
                }
            }
        }
        return MatchResult(false)
    }
}
