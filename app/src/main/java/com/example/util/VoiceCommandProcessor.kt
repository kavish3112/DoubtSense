package com.example.util

enum class VoiceCommand(val description: String) {
    EXPORT_HISTORY("Export history"),
    CLEAR_LIST("Clear saved history list"),
    SWITCH_TO_DARK_MODE("Switch to dark mode"),
    SWITCH_TO_LIGHT_MODE("Switch to light mode"),
    SWITCH_TO_HIGH_CONTRAST("Switch to high contrast mode"),
    OPEN_LIVE_SENSE("Switch to Live Sense"),
    OPEN_ANSWERS("Switch to Answers"),
    OPEN_HISTORY("Open conversation logs"),
    OPEN_SETTINGS("Open settings"),
    STOP_LISTENING("Stop listening"),
    SWITCH_ON_APP("Switch on DoubtSense"),
    READ_LAST_ANSWER("Read latest answer aloud"),
    STOP_SPEAKING("Stop reading aloud"),
    ENABLE_AUTO_READ("Enable automatic read aloud"),
    DISABLE_AUTO_READ("Mute automatic read aloud"),
    ENABLE_FACT_CHECK("Enable verified fact checking"),
    DISABLE_FACT_CHECK("Disable fact checking"),
    MODE_PERSONAL("Switch to Personal Learning mode"),
    MODE_UNIVERSAL("Switch to Universal Conversation mode"),
    MODE_CLASSROOM("Switch to Classroom Intelligence mode"),
    SENSITIVITY_HIGH("Set speech sensitivity to High"),
    SENSITIVITY_BALANCED("Set speech sensitivity to Balanced"),
    SENSITIVITY_FOCUSED("Set speech sensitivity to Focused")
}

data class SectionQueryDirective(
    val section: VoiceTargetSection,
    val query: String,
    val speakAloudImmediately: Boolean = false
)

/**
 * Lightweight voice command recognizer allowing spoken shortcuts and comments such as
 * "Switch on", "Switch to dark mode", "Read the answer aloud", "Enable fact checking",
 * "Open answers", or "Open live sense".
 */
object VoiceCommandProcessor {

    private val questionPrefixRegex = Regex(
        "^(what|why|how|when|where|which|who|whom|whose|explain|define|describe|tell me about|can you explain|could you explain)\\b"
    )

    private val bareReadTargetRegex = Regex(
        "^(it|that|this|the\\s+answer|answer|last\\s+answer|latest\\s+answer|aloud|out\\s+loud)[.?!]*$",
        RegexOption.IGNORE_CASE
    )

