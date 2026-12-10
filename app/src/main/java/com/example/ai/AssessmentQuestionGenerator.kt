package com.example.ai

import com.example.data.model.ConceptNode
import java.util.Locale

data class UnderstandingCheckPrompt(
    val conceptId: String,
    val conceptTitle: String,
    val subject: String,
    val questionPrompt: String,
    val expectedKeywords: List<String>,
    val coachingHint: String
)

/**
 * Generates targeted understanding-verification questions anchored on curated Knowledge Graph
 * concepts or extracted topic/important-concept keywords from a detected doubt.
 */
object AssessmentQuestionGenerator {

    private val CURATED_CHECKS: Map<String, Triple<String, List<String>, String>> = mapOf(
        "differentiation" to Triple(
            "In your own words, what does a derivative measure, and why does its sign matter for optimization?",
            listOf("rate", "change", "slope", "tangent", "minimum", "direction"),
            "Think about how slope tells you whether moving an input makes output go up or down."
        ),
        "chain_rule" to Triple(
            "When computing the derivative of a composite function f(g(x)), how do the outer and inner derivatives combine?",
            listOf("multiply", "product", "outer", "inner", "g'(x)", "composite"),
            "Consider multiplying how fast f changes wrt g times how fast g changes wrt x."
        ),
        "gradient_descent" to Triple(
            "Why does Gradient Descent subtract (rather than add) the gradient multiplied by the learning rate?",
            listOf("minimize", "opposite", "steepest", "ascent", "descent", "lower", "loss"),
            "Gradient points uphill; we want to move downhill toward lower loss."
        ),
        "backpropagation" to Triple(
            "How does Backpropagation compute weight gradients for early neural network layers without brute-force finite differences?",
            listOf("chain rule", "layer", "backward", "output", "error", "reuse", "gradient"),
            "Recall how the chain rule propagates loss sensitivity from output backward."
        ),
        "random_forest" to Triple(
            "Why does averaging many trees built on bootstrap samples with random feature subsets beat a single deep decision tree?",
            listOf("variance", "overfitting", "decorrelate", "bagging", "average", "ensemble"),
            "Compare variance reduction and tree correlation."
        ),
        "quicksort_mergesort" to Triple(
            "What causes Quicksort to degrade to O(n^2) in the worst case, while Merge Sort stays O(n log n)?",
            listOf("pivot", "unbalanced", "partition", "split", "half", "depth"),
            "Think about how unbalanced partitions change recursion tree height."
        ),
        "osmosis" to Triple(
            "If a cell is placed in a hypotonic solution (lower solute outside), which way does water move by osmosis and why?",
            listOf("into", "cell", "higher solute", "semipermeable", "water", "concentration"),
            "Water diffuses across a semipermeable membrane toward higher solute concentration."
        ),
        "atp_synthase" to Triple(
            "What energy source drives ATP Synthase to phosphorylate ADP into ATP?",
            listOf("proton", "gradient", "h+", "chemiosmosis", "membrane", "flow"),
            "Think about the electrochemical proton gradient across the inner membrane."
        ),
        "tcp_udp" to Triple(
            "Give one scenario where UDP is preferred over TCP and explain what trade-off you accept.",
            listOf("latency", "real-time", "packet", "retransmission", "order", "streaming", "game"),
            "Contrast TCP reliability/retransmission delay vs UDP low-latency delivery."
        )
    )

    fun generateQuestion(
        conceptId: String,
        conceptTitle: String,
        subject: String,
        fallbackKeywords: List<String> = emptyList(),
        nodes: List<ConceptNode> = KnowledgeGraphManager.SEED_NODES
    ): UnderstandingCheckPrompt {
        val curated = CURATED_CHECKS[conceptId]
        if (curated != null) {
            return UnderstandingCheckPrompt(
                conceptId = conceptId,
                conceptTitle = conceptTitle,
                subject = subject,
                questionPrompt = curated.first,
                expectedKeywords = curated.second,
                coachingHint = curated.third
            )
        }

        val node = nodes.firstOrNull { it.conceptId == conceptId }
        val keywords = if (node != null) {
            node.keywords.split(",").map { it.trim().lowercase(Locale.US) }.filter { it.isNotBlank() }
        } else {
            fallbackKeywords.map { it.trim().lowercase(Locale.US) }.filter { it.length >= 3 }
        }.ifEmpty {
            conceptTitle.lowercase(Locale.US)
                .split(Regex("\\s+"))
                .filter { it.length >= 4 }
        }

        return UnderstandingCheckPrompt(
            conceptId = conceptId,
            conceptTitle = conceptTitle,
            subject = subject,
            questionPrompt = "Briefly explain $conceptTitle in your own words, including how or why it works.",
            expectedKeywords = keywords,
            coachingHint = node?.summary ?: "Focus on the core mechanism and cause-and-effect behind $conceptTitle."
        )
    }
}
