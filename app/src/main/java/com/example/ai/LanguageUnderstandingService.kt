package com.example.ai

import java.util.Locale

data class MultilingualAnalysis(
    val detectedLanguage: String,
    val isCodeSwitched: Boolean,
    val preservedTechnicalTerms: List<String>,
    val hasLocalizedQuestionCue: Boolean,
    val hasLocalizedConfusionCue: Boolean,
    val hasLocalizedClarificationCue: Boolean,
    val hasLocalizedExampleCue: Boolean,
    val hasLocalizedPrivateChatterCue: Boolean,
    val normalizedEnglishHint: String
) {
    val hasAnyDoubtCue: Boolean
        get() = !hasLocalizedPrivateChatterCue &&
            (hasLocalizedQuestionCue || hasLocalizedConfusionCue || hasLocalizedClarificationCue || hasLocalizedExampleCue)
}

/**
 * Innovation 6: Multilingual and Code-Switched Speech Intelligence.
 * Detects language switches and code-switched academic questions (e.g., Hinglish, Spanish,
 * French, German mixed with English technical terms) without erasing domain terminology.
 */
object LanguageUnderstandingService {

    private val TECHNICAL_TERMS: List<String> = listOf(
        "backpropagation", "gradient descent", "chain rule", "derivative", "derivatives",
        "activation function", "activation functions", "softmax", "relu", "sigmoid",
        "neural network", "random forest", "decision tree", "bagging", "eigenvalue",
        "eigenvector", "bayes theorem", "conditional probability", "quicksort", "mergesort",
        "merge sort", "hashmap", "hash table", "recursion", "big o", "complexity",
        "tcp", "udp", "packet loss", "osmosis", "membrane", "proton gradient",
        "atp synthase", "photosynthesis", "calvin cycle", "entropy", "equilibrium",
        "photosystem", "matrix", "vector", "compiler", "pointer", "thread", "mutex",
        "sql", "index", "database", "algorithm", "function", "calculus", "integral"
    )

    private val HINGLISH_CONFUSION = Regex(
        """\b(?:samajh\s+nahi|samajh\s+nhi|samajh\s+me\s+nahi|nahi\s+samjha|nahi\s+aaya|confusion\s+hai|doubt\s+hai|mushkil\s+hai|clear\s+nahi)\b""",
        RegexOption.IGNORE_CASE
    )
    private val HINGLISH_QUESTION = Regex(
        """\b(?:kaise|kyu|kyun|kya\s+hai|kya\s+hota|kab\s+use|kahan\s+use|kaunsa|matlab\s+kya|batao|samjhao|samjha\s+do|ka\s+\w+\s+kaise)\b""",
        RegexOption.IGNORE_CASE
    )
    private val HINGLISH_EXAMPLE = Regex(
        """\b(?:example\s+do|ek\s+example|udhaharan|misal\s+do|example\s+se\s+samjhao)\b""",
        RegexOption.IGNORE_CASE
    )
    private val HINGLISH_PRIVATE = Regex(
        """\b(?:khana|dinner|lunch|breakfast|ghar|bhai|dost|mummy|papa|chai|coffee|chalein|movie)\b""",
        RegexOption.IGNORE_CASE
    )

    private val SPANISH_CUES = Regex(
        """\b(?:no\s+entiendo|cómo\s+funciona|como\s+funciona|por\s+qué|por\s+que|qué\s+es|que\s+es|explícame|explicame|tengo\s+duda|duda\s+sobre)\b""",
        RegexOption.IGNORE_CASE
    )
    private val FRENCH_CUES = Regex(
        """\b(?:je\s+ne\s+comprends\s+pas|comment\s+fonctionne|pourquoi|c'est\s+quoi|explique[- ]moi)\b""",
        RegexOption.IGNORE_CASE
    )
    private val GERMAN_CUES = Regex(
        """\b(?:verstehe\s+nicht|wie\s+funktioniert|warum|was\s+ist|erklär\s+mir)\b""",
        RegexOption.IGNORE_CASE
    )

    private val DEVANAGARI_REGEX = Regex("[\\u0900-\\u097F]+")
    private val TAMIL_REGEX = Regex("[\\u0B80-\\u0BFF]+")
    private val NON_LATIN_ACCENT_SPANISH_FRENCH_GERMAN = Regex("[¿¡áéíóúñçàèéêëîïôùûüäöüß]", RegexOption.IGNORE_CASE)