    fun parseCommand(transcript: String): VoiceCommand? {
        val rawTrimmed = transcript.trim()
        if (rawTrimmed.isBlank()) return null

        val normalized = rawTrimmed.lowercase()
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (normalized.isBlank()) return null

        // Never intercept actual technical/learning questions as UI commands
        if (rawTrimmed.endsWith("?") || questionPrefixRegex.containsMatchIn(normalized)) {
            return null
        }

        return when {
            normalized.contains("export history") ||
                normalized.contains("export doubts") ||
                normalized.contains("export my history") ||
                normalized.contains("download history") -> VoiceCommand.EXPORT_HISTORY

            normalized.contains("clear list") ||
                normalized.contains("clear history") ||
                normalized.contains("clear saved list") ||
                normalized.contains("delete history") -> VoiceCommand.CLEAR_LIST

            normalized.contains("switch to dark mode") ||
                normalized.contains("enable dark mode") ||
                normalized.contains("turn on dark mode") ||
                normalized.contains("switch on dark mode") ||
                normalized == "dark mode" -> VoiceCommand.SWITCH_TO_DARK_MODE

            normalized.contains("switch to light mode") ||
                normalized.contains("enable light mode") ||
                normalized.contains("turn on light mode") ||
                normalized.contains("switch on light mode") ||
                normalized == "light mode" -> VoiceCommand.SWITCH_TO_LIGHT_MODE

            normalized.contains("high contrast") -> VoiceCommand.SWITCH_TO_HIGH_CONTRAST

            normalized.contains("turn off auto read") ||
                normalized.contains("disable auto read") ||
                normalized.contains("mute auto read") ||
                normalized.contains("turn off tts") ||
                normalized.contains("disable tts") ||
                normalized.contains("turn off read aloud") -> VoiceCommand.DISABLE_AUTO_READ

            normalized.contains("turn on auto read") ||
                normalized.contains("enable auto read") ||
                normalized.contains("auto read on") ||
                normalized.contains("turn on tts") ||
                normalized.contains("enable tts") ||
                normalized.contains("turn on read aloud") -> VoiceCommand.ENABLE_AUTO_READ

            normalized.contains("disable fact check") ||
                normalized.contains("turn off fact check") ||
                normalized.contains("switch off fact check") ||
                normalized.contains("fact check off") ||
                normalized.contains("fact checking off") -> VoiceCommand.DISABLE_FACT_CHECK

            normalized.contains("enable fact check") ||
                normalized.contains("turn on fact check") ||
                normalized.contains("switch on fact check") ||
                normalized.contains("fact check on") ||
                normalized.contains("fact checking on") ||
                normalized.contains("enable verified sources") -> VoiceCommand.ENABLE_FACT_CHECK

            normalized.contains("personal mode") ||
                normalized.contains("personal learning mode") -> VoiceCommand.MODE_PERSONAL

            normalized.contains("universal mode") ||
                normalized.contains("universal conversation mode") -> VoiceCommand.MODE_UNIVERSAL

            normalized.contains("classroom mode") ||
                normalized.contains("classroom intelligence mode") -> VoiceCommand.MODE_CLASSROOM

            normalized.contains("high sensitivity") ||
                normalized.contains("increase sensitivity") ||
                normalized.contains("max sensitivity") -> VoiceCommand.SENSITIVITY_HIGH

            normalized.contains("balanced sensitivity") ||
                normalized.contains("normal sensitivity") ||
                normalized.contains("default sensitivity") ||
                normalized.contains("medium sensitivity") -> VoiceCommand.SENSITIVITY_BALANCED

            normalized.contains("focused sensitivity") ||
                normalized.contains("low sensitivity") ||
                normalized.contains("decrease sensitivity") -> VoiceCommand.SENSITIVITY_FOCUSED

            normalized.contains("stop speaking") ||
                normalized.contains("stop reading") ||
                normalized.contains("stop audio") ||
                normalized.contains("mute speech") ||
                normalized.contains("be quiet") ||
                normalized == "quiet" -> VoiceCommand.STOP_SPEAKING

            normalized == "read aloud" ||
                normalized == "read it aloud" ||
                normalized == "read out loud" ||
                normalized == "speak" ||
                normalized.contains("read the answer") ||
                normalized.contains("read answer") ||
                normalized.contains("read last answer") ||
                normalized.contains("read latest answer") ||
                normalized.contains("speak the answer") ||
                normalized.contains("say the answer") ||
                normalized.contains("read it out") ||
                normalized.contains("read that aloud") -> VoiceCommand.READ_LAST_ANSWER

            normalized == "live sense" ||
                normalized.contains("open live sense") ||
                normalized.contains("switch to live sense") ||
                normalized.contains("switch on live sense") ||
                normalized.contains("turn on live sense") ||
                normalized.contains("activate live sense") ||
                normalized.contains("enable live sense") ||
                normalized.contains("go to live sense") ||
                normalized.contains("live sense mode") ||
                normalized.contains("use live sense") ||
                normalized.contains("start live sense") -> VoiceCommand.OPEN_LIVE_SENSE

            normalized == "answers" ||
                normalized == "answer" ||
                normalized == "answer engine" ||
                normalized == "answer section" ||
                normalized.contains("open answers") ||
                normalized.contains("open answer") ||
                normalized.contains("switch to answers") ||
                normalized.contains("switch to answer") ||
                normalized.contains("switch on answers") ||
                normalized.contains("turn on answers") ||
                normalized.contains("turn on answer") ||
                normalized.contains("activate answers") ||
                normalized.contains("enable answers") ||
                normalized.contains("go to answers") ||
                normalized.contains("go to answer") ||
                normalized.contains("answer mode") ||
                normalized.contains("answers mode") ||
                normalized.contains("use answers") ||
                normalized.contains("use answer section") ||
                normalized.contains("start answers") -> VoiceCommand.OPEN_ANSWERS

            normalized == "history" ||
                normalized == "logs" ||
                normalized.contains("open history") ||
                normalized.contains("open logs") ||
                normalized.contains("show history") ||
                normalized.contains("view history") -> VoiceCommand.OPEN_HISTORY

            normalized == "settings" ||
                normalized.contains("open settings") ||
                normalized.contains("go to settings") -> VoiceCommand.OPEN_SETTINGS

            normalized == "switch on" ||
                normalized == "turn on" ||
                normalized == "please switch on" ||
                normalized == "please turn on" ||
                normalized.contains("switch on app") ||
                normalized.contains("turn on app") ||
                normalized.contains("switch on doubt sense") ||
                normalized.contains("turn on doubt sense") ||
                normalized.contains("switch on doubtsense") ||
                normalized.contains("turn on doubtsense") ||
                normalized.contains("start listening") ||
                normalized.contains("resume listening") ||
                normalized.contains("power on") -> VoiceCommand.SWITCH_ON_APP

            normalized.contains("stop listening") ||
                normalized.contains("turn off mic") ||
                normalized.contains("turn off microphone") ||
                normalized.contains("stop mic") ||
                normalized.contains("pause listening") ||
                normalized.contains("turn off app") ||
                normalized.contains("turn off doubtsense") ||
                normalized.contains("switch off doubtsense") ||
                normalized == "turn off" ||
                normalized == "switch off" ||
                normalized.contains("go to sleep") -> VoiceCommand.STOP_LISTENING

            else -> null
        }
    }

