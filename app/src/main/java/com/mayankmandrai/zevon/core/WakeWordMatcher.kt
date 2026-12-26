package com.mayankmandrai.zevon.core

import java.util.Locale

/**
 * Wake-word gate for ZEVON 24/7 hands-free mode.
 * Only activates when user says a wake phrase ("hi zevon", "hey jarvis", "ok zevon", etc.)
 * so background talking/TV/phone calls are completely ignored!
 */
object WakeWordMatcher {

    data class Result(
        val triggered: Boolean,
        val command: String
    )

    private val WAKE_REGEX = Regex(
        "\\b(?:hi|hey|hello|hlo|ok|okay|oye|sun|suno)?\\s*(?:zevon|zervon|zevan|zavon|zivon|jevon|jivan|jebon|javon|jarvis|jarves|jervis|sevon)\\b[,!.:\\s]*",
        RegexOption.IGNORE_CASE
    )

    fun extract(rawSpoken: String): Result {
        // Normalize Devanagari Hindi wake words first ("हाय ज़ेवॉन", "हे जार्विस")
        val normalized = LocalNlpRouter.normalizeHindiScript(rawSpoken.trim())
        val lower = normalized.lowercase(Locale.ROOT)

        // Require either greeting+name ("hi zevon" / "hey jarvis") OR bare name ("zevon" / "jarvis")
        val match = WAKE_REGEX.find(lower) ?: return Result(triggered = false, command = "")
        val after = normalized.substring(match.range.last + 1).trim()
            .replace(Regex("^[,.!?:\\s]+"), "")
            .trim()
        return Result(triggered = true, command = after)
    }
}