    fun analyzeLanguageAndSignals(text: String): MultilingualAnalysis {
        val clean = text.trim()
        val lower = clean.lowercase(Locale.US)
        val preservedTerms = TECHNICAL_TERMS.filter { term -> lower.contains(term) }.distinct()

        val hasDevanagari = DEVANAGARI_REGEX.containsMatchIn(clean)
        val hasTamil = TAMIL_REGEX.containsMatchIn(clean)
        val hasHinglishTokens = HINGLISH_CONFUSION.containsMatchIn(lower) ||
            HINGLISH_QUESTION.containsMatchIn(lower) ||
            HINGLISH_EXAMPLE.containsMatchIn(lower) ||
            HINGLISH_PRIVATE.containsMatchIn(lower)
        val hasSpanish = SPANISH_CUES.containsMatchIn(lower) || clean.contains("¿")
        val hasFrench = FRENCH_CUES.containsMatchIn(lower)
        val hasGerman = GERMAN_CUES.containsMatchIn(lower)

        val isCodeSwitched = (preservedTerms.isNotEmpty() || lower.contains(" the ") || lower.contains(" is ")) &&
            (hasDevanagari || hasTamil || hasHinglishTokens || hasSpanish || hasFrench || hasGerman)

        val detectedLanguage = when {
            hasDevanagari && preservedTerms.isNotEmpty() -> "Hindi + English (Code-Switched)"
            hasDevanagari -> "Hindi"
            hasTamil && preservedTerms.isNotEmpty() -> "Tamil + English (Code-Switched)"
            hasTamil -> "Tamil"
            hasHinglishTokens -> if (preservedTerms.isNotEmpty()) "Hinglish (Code-Switched)" else "Hindi / Hinglish"
            hasSpanish -> if (isCodeSwitched) "Spanish + English (Code-Switched)" else "Spanish"
            hasFrench -> if (isCodeSwitched) "French + English (Code-Switched)" else "French"
            hasGerman -> if (isCodeSwitched) "German + English (Code-Switched)" else "German"
            NON_LATIN_ACCENT_SPANISH_FRENCH_GERMAN.containsMatchIn(clean) -> "Multilingual"
            else -> "English"
        }

        val hasLocalizedConfusion = HINGLISH_CONFUSION.containsMatchIn(lower) ||
            lower.contains("no entiendo") ||
            lower.contains("je ne comprends pas") ||
            lower.contains("verstehe nicht") ||
            lower.contains("नहीं समझ") ||
            lower.contains("समझ नहीं")
        val hasLocalizedQuestion = HINGLISH_QUESTION.containsMatchIn(lower) ||
            SPANISH_CUES.containsMatchIn(lower) ||
            FRENCH_CUES.containsMatchIn(lower) ||
            GERMAN_CUES.containsMatchIn(lower) ||
            lower.contains("क्या है") ||
            lower.contains("कैसे")
        val hasLocalizedExample = HINGLISH_EXAMPLE.containsMatchIn(lower) ||
            lower.contains("por ejemplo") ||
            lower.contains("par exemple") ||
            lower.contains("zum beispiel")
        val hasLocalizedClarification = lower.contains("matlab") ||
            lower.contains("samjhao") ||
            lower.contains("explícame") ||
            lower.contains("explicame") ||
            lower.contains("explique")
        val hasLocalizedPrivate = HINGLISH_PRIVATE.containsMatchIn(lower) && preservedTerms.isEmpty()

        val hint = buildString {
            if (preservedTerms.isNotEmpty()) {
                append("Key technical terms: ${preservedTerms.joinToString(", ")}. ")
            }
            when {
                hasLocalizedConfusion -> append("Speaker expressed confusion in $detectedLanguage.")
                hasLocalizedExample -> append("Speaker requested an example in $detectedLanguage.")
                hasLocalizedQuestion -> append("Speaker asked a technical question in $detectedLanguage.")
                else -> append("Detected language: $detectedLanguage.")
            }
        }.trim()

        return MultilingualAnalysis(
            detectedLanguage = detectedLanguage,
            isCodeSwitched = isCodeSwitched,
            preservedTechnicalTerms = preservedTerms,
            hasLocalizedQuestionCue = hasLocalizedQuestion,
            hasLocalizedConfusionCue = hasLocalizedConfusion,
            hasLocalizedClarificationCue = hasLocalizedClarification,
            hasLocalizedExampleCue = hasLocalizedExample,
            hasLocalizedPrivateChatterCue = hasLocalizedPrivate,
            normalizedEnglishHint = hint
        )
    }
}
