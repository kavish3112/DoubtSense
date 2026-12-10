package com.example

import com.example.data.model.DoubtItem
import com.example.service.ListeningStateManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {
  @Test
  fun addition_isCorrect() {
    assertEquals(4, 2 + 2)
  }

  @Test
  fun doubtItem_initialization_isCorrect() {
    val item = DoubtItem(
      id = 101L,
      doubtSnippet = "Why does warm air rise?",
      subject = "Physics",
      topic = "Physics: Thermodynamics",
      importantConcepts = "Convection, Density Gradients, Buoyant Force",
      doubtType = "Working Principle",
      intent = "Understand why warm air moves upward relative to cold air",
      quickAnswer = "Warm air is less dense than cooler air, causing it to float upwards.",
      detailedAnswer = "Detailed explanation of convective currents and density gradients.",
      notificationSummary = "Physics: Warm air is less dense and rises.",
      isAmbiguous = false
    )
    assertNotNull(item)
    assertEquals(101L, item.id)
    assertEquals("Physics", item.subject)
    assertEquals("Physics: Thermodynamics", item.topic)
    assertEquals("Working Principle", item.doubtType)
    assertTrue(item.quickAnswer.isNotEmpty())
    assertTrue(item.notificationSummary.startsWith("Physics:"))
  }

  @Test
  fun contextUnderstanding_randomForest_isAccurate() {
    val item = DoubtItem(
      id = 103L,
      doubtSnippet = "But how do they actually work together?",
      subject = "Machine Learning",
      topic = "Random Forest",
      importantConcepts = "Multiple Decision Trees, Ensemble, Bagging, Majority Voting",
      doubtType = "Working principle",
      intent = "Understand how multiple trees contribute to the final prediction",
      quickAnswer = "In Random Forest, multiple trees vote on the output, and the majority vote or average determines the final prediction.",
      detailedAnswer = "Random Forest builds hundreds of de-correlated decision trees through bootstrap aggregating. For classification, each tree casts a unit vote.",
      notificationSummary = "Random Forest: Trees vote and majority decides.",
      isAmbiguous = true,
      clarificationQuestion = "Do you want to understand the prediction voting mechanism, bootstrap sampling, or random feature splits?",
      suggestedOptionsJson = "[\"Voting Mechanism\", \"Bagging / Sampling\", \"Feature Randomness\"]"
    )
    assertEquals("Machine Learning", item.subject)
    assertEquals("Random Forest", item.topic)
    assertEquals("Working principle", item.doubtType)
    assertTrue(item.importantConcepts.contains("Multiple Decision Trees"))
    assertTrue(item.suggestedOptionsJson.contains("Voting Mechanism"))
  }

  @Test
  fun lowPowerMode_toggle_isReflected() {
    ListeningStateManager.setLowPowerMode(true)
    assertTrue(ListeningStateManager.lowPowerMode.value)

    ListeningStateManager.setLowPowerMode(false)
    assertFalse(ListeningStateManager.lowPowerMode.value)
  }

  @Test
  fun clarificationMode_toggle_isReflected() {
    ListeningStateManager.setClarificationMode("CONVERSATION")
    assertEquals("CONVERSATION", ListeningStateManager.clarificationMode.value)

    ListeningStateManager.setClarificationMode("PRIVATE")
    assertEquals("PRIVATE", ListeningStateManager.clarificationMode.value)
  }

  @Test
  fun historySearch_filtering_isAccurate() {
    val doubts = listOf(
      DoubtItem(
        id = 1L,
        doubtSnippet = "How does photosynthesis convert photons to glucose?",
        subject = "Cellular Biology",
        topic = "Biology: Photosynthesis",
        quickAnswer = "Chloroplasts capture photons in chlorophyll to synthesize sugars.",
        detailedAnswer = "Light-dependent and Calvin cycle reactions synthesize carbohydrates.",
        notificationSummary = "Biology: Chlorophyll uses light energy to make glucose."
      ),
      DoubtItem(
        id = 2L,
        doubtSnippet = "What is Big-O complexity of quicksort?",
        subject = "Computer Science",
        topic = "Algorithms: Sorting",
        quickAnswer = "Average time is O(n log n), worst case is O(n^2).",
        detailedAnswer = "Pivot selection determines partition balance.",
        notificationSummary = "Algorithms: Quicksort averages O(n log n)."
      )
    )

    val bioMatches = doubts.filter { it.topic.contains("Biology", ignoreCase = true) }
    assertEquals(1, bioMatches.size)
    assertEquals("Biology: Photosynthesis", bioMatches.first().topic)
  }

  @Test
  fun contextAnalysisResult_mapping_isAccurate() {
    val result = com.example.ai.ContextAnalysisResult(
      isDoubt = true,
      subject = "Machine Learning",
      topic = "Random Forest",
      intent = "Understand majority voting across trees",
      importantConcepts = listOf("Decision Trees", "Ensemble", "Bagging"),
      doubtType = "Working principle",
      doubtSnippet = "How do they work together?",
      quickAnswer = "Individual trees cast unit votes.",
      detailedAnswer = "Each decision tree in the ensemble predicts independently, and bagging averages the outputs.",
      notificationSummary = "Random Forest: Trees vote together.",
      isAmbiguous = false,
      clarificationQuestion = null,
      suggestedOptions = listOf("Voting", "Bagging"),
      referenceMaterials = "Breiman (2001)",
      conversationSuggestions = "How are ties handled?",
      confidence = 0.95f
    )

    val item = result.toDoubtItem("Person A: Random forest | Person B: How do they work?")
    assertEquals("Machine Learning", item.subject)
    assertEquals("Random Forest", item.topic)
    assertEquals("Understand majority voting across trees", item.intent)
    assertEquals("Working principle", item.doubtType)
    assertTrue(item.importantConcepts.contains("Decision Trees"))
    assertEquals(0.95f, item.confidenceScore)
  }

  @Test
  fun documentExport_buildStructuredText_isWellFormed() {
    val turns = listOf(
      "Person A: Random Forest uses multiple decision trees.",
      "Person B: But how do they actually work together?"
    )
    val doubts = listOf(
      DoubtItem(
        id = 201L,
        doubtSnippet = "But how do they actually work together?",
        subject = "Machine Learning",
        topic = "Random Forest",
        importantConcepts = "Decision Trees, Ensemble",
        doubtType = "Working principle",
        intent = "Understand how multiple trees contribute to the final prediction",
        quickAnswer = "Multiple trees vote on the output, and the majority vote decides.",
        detailedAnswer = "Each tree predicts independently, reducing variance.",
        notificationSummary = "Random Forest: Trees vote together."
      )
    )

    val doc = com.example.util.DocumentExportHelper.buildStructuredText(
      conversationTurns = turns,
      doubts = doubts,
      documentTitle = "Machine Learning Study Session"
    )

    assertTrue(doc.contains("DOUBTSENSE"))
    assertTrue(doc.contains("Machine Learning Study Session"))
    assertTrue(doc.contains("PART 1: FULL CONVERSATION TRANSCRIPT"))
    assertTrue(doc.contains("Person A: Random Forest uses multiple decision trees."))
    assertTrue(doc.contains("Person B: But how do they actually work together?"))
    assertTrue(doc.contains("PART 2: DETECTED DOUBTS & AI-GENERATED ANSWERS"))
    assertTrue(doc.contains("Random Forest"))
    assertTrue(doc.contains("Multiple trees vote on the output"))
    assertTrue(doc.contains("Each tree predicts independently"))
    assertTrue(doc.contains("Key Concepts: Decision Trees, Ensemble"))
  }

  @Test
  fun uncertaintyIntensity_updatesAndClamping_areAccurate() {
    ListeningStateManager.updateUncertainty(0.85f)
    assertEquals(0.85f, ListeningStateManager.uncertaintyIntensity.value, 0.01f)
    assertEquals("High Uncertainty", ListeningStateManager.uncertaintyLabel.value)

    ListeningStateManager.updateUncertainty(0.55f)
    assertEquals(0.55f, ListeningStateManager.uncertaintyIntensity.value, 0.01f)
    assertEquals("Moderate Doubt", ListeningStateManager.uncertaintyLabel.value)

    ListeningStateManager.updateUncertainty(0.25f)
    assertEquals(0.25f, ListeningStateManager.uncertaintyIntensity.value, 0.01f)
    assertEquals("Inquisitive Speech", ListeningStateManager.uncertaintyLabel.value)

    ListeningStateManager.updateUncertainty(0.04f)
    assertEquals(0.04f, ListeningStateManager.uncertaintyIntensity.value, 0.01f)
    assertEquals("Calm / Neutral", ListeningStateManager.uncertaintyLabel.value)
  }

  @Test
  fun realtimeUncertainty_speechHesitation_increasesGaugeValue() {
    ListeningStateManager.updateLiveTranscript("I don't understand how this works and I am confused")
    assertTrue(ListeningStateManager.uncertaintyIntensity.value >= 0.6f)
    assertTrue(ListeningStateManager.uncertaintyLabel.value.contains("Doubt") || ListeningStateManager.uncertaintyLabel.value.contains("Uncertainty"))
  }

  @Test
  fun sessionTrendPoints_derivation_isAccurate() {
    val sampleDoubts = listOf(
      DoubtItem(
        id = 1L,
        timestamp = 1000000L,
        doubtSnippet = "How does this work?",
        topic = "Machine Learning",
        quickAnswer = "A",
        detailedAnswer = "B",
        notificationSummary = "C",
        confidenceScore = 0.85f
      ),
      DoubtItem(
        id = 2L,
        timestamp = 2000000L,
        doubtSnippet = "Why does that happen?",
        topic = "Machine Learning",
        quickAnswer = "D",
        detailedAnswer = "E",
        notificationSummary = "F",
        confidenceScore = 0.75f
      ),
      DoubtItem(
        id = 3L,
        timestamp = 3000000L,
        doubtSnippet = "Can you clarify?",
        topic = "Biology",
        quickAnswer = "G",
        detailedAnswer = "H",
        notificationSummary = "I",
        confidenceScore = 0.60f
      )
    )

    val points = com.example.ui.components.deriveSessionTrendPoints(sampleDoubts)
    assertTrue(points.isNotEmpty())
    assertTrue(points.all { it.intensity in 0.0f..1.0f })
    assertTrue(points.all { it.sessionLabel.startsWith("Session") || it.sessionId.startsWith("S") })
  }

  @Test
  fun conversationSession_transcriptSerialization_roundTripIsAccurate() {
    val originalTurns = listOf(
      "Speaker A: Let's discuss \"Random Forest\" bagging.",
      "Speaker B: Wait,\nhow do trees vote together?"
    )
    val encoded = com.example.data.model.ConversationSession.encodeTranscriptTurns(originalTurns)
    val session = com.example.data.model.ConversationSession(
      title = "Random Forest",
      category = "Machine Learning",
      transcriptJson = encoded
    )
    val decoded = session.getTranscriptTurns()
    assertEquals(2, decoded.size)
    assertEquals("Speaker A: Let's discuss \"Random Forest\" bagging.", decoded[0])
    assertEquals("Speaker B: Wait,\nhow do trees vote together?", decoded[1])
  }

  @Test
  fun computeCategorySummaries_calculatesAverageDoubtIntensityPerCategory() {
    val sessions = listOf(
      com.example.data.model.ConversationSession(
        id = 1L,
        title = "Tree Ensembles",
        category = "Machine Learning",
        averageDoubtIntensity = 0.80f,
        peakDoubtIntensity = 0.90f,
        doubtCount = 2
      ),
      com.example.data.model.ConversationSession(
        id = 2L,
        title = "Gradient Boosting",
        category = "Machine Learning",
        averageDoubtIntensity = 0.60f,
        peakDoubtIntensity = 0.70f,
        doubtCount = 1
      ),
      com.example.data.model.ConversationSession(
        id = 3L,
        title = "Mitochondria ATP",
        category = "Biology",
        averageDoubtIntensity = 0.40f,
        peakDoubtIntensity = 0.50f,
        doubtCount = 1
      )
    )
    val doubts = listOf(
      DoubtItem(id = 10L, sessionId = 1L, subject = "Machine Learning", topic = "Bagging", doubtSnippet = "Q1", quickAnswer = "A1", detailedAnswer = "D1", notificationSummary = "N1"),
      DoubtItem(id = 11L, sessionId = 1L, subject = "Machine Learning", topic = "Voting", doubtSnippet = "Q2", quickAnswer = "A2", detailedAnswer = "D2", notificationSummary = "N2"),
      DoubtItem(id = 12L, sessionId = 3L, subject = "Biology", topic = "ATP", doubtSnippet = "Q3", quickAnswer = "A3", detailedAnswer = "D3", notificationSummary = "N3")
    )

    val summaries = com.example.data.repository.DoubtRepository.computeCategorySummaries(sessions, doubts)
    assertEquals(2, summaries.size)
    val ml = summaries.first { it.categoryName == "Machine Learning" }
    val bio = summaries.first { it.categoryName == "Biology" }
    assertEquals(0.70f, ml.averageIntensity, 0.01f)
    assertEquals(2, ml.sessionCount)
    assertEquals(2, ml.totalDoubts)
    assertEquals(0.40f, bio.averageIntensity, 0.01f)
    assertEquals(1, bio.sessionCount)
  }

  @Test
  fun sessionSearch_byKeywordAndDate_filtersCorrectly() {
    val now = 1_760_000_000_000L
    val yesterday = now - 86_400_000L
    val s1 = com.example.data.model.ConversationSession(
      id = 1L,
      startTime = now,
      endTime = now,
      title = "ATP Synthase Review",
      category = "Biology",
      transcriptPreview = "Proton gradient powers F0F1 rotor"
    )
    val s2 = com.example.data.model.ConversationSession(
      id = 2L,
      startTime = yesterday,
      endTime = yesterday,
      title = "Quicksort Pivot Analysis",
      category = "Computer Science",
      transcriptPreview = "Unbalanced splits lead to O(n^2)"
    )

    assertTrue(com.example.ui.screens.matchesSessionQuery(s1, "Today", now))
    assertFalse(com.example.ui.screens.matchesSessionQuery(s2, "Today", now))
    assertTrue(com.example.ui.screens.matchesSessionQuery(s2, "Yesterday", now))
    assertTrue(com.example.ui.screens.matchesSessionQuery(s2, "Quicksort", now))
    assertTrue(com.example.ui.screens.matchesDateFilter(s1.startTime, com.example.ui.screens.DateFilterOption.TODAY, now))
    assertFalse(com.example.ui.screens.matchesDateFilter(s2.startTime, com.example.ui.screens.DateFilterOption.TODAY, now))
  }

  @Test
  fun externalReferenceHelper_buildsContextualGoogleAndChatGptQueries() {
    val doubt = DoubtItem(
      id = 55L,
      subject = "Biology",
      topic = "Cellular Respiration: ATP Synthase",
      doubtSnippet = "How does proton gradient synthesize ATP?",
      conversationalContext = "Oxidative phosphorylation in mitochondria",
      quickAnswer = "Proton flow spins ATP synthase rotor.",
      detailedAnswer = "Detailed explanation",
      notificationSummary = "ATP Synthase"
    )
    val googleQuery = com.example.util.ExternalReferenceHelper.buildSearchQuery(doubt)
    assertTrue(googleQuery.contains("ATP Synthase"))
    assertTrue(googleQuery.contains("proton gradient"))

    val chatGptPrompt = com.example.util.ExternalReferenceHelper.buildChatGptPrompt(doubt)
    assertTrue(chatGptPrompt.contains("Subject: Biology"))
    assertTrue(chatGptPrompt.contains("Conversation Context: Oxidative phosphorylation"))
    assertTrue(chatGptPrompt.contains("How does proton gradient synthesize ATP?"))
  }

  @Test
  fun autoReadAloud_toggle_updatesState() {
    ListeningStateManager.setAutoReadAloud(false)
    assertFalse(ListeningStateManager.autoReadAloud.value)
    ListeningStateManager.setAutoReadAloud(true)
    assertTrue(ListeningStateManager.autoReadAloud.value)
  }

  @Test
  fun factCheckingMode_toggleAndVerificationSourceSerialization_areAccurate() {
    ListeningStateManager.setFactCheckingMode(true)
    assertTrue(ListeningStateManager.factCheckingMode.value)
    ListeningStateManager.setFactCheckingMode(false)
    assertFalse(ListeningStateManager.factCheckingMode.value)

    val sources = listOf(
      com.example.data.model.VerificationSource(
        title = "Scikit-learn Official Docs: Random Forest",
        url = "https://scikit-learn.org/stable/modules/ensemble.html#forest",
        excerpt = "Ensemble trees reduce variance via bagging."
      ),
      com.example.data.model.VerificationSource(
        title = "Breiman (2001)",
        url = "https://link.springer.com/article/10.1023/A:1010933404324",
        excerpt = "Independent trees vote by majority."
      )
    )
    val encoded = DoubtItem.encodeVerificationSources(sources)
    val doubt = DoubtItem(
      doubtSnippet = "How do decision trees work together?",
      topic = "Random Forest",
      quickAnswer = "Each tree votes and majority wins.",
      detailedAnswer = "Detailed ensemble explanation.",
      notificationSummary = "Random Forest",
      isFactChecked = true,
      verificationStatus = "Verified via 2 External Source(s)",
      verificationSourcesJson = encoded
    )

    val decoded = doubt.getVerificationSources()
    assertEquals(2, decoded.size)
    assertEquals("Scikit-learn Official Docs: Random Forest", decoded[0].title)
    assertTrue(decoded[0].url.startsWith("https://"))
    assertEquals("Ensemble trees reduce variance via bagging.", decoded[0].excerpt)

    val exported = com.example.util.DocumentExportHelper.buildStructuredText(
      conversationTurns = emptyList(),
      doubts = listOf(doubt),
      documentTitle = "Fact-Checked Export"
    )
    assertTrue(exported.contains("FACT-CHECKING VERIFICATION"))
    assertTrue(exported.contains("https://scikit-learn.org/stable/modules/ensemble.html#forest"))
  }

  @Test
  fun defaultVerificationSourcesForTopic_returnsAuthoritativeUrls() {
    val sources = com.example.ai.ContextAnalysisService.defaultVerificationSourcesForTopic(
      subject = "Biology",
      topic = "Cellular Respiration: ATP Synthase",
      queryText = "How does proton gradient synthesize ATP?"
    )
    assertTrue(sources.isNotEmpty())
    assertTrue(sources.all { it.url.startsWith("https://") && it.title.isNotBlank() })
  }

  @Test
  fun dailyInsightCalculator_selectsMostSignificantTodayDoubtAndTracksProgressDelta() {
    val now = 1_760_020_000_000L
    val yesterday = now - 86_400_000L

    val earlierSession = com.example.data.model.ConversationSession(
      id = 1L,
      startTime = yesterday,
      endTime = yesterday + 300_000L,
      title = "Ensemble Bagging",
      category = "Machine Learning",
      averageDoubtIntensity = 0.85f,
      peakDoubtIntensity = 0.90f,
      doubtCount = 1
    )
    val todaySession = com.example.data.model.ConversationSession(
      id = 2L,
      startTime = now - 3_600_000L,
      endTime = now - 1_800_000L,
      title = "Thermodynamics Review",
      category = "Physics",
      averageDoubtIntensity = 0.45f,
      peakDoubtIntensity = 0.72f,
      doubtCount = 2
    )

    val minorTodayDoubt = DoubtItem(
      id = 10L,
      sessionId = 2L,
      timestamp = now - 3_000_000L,
      doubtSnippet = "What is Kelvin?",
      subject = "Physics",
      topic = "Temperature Scales",
      quickAnswer = "Absolute temperature scale.",
      detailedAnswer = "Kelvin starts at absolute zero.",
      notificationSummary = "Kelvin is an absolute temperature scale.",
      confidenceScore = 0.35f
    )
    val majorTodayDoubt = DoubtItem(
      id = 11L,
      sessionId = 2L,
      timestamp = now - 1_800_000L,
      doubtSnippet = "Why does entropy always increase in an isolated thermodynamic system?",
      subject = "Physics",
      topic = "Second Law of Thermodynamics",
      quickAnswer = "Microstates naturally evolve toward higher probability equilibrium.",
      detailedAnswer = "Statistical mechanics shows spontaneous processes maximize accessible microstates.",
      notificationSummary = "Entropy increases because equilibrium macrostates have vastly more microstates.",
      confidenceScore = 0.82f,
      isAmbiguous = true
    )

    val insight = com.example.data.repository.DailyInsightCalculator.computeDailyInsight(
      doubts = listOf(minorTodayDoubt, majorTodayDoubt),
      sessions = listOf(earlierSession, todaySession),
      nowMillis = now
    )

    assertNotNull(insight)
    assertTrue(insight!!.isFromToday)
    assertEquals(11L, insight.mostSignificantDoubt?.id)
    assertEquals("Second Law of Thermodynamics", insight.headline)
    assertEquals(2, insight.todayDoubtCount)
    assertEquals(1, insight.todaySessionCount)
    assertEquals(0.45f, insight.todayAverageIntensity, 0.01f)
    assertEquals(0.85f, insight.previousAverageIntensity!!, 0.01f)
    assertEquals(-0.40f, insight.intensityDelta!!, 0.01f)
    assertTrue(insight.progressNarrative.contains("40%"))
  }

  @Test
  fun dailyInsightCalculator_returnsNullWhenEmptyAndFallsBackWhenOnlyPriorDaysExist() {
    val emptyInsight = com.example.data.repository.DailyInsightCalculator.computeDailyInsight(
      doubts = emptyList(),
      sessions = emptyList()
    )
    assertNull(emptyInsight)

    val now = 1_760_020_000_000L
    val twoDaysAgo = now - (2 * 86_400_000L)
    val priorDoubt = DoubtItem(
      id = 21L,
      timestamp = twoDaysAgo,
      doubtSnippet = "How does ATP synthase spin?",
      subject = "Biology",
      topic = "ATP Synthase",
      quickAnswer = "Proton flow drives the F0 rotor.",
      detailedAnswer = "Chemiosmotic proton gradient powers ATP phosphorylation.",
      notificationSummary = "Proton flow powers ATP synthesis.",
      confidenceScore = 0.76f
    )
    val fallbackInsight = com.example.data.repository.DailyInsightCalculator.computeDailyInsight(
      doubts = listOf(priorDoubt),
      sessions = emptyList(),
      nowMillis = now
    )
    assertNotNull(fallbackInsight)
    assertFalse(fallbackInsight!!.isFromToday)
    assertEquals("ATP Synthase", fallbackInsight.headline)
    assertTrue(fallbackInsight.progressNarrative.contains("No doubts analyzed today yet"))
  }

  @Test
  fun doubtFrequencyCalculator_bucketsLast30DaysComputesMetricsAndFiltersBySubject() {
    val now = 1_760_020_000_000L
    val day = 86_400_000L

    val doubts = listOf(
      DoubtItem(
        id = 1L,
        timestamp = now - 1_000L, // Today (day 29)
        doubtSnippet = "Why does entropy increase?",
        subject = "Physics",
        topic = "Thermodynamics",
        quickAnswer = "More microstates.",
        detailedAnswer = "Statistical equilibrium.",
        notificationSummary = "Entropy"
      ),
      DoubtItem(
        id = 2L,
        timestamp = now - 2_000L, // Today (day 29)
        doubtSnippet = "How does Carnot cycle reach max efficiency?",
        subject = "Physics",
        topic = "Carnot Engine",
        quickAnswer = "Reversible isothermal and adiabatic steps.",
        detailedAnswer = "Zero entropy generation.",
        notificationSummary = "Carnot"
      ),
      DoubtItem(
        id = 3L,
        timestamp = now - (3 * day), // 3 days ago (day 26)
        doubtSnippet = "Why does quicksort degrade?",
        subject = "Computer Science",
        topic = "Quicksort",
        quickAnswer = "Skewed pivots.",
        detailedAnswer = "O(n^2) worst case.",
        notificationSummary = "Quicksort"
      ),
      DoubtItem(
        id = 4L,
        timestamp = now - (10 * day), // 10 days ago (prior 7d window, day 19)
        doubtSnippet = "How does bagging reduce variance?",
        subject = "Machine Learning",
        topic = "Random Forest",
        quickAnswer = "Bootstrapped ensemble averaging.",
        detailedAnswer = "Independent trees average out variance.",
        notificationSummary = "Bagging"
      ),
      DoubtItem(
        id = 5L,
        timestamp = now - (45 * day), // Outside 30-day window (should be excluded)
        doubtSnippet = "Old question outside window",
        subject = "Biology",
        topic = "Osmosis",
        quickAnswer = "Water movement.",
        detailedAnswer = "Semipermeable membrane.",
        notificationSummary = "Osmosis"
      )
    )

    val summaryAll = com.example.data.repository.DoubtFrequencyCalculator.compute30DayFrequency(
      doubts = doubts,
      sessions = emptyList(),
      nowMillis = now
    )

    assertEquals(30, summaryAll.points.size)
    assertEquals(4, summaryAll.totalDoubts30d)
    assertEquals(3, summaryAll.activeDaysCount)
    assertEquals(2, summaryAll.peakDay?.doubtCount)
    assertEquals(true, summaryAll.peakDay?.isToday)
    assertEquals(3, summaryAll.recentSevenDayTotal)
    assertEquals(1, summaryAll.priorSevenDayTotal)
    assertEquals(2, summaryAll.weekOverWeekDelta)
    assertTrue(summaryAll.points.last().rollingSevenDayAverage > 0.4f)
    assertTrue(summaryAll.points.last().fullDateLabel.contains(","))
    assertTrue(summaryAll.points.last().averageIntensity > 0f)

    val physicsOnly = com.example.data.repository.DoubtFrequencyCalculator.compute30DayFrequency(
      doubts = doubts,
      sessions = emptyList(),
      subjectFilter = "Physics",
      nowMillis = now
    )
    assertEquals(2, physicsOnly.totalDoubts30d)
    assertEquals(1, physicsOnly.activeDaysCount)
  }

  @Test
  fun exportReminderManager_shouldSendExportReminder_evaluatesStalenessAndCooldown() {
    val now = 1_760_500_000_000L
    val day = 86_400_000L

    // Disabled -> never remind
    assertFalse(
      com.example.util.ExportReminderManager.shouldSendExportReminder(
        remindersEnabled = false,
        intervalDays = 3,
        lastExportTimestamp = 0L,
        lastReminderSentTimestamp = 0L,
        latestActivityTimestamp = now - (5 * day),
        totalSessionsCount = 4,
        totalDoubtsCount = 4,
        nowMillis = now
      )
    )

    // No history -> do not remind
    assertFalse(
      com.example.util.ExportReminderManager.shouldSendExportReminder(
        remindersEnabled = true,
        intervalDays = 3,
        lastExportTimestamp = 0L,
        lastReminderSentTimestamp = 0L,
        latestActivityTimestamp = 0L,
        totalSessionsCount = 0,
        totalDoubtsCount = 0,
        nowMillis = now
      )
    )

    // Exported recently (1 day ago with 3-day threshold) -> do not remind
    assertFalse(
      com.example.util.ExportReminderManager.shouldSendExportReminder(
        remindersEnabled = true,
        intervalDays = 3,
        lastExportTimestamp = now - day,
        lastReminderSentTimestamp = 0L,
        latestActivityTimestamp = now,
        totalSessionsCount = 5,
        totalDoubtsCount = 6,
        nowMillis = now
      )
    )

    // Exported 4 days ago (exceeds 3-day threshold) -> remind!
    assertTrue(
      com.example.util.ExportReminderManager.shouldSendExportReminder(
        remindersEnabled = true,
        intervalDays = 3,
        lastExportTimestamp = now - (4 * day),
        lastReminderSentTimestamp = 0L,
        latestActivityTimestamp = now - day,
        totalSessionsCount = 5,
        totalDoubtsCount = 6,
        nowMillis = now
      )
    )

    // Within cooldown after sending a reminder -> suppress duplicate
    assertFalse(
      com.example.util.ExportReminderManager.shouldSendExportReminder(
        remindersEnabled = true,
        intervalDays = 3,
        lastExportTimestamp = now - (4 * day),
        lastReminderSentTimestamp = now - day,
        latestActivityTimestamp = now,
        totalSessionsCount = 5,
        totalDoubtsCount = 6,
        nowMillis = now
      )
    )

    // Never exported & 3+ sessions accumulated -> remind
    assertTrue(
      com.example.util.ExportReminderManager.shouldSendExportReminder(
        remindersEnabled = true,
        intervalDays = 3,
        lastExportTimestamp = 0L,
        lastReminderSentTimestamp = 0L,
        latestActivityTimestamp = now,
        totalSessionsCount = 3,
        totalDoubtsCount = 3,
        nowMillis = now
      )
    )
  }

  @Test
  fun offlineKnowledgeBase_providesAccurateStemAnswersAndFiltersCasualChitChat() {
    assertFalse(com.example.ai.OfflineKnowledgeBase.isLikelyDoubtOrQuestion("Hey guys, let's grab coffee at 3pm."))
    assertTrue(com.example.ai.OfflineKnowledgeBase.isLikelyDoubtOrQuestion("Explain Bayes theorem with an example"))

    val bayesResult = com.example.ai.ContextAnalysisService().fallbackContextAnalysis(
      segment = "How does Bayes theorem update probabilities?",
      surroundingContext = emptyList(),
      factCheckingMode = true
    )
    assertTrue(bayesResult.isDoubt)
    assertEquals("Mathematics", bayesResult.subject)
    assertTrue(bayesResult.quickAnswer.contains("P(A|B)"))
    assertTrue(bayesResult.detailedAnswer.contains("Prior"))
    assertTrue(bayesResult.isFactChecked)

    val tcpResult = com.example.ai.ContextAnalysisService().fallbackContextAnalysis(
      segment = "What is the difference between TCP and UDP?",
      surroundingContext = emptyList(),
      factCheckingMode = false
    )
    assertTrue(tcpResult.isDoubt)
    assertEquals("Computer Science", tcpResult.subject)
    assertTrue(tcpResult.quickAnswer.contains("3-way handshake", ignoreCase = true))

    // Explicit query flag guarantees an answer even for terse phrases without question marks
    val explicitResult = com.example.ai.ContextAnalysisService().fallbackContextAnalysis(
      segment = "overfitting in random forest",
      surroundingContext = emptyList(),
      factCheckingMode = false,
      isExplicitDoubtQuery = true
    )
    assertTrue(explicitResult.isDoubt)
    assertEquals("Machine Learning", explicitResult.subject)
    assertTrue(explicitResult.quickAnswer.contains("majority vote", ignoreCase = true))
  }

  @Test
  fun audioWavEncoder_computesRmsAndGeneratesValidRiffWaveHeader() {
    val silent = ShortArray(160) { 0 }
    assertEquals(0f, com.example.audio.AudioWavEncoder.computeNormalizedRms(silent, silent.size), 0.001f)

    val active = ShortArray(160) { idx -> if (idx % 2 == 0) 4000 else -4000 }
    val rms = com.example.audio.AudioWavEncoder.computeNormalizedRms(active, active.size)
    assertTrue(rms > 0.3f && rms <= 1.0f)

    val pcmBytes = com.example.audio.AudioWavEncoder.shortsToLittleEndianBytes(active, active.size)
    assertEquals(320, pcmBytes.size)

    val wav = com.example.audio.AudioWavEncoder.encodePcm16ToWav(pcmBytes, 16_000, 1)
    assertEquals(44 + pcmBytes.size, wav.size)
    assertEquals('R'.code.toByte(), wav[0])
    assertEquals('I'.code.toByte(), wav[1])
    assertEquals('F'.code.toByte(), wav[2])
    assertEquals('F'.code.toByte(), wav[3])
    assertEquals('W'.code.toByte(), wav[8])
    assertEquals('A'.code.toByte(), wav[9])
    assertEquals('V'.code.toByte(), wav[10])
    assertEquals('E'.code.toByte(), wav[11])
  }

  @Test
  fun answerEngine_buildsStructuredImmediateAnswerFromAnalysis() {
    val engine = com.example.ai.AnswerEngine()
    val analysis = com.example.ai.ContextAnalysisResult(
      isDoubt = true,
      subject = "Physics",
      topic = "Convection & Buoyancy",
      intent = "Understand why heated air rises",
      importantConcepts = listOf("Density", "Buoyancy", "Thermal Expansion"),
      doubtType = "Working principle",
      doubtSnippet = "Why does warm air rise?",
      quickAnswer = "Warm air expands and becomes less dense than surrounding cool air, so buoyant force pushes it upward.",
      detailedAnswer = "Heating air increases molecular kinetic energy and volume, lowering density rho = m/V.",
      notificationSummary = "Warm air is less dense and rises.",
      isAmbiguous = false,
      clarificationQuestion = null,
      suggestedOptions = listOf("Ideal Gas Law"),
      referenceMaterials = "NOAA SciJinks",
      conversationSuggestions = "How does adiabatic cooling work?",
      confidence = 0.94f,
      isFactChecked = true,
      verificationStatus = "Verified via Google Search (2 Source(s))",
      verificationSources = listOf(
        com.example.data.model.VerificationSource(
          title = "NOAA Convection",
          url = "https://scijinks.gov/weather-convection/",
          excerpt = "Warm air expands and rises."
        )
      )
    )

    val result = engine.buildAnswerFromAnalysis(
      analysis = analysis,
      query = "Why does warm air rise?",
      capturedViaVoice = true,
      doubtId = 88L
    )

    assertEquals(88L, result.doubtId)
    assertEquals("Physics", result.subject)
    assertEquals("Gemini + Google Search", result.groundingLabel)
    assertTrue(result.capturedViaVoice)
    assertTrue(result.quickAnswer.contains("less dense"))
    assertEquals(1, result.sources.size)
  }

  @Test
  fun clipboardHelper_formatsQuickAndDetailedAnswersWithoutDuplication() {
    val combined = com.example.util.ClipboardHelper.formatAnswerForClipboard(
      quickAnswer = "  Quick core summary. ",
      detailedAnswer = "  Detailed breakdown with steps. ",
      includeDetailed = true
    )
    assertEquals("Quick core summary.\n\nDetailed breakdown with steps.", combined)

    val quickOnly = com.example.util.ClipboardHelper.formatAnswerForClipboard(
      quickAnswer = "Quick core summary.",
      detailedAnswer = "Detailed breakdown with steps.",
      includeDetailed = false
    )
    assertEquals("Quick core summary.", quickOnly)

    val identical = com.example.util.ClipboardHelper.formatAnswerForClipboard(
      quickAnswer = "Same text.",
      detailedAnswer = "Same text.",
      includeDetailed = true
    )
    assertEquals("Same text.", identical)
  }

  @Test
  fun answerEngineResult_fromDoubtItem_roundTripsQuestionAnswerAndSources() {
    val doubt = DoubtItem(
      id = 55L,
      timestamp = 1_760_600_000_000L,
      doubtSnippet = "What is Rayleigh scattering?",
      subject = "Physics",
      topic = "Optics: Rayleigh Scattering",
      importantConcepts = "Wavelength, Scattering, Atmosphere",
      doubtType = "Voice Answer Engine",
      quickAnswer = "Shorter blue wavelengths scatter much more strongly off air molecules.",
      detailedAnswer = "Intensity scales as 1 / lambda^4.",
      notificationSummary = "Blue light scatters more.",
      confidenceScore = 0.94f,
      isFactChecked = true,
      verificationStatus = "Verified via Google Search",
      verificationSourcesJson = DoubtItem.encodeVerificationSources(
        listOf(
          com.example.data.model.VerificationSource(
            title = "NASA Sky Color",
            url = "https://spaceplace.nasa.gov/blue-sky/",
            excerpt = "Blue light travels as shorter, smaller waves."
          )
        )
      )
    )

    val mapped = com.example.ai.AnswerEngineResult.fromDoubtItem(doubt)
    assertEquals(55L, mapped.doubtId)
    assertEquals("What is Rayleigh scattering?", mapped.query)
    assertEquals("Physics", mapped.subject)
    assertEquals("Optics: Rayleigh Scattering", mapped.topic)
    assertEquals("Gemini + Google Search", mapped.groundingLabel)
    assertTrue(mapped.capturedViaVoice)
    assertEquals(3, mapped.keyConcepts.size)
    assertEquals(1, mapped.sources.size)
    assertEquals("https://spaceplace.nasa.gov/blue-sky/", mapped.sources.first().url)
  }

  @Test
  fun ttsManager_sanitizeForSpeech_stripsMarkdownAndNormalizesWhitespace() {
    val cleaned = com.example.util.TtsManager.sanitizeForSpeech("**Key Point**:  Use   `Room` #1  for local   persistence.")
    assertEquals("Key Point : Use Room 1 for local persistence.", cleaned)
  }

  @Test
  fun documentExport_savedAnswerEngineHistory_omitsEmptyTranscriptAndFormatsQaEntries() {
    val savedResults = listOf(
      com.example.ai.AnswerEngineResult(
        doubtId = 101L,
        query = "What causes the greenhouse effect?",
        subject = "Physics",
        topic = "Greenhouse Effect",
        quickAnswer = "Greenhouse gases absorb and re-emit outgoing infrared thermal radiation.",
        detailedAnswer = "CO2, methane, and water vapor trap longwave infrared energy in the lower atmosphere.",
        keyConcepts = listOf("Infrared Radiation", "CO2"),
        confidence = 0.96f,
        groundingLabel = "Gemini + Google Search",
        isFactChecked = true,
        verificationStatus = "Verified via Google Search",
        sources = listOf(
          com.example.data.model.VerificationSource(
            title = "NASA Climate",
            url = "https://climate.nasa.gov/causes/",
            excerpt = "Gases trap heat radiating toward space."
          )
        ),
        capturedViaVoice = true
      ),
      com.example.ai.AnswerEngineResult(
        doubtId = 102L,
        query = "How does binary search achieve O(log n)?",
        subject = "Computer Science",
        topic = "Binary Search",
        quickAnswer = "It halves the remaining sorted search interval on every comparison.",
        detailedAnswer = "After k comparisons, at most n / 2^k elements remain to inspect.",
        keyConcepts = listOf("Divide and Conquer", "Logarithmic Time"),
        confidence = 0.95f,
        groundingLabel = "Offline Knowledge",
        isFactChecked = false,
        verificationStatus = "",
        sources = emptyList(),
        capturedViaVoice = false
      )
    )

    val doubtItems = savedResults.map { it.toDoubtItem(conversationalContext = "Saved History") }
    val exported = com.example.util.DocumentExportHelper.buildStructuredText(
      conversationTurns = emptyList(),
      doubts = doubtItems,
      documentTitle = "DoubtSense Saved Q&A History (2 Items)"
    )

    assertFalse(exported.contains("PART 1: FULL CONVERSATION TRANSCRIPT"))
    assertTrue(exported.contains("SAVED QUESTIONS & AI-GENERATED ANSWERS"))
    assertTrue(exported.contains("DoubtSense Saved Q&A History (2 Items)"))
    assertTrue(exported.contains("What causes the greenhouse effect?"))
    assertTrue(exported.contains("absorb and re-emit outgoing infrared thermal radiation"))
    assertTrue(exported.contains("How does binary search achieve O(log n)?"))
    assertTrue(exported.contains("halves the remaining sorted search interval"))
    assertTrue(exported.contains("https://climate.nasa.gov/causes/"))
  }

  @Test
  fun answerEngine_analyzeIntentClarity_scoresClearVsAmbiguousInputs() {
    val clearScore = com.example.ai.AnswerEngine.analyzeIntentClarity(
      query = "How does backpropagation update neural network weights?",
      conversationContext = emptyList(),
      modelConfidence = 0.90f,
      isAmbiguous = false
    )
    val ambiguousScore = com.example.ai.AnswerEngine.analyzeIntentClarity(
      query = "um it",
      conversationContext = emptyList(),
      modelConfidence = 0.72f,
      isAmbiguous = true
    )

    assertTrue("Expected clear question to score >= 0.90 but was $clearScore", clearScore >= 0.90f)
    assertTrue("Expected ambiguous terse query to score < 0.55 but was $ambiguousScore", ambiguousScore < 0.55f)

    val (pctClear, labelClear) = com.example.ui.components.formatConfidenceIndicator(0.91f)
    assertEquals(91, pctClear)
    assertEquals("91% clear", labelClear)

    val (pctUnclear, labelUnclear) = com.example.ui.components.formatConfidenceIndicator(0.45f)
    assertEquals(45, pctUnclear)
    assertEquals("45% unclear", labelUnclear)
  }

  @Test
  fun documentExport_buildCsv_outputsRfc4180RowsWithEscapingAndCustomTags() {
    val doubts = listOf(
      DoubtItem(
        id = 12L,
        timestamp = 1_760_600_000_000L,
        doubtSnippet = "Why use \"Quicksort\" in-place?",
        subject = "Computer Science",
        topic = "Quicksort",
        quickAnswer = "Low memory overhead\nand cache locality.",
        detailedAnswer = "O(log n) stack space on average.",
        notificationSummary = "Fast in-place divide and conquer.",
        customTag = "Work",
        isStarred = true,
        oneSentenceSummary = "Quicksort sorts in-place with O(log n) average stack overhead."
      )
    )

    val csv = com.example.util.DocumentExportHelper.buildCsv(
      conversationTurns = listOf("Colleague: Let's pick a sorting algorithm."),
      doubts = doubts
    )

    val lines = csv.trim().lines()
    assertTrue(lines.first().startsWith("ID,RecordedAt,Topic,Subject,CustomTag,Starred,Question,OneSentenceSummary"))
    assertTrue(csv.contains("\"Work\""))
    assertTrue(csv.contains(",true,"))
    assertTrue(csv.contains("\"Why use \"\"Quicksort\"\" in-place?\""))
    assertTrue(csv.contains("Quicksort sorts in-place with O(log n) average stack overhead."))
  }

  @Test
  fun semanticSearchHelper_ranksConceptualQueriesAndHighlightsMatches() {
    val items = listOf(
      DoubtItem(
        id = 1L,
        doubtSnippet = "How does chloroplast ATP synthesis work?",
        subject = "Biology",
        topic = "Photosynthesis",
        quickAnswer = "Light energy converts ADP into ATP inside thylakoids.",
        detailedAnswer = "Proton motive force drives synthase.",
        notificationSummary = "Photosynthesis energy"
      ),
      DoubtItem(
        id = 2L,
        doubtSnippet = "Explain quicksort time complexity",
        subject = "Computer Science",
        topic = "Algorithms",
        quickAnswer = "Partitioning yields efficient O(n log n) average runtime.",
        detailedAnswer = "Good pivots keep sorting fast.",
        notificationSummary = "Sorting runtime"
      )
    )

    // Conceptual query ("performance algorithm" has no exact substring in topic, matches cluster)
    val ranked = com.example.util.SemanticSearchHelper.rankBySemanticAndKeyword(
      items = items,
      query = "fast runtime optimization"
    ) { "${it.topic} ${it.doubtSnippet} ${it.quickAnswer} ${it.detailedAnswer}" }

    assertEquals(1, ranked.size)
    assertEquals(2L, ranked.first().id)

    val highlighted = com.example.util.SemanticSearchHelper.buildHighlightedAnnotatedString(
      text = "Partitioning yields fast O(n log n) runtime.",
      query = "fast runtime",
      highlightBackground = androidx.compose.ui.graphics.Color.Cyan,
      highlightForeground = androidx.compose.ui.graphics.Color.Black
    )
    assertTrue("Expected SpanStyle highlights for matched tokens", highlighted.spanStyles.isNotEmpty())
  }

  @Test
  fun doubtRepository_sortWithPinnedFirstAndFilterRecentDays_behavesAccurately() {
    val now = 1_760_700_000_000L
    val day = 86_400_000L
    val pinnedOlder = DoubtItem(
      id = 1L,
      timestamp = now - (10L * day),
      doubtSnippet = "Pinned older doubt",
      topic = "Math",
      quickAnswer = "Q1",
      detailedAnswer = "D1",
      notificationSummary = "N1",
      isStarred = true
    )
    val unpinnedRecent = DoubtItem(
      id = 2L,
      timestamp = now - (2L * day),
      doubtSnippet = "Recent unpinned doubt",
      topic = "Physics",
      quickAnswer = "Q2",
      detailedAnswer = "D2",
      notificationSummary = "N2",
      isStarred = false
    )

    val sorted = com.example.data.repository.DoubtRepository.sortWithPinnedFirst(
      listOf(unpinnedRecent, pinnedOlder)
    )
    assertEquals(listOf(1L, 2L), sorted.map { it.id })

    val recentOnly = com.example.data.repository.DoubtRepository.filterRecentDays(
      doubts = listOf(pinnedOlder, unpinnedRecent),
      days = 7,
      nowMillis = now
    )
    assertEquals(listOf(2L), recentOnly.map { it.id })
  }

  @Test
  fun voiceCommandProcessor_parsesAllSupportedVoiceCommands() {
    assertEquals(
      com.example.util.VoiceCommand.EXPORT_HISTORY,
      com.example.util.VoiceCommandProcessor.parseCommand("Please export my history!")
    )
    assertEquals(
      com.example.util.VoiceCommand.CLEAR_LIST,
      com.example.util.VoiceCommandProcessor.parseCommand("Clear list")
    )
    assertEquals(
      com.example.util.VoiceCommand.SWITCH_TO_DARK_MODE,
      com.example.util.VoiceCommandProcessor.parseCommand("Switch to dark mode")
    )
    assertEquals(
      com.example.util.VoiceCommand.SWITCH_TO_LIGHT_MODE,
      com.example.util.VoiceCommandProcessor.parseCommand("Enable light mode")
    )
    assertEquals(
      com.example.util.VoiceCommand.SWITCH_TO_HIGH_CONTRAST,
      com.example.util.VoiceCommandProcessor.parseCommand("Switch to high contrast")
    )
    assertNull(
      com.example.util.VoiceCommandProcessor.parseCommand("Why does warm air rise?")
    )
  }

  @Test
  fun computeWeeklyResolvedBuckets_countsResolvedDoubtsPerDayAcrossLast7Days() {
    val now = 1_760_700_000_000L
    val day = 86_400_000L
    val doubts = listOf(
      DoubtItem(
        id = 1L,
        timestamp = now - 1_000L,
        doubtSnippet = "Resolved today 1",
        topic = "Physics",
        quickAnswer = "Answer 1",
        detailedAnswer = "Detail 1",
        notificationSummary = "S1"
      ),
      DoubtItem(
        id = 2L,
        timestamp = now - 2_000L,
        doubtSnippet = "Resolved today 2",
        topic = "Math",
        quickAnswer = "Answer 2",
        detailedAnswer = "Detail 2",
        notificationSummary = "S2"
      ),
      DoubtItem(
        id = 3L,
        timestamp = now - (3L * day),
        doubtSnippet = "Resolved 3 days ago",
        topic = "CS",
        quickAnswer = "Answer 3",
        detailedAnswer = "",
        notificationSummary = "S3"
      ),
      DoubtItem(
        id = 4L,
        timestamp = now - (12L * day),
        doubtSnippet = "Too old",
        topic = "Bio",
        quickAnswer = "Old",
        detailedAnswer = "Old",
        notificationSummary = "Old"
      )
    )

    val buckets = com.example.ui.components.computeWeeklyResolvedBuckets(doubts, nowMillis = now)
    assertEquals(7, buckets.size)
    assertEquals(2, buckets.last().resolvedCount)
    assertEquals(1, buckets[3].resolvedCount)
    assertEquals(3, buckets.sumOf { it.resolvedCount })
  }

  @Test
  fun buildTtsHighlightedText_highlightsActiveSpokenWordInsideAnswer() {
    val quick = "Warm air rises because heating lowers its density."
    val fullSpoken = "$quick Cooler air sinks underneath."
    val start = fullSpoken.indexOf("density")
    val end = start + "density".length - 1

    val annotated = com.example.ui.components.buildTtsHighlightedText(
      displayText = quick,
      fullSpokenText = fullSpoken,
      spokenRange = start..end,
      highlightBg = androidx.compose.ui.graphics.Color.Cyan,
      highlightFg = androidx.compose.ui.graphics.Color.Black
    )

    assertEquals(1, annotated.spanStyles.size)
    val span = annotated.spanStyles.first()
    assertEquals("density", annotated.text.substring(span.start, span.end))
  }

  @Test
  fun ttsManager_snapToWordStartAndSkipLeadingSpaces_handleWordBoundaries() {
    val text = "Warm air rises because heating lowers its density."
    // Middle of "because" -> snaps back to index of 'b'
    val midBecause = text.indexOf("because") + 3
    assertEquals(text.indexOf("because"), com.example.util.TtsManager.snapToWordStart(text, midBecause))

    // Already at word start -> unchanged
    val startRises = text.indexOf("rises")
    assertEquals(startRises, com.example.util.TtsManager.snapToWordStart(text, startRises))

    // Negative / empty safety
    assertEquals(0, com.example.util.TtsManager.snapToWordStart("", 5))
    assertEquals(0, com.example.util.TtsManager.snapToWordStart(text, -2))

    // Skip whitespace
    val spaceBeforeAir = text.indexOf(" ")
    assertEquals(text.indexOf("air"), com.example.util.TtsManager.skipLeadingSpaces(text, spaceBeforeAir))
  }

  @Test
  fun ttsManager_speechRateAndPitch_clampToSupportedRangeAndUpdateState() {
    com.example.util.TtsManager.setSpeechRate(0.1f)
    assertEquals(0.5f, com.example.util.TtsManager.speechRate.value, 0.001f)
    com.example.util.TtsManager.setSpeechRate(1.5f)
    assertEquals(1.5f, com.example.util.TtsManager.getSpeechRate(), 0.001f)
    com.example.util.TtsManager.setSpeechRate(3.0f)
    assertEquals(2.0f, com.example.util.TtsManager.speechRate.value, 0.001f)

    com.example.util.TtsManager.setSpeechPitch(0.2f)
    assertEquals(0.5f, com.example.util.TtsManager.speechPitch.value, 0.001f)
    com.example.util.TtsManager.setSpeechPitch(1.3f)
    assertEquals(1.3f, com.example.util.TtsManager.getSpeechPitch(), 0.001f)
    com.example.util.TtsManager.setSpeechPitch(4.5f)
    assertEquals(2.0f, com.example.util.TtsManager.speechPitch.value, 0.001f)

    com.example.util.TtsManager.setSpeechRate(1.0f)
    com.example.util.TtsManager.setSpeechPitch(1.0f)
  }

  @Test
  fun formatSessionDuration_and_matchesSessionQuery_handleDurationsAndCustomTags() {
    assertEquals("45s", com.example.ui.components.formatSessionDuration(10_000L, 55_000L))
    assertEquals("2m 15s", com.example.ui.components.formatSessionDuration(0L, 135_000L))
    assertEquals("1h 5m", com.example.ui.components.formatSessionDuration(0L, 3_900_000L))
    assertEquals("1s", com.example.ui.components.formatSessionDuration(5_000L, 5_000L))

    val session = com.example.data.model.ConversationSession(
      id = 9L,
      startTime = 1_760_700_000_000L,
      endTime = 1_760_700_120_000L,
      title = "System Design Cache Layer",
      category = "Computer Science",
      customTag = "Work",
      transcriptPreview = "Should we use write-through or write-back caching?",
      summary = "Explained write-through vs write-back cache consistency."
    )
    assertTrue(com.example.ui.screens.matchesSessionQuery(session, "Work", nowMillis = 1_760_700_120_000L))
    assertTrue(com.example.ui.screens.matchesSessionQuery(session, "consistency", nowMillis = 1_760_700_120_000L))
    assertFalse(com.example.ui.screens.matchesSessionQuery(session, "mitosis", nowMillis = 1_760_700_120_000L))
  }

  @Test
  fun documentExportHelper_buildSuggestedSessionFileName_sanitizesTitleAndAppliesFormatExtension() {
    val session = com.example.data.model.ConversationSession(
      id = 42L,
      endTime = 1_760_700_120_000L,
      title = "Physics: Thermodynamics & Entropy!"
    )

    val txtName = com.example.util.DocumentExportHelper.buildSuggestedSessionFileName(
      session = session,
      format = com.example.util.ExportDocumentFormat.STRUCTURED_TEXT
    )
    val pdfName = com.example.util.DocumentExportHelper.buildSuggestedSessionFileName(
      session = session,
      format = com.example.util.ExportDocumentFormat.PDF
    )

    assertTrue(txtName.startsWith("doubtsense_physics_thermodynamics_entropy_"))
    assertTrue(txtName.endsWith(".txt"))
    assertFalse(txtName.contains("!"))
    assertTrue(pdfName.startsWith("doubtsense_physics_thermodynamics_entropy_"))
    assertTrue(pdfName.endsWith(".pdf"))
  }

  @Test
  fun conversationSession_tagHelpers_parseEncodeAndMatchMultipleLabels() {
    val encoded = com.example.data.model.ConversationSession.encodeTags(
      listOf("Work", " Study ", "work", "Exam, Prep", "")
    )
    assertEquals("Work, Study, Exam Prep", encoded)

    val session = com.example.data.model.ConversationSession(
      id = 7L,
      title = "System Architecture Review",
      customTag = encoded
    )
    assertEquals(listOf("Work", "Study", "Exam Prep"), session.getTagList())
    assertTrue(session.hasTag("work"))
    assertTrue(session.hasTag("Study"))
    assertTrue(session.hasTag("Exam Prep"))
    assertFalse(session.hasTag("Personal"))

    assertEquals("General", com.example.data.model.ConversationSession.encodeTags(emptyList()))
  }

  @Test
  fun categoryFrequencyCalculator_bucketsTaggedSessionsAcrossTimeAndDimensions() {
    val now = 1_760_700_000_000L
    val day = 86_400_000L
    val sessions = listOf(
      com.example.data.model.ConversationSession(
        id = 1L,
        startTime = now - 2_000L,
        endTime = now - 1_000L,
        title = "Distributed Locks",
        category = "Systems",
        customTag = "Work, Study"
      ),
      com.example.data.model.ConversationSession(
        id = 2L,
        startTime = now - (1L * day),
        endTime = now - (1L * day) + 1_000L,
        title = "Neural Net Backprop",
        category = "AI",
        customTag = "Study"
      ),
      com.example.data.model.ConversationSession(
        id = 3L,
        startTime = now - (2L * day),
        endTime = now - (2L * day) + 1_000L,
        title = "Sprint Planning API",
        category = "Systems",
        customTag = "Work"
      ),
      com.example.data.model.ConversationSession(
        id = 4L,
        startTime = now - (14L * day),
        endTime = now - (14L * day) + 1_000L,
        title = "Home Budget Review",
        category = "Finance",
        customTag = "Personal"
      )
    )

    // 7-day tag breakdown: excludes 14-day-old session, counts multi-tagged session under both Study and Work
    val summary7d = com.example.ui.components.CategoryFrequencyCalculator.computeCategoryFrequencyOverTime(
      sessions = sessions,
      period = com.example.ui.components.CategoryFrequencyPeriod.SEVEN_DAYS,
      dimension = com.example.ui.components.CategoryGroupingDimension.TAGS,
      nowMillis = now
    )
    assertEquals(7, summary7d.buckets.size)
    assertEquals(3, summary7d.totalSessionsCounted)
    val totals7d = summary7d.categories.associate { it.categoryName to it.totalCount }
    assertEquals(2, totals7d["Study"])
    assertEquals(2, totals7d["Work"])
    assertFalse(totals7d.containsKey("Personal"))
    // Today's bucket (last index) has Study=1 and Work=1
    val todayBucket = summary7d.buckets.last()
    assertEquals(1, todayBucket.countsByCategory["Study"])
    assertEquals(1, todayBucket.countsByCategory["Work"])

    // 4-week tag breakdown: includes the 14-day-old Personal session
    val summary4w = com.example.ui.components.CategoryFrequencyCalculator.computeCategoryFrequencyOverTime(
      sessions = sessions,
      period = com.example.ui.components.CategoryFrequencyPeriod.FOUR_WEEKS,
      dimension = com.example.ui.components.CategoryGroupingDimension.TAGS,
      nowMillis = now
    )
    assertEquals(4, summary4w.buckets.size)
    assertEquals(4, summary4w.totalSessionsCounted)
    val totals4w = summary4w.categories.associate { it.categoryName to it.totalCount }
    assertEquals(1, totals4w["Personal"])

    // Subject dimension over 4 weeks groups by session.category
    val summarySubjects = com.example.ui.components.CategoryFrequencyCalculator.computeCategoryFrequencyOverTime(
      sessions = sessions,
      period = com.example.ui.components.CategoryFrequencyPeriod.FOUR_WEEKS,
      dimension = com.example.ui.components.CategoryGroupingDimension.SUBJECTS,
      nowMillis = now
    )
    val subjectTotals = summarySubjects.categories.associate { it.categoryName to it.totalCount }
    assertEquals(2, subjectTotals["Systems"])
    assertEquals(1, subjectTotals["AI"])
    assertEquals(1, subjectTotals["Finance"])

    // 3-month bucketing creates 3 monthly buckets
    val summary3m = com.example.ui.components.CategoryFrequencyCalculator.computeCategoryFrequencyOverTime(
      sessions = sessions,
      period = com.example.ui.components.CategoryFrequencyPeriod.THREE_MONTHS,
      dimension = com.example.ui.components.CategoryGroupingDimension.TAGS,
      nowMillis = now
    )
    assertEquals(3, summary3m.buckets.size)
    assertEquals(4, summary3m.totalSessionsCounted)
  }

  @Test
  fun liveChatHighlight_classifiesDoubtSignalsVsNeutralSpeechAndResetsOnClear() {
    ListeningStateManager.clearTranscript()
    assertEquals(
      com.example.service.ChatTurnHighlightState.NEUTRAL,
      ListeningStateManager.classifyTextForChatHighlight("Let's grab coffee at 3pm after class.")
    )
    assertEquals(
      com.example.service.ChatTurnHighlightState.UNCERTAIN_LIVE,
      ListeningStateManager.classifyTextForChatHighlight("I don't understand how does backpropagation compute gradients?")
    )

    ListeningStateManager.updateLiveTranscript("Wait why does quicksort degrade to O(n squared)?")
    assertEquals(
      com.example.service.ChatTurnHighlightState.UNCERTAIN_LIVE,
      ListeningStateManager.liveTranscriptHighlight.value
    )

    ListeningStateManager.clearTranscript()
    assertEquals(com.example.service.ChatTurnHighlightState.NEUTRAL, ListeningStateManager.liveTranscriptHighlight.value)
    assertTrue(ListeningStateManager.liveChatTurns.value.isEmpty())
    assertNull(ListeningStateManager.liveDoubtAlert.value)
  }

  @Test
  fun documentExport_buildStructuredText_includesFullSessionAnalysisAndDoubtHistory() {
    val now = 1_760_800_000_000L
    val session = com.example.data.model.ConversationSession(
      id = 42L,
      startTime = now - 180_000L,
      endTime = now,
      title = "Distributed Consensus & Raft",
      category = "Distributed Systems",
      customTag = "Work, Study",
      transcriptJson = com.example.data.model.ConversationSession.encodeTranscriptTurns(
        listOf(
          "Engineer: Raft elects a leader via randomized election timeouts.",
          "Me: How does Raft prevent split brain during network partitions?"
        )
      ),
      averageDoubtIntensity = 0.74f,
      peakDoubtIntensity = 0.91f,
      doubtCount = 1,
      summary = "Majority quorum ensures at most one leader can commit entries per term."
    )
    val doubt = DoubtItem(
      id = 99L,
      sessionId = 42L,
      timestamp = now - 30_000L,
      doubtSnippet = "How does Raft prevent split brain during network partitions?",
      subject = "Distributed Systems",
      topic = "Raft Majority Quorum",
      quickAnswer = "A leader requires votes from a strict majority (> N/2) of nodes, which only one partition can have.",
      detailedAnswer = "Because any two majorities overlap in at least one node, two distinct leaders cannot be elected in the same term.",
      notificationSummary = "Strict majority quorums prevent split-brain leaders in Raft."
    )

    val report = com.example.util.DocumentExportHelper.buildStructuredText(
      conversationTurns = session.getTranscriptTurns(),
      doubts = listOf(doubt),
      documentTitle = "DoubtSense Doubt History & Session Analysis",
      sessions = listOf(session)
    )

    assertTrue(report.contains("SESSION ANALYSIS OVERVIEW"))
    assertTrue(report.contains("Sessions Analyzed: 1"))
    assertTrue(report.contains("Overall Avg Doubt Intensity: 74% (Peak: 91%)"))
    assertTrue(report.contains("Tags Covered: Work (1), Study (1)"))
    assertTrue(report.contains("Distributed Consensus & Raft"))
    assertTrue(report.contains("Duration: 3m 0s"))
    assertTrue(report.contains("Session Takeaway: Majority quorum ensures at most one leader"))
    assertTrue(report.contains("PART 1: FULL CONVERSATION TRANSCRIPT"))
    assertTrue(report.contains("PART 2: DETECTED DOUBTS & AI-GENERATED ANSWERS"))
    assertTrue(report.contains("Raft Majority Quorum"))
  }

  @Test
  fun chatVoiceInput_updatesPartialTranscriptSignalsAndResetsCleanly() {
    ListeningStateManager.clearTranscript()
    assertEquals(
      com.example.service.ChatVoiceInputState.Idle,
      ListeningStateManager.chatVoiceInputState.value
    )

    ListeningStateManager.chatCaptureListener.onCaptureStarted("Live Speech-to-Text")
    ListeningStateManager.chatCaptureListener.onAudioLevelChanged(0.72f)
    ListeningStateManager.chatCaptureListener.onElapsedSecondsChanged(4)
    ListeningStateManager.chatCaptureListener.onPartialTranscript("I don't understand how ATP synthase works")

    val recording = ListeningStateManager.chatVoiceInputState.value as? com.example.service.ChatVoiceInputState.Recording
    assertNotNull(recording)
    assertEquals("Live Speech-to-Text", recording!!.modeLabel)
    assertEquals(0.72f, recording.audioLevel, 0.01f)
    assertEquals(4, recording.elapsedSeconds)
    assertEquals("I don't understand how ATP synthase works", recording.partialTranscript)
    assertEquals("I don't understand how ATP synthase works", ListeningStateManager.liveTranscript.value)
    assertEquals(
      com.example.service.ChatTurnHighlightState.UNCERTAIN_LIVE,
      ListeningStateManager.liveTranscriptHighlight.value
    )

    ListeningStateManager.cancelChatVoiceInput()
    assertEquals(
      com.example.service.ChatVoiceInputState.Idle,
      ListeningStateManager.chatVoiceInputState.value
    )
    assertEquals("", ListeningStateManager.liveTranscript.value)
    assertEquals(0f, ListeningStateManager.audioRms.value, 0.001f)
  }

  @Test
  fun firestoreSessionAndDoubtBackup_fullFidelityMappingAndWriteMapsExcludeIdAndFilterNulls() {
    val session = com.example.data.model.ConversationSession(
      id = 5L,
      startTime = 1_760_900_000_000L,
      endTime = 1_760_900_060_000L,
      title = "Distributed Consensus & Raft",
      category = "Distributed Systems",
      transcriptJson = com.example.data.model.ConversationSession.encodeTranscriptTurns(
        listOf("Speaker: Raft uses randomized timeouts.", "Me: How does Raft prevent split brain?")
      ),
      transcriptPreview = "Me: How does Raft prevent split brain?",
      averageDoubtIntensity = 0.76f,
      peakDoubtIntensity = 0.91f,
      doubtCount = 2,
      summary = "Strict majority quorum prevents dual leaders.",
      customTag = "Work, Study",
      isPinned = true,
      cloudId = "session_deviceA_001",
      updatedAtMillis = 1_760_900_065_000L
    )

    val doubt = DoubtItem(
      id = 12L,
      sessionId = 5L,
      timestamp = 1_760_900_030_000L,
      doubtSnippet = "How does Raft prevent split brain?",
      topic = "Raft Majority Quorum",
      quickAnswer = "A leader needs votes from more than N/2 nodes.",
      detailedAnswer = "Two majorities always overlap in at least one node.",
      notificationSummary = "Majority quorum stops split brain.",
      conversationalContext = "Raft leader election discussion",
      confidenceScore = 0.92f,
      isStarred = true,
      subject = "Distributed Systems",
      importantConcepts = "Quorum, Leader Election, Term",
      doubtType = "Mechanism",
      intent = "Understand consensus safety",
      isAmbiguous = false,
      isFactChecked = true,
      verificationStatus = "Verified via 1 Source",
      verificationSourcesJson = DoubtItem.encodeVerificationSources(
        listOf(
          com.example.data.model.VerificationSource(
            title = "Raft Paper",
            url = "https://raft.github.io/",
            excerpt = "Election safety property."
          )
        )
      ),
      customTag = "Work, Study",
      oneSentenceSummary = "Strict majority quorums prevent dual Raft leaders.",
      cloudId = "doubt_deviceA_001",
      sessionCloudId = session.cloudId,
      updatedAtMillis = 1_760_900_035_000L
    )

    val sessionBackup = com.example.data.remote.FirestoreSessionBackup.fromRoomEntity(session)
    val sessionCreateMap = sessionBackup.toCreateMap()
    assertFalse("Document ID must never be written inside payload", sessionCreateMap.containsKey("id"))
    assertEquals("session_deviceA_001", sessionCreateMap["cloudId"])
    assertEquals(1_760_900_000_000L, sessionCreateMap["startTime"])
    assertEquals(1_760_900_060_000L, sessionCreateMap["endTime"])
    assertEquals(2L, sessionCreateMap["doubtCount"])
    assertEquals(true, sessionCreateMap["isPinned"])
    assertEquals(1_760_900_065_000L, sessionCreateMap["updatedAtMillis"])
    assertEquals(com.google.firebase.firestore.FieldValue.serverTimestamp(), sessionCreateMap["createdAt"])
    assertEquals(com.google.firebase.firestore.FieldValue.serverTimestamp(), sessionCreateMap["updatedAt"])

    val restoredSession = sessionBackup.toRoomEntity()
    assertEquals(session.cloudId, restoredSession.cloudId)
    assertEquals(session.startTime, restoredSession.startTime)
    assertEquals(session.endTime, restoredSession.endTime)
    assertEquals(session.averageDoubtIntensity, restoredSession.averageDoubtIntensity, 0.001f)
    assertEquals(session.peakDoubtIntensity, restoredSession.peakDoubtIntensity, 0.001f)
    assertEquals(session.doubtCount, restoredSession.doubtCount)
    assertEquals(session.summary, restoredSession.summary)
    assertEquals(session.customTag, restoredSession.customTag)
    assertEquals(session.isPinned, restoredSession.isPinned)
    assertEquals(session.updatedAtMillis, restoredSession.updatedAtMillis)

    val doubtBackup = com.example.data.remote.FirestoreDoubtBackup.fromRoomEntity(doubt)
    val doubtCreateMap = doubtBackup.toCreateMap()
    assertFalse("Document ID must never be written inside payload", doubtCreateMap.containsKey("id"))
    assertEquals("doubt_deviceA_001", doubtCreateMap["cloudId"])
    assertEquals("session_deviceA_001", doubtCreateMap["sessionCloudId"])
    assertEquals("A leader needs votes from more than N/2 nodes.", doubtCreateMap["quickAnswer"])
    assertEquals(true, doubtCreateMap["isFactChecked"])
    assertEquals(com.google.firebase.firestore.FieldValue.serverTimestamp(), doubtCreateMap["updatedAt"])

    val restoredDoubt = doubtBackup.toRoomEntity()
    assertEquals(doubt.cloudId, restoredDoubt.cloudId)
    assertEquals(doubt.sessionCloudId, restoredDoubt.sessionCloudId)
    assertEquals(doubt.quickAnswer, restoredDoubt.quickAnswer)
    assertEquals(doubt.detailedAnswer, restoredDoubt.detailedAnswer)
    assertEquals(doubt.subject, restoredDoubt.subject)
    assertTrue(restoredDoubt.isFactChecked)
    assertEquals(1, restoredDoubt.getVerificationSources().size)
  }

  @Test
  fun conversationSession_cloudIdGenerationAndSanitization_preventsCollisionsAndInvalidDocIds() {
    val first = com.example.data.model.ConversationSession.newCloudId("session")
    val second = com.example.data.model.ConversationSession.newCloudId("session")
    assertTrue(first.startsWith("session_"))
    assertTrue(second.startsWith("session_"))
    assertTrue("Generated cloudIds must be unique", first != second)
    assertTrue(com.example.data.model.ConversationSession.isValidCloudId(first))
    assertTrue(com.example.data.model.ConversationSession.isValidCloudId(second))

    val sanitized = com.example.data.model.ConversationSession.sanitizeCloudId("bad doc id / with spaces!")
    assertTrue(com.example.data.model.ConversationSession.isValidCloudId(sanitized))
    assertFalse(sanitized.contains(" "))
    assertFalse(sanitized.contains("/"))
  }

  @Test
  fun listeningStateManager_restoreSessionIntoLiveChat_repopulatesTurnsDoubtsAndHighlights() {
    ListeningStateManager.clearTranscript()
    val session = com.example.data.model.ConversationSession(
      id = 77L,
      startTime = 1_760_910_000_000L,
      endTime = 1_760_910_120_000L,
      title = "Thermodynamics Synced Session",
      category = "Physics",
      customTag = "Study",
      transcriptJson = com.example.data.model.ConversationSession.encodeTranscriptTurns(
        listOf(
          "Speaker: Heated air molecules move faster.",
          "Me: Wait, why does warm air actually rise?"
        )
      ),
      averageDoubtIntensity = 0.72f,
      peakDoubtIntensity = 0.85f,
      doubtCount = 1,
      summary = "Thermal expansion decreases density."
    )
    val linkedDoubt = DoubtItem(
      id = 88L,
      sessionId = 77L,
      sessionCloudId = session.cloudId,
      doubtSnippet = "Wait, why does warm air actually rise?",
      topic = "Convection & Buoyancy",
      subject = "Physics",
      quickAnswer = "Warm air is less dense than cooler air.",
      detailedAnswer = "Density decreases as temperature rises at constant pressure.",
      notificationSummary = "Warm air rises via buoyancy.",
      confidenceScore = 0.85f
    )

    ListeningStateManager.restoreSessionIntoLiveChat(session, listOf(linkedDoubt))

    assertEquals(77L, ListeningStateManager.activeSessionId.value)
    assertEquals(2, ListeningStateManager.conversationHistory.value.size)
    assertEquals(2, ListeningStateManager.liveChatTurns.value.size)
    assertEquals(
      com.example.service.ChatTurnHighlightState.DOUBT_CONFIRMED,
      ListeningStateManager.liveChatTurns.value.last().highlightState
    )
    assertEquals(88L, ListeningStateManager.latestDetectedDoubt.value?.id)
    assertEquals(1, ListeningStateManager.threadDoubts.value.size)
    assertTrue(ListeningStateManager.threadDoubts.value.first().flaggedSegments.isNotEmpty())
    assertEquals(3, ListeningStateManager.threadDoubts.value.first().clarificationQuestions.size)
    val snapshot = ListeningStateManager.getLiveSessionAnalysisSnapshot()
    assertNotNull(snapshot)
    assertEquals("Thermodynamics Synced Session", snapshot!!.title)
    assertEquals(1, snapshot.doubtCount)

    ListeningStateManager.clearTranscript()
  }

  @Test
  fun doubtSegmentHighlighter_extractsAndHighlightsOnlyFlaggedDoubtClauses() {
    val input = "Speaker: Today we covered mitochondria, but I don't understand how ATP synthase creates ATP."
    val segments = com.example.util.DoubtSegmentHighlighter.extractFlaggedSegments(
      inputText = input,
      aiSegments = emptyList(),
      doubtSnippet = input,
      keyConcepts = "ATP Synthase, Mitochondria"
    )
    assertTrue("Expected non-empty flagged segments", segments.isNotEmpty())
    assertTrue(
      "Expected doubt clause to be flagged, got $segments",
      segments.any { it.contains("ATP synthase", ignoreCase = true) }
    )
    assertFalse(
      "Expected casual prefix not to be flagged, got $segments",
      segments.any { it.contains("Today we covered", ignoreCase = true) }
    )

    val ranges = com.example.util.DoubtSegmentHighlighter.findHighlightRanges(input, segments)
    assertTrue(ranges.isNotEmpty())
    assertTrue("Highlight should start after the non-doubt clause", ranges.first().first > 20)

    val annotated = com.example.util.DoubtSegmentHighlighter.buildHighlightedDoubtAnnotatedString(
      text = input,
      flaggedSegments = segments,
      highlightBackground = androidx.compose.ui.graphics.Color.Yellow,
      highlightForeground = androidx.compose.ui.graphics.Color.Black
    )
    assertTrue(annotated.spanStyles.isNotEmpty())
  }

  @Test
  fun contextAnalysisService_buildThreeClarificationQuestions_alwaysProducesThreeDistinctQuestions() {
    val partial = com.example.ai.ContextAnalysisService.buildThreeClarificationQuestions(
      topic = "ATP Synthase",
      subject = "Biology",
      query = "How does the proton gradient power ATP synthase?",
      intent = "Understand chemiosmotic phosphorylation",
      importantConcepts = listOf("ATP Synthase", "Proton Gradient", "F0F1 Rotor"),
      aiQuestions = listOf("Does the proton gradient require oxygen directly"),
      isAmbiguous = true
    )
    assertEquals(3, partial.size)
    assertEquals(3, partial.map { it.lowercase() }.distinct().size)
    assertTrue(partial.all { it.isNotBlank() && it.endsWith("?") })
    assertEquals("Does the proton gradient require oxygen directly?", partial.first())

    val fallback = com.example.ai.ContextAnalysisService().fallbackContextAnalysis(
      segment = "Today we discussed thermodynamics, wait why does warm air actually rise?",
      surroundingContext = emptyList(),
      factCheckingMode = false
    )
    assertTrue(fallback.isDoubt)
    assertTrue(fallback.flaggedSegments.isNotEmpty())
    assertTrue(fallback.flaggedSegments.any { it.contains("warm air", ignoreCase = true) })
    assertEquals(3, fallback.clarificationQuestions.size)
    assertTrue(fallback.clarificationQuestions.all { it.endsWith("?") })
  }

  @Test
  fun conversationSummaryFormatter_buildsCopyableCleanTextAndMarkdownWithStatementsAndDoubts() {
    val turns = listOf(
      com.example.service.LiveChatTurn(
        id = 1L,
        text = "Speaker: Random Forest builds an ensemble of decision trees.",
        highlightState = com.example.service.ChatTurnHighlightState.NEUTRAL
      ),
      com.example.service.LiveChatTurn(
        id = 2L,
        text = "Student: We read chapter 3, but how do they actually vote together?",
        highlightState = com.example.service.ChatTurnHighlightState.DOUBT_CONFIRMED,
        doubtId = 10L,
        doubtTopic = "Random Forest Voting",
        subject = "Machine Learning",
        flaggedSegments = listOf("how do they actually vote together?")
      )
    )
    val doubt = DoubtItem(
      id = 10L,
      doubtSnippet = "how do they actually vote together?",
      subject = "Machine Learning",
      topic = "Random Forest Voting",
      intent = "Understand ensemble voting",
      quickAnswer = "Each tree predicts independently and majority vote determines the class.",
      detailedAnswer = "Bagging trains decorrelated trees and aggregates votes.",
      notificationSummary = "Trees vote independently.",
      confidenceScore = 0.91f
    )
    val entries = listOf(
      com.example.service.ThreadDoubtEntry(
        indexInThread = 1,
        doubt = doubt,
        turnId = 2L,
        flaggedSegments = listOf("how do they actually vote together?"),
        clarificationQuestions = listOf(
          "How does bootstrap sampling keep trees decorrelated?",
          "What happens when tree votes tie?",
          "How does regression averaging differ from classification voting?"
        )
      )
    )

    val cleanText = com.example.util.ConversationSummaryFormatter.buildCopyableSummary(
      turns = turns,
      threadDoubts = entries,
      style = com.example.util.ConversationSummaryStyle.CLEAN_TEXT
    )
    assertTrue(cleanText.contains("USER STATEMENTS:"))
    assertTrue(cleanText.contains("Random Forest builds an ensemble of decision trees."))
    assertTrue(cleanText.contains("[Doubt Flagged]"))
    assertTrue(cleanText.contains("AI-IDENTIFIED DOUBTS:"))
    assertTrue(cleanText.contains("Random Forest Voting"))
    assertTrue(cleanText.contains("Each tree predicts independently"))
    assertTrue(cleanText.contains("What happens when tree votes tie?"))

    val markdown = com.example.util.ConversationSummaryFormatter.buildCopyableSummary(
      turns = turns,
      threadDoubts = entries,
      style = com.example.util.ConversationSummaryStyle.MARKDOWN
    )
    assertTrue(markdown.contains("# DoubtSense Conversation Summary"))
    assertTrue(markdown.contains("## User Statements"))
    assertTrue(markdown.contains("## AI-Identified Doubts"))
    assertTrue(markdown.contains("**(Doubt Flagged)**"))
  }

  @Test
  fun wakeWordDetector_matchesCustomNicknameAndExtractsInlineCommand() {
    val bare = com.example.util.WakeWordDetector.detectWakeNickname("Nova", "Nova")
    assertTrue(bare.matched)
    assertEquals("Nova", bare.nicknameUsed)
    assertEquals("", bare.inlineCommand)

    val greetingAndQuery = com.example.util.WakeWordDetector.detectWakeNickname(
      "Hey Nova, why does warm air rise?",
      "Nova"
    )
    assertTrue(greetingAndQuery.matched)
    assertEquals("Nova", greetingAndQuery.nicknameUsed)
    assertEquals("why does warm air rise?", greetingAndQuery.inlineCommand)

    val fillerAndSwappedGreeting = com.example.util.WakeWordDetector.detectWakeNickname(
      "Um ok DoubtSense what is entropy",
      "Hey DoubtSense"
    )
    assertTrue(fillerAndSwappedGreeting.matched)
    assertEquals("Hey DoubtSense", fillerAndSwappedGreeting.nicknameUsed)
    assertEquals("what is entropy", fillerAndSwappedGreeting.inlineCommand)

    val unrelated = com.example.util.WakeWordDetector.detectWakeNickname(
      "I am studying biology tonight",
      "Nova"
    )
    assertFalse(unrelated.matched)
  }

  @Test
  fun matchesSessionQueryWithDoubts_filtersByKeywordOrIdentifiedDoubt() {
    val now = 1_760_000_000_000L
    val session = com.example.data.model.ConversationSession(
      id = 42L,
      startTime = now,
      endTime = now + 60_000L,
      title = "Afternoon Study Session",
      category = "Science",
      transcriptPreview = "Discussed chapter four notes"
    )
    val linkedDoubt = DoubtItem(
      id = 99L,
      sessionId = 42L,
      subject = "Physics",
      topic = "Thermodynamics: Convection",
      doubtSnippet = "Why does warm air rise above cooler air?",
      importantConcepts = "Buoyancy, Thermal Expansion",
      quickAnswer = "Warm air expands and becomes less dense.",
      detailedAnswer = "Detailed explanation",
      notificationSummary = "Convection lifts warm air"
    )

    assertTrue(
      com.example.ui.screens.matchesSessionQueryWithDoubts(
        session = session,
        query = "Thermodynamics",
        linkedDoubts = listOf(linkedDoubt),
        searchScope = com.example.ui.screens.ConversationSearchScope.ALL,
        nowMillis = now
      )
    )
    assertTrue(
      com.example.ui.screens.matchesSessionQueryWithDoubts(
        session = session,
        query = "Buoyancy",
        linkedDoubts = listOf(linkedDoubt),
        searchScope = com.example.ui.screens.ConversationSearchScope.IDENTIFIED_DOUBTS,
        nowMillis = now
      )
    )
    assertFalse(
      com.example.ui.screens.matchesSessionQueryWithDoubts(
        session = session,
        query = "Buoyancy",
        linkedDoubts = listOf(linkedDoubt),
        searchScope = com.example.ui.screens.ConversationSearchScope.KEYWORDS,
        nowMillis = now
      )
    )
    assertTrue(
      com.example.ui.screens.matchesSessionQueryWithDoubts(
        session = session,
        query = "chapter four",
        linkedDoubts = listOf(linkedDoubt),
        searchScope = com.example.ui.screens.ConversationSearchScope.KEYWORDS,
        nowMillis = now
      )
    )
  }

  @Test
  fun wakeSoundEffectPlayer_synthesizesSubtleDistinctWaveformsWithSmoothEnvelopes() {
    val startPcm = com.example.audio.WakeSoundEffectPlayer.buildCuePcm(com.example.audio.WakeSoundCue.START_LISTENING)
    val stopPcm = com.example.audio.WakeSoundEffectPlayer.buildCuePcm(com.example.audio.WakeSoundCue.STOP_LISTENING)
    val wakePcm = com.example.audio.WakeSoundEffectPlayer.buildCuePcm(com.example.audio.WakeSoundCue.WAKE_ACTIVATED)

    assertTrue(startPcm.isNotEmpty())
    assertTrue(stopPcm.isNotEmpty())
    assertTrue(wakePcm.isNotEmpty())
    assertFalse("Start and stop chimes should have distinct waveforms", startPcm.contentEquals(stopPcm))

    val maxAllowedPeak = (Short.MAX_VALUE * 0.25).toInt()
    listOf(startPcm, stopPcm, wakePcm).forEach { pcm ->
      assertTrue("Start envelope should begin silently", kotlin.math.abs(pcm.first().toInt()) <= 50)
      assertTrue("End envelope should fade out smoothly", kotlin.math.abs(pcm.last().toInt()) <= 50)
      val peak = pcm.maxOf { kotlin.math.abs(it.toInt()) }
      assertTrue("Chime peak ($peak) should stay subtle (<= $maxAllowedPeak)", peak in 100..maxAllowedPeak)
    }
  }

  @Test
  fun wakeWordDetector_compoundSplitJoinFuzzyAndMultiCandidateMatchingWorks() {
    val compoundSplit = com.example.util.WakeWordDetector.detectWakeNickname(
      transcript = "Hey doubt sense, what is entropy?",
      configuredNickname = "Hey DoubtSense"
    )
    assertTrue(compoundSplit.matched)
    assertEquals("what is entropy?", compoundSplit.inlineCommand)

    val compoundJoined = com.example.util.WakeWordDetector.detectWakeNickname(
      transcript = "studybuddy explain mitosis",
      configuredNickname = "Study Buddy"
    )
    assertTrue(compoundJoined.matched)
    assertEquals("explain mitosis", compoundJoined.inlineCommand)

    val fuzzyGreeting = com.example.util.WakeWordDetector.detectWakeNickname(
      transcript = "Hey Jarvas, why is the sky blue?",
      configuredNickname = "Jarvis"
    )
    assertTrue(fuzzyGreeting.matched)
    assertEquals("why is the sky blue?", fuzzyGreeting.inlineCommand)

    val multiCandidate = com.example.util.WakeWordDetector.detectInCandidates(
      candidates = listOf("hi service", "hey jarvis explain osmosis", "hey nervous"),
      configuredNickname = "Jarvis"
    )
    assertNotNull(multiCandidate)
    assertTrue(multiCandidate!!.matched)
    assertEquals("explain osmosis", multiCandidate.inlineCommand)
  }

  @Test
  fun voiceCommandProcessor_parsesSectionSwitchingStopAndInlineSectionDirectives() {
    assertEquals(
      com.example.util.VoiceCommand.OPEN_ANSWERS,
      com.example.util.VoiceCommandProcessor.parseCommand("Please open answers")
    )
    assertEquals(
      com.example.util.VoiceCommand.OPEN_LIVE_SENSE,
      com.example.util.VoiceCommandProcessor.parseCommand("switch to live sense")
    )
    assertEquals(
      com.example.util.VoiceCommand.OPEN_HISTORY,
      com.example.util.VoiceCommandProcessor.parseCommand("open history")
    )
    assertEquals(
      com.example.util.VoiceCommand.OPEN_SETTINGS,
      com.example.util.VoiceCommandProcessor.parseCommand("open settings")
    )
    assertEquals(
      com.example.util.VoiceCommand.STOP_LISTENING,
      com.example.util.VoiceCommandProcessor.parseCommand("turn off mic")
    )

    val inAnswers = com.example.util.VoiceCommandProcessor.parseSectionQueryDirective(
      "in answers what is entropy"
    )
    assertNotNull(inAnswers)
    assertEquals(com.example.util.VoiceTargetSection.ANSWERS, inAnswers!!.section)
    assertEquals("what is entropy", inAnswers.query)

    val openAnswersAndAsk = com.example.util.VoiceCommandProcessor.parseSectionQueryDirective(
      "open answers and ask why does warm air rise"
    )
    assertNotNull(openAnswersAndAsk)
    assertEquals(com.example.util.VoiceTargetSection.ANSWERS, openAnswersAndAsk!!.section)
    assertEquals("why does warm air rise", openAnswersAndAsk.query)

    val inLiveSense = com.example.util.VoiceCommandProcessor.parseSectionQueryDirective(
      "in live sense check this doubt"
    )
    assertNotNull(inLiveSense)
    assertEquals(com.example.util.VoiceTargetSection.LIVE_SENSE, inLiveSense!!.section)
    assertEquals("check this doubt", inLiveSense.query)

    assertNull(
      com.example.util.VoiceCommandProcessor.parseSectionQueryDirective("what is photosynthesis")
    )
  }

  @Test
  fun wakeWordDetector_respectsSensitivityLevels() {
    // LOW_POWER: accepts exact greeting + nickname, rejects fuzzy/compound/leading filler
    val lowExact = com.example.util.WakeWordDetector.detectWakeNickname(
      transcript = "Hey Nova, what is entropy?",
      configuredNickname = "Nova",
      sensitivity = com.example.util.WakeSensitivityLevel.LOW_POWER
    )
    assertTrue(lowExact.matched)
    assertEquals("what is entropy?", lowExact.inlineCommand)

    val lowFiller = com.example.util.WakeWordDetector.detectWakeNickname(
      transcript = "Um Nova, what is entropy?",
      configuredNickname = "Nova",
      sensitivity = com.example.util.WakeSensitivityLevel.LOW_POWER
    )
    assertFalse("LOW_POWER should reject leading filler utterances", lowFiller.matched)

    val lowFuzzy = com.example.util.WakeWordDetector.detectWakeNickname(
      transcript = "Hey Jarvas, why is the sky blue?",
      configuredNickname = "Jarvis",
      sensitivity = com.example.util.WakeSensitivityLevel.LOW_POWER
    )
    assertFalse("LOW_POWER should reject fuzzy 1-edit phonetic matches", lowFuzzy.matched)

    val lowCompound = com.example.util.WakeWordDetector.detectWakeNickname(
      transcript = "Hey doubt sense, what is entropy?",
      configuredNickname = "Hey DoubtSense",
      sensitivity = com.example.util.WakeSensitivityLevel.LOW_POWER
    )
    assertFalse("LOW_POWER should reject split compound collapse guessing", lowCompound.matched)

    // BALANCED: accepts compound collapse, rejects fuzzy 1-edit guesses
    val balancedCompound = com.example.util.WakeWordDetector.detectWakeNickname(
      transcript = "Hey doubt sense, what is entropy?",
      configuredNickname = "Hey DoubtSense",
      sensitivity = com.example.util.WakeSensitivityLevel.BALANCED
    )
    assertTrue(balancedCompound.matched)

    val balancedFuzzy = com.example.util.WakeWordDetector.detectWakeNickname(
      transcript = "Hey Jarvas, why is the sky blue?",
      configuredNickname = "Jarvis",
      sensitivity = com.example.util.WakeSensitivityLevel.BALANCED
    )
    assertFalse("BALANCED should not trigger on 1-edit fuzzy guesswork", balancedFuzzy.matched)

    // HIGH: accepts fuzzy 1-edit greeting matches and leading fillers
    val highFuzzy = com.example.util.WakeWordDetector.detectWakeNickname(
      transcript = "Hey Jarvas, why is the sky blue?",
      configuredNickname = "Jarvis",
      sensitivity = com.example.util.WakeSensitivityLevel.HIGH
    )
    assertTrue(highFuzzy.matched)
    assertEquals("why is the sky blue?", highFuzzy.inlineCommand)
  }

  @Test
  fun batteryMonitor_computeIdleWakePolicy_adaptsSensitivityAndDutyCycleWhenIdle() {
    val healthyBattery = com.example.util.DeviceBatteryStatus(
      levelPercent = 82,
      isPowerSaveMode = false,
      isLowBattery = false
    )

    // 1. Power Saver enabled while device active: caps HIGH -> BALANCED, preserves fast partial scanning
    val activePowerSaver = com.example.util.BatteryMonitor.computeIdleWakePolicy(
      powerSaverEnabled = true,
      batterySaverMode = false,
      lowPowerMode = false,
      configuredSensitivity = com.example.util.WakeSensitivityLevel.HIGH,
      idleState = com.example.util.DeviceIdleState(),
      batteryStatus = healthyBattery
    )
    assertEquals(com.example.util.WakeSensitivityLevel.BALANCED, activePowerSaver.effectiveSensitivity)
    assertTrue(activePowerSaver.scanPartialResults)
    assertTrue(activePowerSaver.holdContinuousWakeLock)
    assertEquals("Active", activePowerSaver.idleReason)

    // 2. Power Saver enabled + device idle (screen off): steps down to LOW_POWER, disables partial scan & wake lock
    val screenOffIdle = com.example.util.BatteryMonitor.computeIdleWakePolicy(
      powerSaverEnabled = true,
      batterySaverMode = false,
      lowPowerMode = false,
      configuredSensitivity = com.example.util.WakeSensitivityLevel.HIGH,
      idleState = com.example.util.DeviceIdleState(isScreenOff = true),
      batteryStatus = healthyBattery
    )
    assertEquals(com.example.util.WakeSensitivityLevel.LOW_POWER, screenOffIdle.effectiveSensitivity)
    assertTrue(screenOffIdle.isPowerSaverThrottled)
    assertFalse(screenOffIdle.scanPartialResults)
    assertFalse(screenOffIdle.holdContinuousWakeLock)
    assertTrue(screenOffIdle.restartCooldownMs >= 2500L)
    assertTrue(screenOffIdle.minSilenceCompleteMs >= 2000L)
    assertEquals("Screen Off", screenOffIdle.idleReason)

    // 3. Power Saver enabled + speech inactivity timeout: triggers LOW_POWER sensitivity
    val speechIdle = com.example.util.BatteryMonitor.computeIdleWakePolicy(
      powerSaverEnabled = true,
      batterySaverMode = false,
      lowPowerMode = false,
      configuredSensitivity = com.example.util.WakeSensitivityLevel.BALANCED,
      idleState = com.example.util.DeviceIdleState(isSpeechIdle = true),
      batteryStatus = healthyBattery
    )
    assertEquals(com.example.util.WakeSensitivityLevel.LOW_POWER, speechIdle.effectiveSensitivity)
    assertEquals("Inactivity Timeout", speechIdle.idleReason)
    assertFalse(speechIdle.scanPartialResults)

    // 4. Power Saver OFF: keeps HIGH sensitivity even if screen off
    val powerSaverOff = com.example.util.BatteryMonitor.computeIdleWakePolicy(
      powerSaverEnabled = false,
      batterySaverMode = false,
      lowPowerMode = false,
      configuredSensitivity = com.example.util.WakeSensitivityLevel.HIGH,
      idleState = com.example.util.DeviceIdleState(isScreenOff = true),
      batteryStatus = healthyBattery
    )
    assertEquals(com.example.util.WakeSensitivityLevel.HIGH, powerSaverOff.effectiveSensitivity)
    assertFalse(powerSaverOff.isPowerSaverThrottled)
    assertTrue(powerSaverOff.scanPartialResults)
  }

  @Test
  fun wakeWordDetector_handlesPossessivesAndMidSentenceMatches() {
    val possessive = com.example.util.WakeWordDetector.detectWakeNickname(
      transcript = "Jarvis's timer explain photosynthesis",
      configuredNickname = "Jarvis",
      sensitivity = com.example.util.WakeSensitivityLevel.BALANCED
    )
    assertTrue(possessive.matched)
    assertEquals("timer explain photosynthesis", possessive.inlineCommand)

    val midSentence = com.example.util.WakeWordDetector.detectWakeNickname(
      transcript = "Wait a second Nova what is osmosis",
      configuredNickname = "Nova",
      sensitivity = com.example.util.WakeSensitivityLevel.BALANCED
    )
    assertTrue(midSentence.matched)
    assertEquals("what is osmosis", midSentence.inlineCommand)

    val lowStrictMid = com.example.util.WakeWordDetector.detectWakeNickname(
      transcript = "Wait a second Nova what is osmosis",
      configuredNickname = "Nova",
      sensitivity = com.example.util.WakeSensitivityLevel.LOW_POWER
    )
    assertFalse("LOW_POWER should ignore unprefixed mid-sentence mentions", lowStrictMid.matched)
  }

  @Test
  fun wakeWordDetector_recognizesBrandHomophonesAndStripsBareWakeFillers() {
    val doubtSince = com.example.util.WakeWordDetector.detectWakeNickname(
      transcript = "Hey doubt since what is osmosis?",
      configuredNickname = "Hey DoubtSense",
      sensitivity = com.example.util.WakeSensitivityLevel.BALANCED
    )
    assertTrue(doubtSince.matched)
    assertEquals("what is osmosis?", doubtSince.inlineCommand)

    val doubtsSense = com.example.util.WakeWordDetector.detectWakeNickname(
      transcript = "Hey doubts sense",
      configuredNickname = "Hey DoubtSense",
      sensitivity = com.example.util.WakeSensitivityLevel.BALANCED
    )
    assertTrue(doubtsSense.matched)
    assertEquals("", doubtsSense.inlineCommand)

    assertEquals("", com.example.util.WakeWordDetector.stripBareWakeFiller("wake up"))
    assertEquals("", com.example.util.WakeWordDetector.stripBareWakeFiller("I have a doubt"))
    assertEquals("", com.example.util.WakeWordDetector.stripBareWakeFiller("hello"))
    assertEquals("", com.example.util.WakeWordDetector.stripBareWakeFiller("Are you listening?"))
    assertEquals(
      "Why does warm air rise?",
      com.example.util.WakeWordDetector.stripBareWakeFiller("Why does warm air rise?")
    )
  }

  @Test
  fun firestoreUserProfile_toCreateMapAndUpdateMap_omitDocumentIdAndIncludeRequiredFields() {
    val profile = com.example.data.remote.FirestoreUserProfile(
      id = "uid_12345",
      userId = "uid_12345",
      displayName = "Alex Student",
      email = "alex@example.com",
      wakeNickname = "Nova",
      preferredVoiceSection = com.example.util.VoiceTargetSection.ANSWERS.name,
      wakeWordEnabled = true,
      lockScreenAccessEnabled = true,
      updatedAtMillis = 1_760_950_000_000L
    )

    val createMap = profile.toCreateMap("uid_12345")
    assertFalse("Document ID 'id' must NOT be serialized into payload", createMap.containsKey("id"))
    assertEquals("uid_12345", createMap["userId"])
    assertEquals("Alex Student", createMap["displayName"])
    assertEquals("alex@example.com", createMap["email"])
    assertEquals("Nova", createMap["wakeNickname"])
    assertEquals("ANSWERS", createMap["preferredVoiceSection"])
    assertEquals(true, createMap["wakeWordEnabled"])
    assertEquals(true, createMap["lockScreenAccessEnabled"])
    assertEquals(1_760_950_000_000L, createMap["updatedAtMillis"])
    assertEquals(com.google.firebase.firestore.FieldValue.serverTimestamp(), createMap["createdAt"])
    assertEquals(com.google.firebase.firestore.FieldValue.serverTimestamp(), createMap["updatedAt"])

    val originalCreatedAt = com.google.firebase.Timestamp(1_760_900_000L, 0)
    val updateMap = profile.toUpdateMap("uid_12345", originalCreatedAt)
    assertFalse(updateMap.containsKey("id"))
    assertEquals(originalCreatedAt, updateMap["createdAt"])
    assertEquals(com.google.firebase.firestore.FieldValue.serverTimestamp(), updateMap["updatedAt"])
  }

  @Test
  fun appPreferencesManager_validatesNicknameAndReconcilesRemoteUserProfileByTimestamp() {
    assertFalse(com.example.util.AppPreferencesManager.isValidWakeNicknameInput(""))
    assertFalse(com.example.util.AppPreferencesManager.isValidWakeNicknameInput(" "))
    assertFalse(com.example.util.AppPreferencesManager.isValidWakeNicknameInput("J"))
    assertFalse(com.example.util.AppPreferencesManager.isValidWakeNicknameInput("!!!"))
    assertTrue(com.example.util.AppPreferencesManager.isValidWakeNicknameInput("No"))
    assertTrue(com.example.util.AppPreferencesManager.isValidWakeNicknameInput("Hey Jarvis"))

    // Start cleanly with no local customization timestamp (0L)
    com.example.util.AppPreferencesManager.setWakeNickname(null, "LocalInit", updatedAtMillis = 1L)
    // Newer remote profile should override older local value
    val adoptedNewer = com.example.util.AppPreferencesManager.applyRemoteUserProfile(
      context = null,
      wakeNickname = "Nova",
      preferredVoiceSectionName = com.example.util.VoiceTargetSection.ANSWERS.name,
      wakeWordEnabled = true,
      lockScreenAccessEnabled = false,
      remoteUpdatedAtMillis = 5000L
    )
    assertTrue(adoptedNewer)
    assertEquals("Nova", com.example.util.AppPreferencesManager.wakeNickname.value)
    assertEquals(5000L, com.example.util.AppPreferencesManager.wakeNicknameUpdatedAtMillis.value)
    assertEquals(com.example.util.VoiceTargetSection.ANSWERS, com.example.util.AppPreferencesManager.preferredVoiceSection.value)
    assertTrue(com.example.util.AppPreferencesManager.wakeWordEnabled.value)
    assertFalse(com.example.util.AppPreferencesManager.lockScreenAccessEnabled.value)

    // Older remote snapshot must NOT clobber newer local change
    com.example.util.AppPreferencesManager.setWakeNickname(null, "Atlas", updatedAtMillis = 9000L)
    val rejectedOlder = com.example.util.AppPreferencesManager.applyRemoteUserProfile(
      context = null,
      wakeNickname = "OldCloudName",
      preferredVoiceSectionName = com.example.util.VoiceTargetSection.LIVE_SENSE.name,
      wakeWordEnabled = false,
      lockScreenAccessEnabled = true,
      remoteUpdatedAtMillis = 4000L
    )
    assertFalse(rejectedOlder)
    assertEquals("Atlas", com.example.util.AppPreferencesManager.wakeNickname.value)
    assertEquals(9000L, com.example.util.AppPreferencesManager.wakeNicknameUpdatedAtMillis.value)
  }

  @Test
  fun doubtSegmentHighlighter_extractsUncertaintyMarkersAndBuildsMultiMarkerAnnotatedString() {
    val doubtText = "I am confused and not sure why ATP synthase needs a proton gradient?"
    val analysis = com.example.util.DoubtSegmentHighlighter.analyzeProcessedText(doubtText)

    assertTrue(analysis.hasUncertaintySignals)
    assertTrue(analysis.flaggedSegments.isNotEmpty())
    assertTrue(analysis.markers.any { it.category == com.example.util.MarkerCategory.HESITATION_MARKER && it.text.equals("confused", ignoreCase = true) })
    assertTrue(analysis.markers.any { it.category == com.example.util.MarkerCategory.HESITATION_MARKER && it.text.equals("not sure", ignoreCase = true) })
    assertTrue(analysis.markers.any { it.category == com.example.util.MarkerCategory.QUESTION_TOKEN && it.text.equals("why", ignoreCase = true) })
    assertTrue(analysis.markers.any { it.category == com.example.util.MarkerCategory.QUESTION_TOKEN && it.text == "?" })

    val annotated = com.example.util.DoubtSegmentHighlighter.buildMultiMarkerAnnotatedString(
      text = doubtText,
      analysis = analysis,
      doubtBackground = androidx.compose.ui.graphics.Color.Yellow,
      doubtForeground = androidx.compose.ui.graphics.Color.Black,
      uncertaintyBackground = androidx.compose.ui.graphics.Color.Cyan,
      uncertaintyForeground = androidx.compose.ui.graphics.Color.Black,
      questionCueBackground = androidx.compose.ui.graphics.Color.Magenta,
      questionCueForeground = androidx.compose.ui.graphics.Color.White
    )
    assertTrue("Expected layered SpanStyles for doubt span and inline markers", annotated.spanStyles.size >= 4)

    val neutralAnalysis = com.example.util.DoubtSegmentHighlighter.analyzeProcessedText(
      "The lecture covered cellular respiration in eukaryotic cells."
    )
    assertFalse(neutralAnalysis.hasUncertaintySignals)
    assertTrue(neutralAnalysis.markers.isEmpty())
  }

  @Test
  fun answerEngine_transcribeAudio_validatesPayloadAndConvertsWavToText() {
    val pcmSamples = ShortArray(320) { idx -> ((idx % 40) * 200).toShort() }
    val pcmBytes = com.example.audio.AudioWavEncoder.shortsToLittleEndianBytes(pcmSamples)
    val wavBytes = com.example.audio.AudioWavEncoder.encodePcm16ToWav(pcmBytes)
    assertTrue(wavBytes.size > 44)
    assertEquals('R'.code.toByte(), wavBytes[0])
    assertEquals('I'.code.toByte(), wavBytes[1])
    assertEquals('F'.code.toByte(), wavBytes[2])
    assertEquals('F'.code.toByte(), wavBytes[3])

    var capturedPayloadSize = 0
    val engine = com.example.ai.AnswerEngine(
      audioTranscriptionProvider = { incomingWav ->
        capturedPayloadSize = incomingWav.size
        "  Why does osmosis move across membranes?  "
      }
    )

    val transcript = kotlinx.coroutines.runBlocking {
      engine.transcribeAudio(wavBytes)
    }
    assertEquals(wavBytes.size, capturedPayloadSize)
    assertEquals("Why does osmosis move across membranes?", transcript)

    var rejectedEmpty = false
    try {
      kotlinx.coroutines.runBlocking {
        engine.transcribeAudio(ByteArray(44))
      }
    } catch (_: IllegalArgumentException) {
      rejectedEmpty = true
    }
    assertTrue("Expected empty/header-only WAV payload to throw IllegalArgumentException", rejectedEmpty)

    var rejectedOversized = false
    try {
      kotlinx.coroutines.runBlocking {
        engine.transcribeAudio(ByteArray(20 * 1024 * 1024 + 1))
      }
    } catch (_: IllegalArgumentException) {
      rejectedOversized = true
    }
    assertTrue("Expected >20MB WAV payload to throw IllegalArgumentException", rejectedOversized)
  }

  @Test
  fun offlineKnowledgeBase_prioritizesTechnicalDoubtsAndIgnoresPrivateConversations() {
    // Technical/academic doubts must be detected
    assertTrue(
      com.example.ai.OfflineKnowledgeBase.isTechnicalOrAcademicDoubt(
        "How does backpropagation calculate gradients using the chain rule?"
      )
    )
    assertTrue(
      com.example.ai.OfflineKnowledgeBase.isLikelyDoubtOrQuestion(
        "I am not sure how TCP handles packet loss compared to UDP"
      )
    )
    assertTrue(
      com.example.ai.OfflineKnowledgeBase.isLikelyDoubtOrQuestion(
        segment = "But how do they actually work together?",
        surroundingContext = listOf("Random Forest builds an ensemble of decision trees.")
      )
    )

    // Private / personal conversation doubts must NOT trigger passive doubt detection
    val privateQuestions = listOf(
      "Why didn't Sarah reply to my text message?",
      "Where did I leave my car keys and my wallet?",
      "What should we order for dinner tonight?",
      "Are you mad at me about what my sister said?",
      "How much rent do I owe my roommate this month?",
      "When are we leaving for the weekend plans?"
    )
    privateQuestions.forEach { utterance ->
      assertTrue(
        "Expected private classification for: $utterance",
        com.example.ai.OfflineKnowledgeBase.isPrivateOrPersonalConversation(utterance)
      )
      assertFalse(
        "Expected passive doubt filter to reject private utterance: $utterance",
        com.example.ai.OfflineKnowledgeBase.isLikelyDoubtOrQuestion(utterance)
      )
    }

    // Defense in depth: even if AI JSON marks a passive private sentence as a doubt,
    // ContextAnalysisService suppresses it unless forced explicitly.
    val spoofedAiJson = """
      {
        "isDoubt": true,
        "subject": "Personal",
        "topic": "Dinner Plans",
        "intent": "Decide meal",
        "quickAnswer": "You could order pasta or salad.",
        "detailedAnswer": "Consider nearby restaurants."
      }
    """.trimIndent()
    val guardedResult = com.example.ai.ContextAnalysisService.parseJsonOrProseResult(
      rawText = spoofedAiJson,
      trimmedSegment = "What should we order for dinner tonight?",
      surroundingContext = emptyList(),
      factCheckingMode = false,
      groundingSources = emptyList(),
      forceDoubt = false
    )
    assertNotNull(guardedResult)
    assertFalse(
      "Passive mode must suppress private conversation doubt even if model JSON returned isDoubt=true",
      guardedResult!!.isDoubt
    )
  }

  @Test
  fun operatingModeController_enforcesConsentAndNoAutoInterruptRules() {
    com.example.ai.OperatingModeController.selectMode(null, com.example.ai.OperatingMode.PERSONAL_LEARNING)
    assertTrue(com.example.ai.OperatingModeController.canStartAmbientListening())
    assertTrue(com.example.ai.OperatingModeController.shouldAllowAutoSpeak(userExplicitlyRequested = false))
    assertTrue(com.example.ai.OperatingModeController.getCapabilities().trackPersonalLearnerProfile)

    com.example.ai.OperatingModeController.selectMode(null, com.example.ai.OperatingMode.UNIVERSAL_CONVERSATION)
    com.example.ai.OperatingModeController.selectConversationScope(
      null,
      com.example.ai.ConversationAnalysisScope.OWN_SPEECH_ONLY
    )
    assertTrue(com.example.ai.OperatingModeController.canStartAmbientListening())
    assertFalse(
      "Universal mode must never interrupt with unsolicited TTS",
      com.example.ai.OperatingModeController.shouldAllowAutoSpeak(userExplicitlyRequested = false)
    )
    assertTrue(
      "Universal mode must allow TTS when user explicitly requests it",
      com.example.ai.OperatingModeController.shouldAllowAutoSpeak(userExplicitlyRequested = true)
    )

    com.example.ai.OperatingModeController.selectConversationScope(
      null,
      com.example.ai.ConversationAnalysisScope.CONSENTING_CONVERSATION
    )
    com.example.ai.OperatingModeController.setUniversalConsentGranted(null, false)
    assertFalse(com.example.ai.OperatingModeController.canStartAmbientListening())
    com.example.ai.OperatingModeController.setUniversalConsentGranted(null, true)
    assertTrue(com.example.ai.OperatingModeController.canStartAmbientListening())

    com.example.ai.OperatingModeController.selectMode(null, com.example.ai.OperatingMode.CLASSROOM_INTELLIGENCE)
    com.example.ai.OperatingModeController.setClassroomConsentGranted(null, false)
    assertFalse(com.example.ai.OperatingModeController.canStartAmbientListening())
    assertTrue(com.example.ai.OperatingModeController.getCapabilities().anonymizeParticipants)
    assertFalse(com.example.ai.OperatingModeController.shouldAllowAutoSpeak(userExplicitlyRequested = false))
    com.example.ai.OperatingModeController.setClassroomConsentGranted(null, true)
    assertTrue(com.example.ai.OperatingModeController.canStartAmbientListening())

    // Reset default
    com.example.ai.OperatingModeController.selectMode(null, com.example.ai.OperatingMode.PERSONAL_LEARNING)
    com.example.ai.OperatingModeController.selectConversationScope(
      null,
      com.example.ai.ConversationAnalysisScope.OWN_SPEECH_ONLY
    )
    com.example.ai.OperatingModeController.setClassroomConsentGranted(null, false)
    com.example.ai.OperatingModeController.setUniversalConsentGranted(null, false)
  }

  @Test
  fun hybridDoubtClassifier_classifiesAllEightCategoriesAndSuppressesDuplicateFragments() {
    com.example.ai.HybridDoubtClassifier.clearDeduplicationHistory()
    assertEquals(
      com.example.data.model.DoubtCategory.DIRECT_QUESTION,
      com.example.ai.HybridDoubtClassifier.classifyCategoryByRules("How does gradient descent minimize loss?")
    )
    assertEquals(
      com.example.data.model.DoubtCategory.INDIRECT_DOUBT,
      com.example.ai.HybridDoubtClassifier.classifyCategoryByRules("I am not sure how backpropagation scales with depth")
    )
    assertEquals(
      com.example.data.model.DoubtCategory.CONCEPTUAL_CONFUSION,
      com.example.ai.HybridDoubtClassifier.classifyCategoryByRules("I am confused about entropy and it makes no sense to me")
    )
    assertEquals(
      com.example.data.model.DoubtCategory.CLARIFICATION_REQUEST,
      com.example.ai.HybridDoubtClassifier.classifyCategoryByRules("Could you clarify what you mean by variance?")
    )
    assertEquals(
      com.example.data.model.DoubtCategory.POSSIBLE_MISCONCEPTION,
      com.example.ai.HybridDoubtClassifier.classifyCategoryByRules("Wait, so recursion always uses less memory than iteration?")
    )
    assertEquals(
      com.example.data.model.DoubtCategory.MISSING_PREREQUISITE,
      com.example.ai.HybridDoubtClassifier.classifyCategoryByRules("I don't even know what derivatives are before learning chain rule")
    )
    assertEquals(
      com.example.data.model.DoubtCategory.REQUEST_FOR_EXAMPLE,
      com.example.ai.HybridDoubtClassifier.classifyCategoryByRules("Give me a worked example of Bayes theorem")
    )
    assertEquals(
      com.example.data.model.DoubtCategory.ORDINARY_CONVERSATION,
      com.example.ai.HybridDoubtClassifier.classifyCategoryByRules("Let's grab coffee after lunch")
    )

    // Duplicate fragment suppression
    val utterance = "How does gradient descent minimize loss function?"
    assertFalse(com.example.ai.HybridDoubtClassifier.isDuplicateFragment(utterance, nowMillis = 10_000L))
    com.example.ai.HybridDoubtClassifier.recordProcessedFragment(utterance, wasDoubt = true, nowMillis = 10_000L)
    assertTrue(
      "Immediate repeat of identical fragment should be suppressed",
      com.example.ai.HybridDoubtClassifier.isDuplicateFragment("how does gradient descent minimize loss function", nowMillis = 12_000L)
    )
    assertFalse(
      "Repeat after window expiry should not be suppressed",
      com.example.ai.HybridDoubtClassifier.isDuplicateFragment(utterance, windowMillis = 5_000L, nowMillis = 20_000L)
    )
    com.example.ai.HybridDoubtClassifier.clearDeduplicationHistory()
  }

  @Test
  fun languageUnderstandingService_detectsCodeSwitchedDoubtsAndIgnoresCasualChatter() {
    com.example.ai.HybridDoubtClassifier.clearDeduplicationHistory()

    // 1. Hinglish code-switched academic doubt preserves English ML terminology
    val hinglish = com.example.ai.LanguageUnderstandingService.analyzeLanguageAndSignals(
      "backpropagation ka gradient samajh nahi aaya"
    )
    assertTrue(hinglish.detectedLanguage.contains("Hinglish"))
    assertTrue(hinglish.isCodeSwitched)
    assertTrue(hinglish.preservedTechnicalTerms.contains("backpropagation"))
    assertTrue(hinglish.hasAnyDoubtCue)
    val hinglishClass = com.example.ai.HybridDoubtClassifier.buildClassification(
      segment = "backpropagation ka gradient samajh nahi aaya",
      surroundingContext = emptyList(),
      analysisResult = null
    )
    assertEquals(com.example.data.model.DoubtCategory.CONCEPTUAL_CONFUSION, hinglishClass.doubtCategory)
    assertTrue(hinglishClass.detectedLanguage.contains("Hinglish"))

    // 2. Spanish technical question
    val spanish = com.example.ai.LanguageUnderstandingService.analyzeLanguageAndSignals(
      "¿Cómo funciona gradient descent?"
    )
    assertTrue(spanish.detectedLanguage.contains("Spanish"))
    assertTrue(spanish.hasLocalizedQuestionCue)
    assertTrue(spanish.preservedTechnicalTerms.contains("gradient descent"))
    assertEquals(
      com.example.data.model.DoubtCategory.DIRECT_QUESTION,
      com.example.ai.HybridDoubtClassifier.classifyCategoryByRules("¿Cómo funciona gradient descent?")
    )

    // 3. Casual Hinglish personal chatter (non-technical) must be rejected
    val casualHinglish = "aaj dinner me kya khana hai?"
    assertTrue(com.example.ai.OfflineKnowledgeBase.isPrivateOrPersonalConversation(casualHinglish))
    assertEquals(
      com.example.data.model.DoubtCategory.ORDINARY_CONVERSATION,
      com.example.ai.HybridDoubtClassifier.classifyCategoryByRules(casualHinglish)
    )
  }

  @Test
  fun speechDetectionSensitivity_adjustsThresholdAndCaptureTimingWhileBlockingPrivateDoubts() {
    val focusedCutoff = com.example.util.AppPreferencesManager.doubtHighlightThreshold(0.30f)
    val balancedCutoff = com.example.util.AppPreferencesManager.doubtHighlightThreshold(0.60f)
    val highCutoff = com.example.util.AppPreferencesManager.doubtHighlightThreshold(0.90f)
    assertTrue(focusedCutoff > balancedCutoff)
    assertEquals(0.45f, balancedCutoff, 0.01f)
    assertTrue(balancedCutoff > highCutoff)

    val subtleTechUtterance = "Backpropagation gradient behavior is still fuzzy here"
    assertFalse(
      com.example.ai.OfflineKnowledgeBase.isLikelyDoubtOrQuestion(
        segment = subtleTechUtterance,
        speechSensitivity = 0.30f
      )
    )
    assertTrue(
      com.example.ai.OfflineKnowledgeBase.isLikelyDoubtOrQuestion(
        segment = subtleTechUtterance,
        speechSensitivity = 0.90f
      )
    )

    // Private conversations must remain filtered even at maximum sensitivity
    assertFalse(
      com.example.ai.OfflineKnowledgeBase.isLikelyDoubtOrQuestion(
        segment = "Why didn't my boyfriend reply to my text for dinner?",
        speechSensitivity = 1.0f
      )
    )

    val highPolicy = com.example.util.BatteryMonitor.computeIdleWakePolicy(
      powerSaverEnabled = false,
      batterySaverMode = false,
      lowPowerMode = false,
      configuredSensitivity = com.example.util.WakeSensitivityLevel.BALANCED,
      idleState = com.example.util.DeviceIdleState(),
      batteryStatus = com.example.util.DeviceBatteryStatus(85, isPowerSaveMode = false, isLowBattery = false),
      speechDetectionSensitivity = 0.90f
    )
    val focusedPolicy = com.example.util.BatteryMonitor.computeIdleWakePolicy(
      powerSaverEnabled = false,
      batterySaverMode = false,
      lowPowerMode = false,
      configuredSensitivity = com.example.util.WakeSensitivityLevel.BALANCED,
      idleState = com.example.util.DeviceIdleState(),
      batteryStatus = com.example.util.DeviceBatteryStatus(85, isPowerSaveMode = false, isLowBattery = false),
      speechDetectionSensitivity = 0.30f
    )
    assertTrue(highPolicy.minSilenceCompleteMs < focusedPolicy.minSilenceCompleteMs)
    assertTrue(highPolicy.minInputLengthMs < focusedPolicy.minInputLengthMs)
  }

  @Test
  fun aiPersona_buildAnalysisPromptIncludesPresetOrCustomPersonaDirective() {
    try {
      com.example.util.AppPreferencesManager.setAiPersona(
        null,
        com.example.util.AiPersonaPreset.SOCRATIC_MENTOR
      )
      val socraticPrompt = com.example.ai.ContextAnalysisService.buildAnalysisPrompt(
        trimmedSegment = "How does gradient descent find a minimum?",
        surroundingContext = emptyList(),
        factCheckingMode = false,
        includeJsonSchemaHint = true
      )
      assertTrue(socraticPrompt.contains("ACTIVE AI PERSONA:"))
      assertTrue(socraticPrompt.contains("Socratic Mentor"))

      // Invalid short custom persona is rejected
      assertFalse(com.example.util.AppPreferencesManager.setCustomPersona(null, "A", "short"))

      // Valid custom persona updates active instruction and prompt
      assertTrue(
        com.example.util.AppPreferencesManager.setCustomPersona(
          context = null,
          name = "Exam Math Coach",
          instructions = "Use crisp formulas, intuition, and one check question."
        )
      )
      val customPrompt = com.example.ai.ContextAnalysisService.buildAnalysisPrompt(
        trimmedSegment = "Explain chain rule derivatives",
        surroundingContext = emptyList(),
        factCheckingMode = false,
        includeJsonSchemaHint = false
      )
      assertEquals("Exam Math Coach", com.example.util.AppPreferencesManager.activePersonaDisplayName())
      assertTrue(customPrompt.contains("Exam Math Coach"))
      assertTrue(customPrompt.contains("Use crisp formulas, intuition, and one check question."))
    } finally {
      com.example.util.AppPreferencesManager.setAiPersona(
        null,
        com.example.util.AiPersonaPreset.ACADEMIC_TUTOR
      )
    }
  }

  @Test
  fun voiceCommandProcessor_parsesSwitchOnAndSpokenActionComments() {
    assertEquals(
      com.example.util.VoiceCommand.SWITCH_ON_APP,
      com.example.util.VoiceCommandProcessor.parseCommand("switch on")
    )
    assertEquals(
      com.example.util.VoiceCommand.SWITCH_ON_APP,
      com.example.util.VoiceCommandProcessor.parseCommand("Please turn on doubtsense")
    )
    assertEquals(
      com.example.util.VoiceCommand.OPEN_LIVE_SENSE,
      com.example.util.VoiceCommandProcessor.parseCommand("switch on live sense")
    )
    assertEquals(
      com.example.util.VoiceCommand.OPEN_ANSWERS,
      com.example.util.VoiceCommandProcessor.parseCommand("turn on answers")
    )
    assertEquals(
      com.example.util.VoiceCommand.READ_LAST_ANSWER,
      com.example.util.VoiceCommandProcessor.parseCommand("read the answer aloud")
    )
    assertEquals(
      com.example.util.VoiceCommand.STOP_SPEAKING,
      com.example.util.VoiceCommandProcessor.parseCommand("stop speaking")
    )
    assertEquals(
      com.example.util.VoiceCommand.ENABLE_FACT_CHECK,
      com.example.util.VoiceCommandProcessor.parseCommand("turn on fact check")
    )
    assertEquals(
      com.example.util.VoiceCommand.DISABLE_AUTO_READ,
      com.example.util.VoiceCommandProcessor.parseCommand("turn off auto read")
    )
    assertEquals(
      com.example.util.VoiceCommand.MODE_CLASSROOM,
      com.example.util.VoiceCommandProcessor.parseCommand("classroom mode")
    )
    assertEquals(
      com.example.util.VoiceCommand.SENSITIVITY_HIGH,
      com.example.util.VoiceCommandProcessor.parseCommand("high sensitivity")
    )
    assertEquals(
      com.example.util.VoiceCommand.SENSITIVITY_FOCUSED,
      com.example.util.VoiceCommandProcessor.parseCommand("focused sensitivity")
    )

    // Question guard prevents learning doubts from matching UI command keywords
    assertNull(com.example.util.VoiceCommandProcessor.parseCommand("What is dark mode?"))
    assertNull(com.example.util.VoiceCommandProcessor.parseCommand("How does high sensitivity work?"))
    assertNull(com.example.util.VoiceCommandProcessor.parseCommand("Explain switch on voltage"))

    // Inline speak-aloud directive routes straight to Answers with immediate TTS
    val readAloudQuestion = com.example.util.VoiceCommandProcessor.parseSectionQueryDirective(
      "read aloud what is entropy"
    )
    assertNotNull(readAloudQuestion)
    assertEquals(com.example.util.VoiceTargetSection.ANSWERS, readAloudQuestion!!.section)
    assertEquals("what is entropy", readAloudQuestion.query)
    assertTrue(readAloudQuestion.speakAloudImmediately)

    // Bare "read the answer aloud" is handled as READ_LAST_ANSWER rather than a query
    assertNull(com.example.util.VoiceCommandProcessor.parseSectionQueryDirective("read aloud it"))
    assertNull(com.example.util.VoiceCommandProcessor.parseSectionQueryDirective("read the answer aloud"))
  }

  @Test
  fun wakeWordDetector_supportsCustomAlternateKeywordsAndGreetingPrefixRule() {
    val aliases = listOf("Professor", "Doubt AI")

    // Matches custom alternate keyword cleanly and preserves inline command
    val profMatch = com.example.util.WakeWordDetector.detectWakeNickname(
      transcript = "Hey Professor, explain gradient descent",
      configuredNickname = "Nova",
      sensitivity = com.example.util.WakeSensitivityLevel.BALANCED,
      alternateKeywords = aliases,
      requireGreetingPrefix = false
    )
    assertTrue(profMatch.matched)
    assertEquals("Professor", profMatch.nicknameUsed)
    assertEquals("explain gradient descent", profMatch.inlineCommand)

    // Matches direct multi-word custom alias when prefix is not required
    val aliasDirect = com.example.util.WakeWordDetector.detectWakeNickname(
      transcript = "Doubt AI, switch on live sense",
      configuredNickname = "Nova",
      sensitivity = com.example.util.WakeSensitivityLevel.BALANCED,
      alternateKeywords = aliases,
      requireGreetingPrefix = false
    )
    assertTrue(aliasDirect.matched)
    assertEquals("Doubt AI", aliasDirect.nicknameUsed)
    assertEquals("switch on live sense", aliasDirect.inlineCommand)

    // Strict greeting-prefix mode rejects bare keyword inside casual lecture speech
    val casualMention = com.example.util.WakeWordDetector.detectWakeNickname(
      transcript = "The star became a nova explosion yesterday",
      configuredNickname = "Nova",
      sensitivity = com.example.util.WakeSensitivityLevel.HIGH,
      alternateKeywords = aliases,
      requireGreetingPrefix = true
    )
    assertFalse("Casual standalone word should not trigger when greeting prefix is required", casualMention.matched)

    // Strict greeting-prefix mode still activates cleanly when preceded by a greeting
    val prefixedPrimary = com.example.util.WakeWordDetector.detectWakeNickname(
      transcript = "Hey Nova, what is a nova?",
      configuredNickname = "Nova",
      sensitivity = com.example.util.WakeSensitivityLevel.HIGH,
      alternateKeywords = aliases,
      requireGreetingPrefix = true
    )
    assertTrue(prefixedPrimary.matched)
    assertEquals("Nova", prefixedPrimary.nicknameUsed)
    assertEquals("what is a nova?", prefixedPrimary.inlineCommand)

    val prefixedAlias = com.example.util.WakeWordDetector.detectWakeNickname(
      transcript = "Ok Professor, summarize recursion",
      configuredNickname = "Nova",
      sensitivity = com.example.util.WakeSensitivityLevel.BALANCED,
      alternateKeywords = aliases,
      requireGreetingPrefix = true
    )
    assertTrue(prefixedAlias.matched)
    assertEquals("Professor", prefixedAlias.nicknameUsed)
    assertEquals("summarize recursion", prefixedAlias.inlineCommand)
  }
}
