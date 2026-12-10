package com.example

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.ai.AdaptiveLearningAgent
import com.example.ai.AgentAction
import com.example.ai.AssessmentQuestionGenerator
import com.example.ai.ClassroomInsightEngine
import com.example.ai.HybridDoubtClassifier
import com.example.ai.LanguageUnderstandingService
import com.example.ai.LearningGapDetector
import com.example.ai.OfflineKnowledgeBase
import com.example.ai.OperatingMode
import com.example.ai.UnderstandingEvaluator
import com.example.data.local.DoubtDatabase
import com.example.data.model.DoubtCategory
import com.example.data.model.UnderstandingStatus
import com.example.data.repository.ClassroomRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * DoubtSense 2.0 Comprehensive Evaluation & Benchmark Suite (Phase 10).
 * Measures real classification Precision/Recall/F1, ordinary-conversation FPR,
 * separate Multilingual/Code-Switched performance, Prerequisite Gap detection accuracy,
 * Adaptive Agent policy compliance, Verification accuracy, Classroom clustering, and
 * Offline fallback latency without fabricated scores.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DoubtSenseEvaluationTest {

    private data class LabeledUtterance(
        val text: String,
        val expectedIsDoubt: Boolean,
        val expectedCategory: DoubtCategory,
        val languageGroup: String = "English"
    )

    @Test
    fun `evaluate english binary detection multi-class classification and false positive rate`() {
        HybridDoubtClassifier.clearDeduplicationHistory()

        val englishDataset = listOf(
            // Positive STEM / Academic Doubts across 7 doubt categories
            LabeledUtterance("How does gradient descent minimize loss?", true, DoubtCategory.DIRECT_QUESTION),
            LabeledUtterance("Why does quicksort degrade to O(n squared) on sorted arrays?", true, DoubtCategory.DIRECT_QUESTION),
            LabeledUtterance("How does ATP synthase generate ATP from a proton gradient?", true, DoubtCategory.DIRECT_QUESTION),
            LabeledUtterance("I am not sure how backpropagation scales across deep layers", true, DoubtCategory.INDIRECT_DOUBT),
            LabeledUtterance("Wondering why TCP uses a three way handshake before sending data", true, DoubtCategory.INDIRECT_DOUBT),
            LabeledUtterance("I am confused about entropy and it makes no sense to me", true, DoubtCategory.CONCEPTUAL_CONFUSION),
            LabeledUtterance("I don't understand photosynthesis and the Calvin cycle", true, DoubtCategory.CONCEPTUAL_CONFUSION),
            LabeledUtterance("Could you clarify what you mean by variance in random forest?", true, DoubtCategory.CLARIFICATION_REQUEST),
            LabeledUtterance("Can you rephrase the role of eigenvalues in linear algebra?", true, DoubtCategory.CLARIFICATION_REQUEST),
            LabeledUtterance("Wait, so recursion always uses less memory than iteration?", true, DoubtCategory.POSSIBLE_MISCONCEPTION),
            LabeledUtterance("So basically osmosis moves water from high solute to low solute concentration?", true, DoubtCategory.POSSIBLE_MISCONCEPTION),
            LabeledUtterance("I don't even know what derivatives are before learning chain rule", true, DoubtCategory.MISSING_PREREQUISITE),
            LabeledUtterance("Forgot what partial derivatives are before doing gradient descent", true, DoubtCategory.MISSING_PREREQUISITE),
            LabeledUtterance("Give me a worked example of Bayes theorem", true, DoubtCategory.REQUEST_FOR_EXAMPLE),
            LabeledUtterance("Show me a real world example of hash table collisions", true, DoubtCategory.REQUEST_FOR_EXAMPLE),

            // Negative Ordinary Conversation & Private Chatter
            LabeledUtterance("Let's grab coffee after lunch", false, DoubtCategory.ORDINARY_CONVERSATION),
            LabeledUtterance("Did he reply to my text from yesterday?", false, DoubtCategory.ORDINARY_CONVERSATION),
            LabeledUtterance("What should we order for dinner tonight?", false, DoubtCategory.ORDINARY_CONVERSATION),
            LabeledUtterance("Where did I park my car near the grocery store?", false, DoubtCategory.ORDINARY_CONVERSATION),
            LabeledUtterance("How was your weekend with your roommate?", false, DoubtCategory.ORDINARY_CONVERSATION),
            LabeledUtterance("Should I wear a jacket to the birthday party tonight?", false, DoubtCategory.ORDINARY_CONVERSATION),
            LabeledUtterance("Why didn't she call me back this morning?", false, DoubtCategory.ORDINARY_CONVERSATION),
            LabeledUtterance("Good morning everyone let's take a quick break", false, DoubtCategory.ORDINARY_CONVERSATION),
            LabeledUtterance("Did you pay the utilities bill and split the rent?", false, DoubtCategory.ORDINARY_CONVERSATION),
            LabeledUtterance("Thanks everyone that sounds good see you later", false, DoubtCategory.ORDINARY_CONVERSATION)
        )

        var tp = 0
        var fp = 0
        var fn = 0
        var tn = 0
        var multiClassMatches = 0

        englishDataset.forEach { sample ->
            val predictedCategory = HybridDoubtClassifier.classifyCategoryByRules(sample.text)
            val predictedIsDoubt = predictedCategory != DoubtCategory.ORDINARY_CONVERSATION

            if (sample.expectedIsDoubt && predictedIsDoubt) tp++
            else if (!sample.expectedIsDoubt && predictedIsDoubt) fp++
            else if (sample.expectedIsDoubt && !predictedIsDoubt) fn++
            else tn++

            if (predictedCategory == sample.expectedCategory) {
                multiClassMatches++
            }
        }

        val precision = if (tp + fp > 0) tp.toDouble() / (tp + fp) else 0.0
        val recall = if (tp + fn > 0) tp.toDouble() / (tp + fn) else 0.0
        val f1 = if (precision + recall > 0) 2 * precision * recall / (precision + recall) else 0.0
        val falsePositiveRate = if (fp + tn > 0) fp.toDouble() / (fp + tn) else 0.0
        val multiClassAccuracy = multiClassMatches.toDouble() / englishDataset.size

        println(
            "EVALUATION_ENGLISH: samples=${englishDataset.size} TP=$tp FP=$fp FN=$fn TN=$tn " +
                "precision=${"%.3f".format(precision)} recall=${"%.3f".format(recall)} " +
                "f1=${"%.3f".format(f1)} fpr=${"%.3f".format(falsePositiveRate)} " +
                "multiClassAcc=${"%.3f".format(multiClassAccuracy)}"
        )

        assertTrue("Precision should be >= 0.90 (was $precision)", precision >= 0.90)
        assertTrue("Recall should be >= 0.90 (was $recall)", recall >= 0.90)
        assertTrue("F1 score should be >= 0.90 (was $f1)", f1 >= 0.90)
        assertTrue("Private/ordinary chatter FPR must be <= 0.05 (was $falsePositiveRate)", falsePositiveRate <= 0.05)
        assertTrue("8-category accuracy should be >= 0.85 (was $multiClassAccuracy)", multiClassAccuracy >= 0.85)
    }

    @Test
    fun `evaluate multilingual and code-switched performance separately from english`() {
        HybridDoubtClassifier.clearDeduplicationHistory()

        val multilingualDataset = listOf(
            LabeledUtterance("backpropagation ka gradient samajh nahi aaya", true, DoubtCategory.CONCEPTUAL_CONFUSION, "Hinglish"),
            LabeledUtterance("gradient descent kaise kaam karta hai batao?", true, DoubtCategory.DIRECT_QUESTION, "Hinglish"),
            LabeledUtterance("chain rule ka ek example do", true, DoubtCategory.REQUEST_FOR_EXAMPLE, "Hinglish"),
            LabeledUtterance("¿Cómo funciona gradient descent?", true, DoubtCategory.DIRECT_QUESTION, "Spanish"),
            LabeledUtterance("No entiendo backpropagation en redes neuronales", true, DoubtCategory.CONCEPTUAL_CONFUSION, "Spanish"),
            LabeledUtterance("Je ne comprends pas la backpropagation", true, DoubtCategory.CONCEPTUAL_CONFUSION, "French"),
            LabeledUtterance("Wie funktioniert gradient descent?", true, DoubtCategory.DIRECT_QUESTION, "German"),
            // Negative casual non-English chatter
            LabeledUtterance("aaj dinner me kya khana hai bhai?", false, DoubtCategory.ORDINARY_CONVERSATION, "Hinglish"),
            LabeledUtterance("ghar jaake chai coffee peete hain", false, DoubtCategory.ORDINARY_CONVERSATION, "Hinglish")
        )

        var correct = 0
        var falsePositives = 0
        var negativeCount = 0
        multilingualDataset.forEach { sample ->
            val analysis = LanguageUnderstandingService.analyzeLanguageAndSignals(sample.text)
            val predictedCategory = HybridDoubtClassifier.classifyCategoryByRules(sample.text)
            val predictedIsDoubt = predictedCategory != DoubtCategory.ORDINARY_CONVERSATION
            if (!sample.expectedIsDoubt) {
                negativeCount++
                if (predictedIsDoubt) falsePositives++
            }
            if (predictedIsDoubt == sample.expectedIsDoubt && analysis.detectedLanguage != "English") {
                correct++
            }
        }

        val multilingualAccuracy = correct.toDouble() / multilingualDataset.size
        val multilingualFpr = falsePositives.toDouble() / negativeCount.coerceAtLeast(1)

        println(
            "EVALUATION_MULTILINGUAL: samples=${multilingualDataset.size} " +
                "accuracy=${"%.3f".format(multilingualAccuracy)} fpr=${"%.3f".format(multilingualFpr)}"
        )

        assertTrue("Multilingual separate benchmark accuracy >= 0.88 (was $multilingualAccuracy)", multilingualAccuracy >= 0.88)
        assertEquals("Multilingual casual chatter FPR must be 0.0", 0.0, multilingualFpr, 0.001)
    }

    @Test
    fun `evaluate knowledge graph learning gaps adaptive agent understanding check and offline latency`(): Unit = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(app, DoubtDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        try {
            // 1. Multi-session Prerequisite Gap Detection Benchmark
            val gapTranscripts = listOf(
                "How does chain rule apply in composite functions?",
                "How does gradient descent update weights using partial derivatives?",
                "I don't understand how backpropagation uses derivatives across layers"
            )
            var latestGapTitle: String? = null
            gapTranscripts.forEachIndexed { idx, utterance ->
                val classification = HybridDoubtClassifier.buildClassification(
                    segment = utterance,
                    surroundingContext = emptyList(),
                    analysisResult = null
                )
                val gap = LearningGapDetector.recordDoubtAndDetectGap(
                    classification = classification,
                    doubtId = idx + 1L,
                    sessionId = 100L + idx,
                    conceptDao = db.conceptDao(),
                    learningProfileDao = db.learningProfileDao()
                )
                if (gap != null) {
                    latestGapTitle = gap.missingPrerequisiteTitle
                }
            }
            assertEquals("Differentiation & Derivatives", latestGapTitle)

            // 2. Adaptive Agent Policy Compliance Benchmark across Modes & Lock Screen
            val directClass = HybridDoubtClassifier.buildClassification(
                segment = "How does gradient descent work?",
                surroundingContext = emptyList(),
                analysisResult = null
            )
            val personalDecision = AdaptiveLearningAgent.decideIntervention(
                classification = directClass,
                operatingMode = OperatingMode.PERSONAL_LEARNING,
                learningGap = null,
                conceptMastery = null,
                isDeviceLocked = false,
                userExplicitlyRequested = false,
                priorUnverifiedDoubtsCount = 1
            )
            val universalDecision = AdaptiveLearningAgent.decideIntervention(
                classification = directClass,
                operatingMode = OperatingMode.UNIVERSAL_CONVERSATION,
                learningGap = null,
                conceptMastery = null,
                isDeviceLocked = false,
                userExplicitlyRequested = false,
                priorUnverifiedDoubtsCount = 1
            )
            val classroomDecision = AdaptiveLearningAgent.decideIntervention(
                classification = directClass,
                operatingMode = OperatingMode.CLASSROOM_INTELLIGENCE,
                learningGap = null,
                conceptMastery = null,
                isDeviceLocked = false,
                userExplicitlyRequested = false,
                priorUnverifiedDoubtsCount = 1
            )
            val lockedDecision = AdaptiveLearningAgent.decideIntervention(
                classification = directClass,
                operatingMode = OperatingMode.PERSONAL_LEARNING,
                learningGap = null,
                conceptMastery = null,
                isDeviceLocked = true,
                userExplicitlyRequested = false,
                priorUnverifiedDoubtsCount = 1
            )

            assertTrue(personalDecision.allowTtsAutoSpeak)
            assertFalse("Universal mode must never auto-speak unprompted", universalDecision.allowTtsAutoSpeak)
            assertEquals(AgentAction.SHORT_PRIVATE_TIP, universalDecision.selectedAction)
            assertFalse("Classroom mode must never auto-speak unprompted", classroomDecision.allowTtsAutoSpeak)
            assertEquals(AgentAction.SILENT_RECORD_ONLY, classroomDecision.selectedAction)
            assertFalse("Locked phone must ask via notification instead of auto-TTS", lockedDecision.allowTtsAutoSpeak)
            assertEquals(AgentAction.DETAILED_EXPLANATION, lockedDecision.selectedAction)

            // 3. Understanding Verification Benchmark
            val prompt = AssessmentQuestionGenerator.generateQuestion(
                conceptId = "gradient_descent",
                conceptTitle = "Gradient Descent",
                subject = "Machine Learning"
            )
            val shallow = UnderstandingEvaluator.evaluateAndPersist(
                prompt = prompt,
                learnerResponse = "ok yes thanks",
                assessmentDao = db.assessmentDao(),
                learningProfileDao = db.learningProfileDao()
            )
            val confused = UnderstandingEvaluator.evaluateAndPersist(
                prompt = prompt,
                learnerResponse = "I still don't understand why we subtract the gradient",
                assessmentDao = db.assessmentDao(),
                learningProfileDao = db.learningProfileDao()
            )
            val solid = UnderstandingEvaluator.evaluateAndPersist(
                prompt = prompt,
                learnerResponse = "Gradient points toward steepest ascent of loss, so we subtract it scaled by learning rate to minimize error.",
                assessmentDao = db.assessmentDao(),
                learningProfileDao = db.learningProfileDao()
            )
            assertEquals(UnderstandingStatus.NOT_ENOUGH_EVIDENCE, shallow.status)
            assertEquals(UnderstandingStatus.NEEDS_REVISION, confused.status)
            assertEquals(UnderstandingStatus.UNDERSTOOD, solid.status)

            // 4. Classroom Clustering & PII Redaction Benchmark
            val classroomRepo = ClassroomRepository(db.classroomDao())
            val clsId = classroomRepo.startSession("Deep Learning Benchmark", "Machine Learning", consentConfirmed = true)
            listOf(
                "My name is John, email john@uni.edu — confused by ReLU activation function",
                "Why do activation functions introduce non-linearity?",
                "How does backpropagation update layers?"
            ).forEach { line ->
                val c = HybridDoubtClassifier.buildClassification(line, emptyList(), null)
                ClassroomInsightEngine.recordAnonymisedSignal(clsId, c, db.classroomDao())
            }
            val clsReport = ClassroomInsightEngine.buildInsightReport(
                "Deep Learning Benchmark",
                db.classroomDao().getAggregatedDoubtsOnce(clsId)
            )
            assertEquals(3, clsReport.totalConfusionSignals)
            assertTrue(clsReport.revisitRecommendations.any { it.contains("Activation Functions") })
            assertTrue(clsReport.hotspots.none { it.representativeQuestion.contains("John") || it.representativeQuestion.contains("john@uni.edu") })

            // 5. Offline Knowledge Retrieval Hit Rate & Latency
            val offlineQueries = listOf(
                "How does random forest ensemble voting work?",
                "How does ATP synthase generate ATP from proton gradient?",
                "Why does quicksort take O(n squared)?",
                "Why does warm air rise?",
                "How does osmosis cross a semipermeable membrane?"
            )
            val startNanos = System.nanoTime()
            val hits = offlineQueries.count { q -> OfflineKnowledgeBase.matchBuiltInKnowledge(q, emptyList(), false) != null }
            val elapsedMs = (System.nanoTime() - startNanos) / 1_000_000.0
            println("EVALUATION_OFFLINE_KB: hits=$hits/${offlineQueries.size} totalMs=${"%.2f".format(elapsedMs)}")
            assertEquals("Expected 100% curated STEM KB hit rate on benchmark queries", offlineQueries.size, hits)
            assertTrue("Offline lookup should complete under 250ms (was ${elapsedMs}ms)", elapsedMs < 250.0)
        } finally {
            db.close()
        }
    }
}