    /**
     * Parses inline section + question phrases and spoken read-aloud directives such as:
     * - "in answers why does warm air rise"
     * - "ask in answers what is entropy"
     * - "open answers and ask how does TCP work"
     * - "in live sense check this doubt"
     * - "read aloud what is entropy"
     */
    fun parseSectionQueryDirective(transcript: String): SectionQueryDirective? {
        val trimmed = transcript.trim()
        if (trimmed.isBlank()) return null

        val speakAloudPatterns = listOf(
            Regex("^(?:please\\s+)?(?:read\\s+(?:aloud|out\\s+loud|out)|speak\\s+aloud|answer\\s+aloud|tell\\s+me\\s+aloud)[,:\\s]+(.+)$", RegexOption.IGNORE_CASE)
        )
        for (pattern in speakAloudPatterns) {
            val match = pattern.matchEntire(trimmed)
            val query = match?.groupValues?.getOrNull(1)?.trim().orEmpty()
            if (query.isNotBlank() && !bareReadTargetRegex.matches(query)) {
                return SectionQueryDirective(VoiceTargetSection.ANSWERS, query, speakAloudImmediately = true)
            }
        }

        val answerPatterns = listOf(
            Regex("^(?:please\\s+)?(?:open|switch\\s+to|go\\s+to|use)\\s+(?:the\\s+)?answers?(?:\\s+(?:section|mode|engine))?(?:\\s+(?:and\\s+)?(?:ask|answer|search))?[,:\\s]+(.+)$", RegexOption.IGNORE_CASE),
            Regex("^(?:please\\s+)?(?:ask\\s+)?in\\s+(?:the\\s+)?answers?(?:\\s+(?:section|mode|engine))?[,:\\s]+(.+)$", RegexOption.IGNORE_CASE)
        )
        for (pattern in answerPatterns) {
            val match = pattern.matchEntire(trimmed)
            val query = match?.groupValues?.getOrNull(1)?.trim().orEmpty()
            if (query.isNotBlank()) {
                return SectionQueryDirective(VoiceTargetSection.ANSWERS, query)
            }
        }

        val liveSensePatterns = listOf(
            Regex("^(?:please\\s+)?(?:open|switch\\s+to|go\\s+to|use)\\s+live\\s+sense(?:\\s+mode)?(?:\\s+(?:and\\s+)?(?:ask|listen|check))?[,:\\s]+(.+)$", RegexOption.IGNORE_CASE),
            Regex("^(?:please\\s+)?(?:ask\\s+)?in\\s+live\\s+sense[,:\\s]+(.+)$", RegexOption.IGNORE_CASE)
        )
        for (pattern in liveSensePatterns) {
            val match = pattern.matchEntire(trimmed)
            val query = match?.groupValues?.getOrNull(1)?.trim().orEmpty()
            if (query.isNotBlank()) {
                return SectionQueryDirective(VoiceTargetSection.LIVE_SENSE, query)
            }
        }

        return null
    }
}
