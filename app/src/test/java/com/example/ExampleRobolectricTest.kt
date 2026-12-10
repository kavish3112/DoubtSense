package com.example

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.DoubtItem
import com.example.data.model.VerificationSource
import com.example.data.repository.DailyInsightSummary
import com.example.service.ListeningStateManager
import android.Manifest
import android.app.Application
import android.app.NotificationManager
import com.example.ui.components.DailyInsightCard
import com.example.ui.components.DoubtCard
import com.example.ui.components.DoubtFrequency30DayChart
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.util.ExportReminderManager
import com.example.util.NotificationHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExampleRobolectricTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Before
  fun resetRobolectricFileProviderCache() {
    runCatching {
      androidx.core.content.FileProvider::class.java.declaredFields.forEach { field ->
        if (java.util.Map::class.java.isAssignableFrom(field.type)) {
          field.isAccessible = true
          (field.get(null) as? MutableMap<*, *>)?.clear()
        }
      }
    }
  }

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("DoubtSense", appName)
  }

  @Test
  fun `test DoubtItem model creation`() {
    val item = DoubtItem(
      id = 1L,
      doubtSnippet = "Why does warm air rise?",
      topic = "Physics: Thermodynamics",
      quickAnswer = "Warm air is less dense than cooler air, causing it to float upwards.",
      detailedAnswer = "When air warms up, its molecules move faster and spread apart, lowering its density. The surrounding denser cool air pushes underneath, buoying the warm air upward.",
      notificationSummary = "Physics: Warm air is less dense and rises due to buoyant forces."
    )
    assertNotNull(item)
    assertEquals("Physics: Thermodynamics", item.topic)
    assertEquals(false, item.isAmbiguous)
  }

  @Test
  fun `room database persists conversation sessions and linked doubts`() = kotlinx.coroutines.runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val db = androidx.room.Room.inMemoryDatabaseBuilder(
      context,
      com.example.data.local.DoubtDatabase::class.java
    ).allowMainThreadQueries().build()

    try {
      val repo = com.example.data.repository.DoubtRepository(db.doubtDao(), db.conversationSessionDao())
      val sessionId = repo.saveSession(
        com.example.data.model.ConversationSession(
          title = "Algorithms Review",
          category = "Computer Science",
          transcriptJson = com.example.data.model.ConversationSession.encodeTranscriptTurns(
            listOf("Peer: Merge sort is always O(n log n).", "Me: Why is quicksort sometimes O(n^2)?")
          ),
          transcriptPreview = "Me: Why is quicksort sometimes O(n^2)?",
          averageDoubtIntensity = 0.72f,
          peakDoubtIntensity = 0.85f,
          doubtCount = 1
        )
      )

      repo.saveDoubt(
        DoubtItem(
          sessionId = sessionId,
          doubtSnippet = "Why is quicksort sometimes O(n^2)?",
          subject = "Computer Science",
          topic = "Quicksort Complexity",
          quickAnswer = "Unbalanced pivot picks create O(n) recursion depth.",
          detailedAnswer = "Picking min/max repeatedly yields quadratic comparisons.",
          notificationSummary = "Quicksort worst case is O(n^2)."
        )
      )

      val fetchedSession = repo.getSessionById(sessionId)
      val linkedDoubts = repo.getDoubtsForSessionOnce(sessionId)

      assertNotNull(fetchedSession)
      assertEquals("Computer Science", fetchedSession!!.category)
      assertEquals(2, fetchedSession.getTranscriptTurns().size)
      assertEquals(1, linkedDoubts.size)
      assertEquals("Quicksort Complexity", linkedDoubts.first().topic)
    } finally {
      db.close()
    }
  }

  @Test
  fun `factCheckingMode persists preference and Room stores verification sources`() = kotlinx.coroutines.runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    com.example.service.ListeningStateManager.setFactCheckingMode(true, context)
    assertEquals(true, com.example.service.ListeningStateManager.factCheckingMode.value)

    val prefs = context.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE)
    assertEquals(true, prefs.getBoolean("fact_checking_mode", false))

    val db = androidx.room.Room.inMemoryDatabaseBuilder(
      context,
      com.example.data.local.DoubtDatabase::class.java
    ).allowMainThreadQueries().build()

    try {
      val repo = com.example.data.repository.DoubtRepository(db.doubtDao(), db.conversationSessionDao())
      val sources = com.example.ai.ContextAnalysisService.defaultVerificationSourcesForTopic(
        subject = "Computer Science",
        topic = "Algorithms: Merge Sort vs Quicksort",
        queryText = "Why does quicksort degrade?"
      )
      val id = repo.saveDoubt(
        DoubtItem(
          doubtSnippet = "Why does quicksort degrade?",
          subject = "Computer Science",
          topic = "Algorithms: Merge Sort vs Quicksort",
          quickAnswer = "Unbalanced pivots cause O(n^2).",
          detailedAnswer = "Detailed explanation",
          notificationSummary = "Quicksort O(n^2)",
          isFactChecked = true,
          verificationStatus = "Verified via ${sources.size} External Source(s)",
          verificationSourcesJson = DoubtItem.encodeVerificationSources(sources)
        )
      )
      val saved = repo.getDoubtById(id)
      assertNotNull(saved)
      assertEquals(true, saved!!.isFactChecked)
      assertEquals(2, saved.getVerificationSources().size)
    } finally {
      db.close()
      com.example.service.ListeningStateManager.setFactCheckingMode(false, context)
    }
  }

  @Test
  fun `sources expander toggles reference URLs and snippets when Fact-Checking Mode is active`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    ListeningStateManager.setFactCheckingMode(true, context)
    try {
      val sources = listOf(
        VerificationSource(
          title = "MIT OpenCourseWare: Quicksort",
          url = "https://ocw.mit.edu/algorithms/quicksort",
          excerpt = "Worst-case O(n^2) occurs when pivots split arrays asymmetrically."
        ),
        VerificationSource(
          title = "CP-Algorithms Reference",
          url = "https://cp-algorithms.com/sorting/quicksort.html",
          excerpt = "Randomized pivot selection yields expected O(n log n) runtime."
        )
      )
      val doubt = DoubtItem(
        id = 42L,
        doubtSnippet = "Why is quicksort sometimes O(n^2)?",
        subject = "Computer Science",
        topic = "Algorithms: Quicksort",
        quickAnswer = "Unbalanced pivot selection causes quadratic comparisons.",
        detailedAnswer = "Repeatedly choosing an extreme element as pivot leads to O(n) recursion depth.",
        notificationSummary = "Quicksort worst case is O(n^2).",
        isFactChecked = true,
        verificationStatus = "Verified via 2 External Sources",
        verificationSourcesJson = DoubtItem.encodeVerificationSources(sources)
      )

      composeTestRule.setContent {
        MyApplicationTheme {
          DoubtCard(doubt = doubt)
        }
      }
      composeTestRule.waitForIdle()

      // Toggle is visible, reference panel is initially collapsed
      composeTestRule.onNodeWithTag("sources_toggle_42").assertIsDisplayed()
      composeTestRule.onNodeWithText("Sources (2)", substring = true).assertIsDisplayed()
      composeTestRule.onNodeWithTag("fact_checked_panel_42").assertDoesNotExist()

      // Clicking the Sources toggle reveals the specific URLs and search snippets
      composeTestRule.onNodeWithTag("sources_toggle_42").performClick()
      composeTestRule.waitForIdle()

      composeTestRule.onNodeWithTag("fact_checked_panel_42").assertIsDisplayed()
      composeTestRule.onNodeWithTag("verified_source_link_42_0").assertIsDisplayed()
      composeTestRule.onNodeWithText("https://ocw.mit.edu/algorithms/quicksort").assertIsDisplayed()
      composeTestRule.onNodeWithText("Worst-case O(n^2) occurs when pivots split arrays asymmetrically.", substring = true).assertIsDisplayed()

      // Clicking again collapses the Sources panel
      composeTestRule.onNodeWithTag("sources_toggle_42").performClick()
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("fact_checked_panel_42").assertDoesNotExist()
    } finally {
      ListeningStateManager.setFactCheckingMode(false, context)
    }
  }

  @Test
  fun `sources expander is hidden when Fact-Checking Mode is disabled and doubt is unverified`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    ListeningStateManager.setFactCheckingMode(false, context)

    val doubt = DoubtItem(
      id = 99L,
      doubtSnippet = "How does osmosis work?",
      subject = "Biology",
      topic = "Cell Transport",
      quickAnswer = "Water moves across a semipermeable membrane toward higher solute concentration.",
      detailedAnswer = "Osmosis equalizes solute concentrations across membranes.",
      notificationSummary = "Water moves toward higher solute concentration.",
      isFactChecked = false
    )

    composeTestRule.setContent {
      MyApplicationTheme {
        DoubtCard(doubt = doubt)
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("sources_toggle_99").assertDoesNotExist()
  }

  @Test
  fun `dailyInsightCard renders highlight summary expands full takeaway and triggers review action`() {
    var inspectedDoubtId: Long? = null
    val highlightedDoubt = DoubtItem(
      id = 77L,
      doubtSnippet = "Why does quicksort degrade to O(n^2)?",
      subject = "Computer Science",
      topic = "Quicksort Worst-Case",
      quickAnswer = "Repeated extreme pivots skew partitions.",
      detailedAnswer = "Choosing min or max as pivot produces n-1 partitions at every recursive step.",
      notificationSummary = "Skewed pivot selection yields quadratic complexity.",
      confidenceScore = 0.88f,
      isFactChecked = true
    )
    val summary = DailyInsightSummary(
      dateLabel = "Today • Nov 12",
      isFromToday = true,
      mostSignificantDoubt = highlightedDoubt,
      significanceScore = 0.91f,
      todayDoubtCount = 2,
      todaySessionCount = 1,
      todayAverageIntensity = 0.52f,
      previousAverageIntensity = 0.78f,
      intensityDelta = -0.26f,
      headline = "Quicksort Worst-Case",
      momentQuote = "\"Why does quicksort degrade to O(n^2)?\"",
      resolutionTakeaway = "Skewed pivot selection yields quadratic complexity.",
      detailedExplanation = "Choosing min or max as pivot produces n-1 partitions at every recursive step.",
      progressNarrative = "Uncertainty dropped 26% vs prior days — steady mastery progress in Computer Science.",
      subjectCategory = "Computer Science"
    )

    composeTestRule.setContent {
      MyApplicationTheme {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          DailyInsightCard(
            insight = summary,
            onInspectDoubt = { inspectedDoubtId = it },
            onSelectCategory = {},
            onNavigateToLiveSense = {}
          )
        }
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("daily_insight_card").assertIsDisplayed()
    composeTestRule.onNodeWithTag("daily_insight_headline").assertIsDisplayed()
    composeTestRule.onNodeWithTag("daily_insight_takeaway").assertIsDisplayed()
    composeTestRule.onNodeWithText("-26% Uncertainty").assertIsDisplayed()
    composeTestRule.onNodeWithTag("daily_insight_expanded_details").assertDoesNotExist()

    // Expand full takeaway
    composeTestRule.onNodeWithTag("daily_insight_expand_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("daily_insight_expanded_details").assertIsDisplayed()

    // Click Review Moment button
    composeTestRule.onNodeWithTag("daily_insight_inspect_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    assertEquals(77L, inspectedDoubtId)
  }

  @Test
  fun `dailyInsightCard renders empty state when no data exists yet`() {
    var navigated = false
    composeTestRule.setContent {
      MyApplicationTheme {
        DailyInsightCard(
          insight = null,
          onInspectDoubt = {},
          onSelectCategory = {},
          onNavigateToLiveSense = { navigated = true }
        )
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("daily_insight_empty_state").assertIsDisplayed()
    composeTestRule.onNodeWithTag("daily_insight_empty_state").performClick()
    assertEquals(true, navigated)
  }

  @Test
  fun `doubtFrequency30DayChart renders stats filters by subject and toggles chart mode`() {
    val now = 1_760_020_000_000L
    val day = 86_400_000L
    val doubts = listOf(
      DoubtItem(
        id = 1L,
        timestamp = now - 3_600_000L,
        doubtSnippet = "Why does entropy rise?",
        subject = "Physics",
        topic = "Thermodynamics",
        quickAnswer = "Microstates increase.",
        detailedAnswer = "Detailed",
        notificationSummary = "Entropy"
      ),
      DoubtItem(
        id = 2L,
        timestamp = now - 1_800_000L,
        doubtSnippet = "How does Carnot work?",
        subject = "Physics",
        topic = "Carnot",
        quickAnswer = "Reversible cycle.",
        detailedAnswer = "Detailed",
        notificationSummary = "Carnot"
      ),
      DoubtItem(
        id = 3L,
        timestamp = now - (4 * day),
        doubtSnippet = "Why is merge sort O(n log n)?",
        subject = "Computer Science",
        topic = "Merge Sort",
        quickAnswer = "Balanced splits.",
        detailedAnswer = "Detailed",
        notificationSummary = "Merge Sort"
      )
    )

    composeTestRule.setContent {
      MyApplicationTheme {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          DoubtFrequency30DayChart(
            doubts = doubts,
            sessions = emptyList(),
            nowMillis = now
          )
        }
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("doubt_frequency_30d_chart").assertIsDisplayed()
    composeTestRule.onNodeWithTag("frequency_30d_canvas").assertIsDisplayed()
    composeTestRule.onNodeWithTag("frequency_selected_day_callout").assertIsDisplayed()
    composeTestRule.onNodeWithText("3").assertIsDisplayed() // 30d Total = 3

    // Switch chart visualization mode from Bars to Curve (toggle button shows "Curve" -> after click shows "Bars")
    composeTestRule.onNodeWithText("Curve").assertIsDisplayed()
    composeTestRule.onNodeWithTag("frequency_chart_mode_toggle").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Bars").assertIsDisplayed()

    // Filter by Computer Science -> total drops to 1
    composeTestRule.onNodeWithTag("freq_filter_Computer Science").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("1 doubt").assertIsDisplayed()
  }

  @Test
  fun `doubtFrequency30DayChart displays empty hint when no doubts exist in last 30 days`() {
    composeTestRule.setContent {
      MyApplicationTheme {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          DoubtFrequency30DayChart(
            doubts = emptyList(),
            sessions = emptyList()
          )
        }
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("doubt_frequency_30d_chart").assertIsDisplayed()
    composeTestRule.onNodeWithTag("frequency_empty_hint").performScrollTo().assertIsDisplayed()
  }

  @Test
  fun `doubtFrequency30DayChart shows interactive tooltip with specific date and intensity when tapping data point`() {
    val now = 1_760_020_000_000L
    val day = 86_400_000L
    val midDay = now - (14L * day)

    val expectedTodayDate = java.text.SimpleDateFormat("MMM d, yyyy", java.util.Locale.US).format(java.util.Date(now))
    val expectedMidDate = java.text.SimpleDateFormat("MMM d, yyyy", java.util.Locale.US).format(java.util.Date(midDay))

    val doubts = listOf(
      DoubtItem(
        id = 10L,
        timestamp = now - 1_800_000L,
        doubtSnippet = "Why does entropy always increase?",
        subject = "Physics",
        topic = "Thermodynamics",
        quickAnswer = "Microstates maximize probability.",
        detailedAnswer = "Detailed",
        notificationSummary = "Entropy",
        confidenceScore = 0.84f
      ),
      DoubtItem(
        id = 11L,
        timestamp = midDay,
        doubtSnippet = "How does merge sort split arrays?",
        subject = "Computer Science",
        topic = "Algorithms",
        quickAnswer = "Divide and conquer.",
        detailedAnswer = "Detailed",
        notificationSummary = "Merge Sort",
        confidenceScore = 0.42f
      )
    )

    lateinit var composeDensity: androidx.compose.ui.unit.Density
    composeTestRule.setContent {
      composeDensity = androidx.compose.ui.platform.LocalDensity.current
      MyApplicationTheme {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          DoubtFrequency30DayChart(
            doubts = doubts,
            sessions = emptyList(),
            nowMillis = now
          )
        }
      }
    }
    composeTestRule.waitForIdle()

    val leftMarginPx = with(composeDensity) { androidx.compose.ui.unit.Dp(32f).toPx() }
    val rightMarginPx = with(composeDensity) { androidx.compose.ui.unit.Dp(12f).toPx() }

    // Tooltip is hidden until a data point is tapped
    composeTestRule.onNodeWithTag("frequency_point_tooltip").assertDoesNotExist()

    // Tap Today (dayIndex = 29) in the bar plot area
    composeTestRule.onNodeWithTag("frequency_30d_canvas").performScrollTo()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("frequency_30d_canvas").performTouchInput {
      val plotStart = left + leftMarginPx
      val plotEnd = right - rightMarginPx
      val todayX = plotStart + (plotEnd - plotStart) * (29.5f / 30f)
      val barTapY = bottom - (bottom - top) * 0.25f
      click(Offset(todayX, barTapY))
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("frequency_point_tooltip").assertIsDisplayed()
    composeTestRule.onNodeWithTag("frequency_tooltip_date").assertTextContains(expectedTodayDate, substring = true)
    composeTestRule.onNodeWithTag("frequency_tooltip_intensity").assertTextContains("84% Intensity")

    // Tap 14 days ago (dayIndex = 15) in the bar plot area
    composeTestRule.onNodeWithTag("frequency_30d_canvas").performTouchInput {
      val plotStart = left + leftMarginPx
      val plotEnd = right - rightMarginPx
      val midX = plotStart + (plotEnd - plotStart) * (15.5f / 30f)
      val barTapY = bottom - (bottom - top) * 0.25f
      click(Offset(midX, barTapY))
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("frequency_point_tooltip").assertIsDisplayed()
    composeTestRule.onNodeWithTag("frequency_tooltip_date").assertTextContains(expectedMidDate, substring = true)
    composeTestRule.onNodeWithTag("frequency_tooltip_intensity").assertTextContains("42% Intensity")

    // Dismiss tooltip via close button
    composeTestRule.onNodeWithTag("frequency_tooltip_dismiss").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("frequency_point_tooltip").assertDoesNotExist()
  }

  @Test
  fun `exportReminderManager dispatches local notification when stale and clears upon export`() = kotlinx.coroutines.runBlocking {
    val app = ApplicationProvider.getApplicationContext<Application>()
    Shadows.shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

    val db = com.example.data.local.DoubtDatabase.getInstance(app)
    db.conversationSessionDao().clearAll()
    db.doubtDao().clearAll()

    val now = System.currentTimeMillis()
    val fourDaysAgo = now - (4L * 86_400_000L)
    val repo = com.example.data.repository.DoubtRepository(db.doubtDao(), db.conversationSessionDao())
    repo.saveSession(
      com.example.data.model.ConversationSession(
        startTime = fourDaysAgo,
        endTime = fourDaysAgo + 60_000L,
        title = "Thermodynamics Notes",
        category = "Physics",
        doubtCount = 1
      )
    )

    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    ExportReminderManager.init(app)
    ExportReminderManager.setRemindersEnabled(app, true)
    ExportReminderManager.setIntervalDays(app, 3)

    val triggered = ExportReminderManager.checkAndNotifyIfDue(app, now)
    assertTrue(triggered)

    val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    val shadowNm = Shadows.shadowOf(nm)
    assertNotNull(shadowNm.getNotification(NotificationHelper.NOTIFICATION_EXPORT_REMINDER_ID))

    // Recording an export cancels the reminder notification and prevents immediate re-trigger
    ExportReminderManager.markHistoryExported(app, now)
    assertEquals(null, shadowNm.getNotification(NotificationHelper.NOTIFICATION_EXPORT_REMINDER_ID))
    assertFalse(ExportReminderManager.checkAndNotifyIfDue(app, now + 3_600_000L))
  }

  @Test
  fun `settingsScreen renders periodic export reminder controls and updates interval`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    ExportReminderManager.init(context)
    ExportReminderManager.setRemindersEnabled(context, true)
    ExportReminderManager.setIntervalDays(context, 3)

    composeTestRule.setContent {
      MyApplicationTheme {
        SettingsScreen()
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(hasTestTag("export_reminder_card"))
    composeTestRule.onNodeWithTag("export_reminder_card").assertIsDisplayed()

    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(hasTestTag("export_interval_7"))
    composeTestRule.onNodeWithTag("export_interval_7").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    assertEquals(7, ExportReminderManager.intervalDays.value)
  }

  @Test
  fun `contextAnalysisService preserves grounded prose and DuckDuckGo instant answers`() {
    val service = com.example.ai.ContextAnalysisService()
    val grounding = listOf(
      VerificationSource(
        title = "MDN Web Docs: HTTP/3",
        url = "https://developer.mozilla.org/en-US/docs/Glossary/HTTP_3",
        excerpt = "HTTP/3 runs over QUIC instead of TCP."
      )
    )

    // Non-JSON grounded prose from Tool.googleSearch() should be preserved, not discarded
    val proseParsed = service.parseJsonOrProseResult(
      rawText = "**HTTP/3** uses QUIC over UDP to eliminate head-of-line blocking at the transport layer. It also integrates TLS 1.3 encryption directly into the handshake for faster connection setup.",
      trimmedSegment = "Why is HTTP/3 faster than HTTP/2?",
      surroundingContext = emptyList(),
      factCheckingMode = false,
      groundingSources = grounding,
      forceDoubt = true
    )
    assertNotNull(proseParsed)
    assertTrue(proseParsed!!.isDoubt)
    assertTrue(proseParsed.quickAnswer.contains("QUIC over UDP"))
    assertTrue(proseParsed.isFactChecked)
    assertEquals(1, proseParsed.verificationSources.size)
    assertTrue(proseParsed.verificationStatus.contains("Google Search"))

    // JSON response with isDoubt=false is overridden when forceDoubt=true for explicit manual queries
    val forcedJson = service.parseJsonOrProseResult(
      rawText = """
        {
          "isDoubt": false,
          "subject": "Physics",
          "topic": "Bernoulli Principle",
          "quickAnswer": "Faster fluid speed corresponds to lower static pressure.",
          "detailedAnswer": "In steady inviscid flow, total mechanical energy along a streamline remains constant."
        }
      """.trimIndent(),
      trimmedSegment = "Bernoulli principle",
      surroundingContext = emptyList(),
      factCheckingMode = false,
      groundingSources = emptyList(),
      forceDoubt = true
    )
    assertNotNull(forcedJson)
    assertTrue(forcedJson!!.isDoubt)
    assertEquals("Bernoulli Principle", forcedJson.topic)

    // DuckDuckGo Instant Answer JSON parser
    val ddgRaw = """
      {
        "Heading": "Newton's laws of motion",
        "AbstractText": "Newton's laws of motion are three physical laws describing the relationship between the motion of an object and the forces acting on it.",
        "AbstractURL": "https://en.wikipedia.org/wiki/Newton%27s_laws_of_motion",
        "AbstractSource": "Wikipedia"
      }
    """.trimIndent()
    val ddgResult = com.example.ai.OfflineKnowledgeBase.parseDuckDuckGoJson(ddgRaw, "Newton's laws")
    assertNotNull(ddgResult)
    assertEquals("Newton's laws of motion", ddgResult!!.title)
    assertTrue(ddgResult.quickSummary.contains("three physical laws"))
    assertTrue(ddgResult.sourceUrl.startsWith("https://"))
  }

  @Test
  fun `answerEngineScreen renders voice console submits query and shows immediate answer`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    Shadows.shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)

    val testEngine = com.example.ai.AnswerEngine(
      localAnalysisProvider = { query, ctx, factCheck ->
        com.example.ai.OfflineKnowledgeBase.matchBuiltInKnowledge(query, ctx, factCheck)
          ?: error("Expected built-in STEM match for '$query'")
      }
    )
    val viewModel = com.example.ui.viewmodel.AnswerEngineViewModel(app, testEngine)

    composeTestRule.setContent {
      MyApplicationTheme {
        com.example.ui.screens.AnswerEngineScreen(viewModel = viewModel)
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("answer_engine_screen").assertIsDisplayed()
    composeTestRule.onNodeWithTag("answer_engine_mic_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("mode_auto_stt").assertIsDisplayed()
    composeTestRule.onNodeWithTag("mode_direct_audio").assertIsDisplayed()

    // Enter a spoken/typed doubt sentence and submit to Answer Engine
    composeTestRule.onNodeWithTag("answer_engine_query_input")
      .performScrollTo()
      .performTextInput("Why does warm air rise?")
    composeTestRule.onNodeWithTag("answer_engine_ask_button")
      .performScrollTo()
      .performClick()

    // Wait for async AnswerEngine coroutine + Room persistence to complete on Dispatchers.Main
    composeTestRule.waitUntil(timeoutMillis = 10_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      val state = viewModel.uiState.value
      state is com.example.ui.viewmodel.AnswerEngineUiState.Success ||
        state is com.example.ui.viewmodel.AnswerEngineUiState.Error
    }
    val finalState = viewModel.uiState.value
    assertTrue(
      "Expected Success but got $finalState (queryInput='${viewModel.queryInput.value}')",
      finalState is com.example.ui.viewmodel.AnswerEngineUiState.Success
    )

    composeTestRule.onNodeWithTag("answer_engine_screen")
      .performScrollToNode(hasTestTag("answer_engine_result_card"))
    composeTestRule.onNodeWithTag("answer_engine_result_card").assertIsDisplayed()
    composeTestRule.onNodeWithTag("answer_engine_echoed_query")
      .performScrollTo()
      .assertTextContains("Why does warm air rise?", substring = true)
    composeTestRule.onNodeWithTag("answer_engine_quick_answer")
      .performScrollTo()
      .assertTextContains("buoyant", substring = true, ignoreCase = true)
  }

  @Test
  fun `doubtSenseApp bottom navigation opens Answer Engine screen`() {
    composeTestRule.setContent {
      MyApplicationTheme {
        com.example.ui.DoubtSenseApp()
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("nav_answer_engine").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("answer_engine_screen").assertIsDisplayed()
    composeTestRule.onNodeWithTag("answer_engine_mic_button").assertIsDisplayed()
  }

  @Test
  fun `answerEngineResultCard copy button writes AI answer to device clipboard and updates state`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val clipboard = app.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager

    val sampleResult = com.example.ai.AnswerEngineResult(
      doubtId = 42L,
      query = "Why is the sky blue?",
      subject = "Physics",
      topic = "Rayleigh Scattering",
      quickAnswer = "Short blue wavelengths scatter far more strongly off atmospheric gas molecules than red light.",
      detailedAnswer = "Rayleigh scattering intensity scales inversely with the fourth power of wavelength (1/λ⁴).",
      keyConcepts = listOf("Rayleigh Scattering", "Wavelength"),
      confidence = 0.95f,
      groundingLabel = "Gemini + Google Search",
      isFactChecked = true,
      verificationStatus = "Verified via Google Search",
      sources = emptyList()
    )

    composeTestRule.setContent {
      MyApplicationTheme {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          com.example.ui.components.AnswerEngineResultCard(result = sampleResult)
        }
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("answer_engine_copy_button")
      .performScrollTo()
      .assertTextContains("Copy")
      .performClick()
    composeTestRule.waitForIdle()

    val clipText = clipboard.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
    assertTrue(clipText.contains("Short blue wavelengths scatter"))
    assertTrue(clipText.contains("Rayleigh scattering intensity"))
    composeTestRule.onNodeWithTag("answer_engine_copy_button")
      .assertTextContains("Copied")
  }

  @Test
  fun `doubtCard copy button writes active AI response to device clipboard`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val clipboard = app.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager

    val doubt = DoubtItem(
      id = 77L,
      doubtSnippet = "What is backpropagation?",
      subject = "Machine Learning",
      topic = "Backpropagation",
      quickAnswer = "Backpropagation applies the calculus chain rule backward from the loss to compute each weight's gradient.",
      detailedAnswer = "1. Forward pass computes loss. 2. Backward pass propagates dL/dw gradients through each layer.",
      notificationSummary = "Computes weight gradients via chain rule.",
      conversationalContext = "Student asked during lecture"
    )

    composeTestRule.setContent {
      MyApplicationTheme {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          DoubtCard(doubt = doubt)
        }
      }
    }
    composeTestRule.waitForIdle()

    // Quick Answer mode copies quickAnswer
    composeTestRule.onNodeWithTag("copy_button_77")
      .performScrollTo()
      .assertTextContains("Copy")
      .performClick()
    composeTestRule.waitForIdle()

    val quickClip = clipboard.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
    assertEquals(doubt.quickAnswer, quickClip)
    composeTestRule.onNodeWithTag("copy_button_77").assertTextContains("Copied")

    // Switch to Detailed Answer and copy full explanation
    composeTestRule.onNodeWithTag("toggle_detailed_77").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("copy_button_77").performScrollTo().performClick()
    composeTestRule.waitForIdle()

    val detailedClip = clipboard.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
    assertTrue(detailedClip.contains(doubt.quickAnswer))
    assertTrue(detailedClip.contains(doubt.detailedAnswer))
  }

  @Test
  fun `answerEngineScreen shows Room saved QA history list selects item and deletes entry`() = kotlinx.coroutines.runBlocking {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val repo = ListeningStateManager.getRepository(app)
    repo.clearAll()

    val savedId = repo.saveDoubt(
      DoubtItem(
        timestamp = System.currentTimeMillis() - 60_000L,
        doubtSnippet = "How does photosynthesis convert sunlight?",
        subject = "Biology",
        topic = "Photosynthesis",
        quickAnswer = "Chlorophyll absorbs photons to drive light reactions and the Calvin cycle produces glucose.",
        detailedAnswer = "Light-dependent reactions generate ATP and NADPH; Calvin cycle fixes CO2 into sugar.",
        notificationSummary = "Converts light energy to chemical glucose."
      )
    )

    val viewModel = com.example.ui.viewmodel.AnswerEngineViewModel(app)
    composeTestRule.setContent {
      MyApplicationTheme {
        com.example.ui.screens.AnswerEngineScreen(viewModel = viewModel)
      }
    }

    composeTestRule.waitUntil(timeoutMillis = 8_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      viewModel.recentAnswers.value.any { it.doubtId == savedId }
    }

    composeTestRule.onNodeWithTag("answer_engine_screen")
      .performScrollToNode(hasTestTag("answer_engine_history_section"))
    composeTestRule.onNodeWithTag("answer_engine_history_section").assertIsDisplayed()

    composeTestRule.onNodeWithTag("answer_engine_screen")
      .performScrollToNode(hasTestTag("answer_history_item_$savedId"))
    composeTestRule.onNodeWithTag("answer_history_item_$savedId")
      .assertTextContains("How does photosynthesis convert sunlight?", substring = true)
      .performClick()

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("answer_engine_screen")
      .performScrollToNode(hasTestTag("answer_engine_result_card"))
    composeTestRule.onNodeWithTag("answer_engine_quick_answer")
      .performScrollTo()
      .assertTextContains("Chlorophyll absorbs photons", substring = true)

    // Delete from Room history after resetting selection so row is visible in history list
    viewModel.cancelMicrophoneCapture()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("answer_engine_screen")
      .performScrollToNode(hasTestTag("answer_history_delete_$savedId"))
    composeTestRule.onNodeWithTag("answer_history_delete_$savedId").performClick()

    composeTestRule.waitUntil(timeoutMillis = 8_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      viewModel.recentAnswers.value.none { it.doubtId == savedId }
    }
    assertTrue(viewModel.recentAnswers.value.none { it.doubtId == savedId })
  }

  @Test
  fun `answerEngineScreen activates animated audio visualizer and pulse rings while recording`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val viewModel = com.example.ui.viewmodel.AnswerEngineViewModel(app)

    composeTestRule.setContent {
      MyApplicationTheme {
        com.example.ui.screens.AnswerEngineScreen(viewModel = viewModel)
      }
    }
    composeTestRule.waitForIdle()

    // Simulate live microphone capture active
    composeTestRule.runOnUiThread {
      viewModel.captureListener.onCaptureStarted("Live Speech-to-Text")
      viewModel.captureListener.onAudioLevelChanged(0.75f)
      viewModel.captureListener.onPartialTranscript("What is Bayes theorem")
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("answer_engine_pulse_rings").assertExists()
    composeTestRule.onNodeWithTag("answer_engine_audio_visualizer").assertIsDisplayed()
    composeTestRule.onNodeWithTag("waveform_visualizer").assertIsDisplayed()
    composeTestRule.onNodeWithTag("waveform_visualizer_status")
      .assertTextContains("LIVE AUDIO CAPTURE")
    composeTestRule.onNodeWithTag("answer_engine_live_transcript")
      .assertTextContains("What is Bayes theorem", substring = true)

    // Cancel recording and verify visualizer deactivates cleanly
    composeTestRule.runOnUiThread {
      viewModel.cancelMicrophoneCapture()
    }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("answer_engine_pulse_rings").assertDoesNotExist()
  }

  @Test
  fun `answerEngineResultCard listen button activates native TTS playback and toggles stop`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    com.example.util.TtsManager.shutdown()
    com.example.util.TtsManager.init(app)
    composeTestRule.waitForIdle()
    // Ensure native TTS engine is marked initialized in Robolectric sandbox
    com.example.util.TtsManager.onInit(android.speech.tts.TextToSpeech.SUCCESS)

    val sampleResult = com.example.ai.AnswerEngineResult(
      doubtId = 99L,
      query = "Explain osmosis",
      subject = "Biology",
      topic = "Osmosis",
      quickAnswer = "Water moves across a semipermeable membrane toward higher solute concentration.",
      detailedAnswer = "Osmosis equalizes chemical potential across the membrane without solute transport.",
      keyConcepts = listOf("Osmosis", "Membrane"),
      confidence = 0.93f,
      groundingLabel = "Verified AI Engine",
      isFactChecked = false,
      verificationStatus = "",
      sources = emptyList()
    )

    composeTestRule.setContent {
      MyApplicationTheme {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          com.example.ui.components.AnswerEngineResultCard(result = sampleResult)
        }
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("answer_engine_listen_button")
      .performScrollTo()
      .assertTextContains("Listen")
      .performClick()
    composeTestRule.waitForIdle()

    val spokenText = com.example.util.TtsManager.tts?.let { Shadows.shadowOf(it).lastSpokenText }.orEmpty()
    assertTrue("Expected native TextToSpeech to receive response, got '$spokenText'", spokenText.contains("Osmosis"))
    assertTrue(spokenText.contains("semipermeable membrane"))

    // Verify Stop button & active TTS status indicator when speaking is active, then toggle Stop
    if (com.example.util.TtsManager.isSpeaking.value) {
      composeTestRule.onNodeWithTag("answer_engine_listen_button").assertTextContains("Stop")
      composeTestRule.onNodeWithTag("answer_engine_tts_status").assertIsDisplayed()
      composeTestRule.onNodeWithTag("answer_engine_listen_button").performClick()
      composeTestRule.waitForIdle()
    }
    assertFalse(com.example.util.TtsManager.isSpeaking.value)
    composeTestRule.onNodeWithTag("answer_engine_listen_button").assertTextContains("Listen")

    com.example.util.TtsManager.shutdown()
  }

  @Test
  fun `answerEngineScreen exports saved Room history list to shareable TXT and PDF files via Intent`() = kotlinx.coroutines.runBlocking {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val shadowApp = Shadows.shadowOf(app)
    shadowApp.clearNextStartedActivities()

    val exportsDir = java.io.File(app.cacheDir, "exports")
    exportsDir.deleteRecursively()

    val repo = ListeningStateManager.getRepository(app)
    repo.clearAll()
    repo.saveDoubt(
      DoubtItem(
        timestamp = System.currentTimeMillis() - 120_000L,
        doubtSnippet = "Why does ice float on liquid water?",
        subject = "Chemistry",
        topic = "Hydrogen Bonding",
        quickAnswer = "Hydrogen bonds lock ice into an open crystal lattice that is less dense than liquid water.",
        detailedAnswer = "Ice density is ~0.917 g/cm³ versus 1.0 g/cm³ for liquid water at 0 °C.",
        notificationSummary = "Ice forms a less-dense hydrogen-bonded lattice."
      )
    )
    repo.saveDoubt(
      DoubtItem(
        timestamp = System.currentTimeMillis() - 30_000L,
        doubtSnippet = "What is the time complexity of merge sort?",
        subject = "Computer Science",
        topic = "Merge Sort",
        quickAnswer = "Merge sort runs in O(n log n) worst-case, average, and best-case time.",
        detailedAnswer = "Splitting takes log2(n) levels and linear O(n) merging occurs at each level.",
        notificationSummary = "O(n log n) guaranteed."
      )
    )

    val viewModel = com.example.ui.viewmodel.AnswerEngineViewModel(app)
    composeTestRule.setContent {
      MyApplicationTheme {
        com.example.ui.screens.AnswerEngineScreen(viewModel = viewModel)
      }
    }

    composeTestRule.waitUntil(timeoutMillis = 8_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      viewModel.recentAnswers.value.size >= 2
    }

    composeTestRule.onNodeWithTag("answer_engine_screen")
      .performScrollToNode(hasTestTag("answer_engine_export_button"))
    composeTestRule.onNodeWithTag("answer_engine_export_button").assertIsDisplayed()

    // 1. Export as Shareable Text (.txt) via Intent
    composeTestRule.onNodeWithTag("answer_engine_export_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("answer_engine_export_txt").performClick()
    composeTestRule.waitForIdle()

    val txtChooser = shadowApp.nextStartedActivity
    assertNotNull("Expected Intent chooser for TXT export", txtChooser)
    assertEquals(android.content.Intent.ACTION_CHOOSER, txtChooser.action)
    val txtSendIntent = androidx.core.content.IntentCompat.getParcelableExtra(
      txtChooser,
      android.content.Intent.EXTRA_INTENT,
      android.content.Intent::class.java
    )
    assertNotNull(txtSendIntent)
    assertEquals(android.content.Intent.ACTION_SEND, txtSendIntent!!.action)
    assertEquals("text/plain", txtSendIntent.type)
    assertTrue((txtSendIntent.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
    val txtStreamUri = androidx.core.content.IntentCompat.getParcelableExtra(
      txtSendIntent,
      android.content.Intent.EXTRA_STREAM,
      android.net.Uri::class.java
    )
    assertNotNull(txtStreamUri)
    assertEquals("content", txtStreamUri!!.scheme)
    assertEquals("${app.packageName}.fileprovider", txtStreamUri.authority)

    val txtFiles = exportsDir.listFiles { _, name -> name.endsWith(".txt") } ?: emptyArray()
    assertTrue("Expected generated .txt file in cacheDir/exports", txtFiles.isNotEmpty())
    val txtContent = txtFiles.first().readText(Charsets.UTF_8)
    assertTrue(txtContent.contains("Why does ice float on liquid water?"))
    assertTrue(txtContent.contains("What is the time complexity of merge sort?"))
    assertTrue(txtContent.contains("O(n log n)"))

    // 2. Export as Shareable PDF (.pdf) via Intent
    shadowApp.clearNextStartedActivities()
    composeTestRule.onNodeWithTag("answer_engine_export_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("answer_engine_export_pdf").performClick()
    composeTestRule.waitForIdle()

    val pdfChooser = shadowApp.nextStartedActivity
    assertNotNull("Expected Intent chooser for PDF export", pdfChooser)
    assertEquals(android.content.Intent.ACTION_CHOOSER, pdfChooser.action)
    val pdfSendIntent = androidx.core.content.IntentCompat.getParcelableExtra(
      pdfChooser,
      android.content.Intent.EXTRA_INTENT,
      android.content.Intent::class.java
    )
    assertNotNull(pdfSendIntent)
    assertEquals(android.content.Intent.ACTION_SEND, pdfSendIntent!!.action)
    assertEquals("application/pdf", pdfSendIntent.type)
    assertTrue((pdfSendIntent.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
    val pdfStreamUri = androidx.core.content.IntentCompat.getParcelableExtra(
      pdfSendIntent,
      android.content.Intent.EXTRA_STREAM,
      android.net.Uri::class.java
    )
    assertNotNull(pdfStreamUri)
    assertEquals("content", pdfStreamUri!!.scheme)
    assertEquals("${app.packageName}.fileprovider", pdfStreamUri.authority)

    val pdfFiles = exportsDir.listFiles { _, name -> name.endsWith(".pdf") } ?: emptyArray()
    assertTrue("Expected generated .pdf file in cacheDir/exports", pdfFiles.isNotEmpty())
    assertTrue("Expected non-empty PDF file", pdfFiles.first().length() > 100L)
    val pdfHeader = pdfFiles.first().readBytes().take(4).toByteArray().toString(Charsets.US_ASCII)
    assertEquals("%PDF", pdfHeader)
  }

  @Test
  fun `answerEngineScreen supports swipe-to-delete and long-press delete confirmation on saved history items`() = kotlinx.coroutines.runBlocking {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val repo = ListeningStateManager.getRepository(app)
    repo.clearAll()

    val swipeItemId = repo.saveDoubt(
      DoubtItem(
        timestamp = System.currentTimeMillis() - 120_000L,
        doubtSnippet = "What is Hooke's law?",
        subject = "Physics",
        topic = "Elasticity",
        quickAnswer = "Restoring spring force is proportional to displacement: F = -kx.",
        detailedAnswer = "Valid within the elastic limit of linear springs.",
        notificationSummary = "F = -kx"
      )
    )
    val longPressItemId = repo.saveDoubt(
      DoubtItem(
        timestamp = System.currentTimeMillis() - 30_000L,
        doubtSnippet = "What is Snell's law?",
        subject = "Physics",
        topic = "Refraction",
        quickAnswer = "n1 * sin(theta1) = n2 * sin(theta2) relates incident and refracted angles.",
        detailedAnswer = "Light bends toward the normal when entering a higher-index medium.",
        notificationSummary = "n1 sin(theta1) = n2 sin(theta2)"
      )
    )

    val viewModel = com.example.ui.viewmodel.AnswerEngineViewModel(app)
    composeTestRule.setContent {
      MyApplicationTheme {
        com.example.ui.screens.AnswerEngineScreen(viewModel = viewModel)
      }
    }

    composeTestRule.waitUntil(timeoutMillis = 8_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      viewModel.recentAnswers.value.size == 2
    }

    // 1. Long-press delete confirmation on longPressItemId
    composeTestRule.onNodeWithTag("answer_engine_screen")
      .performScrollToNode(hasTestTag("answer_history_item_$longPressItemId"))
    composeTestRule.onNodeWithTag("answer_history_item_$longPressItemId")
      .performTouchInput { longClick() }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("confirm_delete_history_dialog").assertIsDisplayed()
    composeTestRule.onNodeWithTag("confirm_delete_history_button").performClick()

    composeTestRule.waitUntil(timeoutMillis = 8_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      viewModel.recentAnswers.value.none { it.doubtId == longPressItemId }
    }
    assertTrue(viewModel.recentAnswers.value.none { it.doubtId == longPressItemId })
    assertEquals(1, repo.getAllDoubtsOnce().size)

    // 2. Swipe-left to delete on swipeItemId
    composeTestRule.onNodeWithTag("answer_engine_screen")
      .performScrollToNode(hasTestTag("answer_history_item_$swipeItemId"))
    composeTestRule.onNodeWithTag("answer_history_item_$swipeItemId")
      .performTouchInput { swipeLeft() }

    composeTestRule.waitUntil(timeoutMillis = 8_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      viewModel.recentAnswers.value.none { it.doubtId == swipeItemId }
    }
    assertTrue(viewModel.recentAnswers.value.isEmpty())
    assertTrue(repo.getAllDoubtsOnce().isEmpty())
  }

  @Test
  fun `historyScreen supports long-press delete confirmation on saved session logs`() = kotlinx.coroutines.runBlocking {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val repo = ListeningStateManager.getRepository(app)
    repo.clearAll()

    val sessionId = repo.saveSession(
      com.example.data.model.ConversationSession(
        startTime = System.currentTimeMillis() - 60_000L,
        endTime = System.currentTimeMillis(),
        title = "Linear Algebra Review",
        category = "Mathematics",
        transcriptPreview = "How do eigenvalues relate to eigenvectors?"
      )
    )

    composeTestRule.setContent {
      MyApplicationTheme {
        com.example.ui.screens.HistoryScreen()
      }
    }

    composeTestRule.waitUntil(timeoutMillis = 8_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      try {
        composeTestRule.onNodeWithTag("session_card_$sessionId").assertExists()
        true
      } catch (_: AssertionError) {
        false
      }
    }

    composeTestRule.onNodeWithTag("session_card_$sessionId")
      .performTouchInput { longClick() }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("confirm_delete_log_dialog").assertIsDisplayed()
    composeTestRule.onNodeWithTag("confirm_delete_log_button").performClick()

    composeTestRule.waitUntil(timeoutMillis = 8_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      try {
        composeTestRule.onNodeWithTag("session_card_$sessionId").assertDoesNotExist()
        true
      } catch (_: AssertionError) {
        false
      }
    }
    assertTrue(repo.getAllSessionsOnce().isEmpty())
  }

  @Test
  fun `doubtRepository deleteOlderThanDays removes expired records and keeps recent ones`() = kotlinx.coroutines.runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val db = androidx.room.Room.inMemoryDatabaseBuilder(
      context,
      com.example.data.local.DoubtDatabase::class.java
    ).allowMainThreadQueries().build()

    try {
      val repo = com.example.data.repository.DoubtRepository(db.doubtDao(), db.conversationSessionDao())
      val now = System.currentTimeMillis()
      val day = 86_400_000L

      val oldId = repo.saveDoubt(
        DoubtItem(
          timestamp = now - (45L * day),
          doubtSnippet = "Old question from 45 days ago",
          topic = "Old Topic",
          quickAnswer = "Old quick",
          detailedAnswer = "Old detailed",
          notificationSummary = "Old"
        )
      )
      val recentId = repo.saveDoubt(
        DoubtItem(
          timestamp = now - (5L * day),
          doubtSnippet = "Recent question from 5 days ago",
          topic = "Recent Topic",
          quickAnswer = "Recent quick",
          detailedAnswer = "Recent detailed",
          notificationSummary = "Recent"
        )
      )

      val deletedCount = repo.deleteOlderThanDays(days = 30, nowMillis = now)
      assertEquals(1, deletedCount)
      val remaining = repo.getAllDoubtsOnce()
      assertEquals(1, remaining.size)
      assertEquals(recentId, remaining.first().id)
      assertFalse(remaining.any { it.id == oldId })
    } finally {
      db.close()
    }
  }

  @Test
  fun `offlineResponseCache retains at most 10 most recent responses and matches semantically`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    com.example.data.local.OfflineResponseCache.clearCache(app)

    for (i in 1..12) {
      com.example.data.local.OfflineResponseCache.cacheResult(
        app,
        com.example.ai.AnswerEngineResult(
          doubtId = i.toLong(),
          query = if (i == 11) "Explain quicksort sorting runtime" else "Cached question number $i",
          subject = if (i == 11) "Computer Science" else "Science",
          topic = if (i == 11) "Quicksort" else "Topic $i",
          quickAnswer = if (i == 11) "Average sorting time complexity is O(n log n)." else "Quick answer $i",
          detailedAnswer = "Detailed $i",
          keyConcepts = listOf("Concept $i"),
          confidence = 0.90f,
          groundingLabel = "Offline Cache",
          isFactChecked = false,
          verificationStatus = "",
          sources = emptyList()
        )
      )
    }

    val cached = com.example.data.local.OfflineResponseCache.getCachedResults(app)
    assertEquals(10, cached.size)
    assertEquals("Cached question number 12", cached.first().query)
    assertFalse(cached.any { it.doubtId == 1L || it.doubtId == 2L })

    val semanticHit = com.example.data.local.OfflineResponseCache.findBestCachedMatch(
      app,
      "fast sorting algorithm performance"
    )
    assertNotNull(semanticHit)
    assertEquals("Quicksort", semanticHit!!.topic)

    com.example.data.local.OfflineResponseCache.clearCache(app)
    assertTrue(com.example.data.local.OfflineResponseCache.getCachedResults(app).isEmpty())
  }

  @Test
  fun `shortcutsXml and CalendarHelper produce valid shortcuts and Calendar insert intent`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val parser = app.resources.getXml(R.xml.shortcuts)
    val shortcutActions = mutableListOf<String>()
    var eventType = parser.eventType
    while (eventType != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
      if (eventType == org.xmlpull.v1.XmlPullParser.START_TAG && parser.name == "extra") {
        val value = parser.getAttributeValue("http://schemas.android.com/apk/res/android", "value")
        if (!value.isNullOrBlank()) shortcutActions.add(value)
      }
      eventType = parser.next()
    }
    assertTrue(shortcutActions.contains(MainActivity.ACTION_SHORTCUT_NEW_DOUBT))
    assertTrue(shortcutActions.contains(MainActivity.ACTION_SHORTCUT_VIEW_HISTORY))
    assertTrue(shortcutActions.contains(MainActivity.ACTION_SHORTCUT_OPEN_SETTINGS))

    val calendarIntent = com.example.util.CalendarHelper.buildScheduleReviewIntent(
      title = "Quicksort",
      description = "Review pivot complexity"
    )
    assertEquals(android.content.Intent.ACTION_INSERT, calendarIntent.action)
    assertEquals(android.provider.CalendarContract.Events.CONTENT_URI, calendarIntent.data)
    assertTrue(
      calendarIntent.getStringExtra(android.provider.CalendarContract.Events.TITLE)
        ?.contains("Quicksort") == true
    )
  }

  @Test
  fun `weeklyResolvedDoubtsChart renders bars and selected day summary in Compose`() {
    val now = System.currentTimeMillis()
    val doubts = listOf(
      DoubtItem(
        id = 1L,
        timestamp = now - 10_000L,
        doubtSnippet = "What is entropy?",
        subject = "Physics",
        topic = "Thermodynamics",
        quickAnswer = "Measure of microstate multiplicity.",
        detailedAnswer = "Detailed",
        notificationSummary = "Entropy"
      ),
      DoubtItem(
        id = 2L,
        timestamp = now - (2L * 86_400_000L),
        doubtSnippet = "What is Bayes theorem?",
        subject = "Mathematics",
        topic = "Probability",
        quickAnswer = "Updates prior belief using likelihood.",
        detailedAnswer = "Detailed",
        notificationSummary = "Bayes"
      )
    )

    composeTestRule.setContent {
      MyApplicationTheme {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          com.example.ui.components.WeeklyResolvedDoubtsChart(doubts = doubts)
        }
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("weekly_resolved_bar_chart").assertIsDisplayed()
    composeTestRule.onNodeWithTag("weekly_bar_chart_canvas").assertIsDisplayed()
    composeTestRule.onNodeWithTag("weekly_bar_selected_summary")
      .assertTextContains("1 doubt(s) resolved", substring = true)
    composeTestRule.onNodeWithText("2 this week").assertIsDisplayed()
  }

  @Test
  fun `settingsScreen theme listening capture STT language offline toggles and CSV export update prefs and show Toast`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)

    val repo = ListeningStateManager.getRepository(app)
    kotlinx.coroutines.runBlocking {
      repo.clearAll()
      repo.saveDoubt(
        DoubtItem(
          doubtSnippet = "Explain HTTP/3",
          subject = "Networking",
          topic = "HTTP/3",
          quickAnswer = "Runs over QUIC/UDP.",
          detailedAnswer = "Avoids TCP head-of-line blocking.",
          notificationSummary = "HTTP/3 uses QUIC"
        )
      )
    }

    var hostActivity: android.app.Activity? = null
    composeTestRule.setContent {
      hostActivity = androidx.activity.compose.LocalActivity.current
      MyApplicationTheme {
        SettingsScreen()
      }
    }
    composeTestRule.waitForIdle()

    // Theme picker -> High Contrast
    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(hasTestTag("theme_option_HIGH_CONTRAST"))
    composeTestRule.onNodeWithTag("theme_option_HIGH_CONTRAST").performClick()
    composeTestRule.waitForIdle()
    assertEquals(com.example.util.ThemeMode.HIGH_CONTRAST, com.example.util.AppPreferencesManager.themeMode.value)

    // Listening capture mode -> Continuous Listening
    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(hasTestTag("listening_mode_CONTINUOUS_LISTENING"))
    composeTestRule.onNodeWithTag("listening_mode_CONTINUOUS_LISTENING").performClick()
    composeTestRule.waitForIdle()
    assertEquals(
      com.example.util.ListeningCaptureMode.CONTINUOUS_LISTENING,
      com.example.util.AppPreferencesManager.listeningCaptureMode.value
    )

    // STT language selector -> Spanish
    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(hasTestTag("stt_language_dropdown"))
    composeTestRule.onNodeWithTag("stt_language_dropdown").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("stt_lang_option_es-ES").performClick()
    composeTestRule.waitForIdle()
    assertEquals("es-ES", com.example.util.AppPreferencesManager.sttLanguageTag.value)

    // TTS Voice Pitch slider in Settings
    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(hasTestTag("tts_speech_pitch_slider"))
    composeTestRule.onNodeWithTag("tts_speech_pitch_slider").assertIsDisplayed()
    composeTestRule.onNodeWithTag("tts_speech_pitch_slider")
      .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress) { it(1.5f) }
    composeTestRule.waitForIdle()
    assertEquals(1.5f, com.example.util.AppPreferencesManager.ttsSpeechPitch.value, 0.05f)
    com.example.util.AppPreferencesManager.setTtsSpeechPitch(app, 1.0f)

    // Battery saver, Offline mode, 30-day auto-cleanup switches
    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(hasTestTag("battery_saver_switch"))
    composeTestRule.onNodeWithTag("battery_saver_switch").performClick()
    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(hasTestTag("offline_mode_switch"))
    composeTestRule.onNodeWithTag("offline_mode_switch").performClick()
    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(hasTestTag("auto_cleanup_switch"))
    composeTestRule.onNodeWithTag("auto_cleanup_switch").performClick()
    composeTestRule.waitForIdle()

    assertTrue(com.example.util.AppPreferencesManager.batterySaverMode.value)
    assertTrue(com.example.util.AppPreferencesManager.offlineMode.value)
    assertTrue(com.example.util.AppPreferencesManager.autoCleanup30Days.value)

    // Cloud Sync card present
    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(hasTestTag("cloud_sync_card"))
    composeTestRule.onNodeWithTag("cloud_sync_card").assertIsDisplayed()

    // CSV export triggers share chooser and Toast confirmation
    val exportsDir = java.io.File(app.cacheDir, "exports")
    exportsDir.deleteRecursively()
    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(hasTestTag("settings_export_csv_button"))
    composeTestRule.onNodeWithTag("settings_export_csv_button")
      .performScrollTo()
    composeTestRule.waitForIdle()
    Shadows.shadowOf(app).clearNextStartedActivities()
    hostActivity?.let { Shadows.shadowOf(it).clearNextStartedActivities() }
    org.robolectric.shadows.ShadowToast.reset()
    composeTestRule.onNodeWithTag("settings_export_csv_button").performClick()
    composeTestRule.waitUntil(timeoutMillis = 8_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      org.robolectric.shadows.ShadowToast.getTextOfLatestToast() != null &&
        (Shadows.shadowOf(app).peekNextStartedActivity() != null ||
          hostActivity?.let { Shadows.shadowOf(it).peekNextStartedActivity() } != null)
    }

    val toastText = org.robolectric.shadows.ShadowToast.getTextOfLatestToast()
    assertTrue(
      "Expected export ready CSV toast confirmation, got '$toastText'",
      toastText?.contains("ready", ignoreCase = true) == true &&
        toastText.contains("CSV", ignoreCase = true)
    )
    val csvChooser = Shadows.shadowOf(app).nextStartedActivity
      ?: hostActivity?.let { Shadows.shadowOf(it).nextStartedActivity }
    assertNotNull("Expected chooser Intent after Settings CSV export (toast='$toastText')", csvChooser)
    val csvFiles = exportsDir.listFiles { _, name -> name.endsWith(".csv") } ?: emptyArray()
    assertTrue("Expected generated .csv file in cacheDir/exports", csvFiles.isNotEmpty())
    assertTrue(csvFiles.first().readText(Charsets.UTF_8).contains("Explain HTTP/3"))

    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
  }

  @Test
  fun `historyScreen pins favorites displays confidence badge filters 7d and tags and exports CSV`() = kotlinx.coroutines.runBlocking {
    val app = ApplicationProvider.getApplicationContext<Application>()
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
    com.example.data.local.OfflineResponseCache.clearCache(app)
    val repo = ListeningStateManager.getRepository(app)
    repo.clearAll()

    val now = System.currentTimeMillis()
    val workId = repo.saveDoubt(
      DoubtItem(
        timestamp = now - 60_000L,
        doubtSnippet = "Why does PostgreSQL vacuum matter?",
        subject = "Databases",
        topic = "PostgreSQL Vacuum",
        quickAnswer = "Reclaims dead tuple storage and prevents transaction ID wraparound.",
        detailedAnswer = "MVCC marks old row versions dead until vacuum cleans them.",
        notificationSummary = "Reclaims MVCC dead tuples.",
        confidenceScore = 0.91f,
        customTag = "Work",
        isStarred = false
      )
    )
    val oldEduId = repo.saveDoubt(
      DoubtItem(
        timestamp = now - (14L * 86_400_000L),
        doubtSnippet = "How does mitosis divide chromosomes?",
        subject = "Biology",
        topic = "Mitosis",
        quickAnswer = "Produces two genetically identical daughter cells.",
        detailedAnswer = "Prophase, metaphase, anaphase, telophase.",
        notificationSummary = "Equal chromosome division.",
        confidenceScore = 0.87f,
        customTag = "Education",
        isStarred = false
      )
    )

    composeTestRule.setContent {
      MyApplicationTheme {
        com.example.ui.screens.HistoryScreen()
      }
    }

    composeTestRule.waitUntil(timeoutMillis = 8_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      try {
        composeTestRule.onNodeWithTag("tab_doubts").assertTextContains("(2)", substring = true)
        true
      } catch (_: AssertionError) {
        false
      }
    }
    composeTestRule.onNodeWithTag("tab_doubts").performClick()
    composeTestRule.waitUntil(timeoutMillis = 8_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      try {
        composeTestRule.onNodeWithTag("doubt_card_$workId").assertExists()
        true
      } catch (_: AssertionError) {
        false
      }
    }

    // Confidence badge displayed alongside question
    composeTestRule.onNodeWithTag("doubt_confidence_badge_$workId")
      .assertTextContains("91% clear")

    // Favorite pinning persists to Room
    composeTestRule.onNodeWithTag("favorite_button_$workId").performClick()
    composeTestRule.waitUntil(timeoutMillis = 6_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      kotlinx.coroutines.runBlocking { repo.getDoubtById(workId)?.isStarred == true }
    }

    // Filter by Recent (7d) excludes 14-day-old Education doubt
    composeTestRule.onNodeWithTag("date_chip_last_7_days").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("doubt_card_$workId").assertIsDisplayed()
    composeTestRule.onNodeWithTag("doubt_card_$oldEduId").assertDoesNotExist()

    // Filter by Work tag keeps Work item
    composeTestRule.onNodeWithTag("history_tag_chip_Work").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("doubt_card_$workId").assertIsDisplayed()

    // Export CSV from History screen
    Shadows.shadowOf(app).clearNextStartedActivities()
    composeTestRule.onNodeWithTag("export_history_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("history_export_csv").performClick()
    composeTestRule.waitForIdle()
    assertNotNull(Shadows.shadowOf(app).nextStartedActivity)
  }

  @Test
  fun `answerEngineScreen renders confidence badge floating language toggle smart replies followUp and calendar schedule`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    Shadows.shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)

    val testEngine = com.example.ai.AnswerEngine(
      localAnalysisProvider = { query, ctx, factCheck ->
        com.example.ai.OfflineKnowledgeBase.matchBuiltInKnowledge(query, ctx, factCheck)
          ?: com.example.ai.ContextAnalysisResult(
            isDoubt = true,
            subject = "Physics",
            topic = "Thermodynamics",
            intent = "Understand convective buoyancy",
            importantConcepts = listOf("Buoyancy", "Density"),
            doubtType = "Working principle",
            doubtSnippet = query,
            quickAnswer = "Warm air expands and rises.",
            detailedAnswer = "Lower density causes upward buoyant force.",
            notificationSummary = "Warm air rises.",
            isAmbiguous = false,
            clarificationQuestion = null,
            suggestedOptions = emptyList(),
            referenceMaterials = "",
            conversationSuggestions = "",
            confidence = 0.90f
          )
      }
    )
    val viewModel = com.example.ui.viewmodel.AnswerEngineViewModel(app, testEngine)

    composeTestRule.setContent {
      MyApplicationTheme {
        com.example.ui.screens.AnswerEngineScreen(viewModel = viewModel)
      }
    }
    composeTestRule.waitForIdle()

    // Floating language button at TopEnd switches AI response language to Spanish
    composeTestRule.onNodeWithTag("floating_language_button").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("lang_option_ES").performClick()
    composeTestRule.waitForIdle()
    assertEquals("Spanish", com.example.util.AppPreferencesManager.aiResponseLanguage.value)

    // Quick-questions carousel exists
    composeTestRule.onNodeWithTag("quick_questions_carousel").performScrollTo().assertIsDisplayed()

    // Submit query and inspect Doubt Confidence Score badge, Smart Replies, Follow-up, Schedule
    composeTestRule.onNodeWithTag("answer_engine_query_input")
      .performScrollTo()
      .performTextInput("Why does warm air rise?")
    composeTestRule.onNodeWithTag("answer_engine_ask_button")
      .performScrollTo()
      .performClick()

    composeTestRule.waitUntil(timeoutMillis = 10_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      viewModel.uiState.value is com.example.ui.viewmodel.AnswerEngineUiState.Success
    }

    composeTestRule.onNodeWithTag("answer_engine_screen")
      .performScrollToNode(hasTestTag("answer_engine_result_card"))
    composeTestRule.onNodeWithTag("answer_engine_confidence_badge")
      .performScrollTo()
      .assertIsDisplayed()
      .assertTextContains("%", substring = true)

    composeTestRule.onNodeWithTag("smart_replies_row")
      .performScrollTo()
      .assertIsDisplayed()
    composeTestRule.onNodeWithTag("smart_reply_0").assertIsDisplayed()

    // Tap Schedule -> verifies Android Calendar ACTION_INSERT intent
    Shadows.shadowOf(app).clearNextStartedActivities()
    composeTestRule.onNodeWithTag("answer_engine_schedule_button")
      .performScrollTo()
      .performClick()
    composeTestRule.waitForIdle()
    val calIntent = Shadows.shadowOf(app).nextStartedActivity
    assertNotNull("Expected Calendar ACTION_INSERT intent", calIntent)
    assertEquals(android.content.Intent.ACTION_INSERT, calIntent.action)
    assertEquals(android.provider.CalendarContract.Events.CONTENT_URI, calIntent.data)

    // Tap Follow-up voice action -> attaches follow-up context banner
    composeTestRule.onNodeWithTag("answer_engine_followup_button")
      .performScrollTo()
      .performClick()
    composeTestRule.waitForIdle()
    assertTrue(viewModel.followUpParentContext.value.isNotEmpty())
    viewModel.cancelMicrophoneCapture()
  }

  @Test
  fun `answerEngineResultCard ttsControlPanel supports pause resume speed presets and pitch slider`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
    com.example.util.TtsManager.shutdown()
    com.example.util.TtsManager.init(app)
    composeTestRule.waitForIdle()
    com.example.util.TtsManager.onInit(android.speech.tts.TextToSpeech.SUCCESS)
    // Detach ShadowTextToSpeech's immediate synchronous onDone so mid-utterance Pause/Resume UI stays active
    com.example.util.TtsManager.tts?.setOnUtteranceProgressListener(null)

    val sampleResult = com.example.ai.AnswerEngineResult(
      doubtId = 108L,
      query = "How does Doppler effect shift frequency?",
      subject = "Physics",
      topic = "Waves & Acoustics",
      quickAnswer = "Relative motion compresses or stretches wavefronts, shifting observed frequency.",
      detailedAnswer = "Approaching sources produce higher observed pitch while receding sources lower frequency.",
      keyConcepts = listOf("Doppler Effect", "Wavelength"),
      confidence = 0.94f,
      groundingLabel = "Verified AI Engine",
      isFactChecked = false,
      verificationStatus = "",
      sources = emptyList()
    )

    composeTestRule.setContent {
      MyApplicationTheme {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          com.example.ui.components.AnswerEngineResultCard(result = sampleResult)
        }
      }
    }
    composeTestRule.waitForIdle()

    // Panel and 4 speed chips are visible on the answer card
    composeTestRule.onNodeWithTag("answer_engine_tts_control_panel").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("answer_engine_tts_speed_0_5x").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("answer_engine_tts_speed_1_0x").assertIsDisplayed()
    composeTestRule.onNodeWithTag("answer_engine_tts_speed_1_5x").assertIsDisplayed()
    composeTestRule.onNodeWithTag("answer_engine_tts_speed_2_0x").assertIsDisplayed()

    // Start playback via Play button inside TTS panel
    composeTestRule.onNodeWithTag("answer_engine_tts_pause_resume_button")
      .performScrollTo()
      .assertTextContains("Play")
      .performClick()
    composeTestRule.waitForIdle()

    assertTrue(com.example.util.TtsManager.isSpeaking.value)
    assertFalse(com.example.util.TtsManager.isPaused.value)
    composeTestRule.onNodeWithTag("answer_engine_tts_pause_resume_button").assertTextContains("Pause")
    composeTestRule.onNodeWithTag("answer_engine_tts_stop_button").assertIsDisplayed()

    // Simulate active spoken word progress at "wavefronts" before pausing
    val fullSpoken = com.example.util.TtsManager.spokenText.value
    val waveStart = fullSpoken.indexOf("wavefronts")
    assertTrue(waveStart > 0)
    com.example.util.TtsManager.utteranceProgressListener?.onRangeStart(
      com.example.util.TtsManager.currentUtteranceId,
      waveStart,
      waveStart + "wavefronts".length,
      0
    )
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("answer_engine_tts_status")
      .assertIsDisplayed()
      .assertTextContains("wavefronts", substring = true, ignoreCase = true)

    // Pause playback
    composeTestRule.onNodeWithTag("answer_engine_tts_pause_resume_button").performClick()
    composeTestRule.waitForIdle()

    assertFalse(com.example.util.TtsManager.isSpeaking.value)
    assertTrue(com.example.util.TtsManager.isPaused.value)
    composeTestRule.onNodeWithTag("answer_engine_tts_pause_resume_button").assertTextContains("Resume")
    composeTestRule.onNodeWithTag("answer_engine_tts_status")
      .assertIsDisplayed()
      .assertTextContains("Paused", substring = true, ignoreCase = true)

    // Resume playback -> must continue from "wavefronts..." rather than restarting at word 0
    composeTestRule.onNodeWithTag("answer_engine_tts_pause_resume_button").performClick()
    composeTestRule.waitForIdle()

    assertTrue(com.example.util.TtsManager.isSpeaking.value)
    assertFalse(com.example.util.TtsManager.isPaused.value)
    composeTestRule.onNodeWithTag("answer_engine_tts_pause_resume_button").assertTextContains("Pause")
    val resumedSpoken = com.example.util.TtsManager.tts?.let { Shadows.shadowOf(it).lastSpokenText }.orEmpty()
    assertTrue("Expected resume to start at 'wavefronts', got '$resumedSpoken'", resumedSpoken.startsWith("wavefronts"))

    // Switch playback speeds (0.5x -> 1.5x -> 2.0x)
    composeTestRule.onNodeWithTag("answer_engine_tts_speed_0_5x").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    assertEquals(0.5f, com.example.util.AppPreferencesManager.ttsSpeechRate.value, 0.01f)
    assertEquals(0.5f, com.example.util.TtsManager.getSpeechRate(), 0.01f)

    composeTestRule.onNodeWithTag("answer_engine_tts_speed_1_5x").performClick()
    composeTestRule.waitForIdle()
    assertEquals(1.5f, com.example.util.AppPreferencesManager.ttsSpeechRate.value, 0.01f)
    assertEquals(1.5f, com.example.util.TtsManager.getSpeechRate(), 0.01f)

    composeTestRule.onNodeWithTag("answer_engine_tts_speed_2_0x").performClick()
    composeTestRule.waitForIdle()
    assertEquals(2.0f, com.example.util.AppPreferencesManager.ttsSpeechRate.value, 0.01f)

    // Adjust voice pitch via slider
    composeTestRule.onNodeWithTag("answer_engine_tts_pitch_slider")
      .performScrollTo()
      .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress) { it(1.5f) }
    composeTestRule.waitForIdle()
    assertEquals(1.5f, com.example.util.TtsManager.getSpeechPitch(), 0.05f)
    assertEquals(1.5f, com.example.util.AppPreferencesManager.ttsSpeechPitch.value, 0.05f)

    // Reset button restores 1.0x speed and 1.0x pitch
    composeTestRule.onNodeWithTag("answer_engine_tts_reset_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    assertEquals(1.0f, com.example.util.TtsManager.getSpeechRate(), 0.01f)
    assertEquals(1.0f, com.example.util.TtsManager.getSpeechPitch(), 0.01f)

    // Stop playback completely
    composeTestRule.onNodeWithTag("answer_engine_tts_stop_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    assertFalse(com.example.util.TtsManager.isSpeaking.value)
    assertFalse(com.example.util.TtsManager.isPaused.value)

    com.example.util.TtsManager.shutdown()
  }

  @Test
  fun `doubtCard expands ttsControlPanel and supports pause resume speed and pitch`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
    com.example.util.TtsManager.shutdown()
    com.example.util.TtsManager.init(app)
    composeTestRule.waitForIdle()
    com.example.util.TtsManager.onInit(android.speech.tts.TextToSpeech.SUCCESS)
    com.example.util.TtsManager.tts?.setOnUtteranceProgressListener(null)

    val doubt = DoubtItem(
      id = 77L,
      doubtSnippet = "Why is the sky blue?",
      topic = "Physics: Rayleigh Scattering",
      quickAnswer = "Shorter blue wavelengths scatter more strongly across atmospheric molecules.",
      detailedAnswer = "Rayleigh scattering scales inversely with the fourth power of wavelength.",
      notificationSummary = "Short blue wavelengths scatter more."
    )

    composeTestRule.setContent {
      MyApplicationTheme {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          DoubtCard(doubt = doubt)
        }
      }
    }
    composeTestRule.waitForIdle()

    // Toggle voice speed & pitch panel open
    composeTestRule.onNodeWithTag("tts_controls_toggle_77").performScrollTo().performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("doubt_77_tts_control_panel").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("doubt_77_tts_speed_1_5x").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    assertEquals(1.5f, com.example.util.TtsManager.getSpeechRate(), 0.01f)

    // Play -> Pause -> Stop
    composeTestRule.onNodeWithTag("doubt_77_tts_pause_resume_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    assertTrue(com.example.util.TtsManager.isSpeaking.value)

    composeTestRule.onNodeWithTag("doubt_77_tts_pause_resume_button").performClick()
    composeTestRule.waitForIdle()
    assertTrue(com.example.util.TtsManager.isPaused.value)

    composeTestRule.onNodeWithTag("doubt_77_tts_stop_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    assertFalse(com.example.util.TtsManager.isSpeaking.value)
    assertFalse(com.example.util.TtsManager.isPaused.value)

    com.example.util.TtsManager.shutdown()
  }

  @Test
  fun `historyScreen stores sessions opens full AI answers with quick detailed toggle and revisits in AnswerEngine`() = kotlinx.coroutines.runBlocking {
    val app = ApplicationProvider.getApplicationContext<Application>()
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
    com.example.util.TtsManager.shutdown()
    com.example.util.TtsManager.init(app)
    com.example.util.TtsManager.onInit(android.speech.tts.TextToSpeech.SUCCESS)
    com.example.util.TtsManager.tts?.setOnUtteranceProgressListener(null)

    val repo = ListeningStateManager.getRepository(app)
    repo.clearAll()

    val now = System.currentTimeMillis()
    val sessionId = repo.saveSession(
      com.example.data.model.ConversationSession(
        startTime = now - 90_000L,
        endTime = now,
        title = "Distributed Caching Architecture",
        category = "Computer Science",
        customTag = "Education",
        transcriptJson = com.example.data.model.ConversationSession.encodeTranscriptTurns(
          listOf(
            "Colleague: Let's pick a Redis caching pattern.",
            "Me: What is the difference between write-through and write-back caching?"
          )
        ),
        transcriptPreview = "What is the difference between write-through and write-back caching?",
        averageDoubtIntensity = 0.84f,
        peakDoubtIntensity = 0.91f,
        doubtCount = 1,
        summary = "Write-through updates cache and DB synchronously; write-back batches DB writes."
      )
    )
    val doubtId = repo.saveDoubt(
      DoubtItem(
        sessionId = sessionId,
        timestamp = now - 30_000L,
        doubtSnippet = "What is the difference between write-through and write-back caching?",
        subject = "Computer Science",
        topic = "Caching Strategies",
        importantConcepts = "Write-Through, Write-Back, Consistency",
        quickAnswer = "Write-through writes to cache and backing store together; write-back buffers writes asynchronously.",
        detailedAnswer = "Step 1: Write-through guarantees immediate consistency at higher write latency.\nStep 2: Write-back reduces latency via batching but requires dirty-flag durability.",
        notificationSummary = "Write-through is synchronous; write-back is asynchronous.",
        confidenceScore = 0.92f,
        customTag = "Education"
      )
    )

    composeTestRule.setContent {
      MyApplicationTheme {
        com.example.ui.DoubtSenseApp(initialDestination = com.example.ui.AppDestination.HISTORY)
      }
    }

    composeTestRule.waitUntil(timeoutMillis = 8_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      try {
        composeTestRule.onNodeWithTag("session_card_$sessionId").assertExists()
        true
      } catch (_: AssertionError) {
        false
      }
    }

    // Pin session from Sessions list and verify persistence
    composeTestRule.onNodeWithTag("pin_session_button_$sessionId").performClick()
    composeTestRule.waitUntil(timeoutMillis = 6_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      kotlinx.coroutines.runBlocking { repo.getSessionById(sessionId)?.isPinned == true }
    }

    // Open session detail to revisit full AI-generated answers
    composeTestRule.onNodeWithTag("sessions_lazy_column")
      .performTouchInput { swipeUp(startY = bottom * 0.8f, endY = top + 40f) }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("session_revisit_button_$sessionId").performClick()
    composeTestRule.waitUntil(timeoutMillis = 6_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      try {
        composeTestRule.onNodeWithTag("session_detail_dialog").assertIsDisplayed()
        true
      } catch (_: AssertionError) {
        false
      }
    }

    composeTestRule.onNodeWithTag("session_doubt_card_$doubtId").performScrollTo().assertExists()
    composeTestRule.onNodeWithTag("session_doubt_confidence_$doubtId").assertTextContains("92% clear")
    composeTestRule.onNodeWithTag("session_doubt_answer_text_$doubtId")
      .assertTextContains("Write-through writes to cache and backing store together", substring = true)

    // Switch to Detailed Answer inside the revisited session
    composeTestRule.onNodeWithTag("session_doubt_toggle_detailed_$doubtId").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("session_doubt_answer_text_$doubtId")
      .assertTextContains("dirty-flag durability", substring = true)

    // Expand inline TTS control panel inside session detail and test speed + playback
    composeTestRule.onNodeWithTag("session_doubt_tts_controls_toggle_$doubtId").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("session_doubt_${doubtId}_tts_control_panel").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("session_doubt_${doubtId}_tts_speed_1_5x").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    assertEquals(1.5f, com.example.util.TtsManager.getSpeechRate(), 0.01f)

    // Revisit the past AI answer directly inside the Answer Engine screen
    composeTestRule.onNodeWithTag("session_doubt_revisit_button_$doubtId").performScrollTo().performClick()
    composeTestRule.waitUntil(timeoutMillis = 6_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      try {
        composeTestRule.onNodeWithTag("answer_engine_screen").assertExists()
        true
      } catch (_: AssertionError) {
        false
      }
    }

    composeTestRule.onNodeWithTag("answer_engine_screen")
      .performScrollToNode(hasTestTag("answer_engine_result_card"))
    composeTestRule.onNodeWithTag("answer_engine_result_card").assertIsDisplayed()
    com.example.util.TtsManager.shutdown()
  }

  @Test
  @Config(sdk = [34], qualifiers = "w411dp-h915dp")
  fun `writeSessionToUri exports structured text and pdf files and HistoryScreen launches SAF save intents`(): Unit = kotlinx.coroutines.runBlocking {
    val app = ApplicationProvider.getApplicationContext<Application>()
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)

    val repo = ListeningStateManager.getRepository(app)
    repo.clearAll()

    val now = System.currentTimeMillis()
    val session = com.example.data.model.ConversationSession(
      startTime = now - 60_000L,
      endTime = now,
      title = "Quantum Tunneling Lecture",
      category = "Physics",
      customTag = "Education",
      transcriptJson = com.example.data.model.ConversationSession.encodeTranscriptTurns(
        listOf(
          "Professor: Particles can cross a potential barrier classically forbidden.",
          "Student: Why does barrier width decay the probability exponentially?"
        )
      ),
      transcriptPreview = "Why does barrier width decay the probability exponentially?",
      averageDoubtIntensity = 0.78f,
      peakDoubtIntensity = 0.89f,
      doubtCount = 1,
      summary = "Wavefunction amplitude decays exponentially inside a classically forbidden barrier."
    )
    val sessionId = repo.saveSession(session)
    val savedSession = repo.getSessionById(sessionId)!!
    val doubt = DoubtItem(
      sessionId = sessionId,
      timestamp = now - 10_000L,
      doubtSnippet = "Why does barrier width decay the probability exponentially?",
      subject = "Physics",
      topic = "Quantum Tunneling",
      quickAnswer = "Inside the barrier, the Schrodinger solution becomes a decaying real exponential.",
      detailedAnswer = "Transmission T scales roughly as exp(-2 * kappa * width), making barrier thickness critical.",
      notificationSummary = "Wavefunction decays exponentially across barriers.",
      confidenceScore = 0.91f,
      customTag = "Education"
    )
    repo.saveDoubt(doubt)

    // 1. Verify writeSessionToUri writes complete structured .txt and valid %PDF-1. .pdf files
    val outDir = java.io.File(app.cacheDir, "saf_test_out").apply {
      deleteRecursively()
      mkdirs()
    }
    val txtFile = java.io.File(outDir, "session_export.txt")
    val pdfFile = java.io.File(outDir, "session_export.pdf")

    val txtOk = com.example.util.DocumentExportHelper.writeSessionToUri(
      context = app,
      targetUri = android.net.Uri.fromFile(txtFile),
      session = savedSession,
      doubts = listOf(doubt),
      format = com.example.util.ExportDocumentFormat.STRUCTURED_TEXT
    )
    assertTrue("Expected writeSessionToUri TXT to succeed", txtOk)
    val txtText = txtFile.readText(Charsets.UTF_8)
    assertTrue(txtText.contains("Quantum Tunneling Lecture"))
    assertTrue(txtText.contains("Session Takeaway:"))
    assertTrue(txtText.contains("Why does barrier width decay the probability exponentially?"))
    assertTrue(txtText.contains("decaying real exponential"))

    val pdfOk = com.example.util.DocumentExportHelper.writeSessionToUri(
      context = app,
      targetUri = android.net.Uri.fromFile(pdfFile),
      session = savedSession,
      doubts = listOf(doubt),
      format = com.example.util.ExportDocumentFormat.PDF
    )
    assertTrue("Expected writeSessionToUri PDF to succeed", pdfOk)
    val pdfBytes = pdfFile.readBytes()
    assertTrue(pdfBytes.size > 100)
    assertTrue(String(pdfBytes.copyOfRange(0, 8), Charsets.US_ASCII).startsWith("%PDF-1."))

    // 2. Verify HistoryScreen Export menu launches SAF CreateDocument intents for .txt and .pdf
    composeTestRule.setContent {
      MyApplicationTheme {
        com.example.ui.DoubtSenseApp(initialDestination = com.example.ui.AppDestination.HISTORY)
      }
    }

    composeTestRule.waitUntil(timeoutMillis = 8_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      try {
        composeTestRule.onNodeWithTag("session_card_$sessionId").assertExists()
        true
      } catch (_: AssertionError) {
        false
      }
    }

    composeTestRule.onNodeWithTag("sessions_lazy_column")
      .performScrollToNode(hasTestTag("session_card_$sessionId"))
    composeTestRule.waitForIdle()

    val shadowApp = Shadows.shadowOf(app)
    val testActivity = (composeTestRule as? androidx.compose.ui.test.junit4.AndroidComposeTestRule<*, *>)?.activity
    shadowApp.clearNextStartedActivities()
    testActivity?.let { Shadows.shadowOf(it).clearNextStartedActivities() }

    composeTestRule.onNodeWithTag("session_card_export_button_$sessionId").assertIsDisplayed().performClick()
    composeTestRule.waitUntil(timeoutMillis = 5_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      try {
        composeTestRule.onNodeWithTag("session_save_txt_$sessionId").assertExists()
        true
      } catch (_: AssertionError) {
        false
      }
    }
    composeTestRule.onNodeWithTag("session_save_txt_$sessionId").performClick()
    composeTestRule.waitForIdle()

    val createTxtIntent = shadowApp.nextStartedActivity
      ?: testActivity?.let { Shadows.shadowOf(it).nextStartedActivityForResult?.intent }
    assertNotNull("Expected ACTION_CREATE_DOCUMENT intent for session .txt save", createTxtIntent)
    assertEquals(android.content.Intent.ACTION_CREATE_DOCUMENT, createTxtIntent!!.action)
    assertEquals("text/plain", createTxtIntent.type)
    assertTrue(
      createTxtIntent.getStringExtra(android.content.Intent.EXTRA_TITLE)?.endsWith(".txt") == true
    )

    // Open SessionDetailDialog and trigger Save as PDF File (.pdf)
    shadowApp.clearNextStartedActivities()
    testActivity?.let { Shadows.shadowOf(it).clearNextStartedActivities() }
    composeTestRule.onNodeWithTag("session_revisit_button_$sessionId").assertIsDisplayed().performClick()
    composeTestRule.waitUntil(timeoutMillis = 6_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      try {
        composeTestRule.onNodeWithTag("session_detail_dialog").assertIsDisplayed()
        true
      } catch (_: AssertionError) {
        false
      }
    }

    composeTestRule.onNodeWithTag("session_detail_export_button").assertIsDisplayed().performClick()
    composeTestRule.waitUntil(timeoutMillis = 5_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      try {
        composeTestRule.onNodeWithTag("session_detail_save_pdf").assertExists()
        true
      } catch (_: AssertionError) {
        false
      }
    }
    composeTestRule.onNodeWithTag("session_detail_save_pdf").performClick()
    composeTestRule.waitForIdle()

    val createPdfIntent = shadowApp.nextStartedActivity
      ?: testActivity?.let { Shadows.shadowOf(it).nextStartedActivityForResult?.intent }
    assertNotNull("Expected ACTION_CREATE_DOCUMENT intent for session .pdf save", createPdfIntent)
    assertEquals(android.content.Intent.ACTION_CREATE_DOCUMENT, createPdfIntent!!.action)
    assertEquals("application/pdf", createPdfIntent.type)
    assertTrue(
      createPdfIntent.getStringExtra(android.content.Intent.EXTRA_TITLE)?.endsWith(".pdf") == true
    )
  }

  @Test
  @Config(sdk = [34], qualifiers = "w411dp-h915dp")
  fun `historyScreen tagging system assigns Work Personal Study and custom labels to sessions and filters list`(): Unit = kotlinx.coroutines.runBlocking {
    val app = ApplicationProvider.getApplicationContext<Application>()
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)

    val repo = ListeningStateManager.getRepository(app)
    repo.clearAll()

    val now = System.currentTimeMillis()
    val workSessionId = repo.saveSession(
      com.example.data.model.ConversationSession(
        startTime = now - 120_000L,
        endTime = now - 60_000L,
        title = "API Rate Limiter Design",
        category = "System Design",
        customTag = "General",
        transcriptPreview = "Token bucket vs leaky bucket trade-offs",
        doubtCount = 1
      )
    )
    val personalSessionId = repo.saveSession(
      com.example.data.model.ConversationSession(
        startTime = now - 50_000L,
        endTime = now - 10_000L,
        title = "Tax Deduction Basics",
        category = "Finance",
        customTag = "Personal",
        transcriptPreview = "Standard vs itemized deduction thresholds",
        doubtCount = 1
      )
    )

    composeTestRule.setContent {
      MyApplicationTheme {
        com.example.ui.DoubtSenseApp(initialDestination = com.example.ui.AppDestination.HISTORY)
      }
    }

    composeTestRule.waitUntil(timeoutMillis = 8_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      try {
        composeTestRule.onNodeWithTag("session_card_$workSessionId").assertExists()
        composeTestRule.onNodeWithTag("session_card_$personalSessionId").assertExists()
        true
      } catch (_: AssertionError) {
        false
      }
    }

    // Default tag filter chips (Work, Personal, Study) are available in History view
    composeTestRule.onNodeWithTag("history_tag_chip_Work").performScrollTo().assertExists()
    composeTestRule.onNodeWithTag("history_tag_chip_Personal").performScrollTo().assertExists()
    composeTestRule.onNodeWithTag("history_tag_chip_Study").performScrollTo().assertExists()

    // Create a custom label ("Thesis") from History view's + New Tag dialog
    composeTestRule.onNodeWithTag("history_add_tag_button").performScrollTo().performClick()
    composeTestRule.waitUntil(timeoutMillis = 5_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      try {
        composeTestRule.onNodeWithTag("history_tag_manager_dialog").assertIsDisplayed()
        true
      } catch (_: AssertionError) {
        false
      }
    }
    composeTestRule.onNodeWithTag("history_new_tag_input").performTextInput("Thesis")
    composeTestRule.onNodeWithTag("history_confirm_add_tag_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("history_tag_manager_done_button").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("history_tag_chip_Thesis").performScrollTo().assertExists()

    // Assign 'Work', 'Study', and a new inline custom label 'Research' to the first session
    composeTestRule.onNodeWithTag("sessions_lazy_column")
      .performScrollToNode(hasTestTag("session_card_$workSessionId"))
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("session_tag_chip_$workSessionId").performClick()
    composeTestRule.waitUntil(timeoutMillis = 5_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      try {
        composeTestRule.onNodeWithTag("session_tag_picker_dialog").assertIsDisplayed()
        true
      } catch (_: AssertionError) {
        false
      }
    }
    composeTestRule.onNodeWithTag("tag_picker_chip_Work").performScrollTo().performClick()
    composeTestRule.onNodeWithTag("tag_picker_chip_Study").performScrollTo().performClick()
    composeTestRule.onNodeWithTag("custom_tag_name_input").performScrollTo().performTextInput("Research")
    composeTestRule.onNodeWithTag("confirm_add_custom_tag_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("save_session_tags_button").performClick()

    composeTestRule.waitUntil(timeoutMillis = 6_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      kotlinx.coroutines.runBlocking {
        val updated = repo.getSessionById(workSessionId)
        updated != null && updated.hasTag("Work") && updated.hasTag("Study") && updated.hasTag("Research")
      }
    }

    // Filter History sessions by 'Study' -> shows API Rate Limiter Design, hides Personal session
    composeTestRule.onNodeWithTag("history_tag_chip_Study").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("session_card_$workSessionId").assertExists()
    composeTestRule.onNodeWithTag("session_card_$personalSessionId").assertDoesNotExist()

    // Reset tag filter via 'All' chip -> restores both sessions
    composeTestRule.onNodeWithTag("history_tag_chip_all").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("session_card_$workSessionId").assertExists()
    composeTestRule.onNodeWithTag("sessions_lazy_column")
      .performScrollToNode(hasTestTag("session_card_$personalSessionId"))
    composeTestRule.onNodeWithTag("session_card_$personalSessionId").assertExists()
  }

  @Test
  @Config(sdk = [34], qualifiers = "w411dp-h915dp")
  fun `categoryDashboardScreen bar chart compares Study vs Work session frequency over time and filters logs`(): Unit = kotlinx.coroutines.runBlocking {
    val app = ApplicationProvider.getApplicationContext<Application>()
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)

    val repo = ListeningStateManager.getRepository(app)
    repo.clearAll()

    val now = System.currentTimeMillis()
    val day = 86_400_000L
    val studySession1 = repo.saveSession(
      com.example.data.model.ConversationSession(
        startTime = now - 4_000L,
        endTime = now - 1_000L,
        title = "Graph Traversal Algorithms",
        category = "Computer Science",
        customTag = "Study",
        transcriptPreview = "BFS vs DFS memory trade-offs",
        doubtCount = 1
      )
    )
    val studySession2 = repo.saveSession(
      com.example.data.model.ConversationSession(
        startTime = now - day,
        endTime = now - day + 1_000L,
        title = "Thermodynamics Entropy",
        category = "Physics",
        customTag = "Study",
        transcriptPreview = "Why does entropy never decrease in isolated systems?",
        doubtCount = 1
      )
    )
    val workSession1 = repo.saveSession(
      com.example.data.model.ConversationSession(
        startTime = now - 3_000L,
        endTime = now - 500L,
        title = "Microservice Circuit Breaker",
        category = "Architecture",
        customTag = "Work",
        transcriptPreview = "Half-open state threshold tuning",
        doubtCount = 1
      )
    )
    val oldPersonalSession = repo.saveSession(
      com.example.data.model.ConversationSession(
        startTime = now - (15L * day),
        endTime = now - (15L * day) + 1_000L,
        title = "Index Fund Allocation",
        category = "Finance",
        customTag = "Personal",
        transcriptPreview = "Rebalancing schedule",
        doubtCount = 1
      )
    )

    composeTestRule.setContent {
      MyApplicationTheme {
        com.example.ui.DoubtSenseApp(initialDestination = com.example.ui.AppDestination.CATEGORY_DASHBOARD)
      }
    }

    composeTestRule.waitUntil(timeoutMillis = 8_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      try {
        composeTestRule.onNodeWithTag("category_dashboard_list")
          .performScrollToNode(hasTestTag("category_frequency_bar_chart"))
        composeTestRule.onNodeWithTag("cat_freq_legend_Study").assertExists()
        true
      } catch (_: Throwable) {
        false
      }
    }

    // 7-day window counts 3 recent sessions (2 Study, 1 Work) and excludes the 15-day-old Personal session
    composeTestRule.onNodeWithTag("cat_freq_total_badge").assertTextContains("3", substring = true)
    composeTestRule.onNodeWithTag("cat_freq_legend_Study").assertTextContains("Study (2)")
    composeTestRule.onNodeWithTag("cat_freq_legend_Work").assertTextContains("Work (1)")
    composeTestRule.onNodeWithTag("cat_freq_bar_chart_canvas").assertIsDisplayed()
    composeTestRule.onNodeWithTag("cat_freq_selected_summary").assertIsDisplayed()

    // Switch to 4 Weeks -> includes the 15-day-old Personal session (4 sessions total)
    composeTestRule.onNodeWithTag("cat_freq_period_four_weeks").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("cat_freq_total_badge").assertTextContains("4", substring = true)
    composeTestRule.onNodeWithTag("cat_freq_legend_Personal").assertTextContains("Personal (1)")

    // Toggle Grouped -> Stacked bars and back
    composeTestRule.onNodeWithTag("cat_freq_style_toggle").performScrollTo().assertTextContains("Grouped").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("cat_freq_style_toggle").assertTextContains("Stacked")

    // Switch grouping dimension to Subject Categories -> displays Computer Science, Physics, Architecture, Finance
    composeTestRule.onNodeWithTag("cat_freq_dim_subjects").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("cat_freq_legend_Architecture").assertExists()

    // Switch back to Tags and isolate Work vs Study
    composeTestRule.onNodeWithTag("cat_freq_dim_tags").performScrollTo().performClick()
    composeTestRule.onNodeWithTag("cat_freq_period_seven_days").performScrollTo().performClick()
    composeTestRule.waitForIdle()

    // Tapping 'View ...' button opens History filtered by the selected tag
    composeTestRule.onNodeWithTag("cat_freq_open_logs_button").performScrollTo().performClick()
    composeTestRule.waitUntil(timeoutMillis = 6_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      try {
        composeTestRule.onNodeWithTag("sessions_lazy_column").assertExists()
        true
      } catch (_: AssertionError) {
        false
      }
    }
    composeTestRule.onNodeWithTag("session_card_$studySession1").assertExists()
    composeTestRule.onNodeWithTag("session_card_$studySession2").assertExists()
    composeTestRule.onNodeWithTag("session_card_$workSession1").assertDoesNotExist()
    composeTestRule.onNodeWithTag("session_card_$oldPersonalSession").assertDoesNotExist()
  }

  @Test
  @Config(sdk = [34], qualifiers = "w411dp-h915dp")
  fun `dashboardScreen highlights detected doubts in real time within chat interface with subtle visual indicator`(): Unit = kotlinx.coroutines.runBlocking {
    val app = ApplicationProvider.getApplicationContext<Application>()
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
    ListeningStateManager.clearTranscript()
    ListeningStateManager.setAutoReadAloud(false)

    val repo = ListeningStateManager.getRepository(app)
    repo.clearAll()

    composeTestRule.setContent {
      MyApplicationTheme {
        com.example.ui.DoubtSenseApp(initialDestination = com.example.ui.AppDestination.CONVERSATION)
      }
    }

    composeTestRule.waitUntil(timeoutMillis = 6_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      try {
        composeTestRule.onNodeWithTag("dashboard_lazy_column")
          .performScrollToNode(hasTestTag("live_transcript_card"))
        true
      } catch (_: Throwable) {
        false
      }
    }

    // 1. Live partial speech with uncertainty triggers the subtle real-time partial doubt indicator
    ListeningStateManager.updateLiveTranscript("I don't understand how ATP synthase works")
    composeTestRule.waitUntil(timeoutMillis = 5_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      try {
        composeTestRule.onNodeWithTag("live_partial_doubt_indicator").assertIsDisplayed()
        true
      } catch (_: AssertionError) {
        false
      }
    }

    // 2. Finalizing a neutral non-doubt statement leaves it unhighlighted (no visual doubt banner)
    ListeningStateManager.onUtteranceFinalized(
      utterance = "Hey guys, let's grab coffee at 3pm after class.",
      context = app
    )
    composeTestRule.waitUntil(timeoutMillis = 6_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      ListeningStateManager.liveChatTurns.value.isNotEmpty() && !ListeningStateManager.isAnalyzing.value
    }
    composeTestRule.onNodeWithTag("live_doubt_visual_banner").assertDoesNotExist()

    // 3. Finalizing a genuine doubt highlights that chat turn with a subtle color indicator & banner
    ListeningStateManager.onUtteranceFinalized(
      utterance = "Wait, why does warm air actually rise when heated?",
      context = app,
      isExplicitQuery = true
    )
    composeTestRule.waitUntil(timeoutMillis = 8_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      ListeningStateManager.liveDoubtAlert.value != null && !ListeningStateManager.isAnalyzing.value
    }

    val alert = ListeningStateManager.liveDoubtAlert.value!!
    composeTestRule.onNodeWithTag("dashboard_lazy_column")
      .performScrollToNode(hasTestTag("live_transcript_card"))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("live_doubt_visual_banner").assertIsDisplayed()
    composeTestRule.onNodeWithTag("chat_turn_row_${alert.turnId}").assertExists()
    composeTestRule.onNodeWithTag("chat_turn_doubt_badge_${alert.turnId}", useUnmergedTree = true).assertExists()

    // 4. Tapping Inspect on the visual banner opens the highlighted doubt details dialog
    composeTestRule.onNodeWithTag("inspect_live_doubt_banner", useUnmergedTree = true).performClick()
    composeTestRule.waitUntil(timeoutMillis = 5_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      try {
        composeTestRule.onNodeWithTag("live_doubt_inspect_dialog").assertIsDisplayed()
        true
      } catch (_: AssertionError) {
        false
      }
    }
    composeTestRule.onNodeWithTag("close_live_doubt_inspect_dialog").performClick()
    composeTestRule.waitForIdle()

    // 5. Dismissing the visual banner hides it while keeping the highlighted chat turn in place
    composeTestRule.onNodeWithTag("dismiss_live_doubt_banner", useUnmergedTree = true).performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("live_doubt_visual_banner").assertDoesNotExist()
    composeTestRule.onNodeWithTag("chat_turn_row_${alert.turnId}").assertExists()
    ListeningStateManager.clearTranscript()
  }

  @Test
  @Config(sdk = [34], qualifiers = "w411dp-h915dp")
  fun `historyAndAnalytics export doubt history and session analysis to shareable PDF and Text files`(): Unit = kotlinx.coroutines.runBlocking {
    val app = ApplicationProvider.getApplicationContext<Application>()
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
    val exportsDir = java.io.File(app.cacheDir, "exports")
    exportsDir.deleteRecursively()

    val repo = ListeningStateManager.getRepository(app)
    repo.clearAll()

    val now = System.currentTimeMillis()
    val sessionId = repo.saveSession(
      com.example.data.model.ConversationSession(
        startTime = now - 240_000L,
        endTime = now,
        title = "Cache Coherence Protocols",
        category = "Computer Architecture",
        customTag = "Work, Study",
        transcriptJson = com.example.data.model.ConversationSession.encodeTranscriptTurns(
          listOf(
            "Lead: MESI tracks Modified, Exclusive, Shared, and Invalid states.",
            "Dev: Why does MESI need an Exclusive state separate from Shared?"
          )
        ),
        transcriptPreview = "Dev: Why does MESI need an Exclusive state separate from Shared?",
        averageDoubtIntensity = 0.68f,
        peakDoubtIntensity = 0.88f,
        doubtCount = 1,
        summary = "Exclusive avoids bus invalidation traffic on subsequent writes."
      )
    )
    repo.saveDoubt(
      DoubtItem(
        sessionId = sessionId,
        timestamp = now - 60_000L,
        doubtSnippet = "Why does MESI need an Exclusive state separate from Shared?",
        subject = "Computer Architecture",
        topic = "MESI Cache Coherence",
        quickAnswer = "Exclusive means only one cache holds the clean line, so upgrading to Modified needs no bus broadcast.",
        detailedAnswer = "Tracking clean unshared lines avoids unnecessary bus invalidation transactions when a core writes to its own private data.",
        notificationSummary = "Exclusive eliminates redundant invalidations on private cache writes.",
        confidenceScore = 0.88f,
        customTag = "Work, Study"
      )
    )

    val shadowApp = Shadows.shadowOf(app)

    // 1. Export Doubt History & Session Analysis as shareable Text (.txt) from HistoryScreen
    composeTestRule.setContent {
      MyApplicationTheme {
        com.example.ui.DoubtSenseApp(initialDestination = com.example.ui.AppDestination.HISTORY)
      }
    }

    composeTestRule.waitUntil(timeoutMillis = 8_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      try {
        composeTestRule.onNodeWithTag("export_history_button").assertExists()
        true
      } catch (_: AssertionError) {
        false
      }
    }

    shadowApp.clearNextStartedActivities()
    composeTestRule.onNodeWithTag("export_history_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("history_export_txt").performClick()
    composeTestRule.waitForIdle()

    val txtChooser = shadowApp.nextStartedActivity
    assertNotNull("Expected share chooser Intent for History & Analysis TXT", txtChooser)
    assertEquals(android.content.Intent.ACTION_CHOOSER, txtChooser!!.action)
    val txtSendIntent = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
      txtChooser.getParcelableExtra(android.content.Intent.EXTRA_INTENT, android.content.Intent::class.java)
    } else {
      @Suppress("DEPRECATION")
      txtChooser.getParcelableExtra(android.content.Intent.EXTRA_INTENT)
    }
    assertNotNull(txtSendIntent)
    assertEquals("text/plain", txtSendIntent!!.type)
    assertNotNull(txtSendIntent.getParcelableExtra<android.net.Uri>(android.content.Intent.EXTRA_STREAM))

    val txtFiles = exportsDir.listFiles { _, name -> name.endsWith(".txt") } ?: emptyArray()
    assertTrue("Expected generated .txt export file", txtFiles.isNotEmpty())
    val txtContent = txtFiles.first().readText(Charsets.UTF_8)
    assertTrue(txtContent.contains("SESSION ANALYSIS OVERVIEW"))
    assertTrue(txtContent.contains("Overall Avg Doubt Intensity: 68% (Peak: 88%)"))
    assertTrue(txtContent.contains("MESI Cache Coherence"))

    // 2. Navigate to Analytics Dashboard and share Doubt History & Session Analysis as PDF (.pdf)
    shadowApp.clearNextStartedActivities()
    composeTestRule.onNodeWithTag("nav_category_dashboard").performClick()
    composeTestRule.waitUntil(timeoutMillis = 6_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      try {
        composeTestRule.onNodeWithTag("dashboard_export_report_button").assertIsDisplayed()
        true
      } catch (_: AssertionError) {
        false
      }
    }

    composeTestRule.onNodeWithTag("dashboard_export_report_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("analytics_export_pdf").performClick()
    composeTestRule.waitForIdle()

    val pdfChooser = shadowApp.nextStartedActivity
    assertNotNull("Expected share chooser Intent for Analytics History & Session Analysis PDF", pdfChooser)
    assertEquals(android.content.Intent.ACTION_CHOOSER, pdfChooser!!.action)
    val pdfSendIntent = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
      pdfChooser.getParcelableExtra(android.content.Intent.EXTRA_INTENT, android.content.Intent::class.java)
    } else {
      @Suppress("DEPRECATION")
      pdfChooser.getParcelableExtra(android.content.Intent.EXTRA_INTENT)
    }
    assertNotNull(pdfSendIntent)
    assertEquals("application/pdf", pdfSendIntent!!.type)
    assertNotNull(pdfSendIntent.getParcelableExtra<android.net.Uri>(android.content.Intent.EXTRA_STREAM))

    val pdfFiles = exportsDir.listFiles { _, name -> name.endsWith(".pdf") } ?: emptyArray()
    assertTrue("Expected generated .pdf export file", pdfFiles.isNotEmpty())
    val pdfBytes = pdfFiles.first().readBytes()
    assertTrue(pdfBytes.size > 100)
    assertTrue(String(pdfBytes.copyOfRange(0, 8), Charsets.US_ASCII).startsWith("%PDF-1."))
  }

  @Test
  @Config(sdk = [34], qualifiers = "w411dp-h915dp")
  fun `dashboardScreen chat voice handles microphone permission denial rationale and permanently denied settings intent`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    Shadows.shadowOf(app).denyPermissions(Manifest.permission.RECORD_AUDIO)
    ListeningStateManager.clearTranscript()
    ListeningStateManager.setAutoReadAloud(false)

    composeTestRule.setContent {
      MyApplicationTheme {
        com.example.ui.DoubtSenseApp(initialDestination = com.example.ui.AppDestination.CONVERSATION)
      }
    }

    composeTestRule.waitUntil(timeoutMillis = 6_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      try {
        composeTestRule.onNodeWithTag("dashboard_lazy_column")
          .performScrollToNode(hasTestTag("chat_voice_mic_button"))
        true
      } catch (_: Throwable) {
        false
      }
    }

    composeTestRule.onNodeWithTag("chat_voice_mic_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("chat_hands_free_toggle").assertIsDisplayed()

    // 1. Denied permission with rationale -> shows rationale banner & Allow Mic CTA
    composeTestRule.runOnUiThread {
      ListeningStateManager.onChatMicPermissionResult(
        granted = false,
        shouldShowRationale = true,
        context = app,
        startImmediately = false
      )
    }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("chat_mic_permission_banner").assertIsDisplayed()
    composeTestRule.onNodeWithTag("grant_chat_mic_permission_button").assertIsDisplayed()

    // 2. Permanently denied -> shows Open Settings CTA launching ACTION_APPLICATION_DETAILS_SETTINGS
    val shadowApp = Shadows.shadowOf(app)
    shadowApp.clearNextStartedActivities()
    composeTestRule.runOnUiThread {
      ListeningStateManager.onChatMicPermissionResult(
        granted = false,
        shouldShowRationale = false,
        context = app,
        startImmediately = false
      )
    }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("open_app_settings_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()

    val settingsIntent = shadowApp.nextStartedActivity
    assertNotNull("Expected App Settings intent when permission permanently denied", settingsIntent)
    assertEquals(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, settingsIntent!!.action)
    assertEquals("package:${app.packageName}", settingsIntent.dataString)

    // 3. Returning with permission granted clears banner cleanly
    Shadows.shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
    composeTestRule.runOnUiThread {
      ListeningStateManager.refreshChatMicPermissionState(app)
    }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("chat_mic_permission_banner").assertDoesNotExist()
    ListeningStateManager.clearTranscript()
  }

  @Test
  @Config(sdk = [34], qualifiers = "w411dp-h915dp")
  fun `dashboardScreen real-time voice-to-text in chat streams partial words and submits doubt hands-free`(): Unit = kotlinx.coroutines.runBlocking {
    val app = ApplicationProvider.getApplicationContext<Application>()
    Shadows.shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
    ListeningStateManager.clearTranscript()
    ListeningStateManager.setAutoReadAloud(false)

    val repo = ListeningStateManager.getRepository(app)
    repo.clearAll()

    composeTestRule.setContent {
      MyApplicationTheme {
        com.example.ui.DoubtSenseApp(initialDestination = com.example.ui.AppDestination.CONVERSATION)
      }
    }

    composeTestRule.waitUntil(timeoutMillis = 6_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      try {
        composeTestRule.onNodeWithTag("dashboard_lazy_column")
          .performScrollToNode(hasTestTag("chat_voice_mic_button"))
        true
      } catch (_: Throwable) {
        false
      }
    }

    // Start inline chat capture (sets app context) and stream real-time speech-to-text words
    composeTestRule.runOnUiThread {
      ListeningStateManager.startChatVoiceInput(app)
      ListeningStateManager.chatCaptureListener.onCaptureStarted("Live Speech-to-Text")
      ListeningStateManager.chatCaptureListener.onAudioLevelChanged(0.68f)
      ListeningStateManager.chatCaptureListener.onElapsedSecondsChanged(2)
      ListeningStateManager.chatCaptureListener.onPartialTranscript("Why does warm air rise when heated?")
    }

    composeTestRule.waitUntil(timeoutMillis = 5_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      try {
        composeTestRule.onNodeWithTag("chat_voice_recording_bar").assertIsDisplayed()
        composeTestRule.onNodeWithTag("chat_voice_live_text")
          .assertTextContains("Why does warm air rise when heated?", substring = true)
        composeTestRule.onNodeWithTag("live_partial_doubt_indicator").assertIsDisplayed()
        true
      } catch (_: AssertionError) {
        false
      }
    }

    // Composer input field mirrors live spoken words while recording
    composeTestRule.onNodeWithTag("manual_speech_input")
      .assertTextContains("Why does warm air rise when heated?", substring = true)

    // Finalizing utterance hands-free submits the question without tapping Send
    composeTestRule.runOnUiThread {
      ListeningStateManager.chatCaptureListener.onFinalTranscriptReady(
        "Wait, why does warm air actually rise when heated?"
      )
    }

    composeTestRule.waitUntil(timeoutMillis = 8_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      ListeningStateManager.chatVoiceInputState.value is com.example.service.ChatVoiceInputState.Idle &&
        ListeningStateManager.liveDoubtAlert.value != null &&
        !ListeningStateManager.isAnalyzing.value
    }

    composeTestRule.onNodeWithTag("dashboard_lazy_column")
      .performScrollToNode(hasTestTag("live_doubt_visual_banner"))
    composeTestRule.onNodeWithTag("live_doubt_visual_banner").assertIsDisplayed()
    composeTestRule.onNodeWithTag("chat_voice_recording_bar").assertDoesNotExist()
    assertTrue(
      ListeningStateManager.liveChatTurns.value.any {
        it.text.contains("warm air actually rise", ignoreCase = true)
      }
    )

    ListeningStateManager.clearTranscript()
  }

  @Test
  @Config(sdk = [34])
  fun `doubtDatabase migration 5 to 6 preserves legacy sessions and doubts with unique cloudIds`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val dbName = "test_migration_5_to_6_${System.nanoTime()}.db"
    val dbFile = app.getDatabasePath(dbName)
    dbFile.parentFile?.mkdirs()

    // Create a v5 database using SQLite directly
    val rawDb = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(dbFile, null)
    rawDb.execSQL(
      """
      CREATE TABLE IF NOT EXISTS `conversation_sessions` (
        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
        `startTime` INTEGER NOT NULL,
        `endTime` INTEGER NOT NULL,
        `title` TEXT NOT NULL,
        `category` TEXT NOT NULL,
        `transcriptJson` TEXT NOT NULL,
        `transcriptPreview` TEXT NOT NULL,
        `averageDoubtIntensity` REAL NOT NULL,
        `peakDoubtIntensity` REAL NOT NULL,
        `doubtCount` INTEGER NOT NULL,
        `summary` TEXT NOT NULL,
        `customTag` TEXT NOT NULL,
        `isPinned` INTEGER NOT NULL
      )
      """.trimIndent()
    )
    rawDb.execSQL(
      """
      CREATE TABLE IF NOT EXISTS `doubts` (
        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
        `sessionId` INTEGER NOT NULL,
        `timestamp` INTEGER NOT NULL,
        `doubtSnippet` TEXT NOT NULL,
        `topic` TEXT NOT NULL,
        `quickAnswer` TEXT NOT NULL,
        `detailedAnswer` TEXT NOT NULL,
        `notificationSummary` TEXT NOT NULL,
        `conversationalContext` TEXT NOT NULL,
        `isAmbiguous` INTEGER NOT NULL,
        `clarificationQuestion` TEXT,
        `confidenceScore` REAL NOT NULL,
        `isStarred` INTEGER NOT NULL,
        `subject` TEXT NOT NULL,
        `importantConcepts` TEXT NOT NULL,
        `doubtType` TEXT NOT NULL,
        `intent` TEXT NOT NULL,
        `suggestedOptionsJson` TEXT NOT NULL,
        `referenceMaterials` TEXT NOT NULL,
        `conversationSuggestions` TEXT NOT NULL,
        `userClarificationResponse` TEXT,
        `clarificationHistory` TEXT NOT NULL,
        `preferredStyle` TEXT NOT NULL,
        `clarificationMode` TEXT NOT NULL,
        `isResolvedWithClarification` INTEGER NOT NULL,
        `isFactChecked` INTEGER NOT NULL,
        `verificationStatus` TEXT NOT NULL,
        `verificationSourcesJson` TEXT NOT NULL,
        `customTag` TEXT NOT NULL,
        `oneSentenceSummary` TEXT NOT NULL
      )
      """.trimIndent()
    )
    rawDb.execSQL(
      """
      INSERT INTO `conversation_sessions`
      (`id`, `startTime`, `endTime`, `title`, `category`, `transcriptJson`, `transcriptPreview`, `averageDoubtIntensity`, `peakDoubtIntensity`, `doubtCount`, `summary`, `customTag`, `isPinned`)
      VALUES (1, 1760000000000, 1760000060000, 'Legacy V5 Session', 'Physics', '["Why is sky blue?"]', 'Why is sky blue?', 0.75, 0.88, 1, 'Rayleigh scattering summary', 'Study', 1)
      """.trimIndent()
    )
    rawDb.execSQL(
      """
      INSERT INTO `doubts`
      (`id`, `sessionId`, `timestamp`, `doubtSnippet`, `topic`, `quickAnswer`, `detailedAnswer`, `notificationSummary`, `conversationalContext`, `isAmbiguous`, `clarificationQuestion`, `confidenceScore`, `isStarred`, `subject`, `importantConcepts`, `doubtType`, `intent`, `suggestedOptionsJson`, `referenceMaterials`, `conversationSuggestions`, `userClarificationResponse`, `clarificationHistory`, `preferredStyle`, `clarificationMode`, `isResolvedWithClarification`, `isFactChecked`, `verificationStatus`, `verificationSourcesJson`, `customTag`, `oneSentenceSummary`)
      VALUES (1, 1, 1760000030000, 'Why is sky blue?', 'Rayleigh Scattering', 'Short waves scatter more.', 'Detailed Rayleigh explanation.', 'Blue light scatters.', 'Physics class', 0, NULL, 0.88, 1, 'Physics', 'Wavelength', 'Cause', 'Learn optics', '[]', '', '', NULL, '', 'Detailed', 'PRIVATE', 0, 0, '', '[]', 'Study', 'Short blue wavelengths scatter most.')
      """.trimIndent()
    )
    rawDb.version = 5
    rawDb.close()

    val migratedDb = androidx.room.Room.databaseBuilder(
      app,
      com.example.data.local.DoubtDatabase::class.java,
      dbName
    )
      .addMigrations(*com.example.data.local.DoubtDatabase.ALL_MIGRATIONS)
      .allowMainThreadQueries()
      .build()

    try {
      val sessions = kotlinx.coroutines.runBlocking { migratedDb.conversationSessionDao().getAllSessionsOnce() }
      val doubts = kotlinx.coroutines.runBlocking { migratedDb.doubtDao().getAllDoubtsOnce() }
      assertEquals(1, sessions.size)
      assertEquals(1, doubts.size)
      val migratedSession = sessions.first()
      val migratedDoubt = doubts.first()
      assertEquals("Legacy V5 Session", migratedSession.title)
      assertTrue(com.example.data.model.ConversationSession.isValidCloudId(migratedSession.cloudId))
      assertTrue(com.example.data.model.ConversationSession.isValidCloudId(migratedDoubt.cloudId))
      assertEquals(migratedSession.cloudId, migratedDoubt.sessionCloudId)
      assertEquals(1760000060000L, migratedSession.updatedAtMillis)
    } finally {
      migratedDb.close()
      dbFile.delete()
    }
  }

  @Test
  @Config(sdk = [34])
  fun `doubtRepository mergeRemoteSnapshot merges multi-device sessions without ID collisions or duplicates`(): Unit = kotlinx.coroutines.runBlocking {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val repo = ListeningStateManager.getRepository(app)
    repo.clearAll()

    val seedTime = System.currentTimeMillis()
    val deviceASessionId = repo.saveSession(
      com.example.data.model.ConversationSession(
        startTime = seedTime - 60_000L,
        endTime = seedTime,
        title = "Device A Local Session",
        category = "Computer Science",
        customTag = "Study",
        cloudId = "session_devA_1",
        updatedAtMillis = seedTime
      )
    )
    repo.saveDoubt(
      DoubtItem(
        sessionId = deviceASessionId,
        timestamp = seedTime - 30_000L,
        doubtSnippet = "How does B-tree balancing work?",
        topic = "B-Trees",
        quickAnswer = "Splits full nodes upward.",
        detailedAnswer = "All leaves stay at uniform depth.",
        notificationSummary = "B-Trees keep balanced height.",
        cloudId = "doubt_devA_1",
        sessionCloudId = "session_devA_1",
        updatedAtMillis = seedTime
      )
    )
    val now = System.currentTimeMillis().coerceAtLeast(seedTime)

    // Simulated snapshot from Firestore originating from Device B (notice localId=1 collides with Device A's id=1!)
    // plus a newer tag update for Device A's session
    val remoteSessions = listOf(
      com.example.data.model.ConversationSession(
        id = 1L, // Same local Room PK as Device A!
        startTime = now + 10_000L,
        endTime = now + 20_000L,
        title = "Device B Architecture Discussion",
        category = "Systems",
        customTag = "Work",
        summary = "Discussed event-driven queues.",
        cloudId = "session_devB_1",
        updatedAtMillis = now + 20_000L
      ),
      com.example.data.model.ConversationSession(
        id = 1L,
        startTime = seedTime - 60_000L,
        endTime = seedTime,
        title = "Device A Local Session",
        category = "Computer Science",
        customTag = "Work, Study",
        cloudId = "session_devA_1",
        updatedAtMillis = now + 30_000L
      )
    )
    val remoteDoubts = listOf(
      DoubtItem(
        id = 1L,
        sessionId = 0L,
        timestamp = now + 15_000L,
        doubtSnippet = "Why use dead-letter queues?",
        topic = "Message Queues",
        quickAnswer = "Isolate poison messages for retry inspection.",
        detailedAnswer = "Prevents failing messages from blocking consumer partitions.",
        notificationSummary = "DLQs isolate poison pills.",
        cloudId = "doubt_devB_1",
        sessionCloudId = "session_devB_1",
        updatedAtMillis = now + 15_000L
      )
    )

    val stats = repo.mergeRemoteSnapshot(remoteSessions, remoteDoubts)
    assertEquals(1, stats.sessionsInserted)
    assertEquals(1, stats.sessionsUpdated)
    assertEquals(1, stats.doubtsInserted)

    val allSessions = repo.getAllSessionsOnce()
    assertEquals(2, allSessions.size)
    val devA = allSessions.first { it.cloudId == "session_devA_1" }
    val devB = allSessions.first { it.cloudId == "session_devB_1" }
    assertEquals("Work, Study", devA.customTag)
    assertEquals("Device B Architecture Discussion", devB.title)

    val devBDoubts = repo.getDoubtsForSessionOnce(devB.id)
    assertEquals(1, devBDoubts.size)
    assertEquals("doubt_devB_1", devBDoubts.first().cloudId)
    assertEquals(devB.id, devBDoubts.first().sessionId)

    // Merging identical snapshot a second time is idempotent
    val secondStats = repo.mergeRemoteSnapshot(remoteSessions, remoteDoubts)
    assertEquals(0, secondStats.totalChanges)
  }

  @Test
  @Config(sdk = [34], qualifiers = "w411dp-h915dp")
  fun `cloudSyncUi renders sync controls across Dashboard, History, and Settings screens`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
    com.example.data.local.OfflineResponseCache.clearCache(app)
    kotlinx.coroutines.runBlocking { ListeningStateManager.getRepository(app).clearAll() }

    // 1. Dashboard & History Cloud Sync UI pills/cards
    composeTestRule.setContent {
      MyApplicationTheme {
        com.example.ui.DoubtSenseApp(initialDestination = com.example.ui.AppDestination.CONVERSATION)
      }
    }

    composeTestRule.waitUntil(timeoutMillis = 6_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      try {
        composeTestRule.onNodeWithTag("dashboard_cloud_sync_pill").assertIsDisplayed()
        true
      } catch (_: AssertionError) {
        false
      }
    }

    composeTestRule.onNodeWithTag("nav_history").performClick()
    composeTestRule.waitUntil(timeoutMillis = 6_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      try {
        composeTestRule.onNodeWithTag("history_cloud_sync_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("history_google_signin_button").assertIsDisplayed()
        true
      } catch (_: AssertionError) {
        false
      }
    }

    // 2. Settings Auto-Sync switch & Google Sign-In button
    composeTestRule.onNodeWithTag("nav_settings").performClick()
    composeTestRule.waitUntil(timeoutMillis = 6_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      try {
        composeTestRule.onNodeWithTag("settings_list")
          .performScrollToNode(hasTestTag("cloud_sync_card"))
        true
      } catch (_: Throwable) {
        false
      }
    }

    composeTestRule.onNodeWithTag("auto_cloud_sync_switch").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("google_signin_button").performScrollTo().assertIsDisplayed()
    assertTrue(com.example.util.AppPreferencesManager.autoCloudSyncEnabled.value)
    composeTestRule.onNodeWithTag("auto_cloud_sync_switch").performClick()
    composeTestRule.waitForIdle()
    assertFalse(com.example.util.AppPreferencesManager.autoCloudSyncEnabled.value)
  }

  @Test
  @Config(sdk = [34], qualifiers = "w411dp-h915dp")
  fun `dashboardScreen displays inline flagged doubt segments, floating summary panel, and 3 tappable clarification questions`(): Unit = kotlinx.coroutines.runBlocking {
    val app = ApplicationProvider.getApplicationContext<Application>()
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
    ListeningStateManager.clearTranscript()
    ListeningStateManager.setAutoReadAloud(false)

    val repo = ListeningStateManager.getRepository(app)
    repo.clearAll()

    composeTestRule.setContent {
      MyApplicationTheme {
        com.example.ui.DoubtSenseApp(initialDestination = com.example.ui.AppDestination.CONVERSATION)
      }
    }

    composeTestRule.waitUntil(timeoutMillis = 6_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      try {
        composeTestRule.onNodeWithTag("dashboard_lazy_column")
          .performScrollToNode(hasTestTag("live_transcript_card"))
        true
      } catch (_: Throwable) {
        false
      }
    }

    // 1. Submit a multi-clause doubt utterance; only the doubt clause should be flagged
    ListeningStateManager.onUtteranceFinalized(
      utterance = "We covered basic heat transfer earlier, wait why does warm air actually rise?",
      context = app,
      isExplicitQuery = true
    )

    composeTestRule.waitUntil(timeoutMillis = 8_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      ListeningStateManager.liveDoubtAlert.value != null &&
        ListeningStateManager.threadDoubts.value.isNotEmpty() &&
        !ListeningStateManager.isAnalyzing.value
    }

    val firstAlert = ListeningStateManager.liveDoubtAlert.value!!
    assertTrue(firstAlert.flaggedSegments.isNotEmpty())
    assertEquals(3, firstAlert.clarificationQuestions.size)

    composeTestRule.onNodeWithTag("dashboard_lazy_column")
      .performScrollToNode(hasTestTag("live_transcript_card"))
    composeTestRule.waitForIdle()

    // Inline flagged segment badge inside the chat turn
    composeTestRule.onNodeWithTag("chat_turn_flagged_segments_${firstAlert.turnId}", useUnmergedTree = true)
      .assertExists()
    composeTestRule.onNodeWithTag("chat_turn_flagged_segment_text_${firstAlert.turnId}", useUnmergedTree = true)
      .assertExists()
      .assertTextContains("warm air", substring = true, ignoreCase = true)

    // 2. Floating summary pill appears on compact phone viewport and opens the floating thread doubts summary panel
    composeTestRule.onNodeWithTag("thread_doubts_floating_pill").assertIsDisplayed().performClick()
    composeTestRule.waitUntil(timeoutMillis = 5_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      try {
        composeTestRule.onNodeWithTag("thread_doubts_floating_panel").assertIsDisplayed()
        true
      } catch (_: AssertionError) {
        false
      }
    }
    composeTestRule.onNodeWithTag("thread_doubt_item_${firstAlert.doubtId}").assertIsDisplayed()
    composeTestRule.onNodeWithTag("thread_doubt_segment_${firstAlert.doubtId}").assertIsDisplayed()
    composeTestRule.onNodeWithTag("close_thread_doubts_panel").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("thread_doubts_floating_panel").assertDoesNotExist()

    // 3. Three AI-suggested clarification questions appear in chat; tapping one asks it immediately in the thread
    composeTestRule.onNodeWithTag("dashboard_lazy_column")
      .performScrollToNode(hasTestTag("clarification_questions_panel"))
    composeTestRule.onNodeWithTag("clarification_question_chip_0").assertExists()
    composeTestRule.onNodeWithTag("clarification_question_chip_1").assertExists()
    composeTestRule.onNodeWithTag("clarification_question_chip_2").assertExists()

    val tappedQuestion = firstAlert.clarificationQuestions.first()
    composeTestRule.onNodeWithTag("clarification_question_chip_0").performScrollTo().performClick()

    composeTestRule.waitUntil(timeoutMillis = 8_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      ListeningStateManager.liveChatTurns.value.size >= 2 &&
        ListeningStateManager.threadDoubts.value.size >= 2 &&
        !ListeningStateManager.isAnalyzing.value
    }

    assertTrue(
      ListeningStateManager.liveChatTurns.value.any { it.text == tappedQuestion }
    )
    assertEquals(2, ListeningStateManager.threadDoubts.value.size)
    ListeningStateManager.clearTranscript()
  }

  @Test
  @Config(sdk = [34], qualifiers = "w840dp-h900dp")
  fun `dashboardScreen docks thread doubts side panel on wide tablet layout`(): Unit = kotlinx.coroutines.runBlocking {
    val app = ApplicationProvider.getApplicationContext<Application>()
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
    ListeningStateManager.clearTranscript()
    ListeningStateManager.setAutoReadAloud(false)

    val repo = ListeningStateManager.getRepository(app)
    repo.clearAll()

    composeTestRule.setContent {
      MyApplicationTheme {
        com.example.ui.screens.DashboardScreen(onNavigateToHistory = {})
      }
    }

    ListeningStateManager.onUtteranceFinalized(
      utterance = "How does ATP synthase actually create energy from the proton gradient?",
      context = app,
      isExplicitQuery = true
    )

    composeTestRule.waitUntil(timeoutMillis = 8_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      ListeningStateManager.threadDoubts.value.isNotEmpty() && !ListeningStateManager.isAnalyzing.value
    }

    val entry = ListeningStateManager.threadDoubts.value.first()
    composeTestRule.waitUntil(timeoutMillis = 5_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      try {
        composeTestRule.onNodeWithTag("thread_doubts_side_panel").assertIsDisplayed()
        true
      } catch (_: AssertionError) {
        false
      }
    }
    composeTestRule.onNodeWithTag("thread_doubt_item_${entry.doubt.id}").assertIsDisplayed()
    composeTestRule.onNodeWithTag("thread_doubts_floating_pill").assertDoesNotExist()
    ListeningStateManager.clearTranscript()
  }

  @Test
  @Config(sdk = [34], qualifiers = "w411dp-h915dp")
  fun `dashboardScreen shareExport button generates copyable conversation summary with user statements and AI doubts`(): Unit = kotlinx.coroutines.runBlocking {
    val app = ApplicationProvider.getApplicationContext<Application>()
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
    ListeningStateManager.clearTranscript()
    ListeningStateManager.setAutoReadAloud(false)

    val repo = ListeningStateManager.getRepository(app)
    repo.clearAll()

    composeTestRule.setContent {
      MyApplicationTheme {
        com.example.ui.DoubtSenseApp(initialDestination = com.example.ui.AppDestination.CONVERSATION)
      }
    }

    ListeningStateManager.onUtteranceFinalized(
      utterance = "Today we are reviewing cellular respiration in class.",
      context = app
    )
    ListeningStateManager.onUtteranceFinalized(
      utterance = "Wait, how does ATP synthase actually create energy from the proton gradient?",
      context = app,
      isExplicitQuery = true
    )

    composeTestRule.waitUntil(timeoutMillis = 8_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      ListeningStateManager.threadDoubts.value.isNotEmpty() && !ListeningStateManager.isAnalyzing.value
    }

    composeTestRule.onNodeWithTag("dashboard_lazy_column")
      .performScrollToNode(hasTestTag("export_session_button"))
    composeTestRule.onNodeWithTag("export_session_button")
      .assertTextContains("Share/Export")
      .performClick()

    composeTestRule.waitUntil(timeoutMillis = 5_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      try {
        composeTestRule.onNodeWithTag("conversation_summary_export_dialog").assertIsDisplayed()
        true
      } catch (_: AssertionError) {
        false
      }
    }

    val previewNode = composeTestRule.onNodeWithTag("conversation_summary_preview_text")
    previewNode.assertExists()
    previewNode.assertTextContains("Today we are reviewing cellular respiration in class.", substring = true)
    previewNode.assertTextContains("AI-IDENTIFIED DOUBTS:", substring = true)
    previewNode.assertTextContains("ATP Synthase", substring = true, ignoreCase = true)

    // Switch to Markdown format and verify headers update
    composeTestRule.onNodeWithTag("summary_style_markdown_chip").performClick()
    composeTestRule.waitForIdle()
    previewNode.assertTextContains("## User Statements", substring = true)
    previewNode.assertTextContains("## AI-Identified Doubts", substring = true)

    // Copy Summary writes formatted text to system clipboard
    val clipboard = app.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
    composeTestRule.onNodeWithTag("copy_conversation_summary_button").performClick()
    composeTestRule.waitForIdle()
    val clipText = clipboard.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
    assertTrue(clipText.contains("Today we are reviewing cellular respiration in class."))
    assertTrue(clipText.contains("## AI-Identified Doubts"))
    composeTestRule.onNodeWithTag("copy_conversation_summary_button").assertTextContains("Copied!")

    // Share Text launches Android ACTION_CHOOSER for text/plain
    val shadowApp = Shadows.shadowOf(app)
    shadowApp.clearNextStartedActivities()
    composeTestRule.onNodeWithTag("share_conversation_summary_button").performClick()
    composeTestRule.waitForIdle()

    val chooser = shadowApp.nextStartedActivity
    assertNotNull("Expected share chooser Intent for conversation summary", chooser)
    assertEquals(android.content.Intent.ACTION_CHOOSER, chooser!!.action)
    val sendIntent = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
      chooser.getParcelableExtra(android.content.Intent.EXTRA_INTENT, android.content.Intent::class.java)
    } else {
      @Suppress("DEPRECATION")
      chooser.getParcelableExtra(android.content.Intent.EXTRA_INTENT)
    }
    assertNotNull(sendIntent)
    assertEquals("text/plain", sendIntent!!.type)
    assertTrue(
      sendIntent.getStringExtra(android.content.Intent.EXTRA_TEXT)
        .orEmpty()
        .contains("Today we are reviewing cellular respiration in class.")
    )

    composeTestRule.onNodeWithTag("close_conversation_summary_dialog").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("conversation_summary_export_dialog").assertDoesNotExist()
    ListeningStateManager.clearTranscript()
  }

  @Test
  @Config(sdk = [34], qualifiers = "w411dp-h915dp")
  fun `historyScreen search bar filters conversation list by keyword and identified doubt`(): Unit = kotlinx.coroutines.runBlocking {
    val app = ApplicationProvider.getApplicationContext<Application>()
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)

    val repo = ListeningStateManager.getRepository(app)
    repo.clearAll()

    val now = System.currentTimeMillis()
    val s1Id = repo.saveSession(
      com.example.data.model.ConversationSession(
        startTime = now - 60_000L,
        endTime = now - 30_000L,
        title = "Afternoon Review",
        category = "Science",
        transcriptPreview = "We talked about chapter four experiments",
        doubtCount = 1
      )
    )
    val s2Id = repo.saveSession(
      com.example.data.model.ConversationSession(
        startTime = now - 120_000L,
        endTime = now - 90_000L,
        title = "Algorithm Prep",
        category = "Computer Science",
        transcriptPreview = "Comparing merge sort and quicksort",
        doubtCount = 1
      )
    )
    val d1Id = repo.saveDoubt(
      DoubtItem(
        sessionId = s1Id,
        doubtSnippet = "Why does warm air rise?",
        subject = "Physics",
        topic = "Thermodynamics: Buoyancy",
        importantConcepts = "Convection, Density",
        quickAnswer = "Warm air expands and rises.",
        detailedAnswer = "Thermal expansion reduces density.",
        notificationSummary = "Convection lifts warm air"
      )
    )
    repo.saveDoubt(
      DoubtItem(
        sessionId = s2Id,
        doubtSnippet = "Why can quicksort be O(n^2)?",
        subject = "Computer Science",
        topic = "Quicksort Pivots",
        importantConcepts = "Recursion",
        quickAnswer = "Unbalanced partitions degrade complexity.",
        detailedAnswer = "Skewed pivot choice causes n levels.",
        notificationSummary = "Pivot balance matters"
      )
    )

    composeTestRule.setContent {
      MyApplicationTheme {
        com.example.ui.screens.HistoryScreen()
      }
    }

    composeTestRule.waitUntil(timeoutMillis = 5_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      try {
        composeTestRule.onNodeWithTag("session_card_$s1Id").assertExists()
        composeTestRule.onNodeWithTag("session_card_$s2Id").assertExists()
        true
      } catch (_: AssertionError) {
        false
      }
    }

    // Search by identified doubt topic/concept not present in session title or transcript preview
    composeTestRule.onNodeWithTag("history_search_input").performTextInput("Buoyancy")
    composeTestRule.waitForIdle()

    composeTestRule.waitUntil(timeoutMillis = 5_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      try {
        composeTestRule.onNodeWithTag("session_card_$s1Id").assertExists()
        composeTestRule.onNodeWithTag("session_card_$s2Id").assertDoesNotExist()
        true
      } catch (_: AssertionError) {
        false
      }
    }
    composeTestRule.onNodeWithTag("session_doubt_pill_${s1Id}_$d1Id").assertExists()
    composeTestRule.onNodeWithTag("search_scope_doubts").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("session_card_$s1Id").assertExists()

    // Clear search and search by transcript keyword
    composeTestRule.onNodeWithTag("clear_search_query_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("history_search_input").performTextInput("merge sort")
    composeTestRule.waitForIdle()

    composeTestRule.waitUntil(timeoutMillis = 5_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      try {
        composeTestRule.onNodeWithTag("session_card_$s2Id").assertExists()
        composeTestRule.onNodeWithTag("session_card_$s1Id").assertDoesNotExist()
        true
      } catch (_: AssertionError) {
        false
      }
    }
  }

  @Test
  @Config(sdk = [34], qualifiers = "w411dp-h915dp")
  fun `custom app nickname wakes app and launches DoubtSense on spoken phrase`(): Unit = kotlinx.coroutines.runBlocking {
    val app = ApplicationProvider.getApplicationContext<Application>()
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
    ListeningStateManager.clearTranscript()
    ListeningStateManager.dismissWakeActivationBanner()
    ListeningStateManager.resetWakeCooldownForTesting()
    ListeningStateManager.setAutoReadAloud(false)

    // 1. Configure custom nickname in SettingsScreen
    composeTestRule.setContent {
      MyApplicationTheme {
        SettingsScreen()
      }
    }
    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(hasTestTag("wake_word_settings_card"))
    composeTestRule.onNodeWithTag("wake_nickname_input").performTextReplacement("Jarvis")
    composeTestRule.onNodeWithTag("save_wake_nickname_button").performClick()
    composeTestRule.waitForIdle()
    assertEquals("Jarvis", com.example.util.AppPreferencesManager.wakeNickname.value)

    // 2. Enable wake word and verify calling the nickname launches MainActivity and activates app
    com.example.util.AppPreferencesManager.setWakeWordEnabled(app, true)
    val shadowApp = Shadows.shadowOf(app)
    shadowApp.clearNextStartedActivities()

    val handled = ListeningStateManager.checkAndHandleWakeUtterance(
      utterance = "Hey Jarvis, why does warm air rise?",
      context = app,
      isPartial = false
    )
    assertTrue(handled)

    val launched = shadowApp.nextStartedActivity
    assertNotNull("Expected calling nickname to launch MainActivity", launched)
    assertEquals(com.example.MainActivity::class.java.name, launched!!.component?.className)
    assertTrue(launched.getBooleanExtra(com.example.MainActivity.EXTRA_WAKE_WORD_TRIGGERED, false))
    assertEquals("Jarvis", launched.getStringExtra(com.example.MainActivity.EXTRA_WAKE_NICKNAME))
    assertEquals("why does warm air rise?", launched.getStringExtra(com.example.MainActivity.EXTRA_WAKE_INLINE_QUERY))

    val banner = ListeningStateManager.wakeActivationBanner.value
    assertNotNull(banner)
    assertEquals("Jarvis", banner!!.nickname)
    assertEquals("why does warm air rise?", banner.inlineCommand)

    composeTestRule.waitUntil(timeoutMillis = 8_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      !ListeningStateManager.isAnalyzing.value && ListeningStateManager.threadDoubts.value.isNotEmpty()
    }
    assertTrue(
      ListeningStateManager.liveChatTurns.value.any { it.text.contains("why does warm air rise?") }
    )
    ListeningStateManager.dismissWakeActivationBanner()
    ListeningStateManager.clearTranscript()
  }

  @Test
  @Config(sdk = [34], qualifiers = "w411dp-h915dp")
  fun `dashboardScreen displays wake nickname pill and dismissible wake activation banner`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
    com.example.util.AppPreferencesManager.setWakeNickname(app, "Nova")
    com.example.util.AppPreferencesManager.setWakeWordEnabled(app, true)
    ListeningStateManager.clearTranscript()
    ListeningStateManager.handleWakeLaunchInApp(app, "", "Nova")

    var settingsTapped = false
    composeTestRule.setContent {
      MyApplicationTheme {
        com.example.ui.screens.DashboardScreen(
          onNavigateToHistory = {},
          onNavigateToSettings = { settingsTapped = true }
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("dashboard_wake_nickname_pill").assertIsDisplayed()
    composeTestRule.onNodeWithTag("wake_activation_banner").assertIsDisplayed()
    composeTestRule.onNodeWithTag("wake_banner_title").assertTextContains("Awakened by \"Nova\"", substring = true)

    composeTestRule.onNodeWithTag("dismiss_wake_banner").performClick()
    composeTestRule.waitForIdle()
    org.junit.Assert.assertNull(ListeningStateManager.wakeActivationBanner.value)

    composeTestRule.onNodeWithTag("dashboard_wake_nickname_pill").performClick()
    composeTestRule.waitForIdle()
    assertTrue(settingsTapped)
  }

  @Test
  @Config(sdk = [34], qualifiers = "w411dp-h915dp")
  fun `wakeWordStandby plays subtle start and stop sound effects without duplicates and respects toggle`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
    com.example.util.AppPreferencesManager.setWakeWordEnabled(app, true)
    com.example.util.AppPreferencesManager.setWakeSoundFeedbackEnabled(app, true)
    com.example.audio.WakeSoundEffectPlayer.clearHistoryForTesting()
    ListeningStateManager.resetWakeCooldownForTesting()
    Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.RECORD_AUDIO)

    // Ensure clean starting state
    ListeningStateManager.stopWakeWordStandby(app, playStopCue = false)
    com.example.audio.WakeSoundEffectPlayer.clearHistoryForTesting()

    // Start standby -> emits START_LISTENING once
    ListeningStateManager.startWakeWordStandby(app)
    assertTrue(ListeningStateManager.wakeStandbyActive.value)
    assertEquals(
      listOf(com.example.audio.WakeSoundCue.START_LISTENING),
      com.example.audio.WakeSoundEffectPlayer.recentSoundHistory.value
    )

    // Re-syncing standby while already active must NOT replay START_LISTENING
    ListeningStateManager.startWakeWordStandby(app)
    assertEquals(
      listOf(com.example.audio.WakeSoundCue.START_LISTENING),
      com.example.audio.WakeSoundEffectPlayer.recentSoundHistory.value
    )

    // Stop standby -> emits STOP_LISTENING once
    ListeningStateManager.stopWakeWordStandby(app)
    assertFalse(ListeningStateManager.wakeStandbyActive.value)
    assertEquals(
      listOf(
        com.example.audio.WakeSoundCue.START_LISTENING,
        com.example.audio.WakeSoundCue.STOP_LISTENING
      ),
      com.example.audio.WakeSoundEffectPlayer.recentSoundHistory.value
    )

    // When sound toggle is turned off, start/stop does not record sound cues
    com.example.util.AppPreferencesManager.setWakeSoundFeedbackEnabled(app, false)
    com.example.audio.WakeSoundEffectPlayer.clearHistoryForTesting()
    ListeningStateManager.startWakeWordStandby(app)
    ListeningStateManager.stopWakeWordStandby(app)
    assertTrue(com.example.audio.WakeSoundEffectPlayer.recentSoundHistory.value.isEmpty())

    com.example.util.AppPreferencesManager.setWakeSoundFeedbackEnabled(app, true)
  }

  @Test
  @Config(sdk = [34], qualifiers = "w411dp-h915dp")
  fun `settingsScreen wake sound switch and test wake button emit sound cues and multi-hypothesis wakes app`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
    com.example.util.AppPreferencesManager.setWakeSoundFeedbackEnabled(app, true)
    com.example.audio.WakeSoundEffectPlayer.clearHistoryForTesting()
    ListeningStateManager.resetWakeCooldownForTesting()
    ListeningStateManager.clearTranscript()
    ListeningStateManager.dismissWakeActivationBanner()
    ListeningStateManager.setAutoReadAloud(false)

    composeTestRule.setContent {
      MyApplicationTheme {
        SettingsScreen()
      }
    }

    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(hasTestTag("wake_sound_feedback_switch"))

    // Toggle sound feedback OFF then back ON
    composeTestRule.onNodeWithTag("wake_sound_feedback_switch").performClick()
    composeTestRule.waitForIdle()
    assertFalse(com.example.util.AppPreferencesManager.wakeSoundFeedbackEnabled.value)

    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(hasTestTag("wake_sound_feedback_switch"))
    composeTestRule.onNodeWithTag("wake_sound_feedback_switch").performClick()
    composeTestRule.waitForIdle()
    assertTrue(com.example.util.AppPreferencesManager.wakeSoundFeedbackEnabled.value)
    assertEquals(
      com.example.audio.WakeSoundCue.START_LISTENING,
      com.example.audio.WakeSoundEffectPlayer.lastSoundEvent.value?.cue
    )

    // Save nickname "Atlas" and tap Test Wake Phrase
    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(hasTestTag("wake_nickname_input"))
    composeTestRule.onNodeWithTag("wake_nickname_input").performTextReplacement("Atlas")
    composeTestRule.onNodeWithTag("save_wake_nickname_button").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(hasTestTag("test_wake_phrase_button"))
    composeTestRule.onNodeWithTag("test_wake_phrase_button").performClick()
    composeTestRule.waitForIdle()

    assertEquals(
      com.example.audio.WakeSoundCue.WAKE_ACTIVATED,
      com.example.audio.WakeSoundEffectPlayer.lastSoundEvent.value?.cue
    )
    assertEquals("Atlas", ListeningStateManager.wakeActivationBanner.value?.nickname)

    // Verify multi-hypothesis candidate wake matching triggers when primary STT hypothesis missed
    ListeningStateManager.resetWakeCooldownForTesting()
    val shadowApp = Shadows.shadowOf(app)
    shadowApp.clearNextStartedActivities()
    val candidateHandled = ListeningStateManager.checkAndHandleWakeUtteranceCandidates(
      candidates = listOf("hey lattice", "hey atlas what is convection"),
      context = app,
      isPartial = false
    )
    assertTrue(candidateHandled)
    val launched = shadowApp.nextStartedActivity
    assertNotNull(launched)
    assertEquals("what is convection", launched!!.getStringExtra(com.example.MainActivity.EXTRA_WAKE_INLINE_QUERY))

    ListeningStateManager.dismissWakeActivationBanner()
    ListeningStateManager.clearTranscript()
  }

  @Test
  @Config(sdk = [34], qualifiers = "w411dp-h915dp")
  fun `dashboardScreen displays visual pulsing animation when actively listening for wake word`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
    com.example.util.AppPreferencesManager.setWakeNickname(app, "Nova")
    com.example.util.AppPreferencesManager.setWakeWordEnabled(app, false)
    com.example.util.AppPreferencesManager.setWakeSoundFeedbackEnabled(app, true)
    com.example.audio.WakeSoundEffectPlayer.clearHistoryForTesting()
    ListeningStateManager.stopWakeWordStandby(app, playStopCue = false)
    ListeningStateManager.dismissWakeActivationBanner()
    ListeningStateManager.clearTranscript()
    Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.RECORD_AUDIO)

    composeTestRule.setContent {
      MyApplicationTheme {
        com.example.ui.screens.DashboardScreen(
          onNavigateToHistory = {},
          onNavigateToSettings = {}
        )
      }
    }

    composeTestRule.waitForIdle()
    // Initially wake word listener is off -> pulsing animation rings and LIVE badge must not appear
    composeTestRule.onNodeWithTag("wake_listening_pulse_orb", useUnmergedTree = true).assertExists()
    composeTestRule.onNodeWithTag("wake_word_pulse_rings", useUnmergedTree = true).assertDoesNotExist()
    composeTestRule.onNodeWithTag("wake_pulse_live_badge", useUnmergedTree = true).assertDoesNotExist()
    composeTestRule.onNodeWithTag("hero_wake_pulse_canvas").assertDoesNotExist()
    composeTestRule.onNodeWithTag("hero_listening_headline").assertTextContains("Microphone Idle")

    // Tap Enable Wake on main screen -> starts wake standby + audio chime + visual pulsing animation
    composeTestRule.onNodeWithTag("dashboard_wake_toggle_button").performClick()
    composeTestRule.waitForIdle()

    assertTrue(com.example.util.AppPreferencesManager.wakeWordEnabled.value)
    assertTrue(ListeningStateManager.wakeStandbyActive.value)
    composeTestRule.onNodeWithTag("wake_word_pulse_rings", useUnmergedTree = true).assertExists()
    composeTestRule.onNodeWithTag("wake_pulse_live_badge", useUnmergedTree = true).assertIsDisplayed()
    composeTestRule.onNodeWithTag("dashboard_wake_nickname_pill")
      .assertTextContains("Listening for \"Nova\"", substring = true)
    composeTestRule.onNodeWithTag("hero_listening_headline")
      .assertTextContains("Listening for \"Nova\"...", substring = true)
    composeTestRule.onNodeWithTag("hero_wake_pulse_canvas").assertExists()
    composeTestRule.onNodeWithTag("waveform_visualizer_status")
      .assertTextContains("WAKE LISTENING", substring = true)
    assertEquals(
      com.example.audio.WakeSoundCue.START_LISTENING,
      com.example.audio.WakeSoundEffectPlayer.lastSoundEvent.value?.cue
    )

    // Tap Wake On to turn off -> pulsing rings and LIVE badge disappear cleanly + stop chime plays
    composeTestRule.onNodeWithTag("dashboard_wake_toggle_button").performClick()
    composeTestRule.waitForIdle()

    assertFalse(com.example.util.AppPreferencesManager.wakeWordEnabled.value)
    assertFalse(ListeningStateManager.wakeStandbyActive.value)
    composeTestRule.onNodeWithTag("wake_word_pulse_rings", useUnmergedTree = true).assertDoesNotExist()
    composeTestRule.onNodeWithTag("wake_pulse_live_badge", useUnmergedTree = true).assertDoesNotExist()
    composeTestRule.onNodeWithTag("hero_wake_pulse_canvas").assertDoesNotExist()
    composeTestRule.onNodeWithTag("hero_listening_headline").assertTextContains("Microphone Idle")
    assertEquals(
      com.example.audio.WakeSoundCue.STOP_LISTENING,
      com.example.audio.WakeSoundEffectPlayer.lastSoundEvent.value?.cue
    )
  }

  @Test
  @Config(sdk = [34], qualifiers = "w411dp-h915dp")
  fun `answerEngineScreen lockScreen continuous mic switch activates Answers listening and submits spoken doubt`(): Unit = kotlinx.coroutines.runBlocking {
    val app = ApplicationProvider.getApplicationContext<Application>()
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
    ListeningStateManager.clearTranscript()
    ListeningStateManager.stopAnswerSectionListening(app, playStopCue = false)
    ListeningStateManager.stopWakeWordStandby(app, playStopCue = false)
    ListeningStateManager.setAutoReadAloud(false)
    Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.RECORD_AUDIO)

    val viewModel = com.example.ui.viewmodel.AnswerEngineViewModel(app)
    composeTestRule.setContent {
      MyApplicationTheme {
        com.example.ui.screens.AnswerEngineScreen(viewModel = viewModel)
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("answer_engine_screen")
      .performScrollToNode(hasTestTag("answer_lockscreen_mic_card"))
    composeTestRule.onNodeWithTag("answer_lockscreen_mic_card").assertIsDisplayed()
    composeTestRule.onNodeWithTag("answer_section_choice_row").assertIsDisplayed()

    // Toggle continuous lock-screen Answer mic ON
    composeTestRule.onNodeWithTag("answer_continuous_mic_switch").performClick()
    composeTestRule.waitForIdle()

    assertTrue(ListeningStateManager.answerMicActive.value)
    assertEquals(com.example.util.VoiceTargetSection.ANSWERS, ListeningStateManager.activeMicSection.value)
    assertEquals(com.example.util.VoiceTargetSection.ANSWERS, com.example.util.AppPreferencesManager.preferredVoiceSection.value)
    composeTestRule.onNodeWithTag("answer_lockscreen_active_badge").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("answer_engine_lockscreen_visualizer").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("answer_engine_pulse_rings").assertDoesNotExist()

    // Simulate spoken question arriving while Answer lock-screen mic is active
    composeTestRule.runOnUiThread {
      ListeningStateManager.onAnswerSectionUtteranceFinalized("Why does warm air rise?", app)
    }

    composeTestRule.waitUntil(timeoutMillis = 8_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      viewModel.uiState.value is com.example.ui.viewmodel.AnswerEngineUiState.Success
    }
    val success = viewModel.uiState.value as com.example.ui.viewmodel.AnswerEngineUiState.Success
    assertTrue(success.result.query.contains("warm air", ignoreCase = true))

    // Toggle continuous Answer mic OFF
    composeTestRule.onNodeWithTag("answer_engine_screen")
      .performScrollToNode(hasTestTag("answer_continuous_mic_switch"))
    composeTestRule.onNodeWithTag("answer_continuous_mic_switch").performClick()
    composeTestRule.waitForIdle()
    assertFalse(ListeningStateManager.answerMicActive.value)

    // Switch preferred voice section to Live Sense via chip
    composeTestRule.onNodeWithTag("answer_target_live_sense_chip").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    assertEquals(com.example.util.VoiceTargetSection.LIVE_SENSE, com.example.util.AppPreferencesManager.preferredVoiceSection.value)
    ListeningStateManager.clearTranscript()
  }

  @Test
  @Config(sdk = [34], qualifiers = "w411dp-h915dp")
  fun `locked screen nickname call opens Answers with query and Settings controls lock screen and section choice`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
    com.example.util.AppPreferencesManager.setWakeNickname(app, "Nova")
    com.example.util.AppPreferencesManager.setWakeWordEnabled(app, true)
    com.example.util.AppPreferencesManager.setLockScreenAccessEnabled(app, true)
    ListeningStateManager.clearTranscript()
    ListeningStateManager.dismissWakeActivationBanner()
    ListeningStateManager.resetWakeCooldownForTesting()
    ListeningStateManager.setAutoReadAloud(false)
    Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.RECORD_AUDIO)

    // Simulate device currently on lock screen
    val keyguardManager = app.getSystemService(Context.KEYGUARD_SERVICE) as android.app.KeyguardManager
    Shadows.shadowOf(keyguardManager).setKeyguardLocked(true)

    val shadowApp = Shadows.shadowOf(app)
    shadowApp.clearNextStartedActivities()

    // Speak nickname + section + question while phone is locked
    val handled = ListeningStateManager.checkAndHandleWakeUtterance(
      utterance = "Hey Nova, in answers what is entropy",
      context = app,
      isPartial = false
    )
    assertTrue(handled)

    val launched = shadowApp.nextStartedActivity
    assertNotNull("Expected lock-screen nickname call to launch MainActivity", launched)
    assertEquals(com.example.MainActivity::class.java.name, launched!!.component?.className)
    assertTrue(launched.getBooleanExtra(com.example.MainActivity.EXTRA_WAKE_WORD_TRIGGERED, false))
    assertTrue(launched.getBooleanExtra(com.example.MainActivity.EXTRA_WAKE_FROM_LOCKED, false))
    assertEquals("ANSWERS", launched.getStringExtra(com.example.MainActivity.EXTRA_WAKE_TARGET_SECTION))
    assertEquals("what is entropy", launched.getStringExtra(com.example.MainActivity.EXTRA_WAKE_INLINE_QUERY))

    val pendingQuery = ListeningStateManager.pendingAnswerQuery.value
    assertNotNull(pendingQuery)
    assertEquals("what is entropy", pendingQuery!!.query)
    assertTrue(pendingQuery.fromLockScreen)
    assertEquals(com.example.util.VoiceTargetSection.ANSWERS, ListeningStateManager.wakeActivationBanner.value?.targetSection)
    assertEquals(true, ListeningStateManager.wakeActivationBanner.value?.fromLockScreen)

    // Clear pending query before mounting DoubtSenseApp and verify voice command switches to Live Sense
    ListeningStateManager.consumePendingAnswerQuery(pendingQuery.id)
    composeTestRule.setContent {
      MyApplicationTheme {
        com.example.ui.DoubtSenseApp(initialDestination = com.example.ui.AppDestination.ANSWER_ENGINE)
      }
    }
    composeTestRule.waitForIdle()

    ListeningStateManager.resetWakeCooldownForTesting()
    composeTestRule.runOnUiThread {
      ListeningStateManager.checkAndHandleWakeUtterance(
        utterance = "Hey Nova, switch to live sense",
        context = app,
        isPartial = false
      )
    }
    composeTestRule.waitUntil(timeoutMillis = 5_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      try {
        composeTestRule.onNodeWithTag("dashboard_voice_section_row").assertExists()
        true
      } catch (_: AssertionError) {
        false
      }
    }
    assertEquals(com.example.util.VoiceTargetSection.LIVE_SENSE, com.example.util.AppPreferencesManager.preferredVoiceSection.value)

    // Verify SettingsScreen lock-screen toggle & section choice chips
    composeTestRule.onNodeWithTag("nav_settings").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(hasTestTag("wake_lockscreen_switch"))
    composeTestRule.onNodeWithTag("settings_wake_section_answers").performClick()
    composeTestRule.waitForIdle()
    assertEquals(com.example.util.VoiceTargetSection.ANSWERS, com.example.util.AppPreferencesManager.preferredVoiceSection.value)

    composeTestRule.onNodeWithTag("wake_lockscreen_switch").performClick()
    composeTestRule.waitForIdle()
    assertFalse(com.example.util.AppPreferencesManager.lockScreenAccessEnabled.value)

    Shadows.shadowOf(keyguardManager).setKeyguardLocked(false)
    ListeningStateManager.dismissWakeActivationBanner()
    ListeningStateManager.clearTranscript()
  }

  @Test
  @Config(sdk = [34], qualifiers = "w411dp-h915dp")
  fun `settingsScreen powerSaver wakeSensitivity and all persisted options survive reinitialization`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
    ListeningStateManager.initRepository(app)
    ListeningStateManager.setLastSpeechActivityForTesting(System.currentTimeMillis())

    val keyguardManager = app.getSystemService(Context.KEYGUARD_SERVICE) as android.app.KeyguardManager
    Shadows.shadowOf(keyguardManager).setKeyguardLocked(false)
    ListeningStateManager.refreshWakePowerPolicy(app)

    composeTestRule.setContent {
      MyApplicationTheme {
        SettingsScreen()
      }
    }
    composeTestRule.waitForIdle()

    // 1. Enable Power Saver mode and choose HIGH sensitivity -> capped to BALANCED while screen active
    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(hasTestTag("power_saver_switch"))
    composeTestRule.onNodeWithTag("power_saver_switch").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    assertTrue(com.example.util.AppPreferencesManager.powerSaverMode.value)

    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(hasTestTag("wake_sensitivity_chip_HIGH"))
    composeTestRule.onNodeWithTag("wake_sensitivity_chip_HIGH").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    assertEquals(
      com.example.util.WakeSensitivityLevel.HIGH,
      com.example.util.AppPreferencesManager.wakeSensitivity.value
    )
    assertEquals(
      com.example.util.WakeSensitivityLevel.BALANCED,
      ListeningStateManager.wakePowerPolicy.value.effectiveSensitivity
    )

    // 2. Simulate device becoming idle (keyguard locked) -> Power Saver dynamically drops to LOW_POWER
    Shadows.shadowOf(keyguardManager).setKeyguardLocked(true)
    composeTestRule.runOnUiThread {
      ListeningStateManager.refreshWakePowerPolicy(app)
    }
    composeTestRule.waitForIdle()

    val idlePolicy = ListeningStateManager.wakePowerPolicy.value
    assertEquals(com.example.util.WakeSensitivityLevel.LOW_POWER, idlePolicy.effectiveSensitivity)
    assertTrue(idlePolicy.isPowerSaverThrottled)
    assertFalse(idlePolicy.scanPartialResults)
    assertFalse(idlePolicy.holdContinuousWakeLock)
    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(hasTestTag("wake_power_policy_status"))
    composeTestRule.onNodeWithTag("wake_power_policy_status")
      .performScrollTo()
      .assertTextContains("Strict Saver", substring = true)
      .assertTextContains("Paused", substring = true)

    // Verify LOW_POWER rejects partial scans & fuzzy utterance while active
    assertFalse(
      ListeningStateManager.checkAndHandleWakeUtteranceCandidates(
        candidates = listOf("hey doubtsense"),
        context = app,
        isPartial = true
      )
    )

    // 3. Toggle Clarification Mode, Low Power Mode, Explanation Depth, Notify Summaries, and Haptic Vibration
    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(hasTestTag("clarification_mode_CONVERSATION"))
    composeTestRule.onNodeWithTag("clarification_mode_CONVERSATION").performScrollTo().performClick()

    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(hasTestTag("low_power_mode_switch"))
    composeTestRule.onNodeWithTag("low_power_mode_switch").performScrollTo().performClick()

    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(hasTestTag("explanation_depth_In-Depth"))
    composeTestRule.onNodeWithTag("explanation_depth_In-Depth").performScrollTo().performClick()

    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(hasTestTag("notify_summaries_switch"))
    composeTestRule.onNodeWithTag("notify_summaries_switch").performScrollTo().performClick()

    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(hasTestTag("vibration_feedback_switch"))
    composeTestRule.onNodeWithTag("vibration_feedback_switch").performScrollTo().performClick()
    composeTestRule.waitForIdle()

    // Re-initialize from SharedPreferences to verify durable persistence
    com.example.util.AppPreferencesManager.init(app)
    ListeningStateManager.initRepository(app)

    assertTrue(com.example.util.AppPreferencesManager.powerSaverMode.value)
    assertEquals(
      com.example.util.WakeSensitivityLevel.HIGH,
      com.example.util.AppPreferencesManager.wakeSensitivity.value
    )
    assertEquals("CONVERSATION", ListeningStateManager.clarificationMode.value)
    assertTrue(ListeningStateManager.lowPowerMode.value)
    assertEquals("In-Depth", com.example.util.AppPreferencesManager.explanationDepth.value)
    assertFalse(com.example.util.AppPreferencesManager.notifySummaries.value)
    assertFalse(com.example.util.AppPreferencesManager.vibrationFeedback.value)

    // Reset clean defaults
    Shadows.shadowOf(keyguardManager).setKeyguardLocked(false)
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
    ListeningStateManager.setLowPowerMode(false, app)
    ListeningStateManager.setClarificationMode("PRIVATE", app)
    ListeningStateManager.refreshWakePowerPolicy(app)
  }

  @Test
  @Config(sdk = [34], qualifiers = "w411dp-h915dp")
  fun `persisted options drive VibrationHelper DoubtCard depth VoiceCommand exportHistory and PowerSaver badges`(): Unit = kotlinx.coroutines.runBlocking {
    val app = ApplicationProvider.getApplicationContext<Application>()
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
    ListeningStateManager.initRepository(app)
    com.example.util.VibrationHelper.resetForTesting()

    // 1. VibrationHelper respects AppPreferencesManager.vibrationFeedback
    com.example.util.AppPreferencesManager.setVibrationFeedback(app, false)
    assertFalse(com.example.util.VibrationHelper.vibrateDoubtDetected(app))
    assertEquals(0L, com.example.util.VibrationHelper.lastVibrationTimestamp.value)

    com.example.util.AppPreferencesManager.setVibrationFeedback(app, true)
    assertTrue(com.example.util.VibrationHelper.vibrateDoubtDetected(app))
    assertTrue(com.example.util.VibrationHelper.lastVibrationTimestamp.value > 0L)

    // 2. VoiceCommand.EXPORT_HISTORY exports Room session & doubt directly even with empty AnswerEngine screen
    val repo = ListeningStateManager.getRepository(app)
    repo.clearAll()
    repo.saveSession(
      com.example.data.model.ConversationSession(
        title = "Thermodynamics Notes",
        category = "Physics",
        transcriptPreview = "Why does warm air rise?",
        transcriptJson = com.example.data.model.ConversationSession.encodeTranscriptTurns(
          listOf("Student: Why does warm air rise?")
        )
      )
    )
    repo.saveDoubt(
      DoubtItem(
        doubtSnippet = "Why does warm air rise?",
        subject = "Physics",
        topic = "Convection",
        quickAnswer = "Warm air is less dense than cool air.",
        detailedAnswer = "Thermal expansion decreases gas density, creating upward buoyancy.",
        notificationSummary = "Warm air is less dense."
      )
    )

    val exportsDir = java.io.File(app.cacheDir, "exports")
    exportsDir.deleteRecursively()
    Shadows.shadowOf(app).clearNextStartedActivities()

    ListeningStateManager.executeVoiceCommand(com.example.util.VoiceCommand.EXPORT_HISTORY, app)
    composeTestRule.waitUntil(timeoutMillis = 8_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      Shadows.shadowOf(app).peekNextStartedActivity() != null
    }
    assertNotNull(Shadows.shadowOf(app).nextStartedActivity)
    val exportedFiles = exportsDir.listFiles { _, name -> name.endsWith(".pdf") } ?: emptyArray()
    assertTrue("Expected PDF export created by voice command", exportedFiles.isNotEmpty())

    // 3. DoubtCard initializes expanded detailed breakdown when explanationDepth == "In-Depth"
    com.example.util.AppPreferencesManager.setExplanationDepth(app, "In-Depth")

    val sampleDoubt = DoubtItem(
      id = 701L,
      doubtSnippet = "Why does warm air rise?",
      subject = "Physics",
      topic = "Convection",
      quickAnswer = "Warm air is less dense.",
      detailedAnswer = "Detailed buoyancy mechanism with pressure gradients.",
      notificationSummary = "Convection"
    )
    composeTestRule.setContent {
      MyApplicationTheme {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          DoubtCard(doubt = sampleDoubt)
        }
      }
    }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Detailed buoyancy mechanism with pressure gradients.")
      .performScrollTo()
      .assertIsDisplayed()

    // Reset singletons cleanly
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
    com.example.util.VibrationHelper.resetForTesting()
    ListeningStateManager.refreshWakePowerPolicy(app)
    Unit
  }

  @Test
  @Config(sdk = [34], qualifiers = "w411dp-h915dp")
  fun `answerEngineScreen displays PowerSaver sensitivity badge when Power Saver mode is active`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
    com.example.util.AppPreferencesManager.setPowerSaverMode(app, true)
    ListeningStateManager.pendingAnswerQuery.value?.let {
      ListeningStateManager.consumePendingAnswerQuery(it.id)
    }
    ListeningStateManager.setLastSpeechActivityForTesting(System.currentTimeMillis())
    ListeningStateManager.refreshWakePowerPolicy(app)

    composeTestRule.setContent {
      MyApplicationTheme {
        com.example.ui.screens.AnswerEngineScreen()
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("answer_power_saver_badge").assertIsDisplayed()

    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
    ListeningStateManager.refreshWakePowerPolicy(app)
  }

  @Test
  fun `offlineResponseCache two tier disk persistence retains over 10 items syncs Room doubts and supports metadata and query deletion`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    com.example.data.local.OfflineResponseCache.clearCache(app)

    val now = System.currentTimeMillis()
    for (i in 1..15) {
      val id = if (i <= 2) 0L else i.toLong()
      com.example.data.local.OfflineResponseCache.cacheResult(
        app,
        com.example.ai.AnswerEngineResult(
          doubtId = id,
          query = if (i == 1) "Explain photosynthesis light reactions" else "Offline question #$i",
          subject = if (i == 1) "Biology" else "General Science",
          topic = if (i == 1) "Photosynthesis" else "Topic #$i",
          quickAnswer = if (i == 1) "Chlorophyll absorbs photons to synthesize ATP and NADPH." else "Cached quick answer #$i",
          detailedAnswer = "Detailed explanation for item #$i",
          keyConcepts = listOf("Concept $i"),
          confidence = 0.91f,
          groundingLabel = "Gemini + Google",
          isFactChecked = true,
          verificationStatus = "Verified",
          sources = emptyList(),
          timestamp = now - ((16 - i) * 1000L)
        )
      )
    }

    val quickTier = com.example.data.local.OfflineResponseCache.getCachedResults(app)
    val fullTier = com.example.data.local.OfflineResponseCache.getAllCachedHistory(app)
    assertEquals(10, quickTier.size)
    assertEquals(15, fullTier.size)
    val diskFile = java.io.File(app.filesDir, "doubtsense_offline_answers.json")
    assertTrue("Persistent offline cache JSON file should exist on disk", diskFile.exists())

    // Old item #1 evicted from 10-item quick cache is still matched semantically from the 200-item disk cache
    val semanticFromDisk = com.example.data.local.OfflineResponseCache.findBestCachedMatch(
      app,
      "chlorophyll ATP photosynthesis"
    )
    assertNotNull(semanticFromDisk)
    assertEquals("Photosynthesis", semanticFromDisk!!.topic)

    // Unrelated query should not falsely match below threshold
    val unrelated = com.example.data.local.OfflineResponseCache.findBestCachedMatch(
      app,
      "xzqwkj completely unrelated astronomy"
    )
    assertEquals(null, unrelated)

    // Hydrate from Room DoubtItem records
    val roomDoubt = DoubtItem(
      id = 900L,
      timestamp = now + 5000L,
      doubtSnippet = "What is Bernoulli principle?",
      subject = "Physics",
      topic = "Fluid Dynamics",
      quickAnswer = "Higher fluid speed corresponds to lower static pressure.",
      detailedAnswer = "Derived from conservation of energy along a streamline.",
      notificationSummary = "Fluid speed vs pressure"
    )
    com.example.data.local.OfflineResponseCache.syncFromDoubts(app, listOf(roomDoubt))
    val afterSync = com.example.data.local.OfflineResponseCache.getAllCachedHistory(app)
    assertEquals(16, afterSync.size)
    assertTrue(afterSync.any { it.doubtId == 900L && it.topic == "Fluid Dynamics" })

    // Metadata updates work both by doubtId and by query fallback when doubtId == 0L
    com.example.data.local.OfflineResponseCache.updateCachedMetadata(
      context = app,
      doubtId = 900L,
      isStarred = true,
      customTag = "Exam Prep",
      oneSentenceSummary = "Faster flow lowers pressure."
    )
    com.example.data.local.OfflineResponseCache.updateCachedMetadata(
      context = app,
      doubtId = 0L,
      isStarred = true,
      customTag = "Biology",
      query = "Explain photosynthesis light reactions"
    )
    val updated = com.example.data.local.OfflineResponseCache.getAllCachedHistory(app)
    val updatedRoom = updated.first { it.doubtId == 900L }
    assertTrue(updatedRoom.isStarred)
    assertEquals("Exam Prep", updatedRoom.customTag)
    assertEquals("Faster flow lowers pressure.", updatedRoom.oneSentenceSummary)

    val updatedZeroId = updated.first { it.query == "Explain photosynthesis light reactions" }
    assertTrue(updatedZeroId.isStarred)
    assertEquals("Biology", updatedZeroId.customTag)

    // Deletion works by doubtId and by query fallback
    com.example.data.local.OfflineResponseCache.removeCachedByDoubtId(app, 900L)
    com.example.data.local.OfflineResponseCache.removeCachedByDoubtId(app, 0L, query = "Offline question #2")
    val afterDelete = com.example.data.local.OfflineResponseCache.getAllCachedHistory(app)
    assertFalse(afterDelete.any { it.doubtId == 900L })
    assertFalse(afterDelete.any { it.query == "Offline question #2" })

    com.example.data.local.OfflineResponseCache.clearCache(app)
    assertTrue(com.example.data.local.OfflineResponseCache.getAllCachedHistory(app).isEmpty())
    assertFalse(diskFile.exists())
  }

  @Test
  @Config(sdk = [34], qualifiers = "w411dp-h915dp")
  fun `historyScreen displays offline banner and cached doubts when Room is empty and offline mode is enabled`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
    com.example.data.local.OfflineResponseCache.clearCache(app)

    val repo = ListeningStateManager.getRepository(app)
    kotlinx.coroutines.runBlocking { repo.clearAll() }

    val now = System.currentTimeMillis()
    com.example.data.local.OfflineResponseCache.cacheResult(
      app,
      com.example.ai.AnswerEngineResult(
        doubtId = 0L,
        query = "Why does ice float on water?",
        subject = "Chemistry",
        topic = "Hydrogen Bonding",
        quickAnswer = "Ice has a less dense hexagonal crystal lattice than liquid water.",
        detailedAnswer = "Hydrogen bonds hold water molecules farther apart in solid ice.",
        keyConcepts = listOf("Density", "Hydrogen Bonds"),
        confidence = 0.94f,
        groundingLabel = "Gemini + Google",
        isFactChecked = true,
        verificationStatus = "Verified",
        sources = emptyList(),
        timestamp = now
      )
    )
    com.example.data.local.OfflineResponseCache.cacheResult(
      app,
      com.example.ai.AnswerEngineResult(
        doubtId = 0L,
        query = "What is Big O notation?",
        subject = "Computer Science",
        topic = "Algorithms",
        quickAnswer = "Describes the upper bound growth rate of time or space complexity.",
        detailedAnswer = "Focuses on asymptotic behavior as input size grows large.",
        keyConcepts = listOf("Asymptotic Complexity"),
        confidence = 0.92f,
        groundingLabel = "Gemini + Google",
        isFactChecked = false,
        verificationStatus = "",
        sources = emptyList(),
        timestamp = now
      )
    )
    com.example.util.AppPreferencesManager.setOfflineMode(app, true)

    composeTestRule.setContent {
      MyApplicationTheme {
        com.example.ui.screens.HistoryScreen()
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("history_offline_status_banner").assertIsDisplayed()
    composeTestRule.onNodeWithTag("history_view_cached_answers_button").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithText("What is Big O notation?", substring = true).assertIsDisplayed()
    composeTestRule.onNodeWithTag("doubts_lazy_column")
      .performScrollToNode(androidx.compose.ui.test.hasText("Why does ice float on water?", substring = true))
    composeTestRule.onNodeWithText("Why does ice float on water?", substring = true).assertIsDisplayed()

    // Search filters cached offline doubts properly
    composeTestRule.onNodeWithTag("history_search_input").performTextReplacement("Big O")
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("What is Big O notation?", substring = true).assertIsDisplayed()
    composeTestRule.onNodeWithText("Why does ice float on water?", substring = true).assertDoesNotExist()

    com.example.data.local.OfflineResponseCache.clearCache(app)
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
  }

  @Test
  @Config(sdk = [34], qualifiers = "w411dp-h915dp")
  fun `answerEngineViewModel and Screen serve cached answers offline and expose cached history`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
    com.example.data.local.OfflineResponseCache.clearCache(app)
    ListeningStateManager.pendingAnswerQuery.value?.let {
      ListeningStateManager.consumePendingAnswerQuery(it.id)
    }

    val repo = ListeningStateManager.getRepository(app)
    kotlinx.coroutines.runBlocking { repo.clearAll() }

    com.example.data.local.OfflineResponseCache.cacheResult(
      app,
      com.example.ai.AnswerEngineResult(
        doubtId = 404L,
        query = "Explain quantum tunneling barrier",
        subject = "Physics",
        topic = "Quantum Mechanics",
        quickAnswer = "Particles pass through potential barriers via wavefunction penetration.",
        detailedAnswer = "Exponential decay inside the barrier leaves non-zero transmission amplitude.",
        keyConcepts = listOf("Wavefunction", "Barrier Penetration"),
        confidence = 0.95f,
        groundingLabel = "Verified Cache",
        isFactChecked = true,
        verificationStatus = "Verified",
        sources = emptyList()
      )
    )
    com.example.util.AppPreferencesManager.setOfflineMode(app, true)

    val viewModel = com.example.ui.viewmodel.AnswerEngineViewModel(app)
    viewModel.submitQueryToAnswerEngine("Explain quantum tunneling barrier", capturedViaVoice = false)

    composeTestRule.waitUntil(timeoutMillis = 6_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      viewModel.uiState.value is com.example.ui.viewmodel.AnswerEngineUiState.Success
    }
    val successState = viewModel.uiState.value as com.example.ui.viewmodel.AnswerEngineUiState.Success
    assertEquals("Quantum Mechanics", successState.result.topic)
    assertTrue(successState.result.groundingLabel.contains("Offline Cache"))
    // Serving a strong cache hit should not create duplicate Room rows
    kotlinx.coroutines.runBlocking {
      assertTrue(repo.getAllDoubtsOnce().isEmpty())
    }

    composeTestRule.setContent {
      MyApplicationTheme {
        com.example.ui.screens.AnswerEngineScreen(viewModel = viewModel)
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("offline_mode_badge")
      .assertIsDisplayed()
      .assertTextContains("1 cached", substring = true)

    com.example.data.local.OfflineResponseCache.clearCache(app)
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
  }

  @Test
  @Config(sdk = [34], qualifiers = "w411dp-h915dp")
  fun `saving nickname in Settings activates wake standby when permission granted and stopListening preserves it`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
    ListeningStateManager.stopWakeWordStandby(app, playStopCue = false)
    com.example.util.AppPreferencesManager.setWakeWordEnabled(app, false)
    Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.RECORD_AUDIO)

    composeTestRule.setContent {
      MyApplicationTheme {
        SettingsScreen()
      }
    }
    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(hasTestTag("wake_nickname_input"))
    composeTestRule.onNodeWithTag("wake_nickname_input").performTextReplacement("Mentor")
    composeTestRule.onNodeWithTag("save_wake_nickname_button").performClick()
    composeTestRule.waitForIdle()

    assertEquals("Mentor", com.example.util.AppPreferencesManager.wakeNickname.value)
    assertTrue(
      "Saving nickname with mic permission must enable wake word",
      com.example.util.AppPreferencesManager.wakeWordEnabled.value
    )
    assertTrue(
      "Saving nickname must start wake standby automatically",
      ListeningStateManager.wakeStandbyActive.value
    )

    // Starting full live listening and then stopping it must return to wake standby (not kill wake standby)
    ListeningStateManager.updateListeningState(com.example.service.ListeningState.LISTENING)
    ListeningStateManager.stopListening(app)
    assertEquals(com.example.service.ListeningState.IDLE, ListeningStateManager.listeningState.value)
    assertTrue(
      "stopListening must preserve enabled wake standby",
      ListeningStateManager.wakeStandbyActive.value
    )

    ListeningStateManager.stopWakeWordStandby(app, playStopCue = false)
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
  }

  @Test
  @Config(sdk = [34])
  fun geminiDoubtDetectionRepository_streamsJsonAndHandlesFailoverCorrectly(): Unit = kotlinx.coroutines.runBlocking {
    val validJson = """
      {
        "isDoubt": true,
        "subject": "Physics",
        "topic": "Convection",
        "intent": "Understand why warm air rises",
        "importantConcepts": ["Density", "Buoyancy"],
        "doubtType": "Working principle",
        "doubtSnippet": "Why does warm air rise?",
        "quickAnswer": "Warm air expands, becomes less dense than surrounding cool air, and rises via buoyancy.",
        "detailedAnswer": "Heating air increases kinetic energy and spacing between molecules.",
        "notificationSummary": "Warm air rises because heating lowers its density.",
        "isAmbiguous": false,
        "confidence": 0.94,
        "clarificationQuestions": ["How does pressure change?", "What about convection cells?", "Why cools aloft?"]
      }
    """.trimIndent()

    // 1. Primary succeeds on first call without touching fallback
    var fallbackCalls = 0
    val happyClient = object : com.example.data.repository.GeminiDoubtModelClient {
      override suspend fun streamStructuredJson(prompt: String) =
        com.example.data.repository.GeminiStreamOutput(validJson)

      override suspend fun streamStructuredFallbackJson(prompt: String): com.example.data.repository.GeminiStreamOutput {
        fallbackCalls++
        return com.example.data.repository.GeminiStreamOutput(validJson)
      }

      override suspend fun streamGrounded(prompt: String) =
        com.example.data.repository.GeminiStreamOutput(validJson)

      override suspend fun streamLiteFreeform(prompt: String): com.example.data.repository.GeminiStreamOutput {
        fallbackCalls++
        return com.example.data.repository.GeminiStreamOutput(validJson)
      }
    }
    val happyRepo = com.example.data.repository.GeminiDoubtDetectionRepository(
      modelClient = happyClient,
      primaryTimeoutMs = 2_000L,
      fallbackTimeoutMs = 2_000L
    )
    val happyResult = happyRepo.detectDoubtFromCloud(
      transcriptSegment = "Why does warm air rise?",
      isExplicitDoubtQuery = true
    )
    assertTrue(happyResult.isDoubt)
    assertEquals("Physics", happyResult.subject)
    assertEquals("Convection", happyResult.topic)
    assertEquals(0, fallbackCalls)

    // 2. Transient timeout triggers failover to lite model
    var liteUsed = false
    val timeoutFailoverClient = object : com.example.data.repository.GeminiDoubtModelClient {
      override suspend fun streamStructuredJson(prompt: String): com.example.data.repository.GeminiStreamOutput {
        kotlinx.coroutines.delay(500L)
        return com.example.data.repository.GeminiStreamOutput(validJson)
      }

      override suspend fun streamStructuredFallbackJson(prompt: String): com.example.data.repository.GeminiStreamOutput {
        liteUsed = true
        return com.example.data.repository.GeminiStreamOutput(validJson)
      }

      override suspend fun streamGrounded(prompt: String): com.example.data.repository.GeminiStreamOutput {
        kotlinx.coroutines.delay(500L)
        return com.example.data.repository.GeminiStreamOutput(validJson)
      }

      override suspend fun streamLiteFreeform(prompt: String): com.example.data.repository.GeminiStreamOutput {
        liteUsed = true
        return com.example.data.repository.GeminiStreamOutput(validJson)
      }
    }
    val timeoutRepo = com.example.data.repository.GeminiDoubtDetectionRepository(
      modelClient = timeoutFailoverClient,
      primaryTimeoutMs = 40L,
      fallbackTimeoutMs = 1_000L
    )
    val recovered = timeoutRepo.detectDoubtFromCloud(
      transcriptSegment = "Why does warm air rise?",
      isExplicitDoubtQuery = true
    )
    assertTrue(liteUsed)
    assertTrue(recovered.isDoubt)

    // 3. Non-transient failure (HTTP 403 / App Check) must NOT fall back and must throw
    var nonTransientFallbackCalled = false
    val authErrorClient = object : com.example.data.repository.GeminiDoubtModelClient {
      override suspend fun streamStructuredJson(prompt: String): com.example.data.repository.GeminiStreamOutput {
        throw SecurityException("HTTP 403 App Check token invalid")
      }

      override suspend fun streamStructuredFallbackJson(prompt: String): com.example.data.repository.GeminiStreamOutput {
        nonTransientFallbackCalled = true
        return com.example.data.repository.GeminiStreamOutput(validJson)
      }

      override suspend fun streamGrounded(prompt: String): com.example.data.repository.GeminiStreamOutput {
        throw SecurityException("HTTP 403 App Check token invalid")
      }

      override suspend fun streamLiteFreeform(prompt: String): com.example.data.repository.GeminiStreamOutput {
        nonTransientFallbackCalled = true
        return com.example.data.repository.GeminiStreamOutput(validJson)
      }
    }
    val authRepo = com.example.data.repository.GeminiDoubtDetectionRepository(
      modelClient = authErrorClient,
      primaryTimeoutMs = 1_000L,
      fallbackTimeoutMs = 1_000L
    )
    var caughtAuthError: Throwable? = null
    try {
      authRepo.detectDoubtFromCloud(
        transcriptSegment = "Why does warm air rise?",
        isExplicitDoubtQuery = true
      )
    } catch (t: Throwable) {
      caughtAuthError = t
    }
    assertNotNull(caughtAuthError)
    assertFalse("Non-transient error must not fail over to lite model", nonTransientFallbackCalled)
    assertFalse(com.example.data.repository.GeminiDoubtDetectionRepository.isTransientAiFailure(caughtAuthError!!))

    // 4. CancellationException must propagate untouched
    val cancelledClient = object : com.example.data.repository.GeminiDoubtModelClient {
      override suspend fun streamStructuredJson(prompt: String): com.example.data.repository.GeminiStreamOutput {
        throw kotlinx.coroutines.CancellationException("Caller job cancelled")
      }

      override suspend fun streamStructuredFallbackJson(prompt: String) =
        com.example.data.repository.GeminiStreamOutput(validJson)

      override suspend fun streamGrounded(prompt: String): com.example.data.repository.GeminiStreamOutput {
        throw kotlinx.coroutines.CancellationException("Caller job cancelled")
      }

      override suspend fun streamLiteFreeform(prompt: String) =
        com.example.data.repository.GeminiStreamOutput(validJson)
    }
    val cancelRepo = com.example.data.repository.GeminiDoubtDetectionRepository(modelClient = cancelledClient)
    var caughtCancel: Throwable? = null
    try {
      cancelRepo.detectDoubtFromCloud("Why does warm air rise?", isExplicitDoubtQuery = true)
    } catch (ce: kotlinx.coroutines.CancellationException) {
      caughtCancel = ce
    }
    assertNotNull("CancellationException must propagate", caughtCancel)
  }

  @Test
  @Config(sdk = [34], qualifiers = "w411dp-h915dp")
  fun `settingsScreen displays user profile card validates short nickname and updates profile nickname badge`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
    ListeningStateManager.stopWakeWordStandby(app, playStopCue = false)
    com.example.util.AppPreferencesManager.setWakeWordEnabled(app, false)
    Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.RECORD_AUDIO)

    composeTestRule.setContent {
      MyApplicationTheme {
        SettingsScreen()
      }
    }
    composeTestRule.waitForIdle()

    // 1. User Profile Card renders Guest info, active nickname badge, and sign-in button
    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(hasTestTag("user_profile_card"))
    composeTestRule.onNodeWithTag("user_profile_card").assertIsDisplayed()
    composeTestRule.onNodeWithTag("profile_nickname_badge")
      .assertTextContains("Hey DoubtSense", substring = true)
    composeTestRule.onNodeWithTag("profile_google_signin_button").assertIsDisplayed()

    // 2. Short invalid nickname ("X") triggers inline validation error without overwriting existing nickname
    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(hasTestTag("wake_nickname_input"))
    composeTestRule.onNodeWithTag("wake_nickname_input").performTextReplacement("X")
    composeTestRule.onNodeWithTag("save_wake_nickname_button").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(hasTestTag("wake_nickname_error"))
    composeTestRule.onNodeWithTag("wake_nickname_error").assertIsDisplayed()
    assertEquals("Hey DoubtSense", com.example.util.AppPreferencesManager.wakeNickname.value)

    // 3. Valid nickname clears error, persists timestamped preference, updates badge, and reports Firebase sign-in hint
    composeTestRule.onNodeWithTag("wake_nickname_input").performTextReplacement("Orion")
    composeTestRule.onNodeWithTag("save_wake_nickname_button").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("wake_nickname_error").assertDoesNotExist()
    assertEquals("Orion", com.example.util.AppPreferencesManager.wakeNickname.value)
    assertTrue(com.example.util.AppPreferencesManager.wakeNicknameUpdatedAtMillis.value > 0L)

    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(hasTestTag("user_profile_card"))
    composeTestRule.onNodeWithTag("profile_nickname_badge")
      .assertTextContains("Orion", substring = true)

    ListeningStateManager.stopWakeWordStandby(app, playStopCue = false)
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
  }

  @Test
  @Config(sdk = [34], qualifiers = "w411dp-h915dp")
  fun `realtimeDoubtHighlightScreen highlights live markers filters turns and navigates from DashboardScreen`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
    ListeningStateManager.clearTranscript()
    ListeningStateManager.stopWakeWordStandby(app, playStopCue = false)
    com.example.util.AppPreferencesManager.setWakeWordEnabled(app, false)

    // 1. Navigate from DoubtSenseApp -> DashboardScreen -> RealtimeDoubtHighlightScreen -> Back
    composeTestRule.setContent {
      MyApplicationTheme {
        com.example.ui.DoubtSenseApp(initialDestination = com.example.ui.AppDestination.CONVERSATION)
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("dashboard_lazy_column")
      .performScrollToNode(hasTestTag("open_realtime_highlighter_button"))
    composeTestRule.onNodeWithTag("open_realtime_highlighter_button").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("realtime_highlight_screen").assertIsDisplayed()
    composeTestRule.onNodeWithTag("export_session_fab").assertDoesNotExist()
    composeTestRule.onNodeWithTag("highlight_empty_state").assertIsDisplayed()

    // Tap preview sample chip to trigger live streaming marker highlighting immediately
    composeTestRule.onNodeWithTag("highlight_sample_chip_0").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("highlight_live_partial_card").assertIsDisplayed()
    composeTestRule.onNodeWithTag("highlight_live_partial_text")
      .assertTextContains("not sure", substring = true, ignoreCase = true)
    composeTestRule.onNodeWithTag("highlight_live_marker_chip_0").assertIsDisplayed()
    assertTrue(ListeningStateManager.uncertaintyIntensity.value >= 0.50f)
    composeTestRule.onNodeWithTag("highlight_uncertainty_label").assertIsDisplayed()
    val uncertaintyText = ListeningStateManager.uncertaintyLabel.value
    assertTrue(
      "Expected Uncertainty or Doubt label, got $uncertaintyText",
      uncertaintyText.contains("Uncertainty", ignoreCase = true) ||
        uncertaintyText.contains("Doubt", ignoreCase = true)
    )

    // Return back to DashboardScreen
    composeTestRule.onNodeWithTag("highlight_back_button").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("realtime_highlight_screen").assertDoesNotExist()
    composeTestRule.onNodeWithTag("export_session_fab").assertIsDisplayed()

    ListeningStateManager.clearTranscript()
  }

  @Test
  @Config(sdk = [34], qualifiers = "w411dp-h915dp")
  fun `realtimeDoubtHighlightContent filters turns by doubt markers and clear speech`() {
    val neutralTurn = com.example.service.LiveChatTurn(
      id = 101L,
      text = "Speaker: Random Forest builds multiple independent decision trees.",
      uncertaintyScore = 0.08f,
      highlightState = com.example.service.ChatTurnHighlightState.NEUTRAL
    )
    val doubtTurn = com.example.service.LiveChatTurn(
      id = 102L,
      text = "Student: I'm confused why bootstrapping leaves out one third of samples?",
      uncertaintyScore = 0.86f,
      highlightState = com.example.service.ChatTurnHighlightState.DOUBT_CONFIRMED,
      doubtId = 55L,
      doubtTopic = "Out-of-Bag Sampling",
      subject = "Machine Learning",
      flaggedSegments = listOf("why bootstrapping leaves out one third of samples?")
    )

    val uiState = com.example.ui.screens.RealtimeHighlightUiState(
      livePartialText = "I am not sure how votes combine",
      livePartialHighlight = com.example.service.ChatTurnHighlightState.UNCERTAIN_LIVE,
      uncertaintyIntensity = 0.68f,
      uncertaintyLabel = "Moderate Doubt",
      turns = listOf(neutralTurn, doubtTurn)
    )

    var inspectedDoubtId: Long? = null
    composeTestRule.setContent {
      MyApplicationTheme {
        com.example.ui.screens.RealtimeDoubtHighlightContent(
          uiState = uiState,
          draftInput = uiState.livePartialText,
          onDraftChange = {},
          onSubmitDraft = {},
          onInspectDoubt = { inspectedDoubtId = it }
        )
      }
    }
    composeTestRule.waitForIdle()

    // Both turns and live partial card are visible initially under All filter
    composeTestRule.onNodeWithTag("highlight_live_partial_card").assertIsDisplayed()
    composeTestRule.onNodeWithTag("highlight_turn_card_101").assertIsDisplayed()
    composeTestRule.onNodeWithTag("highlight_turn_card_102").assertIsDisplayed()
    composeTestRule.onNodeWithTag("highlight_turn_marker_102_0").assertIsDisplayed()

    // Filter to Doubts -> neutral turn 101 disappears, doubt turn 102 remains
    composeTestRule.onNodeWithTag("highlight_filter_doubts").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("highlight_turn_card_101").assertDoesNotExist()
    composeTestRule.onNodeWithTag("highlight_turn_card_102").assertIsDisplayed()

    // Inspect Doubt action invokes callback with turn's doubtId
    composeTestRule.onNodeWithTag("highlight_inspect_doubt_55").performScrollTo().performClick()
    assertEquals(55L, inspectedDoubtId)

    // Filter to Clear -> only neutral turn 101 remains
    composeTestRule.onNodeWithTag("highlight_filter_neutral").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("highlight_turn_card_101").assertIsDisplayed()
    composeTestRule.onNodeWithTag("highlight_turn_card_102").assertDoesNotExist()
  }

  @Test
  @Config(sdk = [34], qualifiers = "w411dp-h915dp")
  fun `answerEngineScreen startRecording button engages direct audio capture and converts WAV via STT endpoint`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
    Shadows.shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)

    var receivedWavSize = 0
    val testEngine = com.example.ai.AnswerEngine(
      localAnalysisProvider = { query, ctx, factCheck ->
        com.example.ai.OfflineKnowledgeBase.matchBuiltInKnowledge(query, ctx, factCheck)
          ?: error("Expected built-in STEM match for '$query'")
      },
      audioTranscriptionProvider = { wavBytes ->
        receivedWavSize = wavBytes.size
        "Why does warm air rise?"
      }
    )
    val viewModel = com.example.ui.viewmodel.AnswerEngineViewModel(app, testEngine)

    composeTestRule.setContent {
      MyApplicationTheme {
        com.example.ui.screens.AnswerEngineScreen(viewModel = viewModel)
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("answer_engine_screen")
      .performScrollToNode(hasTestTag("start_recording_button"))
    composeTestRule.onNodeWithTag("start_recording_button")
      .assertIsDisplayed()
      .assertTextContains("Start Recording", substring = true)

    // Tapping Start Recording requests direct audio capture mode
    composeTestRule.onNodeWithTag("start_recording_button").performClick()
    composeTestRule.waitForIdle()
    assertTrue(viewModel.preferDirectAudioCapture.value)

    // Simulate active direct WAV capture state -> button toggles to Stop Recording
    composeTestRule.runOnUiThread {
      viewModel.captureListener.onCaptureStarted("Direct Mic Audio (WAV)")
      viewModel.captureListener.onAudioLevelChanged(0.62f)
    }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("start_recording_button")
      .assertTextContains("Stop Recording", substring = true)

    // Simulate stopping capture and delivering 16kHz RIFF WAV audio bytes to STT API
    val pcmBytes = com.example.audio.AudioWavEncoder.shortsToLittleEndianBytes(
      ShortArray(320) { idx -> ((idx % 20) * 300).toShort() }
    )
    val sampleWav = com.example.audio.AudioWavEncoder.encodePcm16ToWav(pcmBytes)
    composeTestRule.runOnUiThread {
      viewModel.captureListener.onWavAudioReady(sampleWav)
    }

    composeTestRule.waitUntil(timeoutMillis = 10_000L) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      viewModel.uiState.value is com.example.ui.viewmodel.AnswerEngineUiState.Success ||
        viewModel.uiState.value is com.example.ui.viewmodel.AnswerEngineUiState.Error
    }

    assertEquals(sampleWav.size, receivedWavSize)
    assertTrue(
      "Expected Success after STT conversion, got ${viewModel.uiState.value}",
      viewModel.uiState.value is com.example.ui.viewmodel.AnswerEngineUiState.Success
    )
    composeTestRule.onNodeWithTag("answer_engine_screen")
      .performScrollToNode(hasTestTag("answer_engine_result_card"))
    composeTestRule.onNodeWithTag("answer_engine_echoed_query")
      .performScrollTo()
      .assertTextContains("Why does warm air rise?", substring = true)
  }

  @Test
  @Config(sdk = [34], qualifiers = "w411dp-h915dp")
  fun `dashboardScreen startRecording button renders and sends WAV to STT endpoint`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
    ListeningStateManager.initRepository(app)
    ListeningStateManager.clearTranscript()
    ListeningStateManager.stopWakeWordStandby(app, playStopCue = false)
    com.example.util.AppPreferencesManager.setWakeWordEnabled(app, false)
    Shadows.shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)

    var transcribedWavBytesCount = 0
    ListeningStateManager.customAudioTranscriber = { wavBytes ->
      transcribedWavBytesCount = wavBytes.size
      "How does natural selection drive adaptation?"
    }

    try {
      composeTestRule.setContent {
        MyApplicationTheme {
          com.example.ui.screens.DashboardScreen(onNavigateToHistory = {})
        }
      }
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("dashboard_lazy_column")
        .performScrollToNode(hasTestTag("dashboard_start_recording_button"))
      composeTestRule.onNodeWithTag("dashboard_start_recording_button")
        .assertIsDisplayed()
        .assertTextContains("Start Recording", substring = true)

      composeTestRule.runOnUiThread {
        ListeningStateManager.chatCaptureListener.onCaptureStarted("Direct Mic Audio (WAV)")
        ListeningStateManager.chatCaptureListener.onAudioLevelChanged(0.60f)
      }
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("chat_voice_recording_bar").assertIsDisplayed()
      composeTestRule.onNodeWithTag("dashboard_start_recording_button")
        .assertTextContains("Stop Recording", substring = true)

      val pcmBytes = com.example.audio.AudioWavEncoder.shortsToLittleEndianBytes(
        ShortArray(320) { idx -> ((idx % 25) * 240).toShort() }
      )
      val sampleWav = com.example.audio.AudioWavEncoder.encodePcm16ToWav(pcmBytes)
      composeTestRule.runOnUiThread {
        ListeningStateManager.chatCaptureListener.onWavAudioReady(sampleWav)
      }

      composeTestRule.waitUntil(timeoutMillis = 10_000L) {
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        ListeningStateManager.liveChatTurns.value.any {
          it.text.contains("natural selection", ignoreCase = true)
        }
      }

      assertEquals(sampleWav.size, transcribedWavBytesCount)
    } finally {
      ListeningStateManager.customAudioTranscriber = null
      ListeningStateManager.clearTranscript()
    }
  }

  @Test
  @Config(sdk = [34], qualifiers = "w411dp-h915dp")
  fun `realtimeDoubtHighlightScreen startRecording button sends WAV to STT and highlights converted speech`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
    ListeningStateManager.initRepository(app)
    ListeningStateManager.clearTranscript()
    ListeningStateManager.stopWakeWordStandby(app, playStopCue = false)
    com.example.util.AppPreferencesManager.setWakeWordEnabled(app, false)
    Shadows.shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)

    var transcribedWavBytesCount = 0
    ListeningStateManager.customAudioTranscriber = { wavBytes ->
      transcribedWavBytesCount = wavBytes.size
      "I'm not sure why ATP synthase needs a proton gradient?"
    }

    try {
      composeTestRule.setContent {
        MyApplicationTheme {
          com.example.ui.screens.RealtimeDoubtHighlightScreen(onBack = {})
        }
      }
      composeTestRule.waitForIdle()

      composeTestRule.onNodeWithTag("highlight_start_recording_button")
        .assertIsDisplayed()
        .assertTextContains("Start Recording", substring = true)

      // Simulate active recording banner + Stop Recording button state
      composeTestRule.runOnUiThread {
        ListeningStateManager.chatCaptureListener.onCaptureStarted("Direct Mic Audio (WAV)")
        ListeningStateManager.chatCaptureListener.onAudioLevelChanged(0.55f)
        ListeningStateManager.chatCaptureListener.onElapsedSecondsChanged(2)
      }
      composeTestRule.waitForIdle()

      composeTestRule.onNodeWithTag("highlight_recording_banner").assertIsDisplayed()
      composeTestRule.onNodeWithTag("highlight_start_recording_button")
        .assertTextContains("Stop Recording", substring = true)

      // Deliver encoded WAV bytes -> converted speech-to-text -> finalized turn with highlighted markers
      val pcmBytes = com.example.audio.AudioWavEncoder.shortsToLittleEndianBytes(
        ShortArray(320) { idx -> ((idx % 25) * 250).toShort() }
      )
      val sampleWav = com.example.audio.AudioWavEncoder.encodePcm16ToWav(pcmBytes)
      composeTestRule.runOnUiThread {
        ListeningStateManager.chatCaptureListener.onWavAudioReady(sampleWav)
      }

      composeTestRule.waitUntil(timeoutMillis = 10_000L) {
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        ListeningStateManager.liveChatTurns.value.any {
          it.text.contains("ATP synthase", ignoreCase = true)
        }
      }

      assertEquals(sampleWav.size, transcribedWavBytesCount)
      val recordedTurn = ListeningStateManager.liveChatTurns.value.first {
        it.text.contains("ATP synthase", ignoreCase = true)
      }
      composeTestRule.onNodeWithTag("highlight_turn_card_${recordedTurn.id}").assertIsDisplayed()
      composeTestRule.onNodeWithTag("highlight_turn_marker_${recordedTurn.id}_0").assertIsDisplayed()
    } finally {
      ListeningStateManager.customAudioTranscriber = null
      ListeningStateManager.clearTranscript()
    }
  }

  @Test
  @Config(sdk = [34], qualifiers = "w411dp-h915dp")
  fun `lockedScreen technical doubt sends prompt notification asking to display or read aloud and executes both actions`(): Unit = kotlinx.coroutines.runBlocking {
    val app = ApplicationProvider.getApplicationContext<Application>()
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
    com.example.util.AppPreferencesManager.setNotifySummaries(app, true)
    com.example.util.AppPreferencesManager.setLockScreenAccessEnabled(app, true)
    ListeningStateManager.initRepository(app)
    val repo = ListeningStateManager.getRepository(app)
    repo.clearAll()
    ListeningStateManager.clearTranscript()
    ListeningStateManager.setAutoReadAloud(true)
    com.example.util.TtsManager.stop()

    // Simulate screen off / device locked
    val keyguardManager = app.getSystemService(Context.KEYGUARD_SERVICE) as android.app.KeyguardManager
    Shadows.shadowOf(keyguardManager).setKeyguardLocked(true)
    val powerManager = app.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
    Shadows.shadowOf(powerManager).setIsInteractive(false)

    val notificationManager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    val shadowNm = Shadows.shadowOf(notificationManager)
    notificationManager.cancelAll()

    try {
      // Passive ambient capture of a technical physics doubt while screen is off/locked
      ListeningStateManager.onUtteranceFinalized(
        utterance = "Why does warm air rise?",
        context = app,
        isExplicitQuery = false
      )

      composeTestRule.waitUntil(timeoutMillis = 10_000L) {
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        ListeningStateManager.latestDetectedDoubt.value != null && !ListeningStateManager.isAnalyzing.value
      }

      val doubt = ListeningStateManager.latestDetectedDoubt.value!!
      val notifId = NotificationHelper.doubtNotificationId(doubt.id)
      val postedNotification = shadowNm.getNotification(notifId)
      assertNotNull("Expected locked-screen prompt notification to be posted", postedNotification)
      assertEquals(android.app.Notification.VISIBILITY_PUBLIC, postedNotification!!.visibility)

      val extras = postedNotification.extras
      val title = extras.getCharSequence(android.app.Notification.EXTRA_TITLE)?.toString().orEmpty()
      val bigText = extras.getCharSequence(android.app.Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
      assertTrue("Title should announce doubt sensed: $title", title.contains("Doubt Sensed", ignoreCase = true))
      assertTrue(
        "Notification should ask whether to display answer when locked or read aloud: $bigText",
        bigText.contains("locked", ignoreCase = true) && bigText.contains("read the answer aloud", ignoreCase = true)
      )

      // Should NOT auto-speak unsolicited while locked before user chooses
      assertFalse("Must ask user before speaking aloud when locked", com.example.util.TtsManager.isSpeaking.value)

      val actions = postedNotification.actions
      assertNotNull(actions)
      assertEquals(2, actions.size)
      assertEquals("Display Answer", actions[0].title.toString())
      assertEquals("Read Aloud", actions[1].title.toString())

      // Action 0 ("Display Answer") PendingIntent targets MainActivity with EXTRA_DISPLAY_LOCKED_ANSWER
      val displayShadowPi = Shadows.shadowOf(actions[0].actionIntent)
      val displayIntent = displayShadowPi.savedIntent
      assertEquals(com.example.MainActivity::class.java.name, displayIntent.component?.className)
      assertTrue(displayIntent.getBooleanExtra(com.example.MainActivity.EXTRA_DISPLAY_LOCKED_ANSWER, false))
      assertTrue(displayIntent.getBooleanExtra(com.example.MainActivity.EXTRA_WAKE_FROM_LOCKED, false))
      assertEquals(doubt.id, displayIntent.getLongExtra(NotificationHelper.EXTRA_DOUBT_ID, -1L))

      // Action 1 ("Read Aloud") triggers LockScreenDoubtActionReceiver -> cancels notification & starts TTS
      val readShadowPi = Shadows.shadowOf(actions[1].actionIntent)
      val readIntent = readShadowPi.savedIntent
      assertEquals(com.example.receiver.LockScreenDoubtActionReceiver.ACTION_READ_DOUBT_ALOUD, readIntent.action)
      com.example.receiver.LockScreenDoubtActionReceiver().onReceive(app, readIntent)

      composeTestRule.waitUntil(timeoutMillis = 6_000L) {
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        com.example.util.TtsManager.isSpeaking.value &&
          com.example.util.TtsManager.currentlySpeakingDoubtId.value == doubt.id
      }
      assertEquals(null, shadowNm.getNotification(notifId))
      com.example.util.TtsManager.stop()

      // Verify Display Answer action renders Lock-Screen Answer Dialog over UI
      composeTestRule.setContent {
        MyApplicationTheme {
          com.example.ui.DoubtSenseApp(
            displayLockedAnswerDoubtId = doubt.id,
            displayLockedAnswerTrigger = 1
          )
        }
      }
      composeTestRule.waitUntil(timeoutMillis = 6_000L) {
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        try {
          composeTestRule.onNodeWithTag("locked_screen_answer_dialog").assertIsDisplayed()
          true
        } catch (_: AssertionError) {
          false
        }
      }
      composeTestRule.onNodeWithTag("locked_answer_read_aloud_button").assertIsDisplayed()
      composeTestRule.onNodeWithTag("locked_answer_close_button").assertIsDisplayed().performClick()
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("locked_screen_answer_dialog").assertDoesNotExist()
    } finally {
      com.example.util.TtsManager.stop()
      Shadows.shadowOf(keyguardManager).setKeyguardLocked(false)
      Shadows.shadowOf(powerManager).setIsInteractive(true)
      notificationManager.cancelAll()
      ListeningStateManager.clearTranscript()
    }
  }

  @Test
  @Config(sdk = [34], qualifiers = "w411dp-h915dp")
  fun `lockedScreen passive listening ignores private conversation doubts and sends no notification`(): Unit = kotlinx.coroutines.runBlocking {
    val app = ApplicationProvider.getApplicationContext<Application>()
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
    ListeningStateManager.initRepository(app)
    val repo = ListeningStateManager.getRepository(app)
    repo.clearAll()
    ListeningStateManager.clearTranscript()

    val keyguardManager = app.getSystemService(Context.KEYGUARD_SERVICE) as android.app.KeyguardManager
    Shadows.shadowOf(keyguardManager).setKeyguardLocked(true)
    val notificationManager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    val shadowNm = Shadows.shadowOf(notificationManager)
    notificationManager.cancelAll()

    try {
      ListeningStateManager.onUtteranceFinalized(
        utterance = "Why didn't Sarah reply to my text or pick up my car keys?",
        context = app,
        isExplicitQuery = false
      )
      composeTestRule.waitUntil(timeoutMillis = 6_000L) {
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        !ListeningStateManager.isAnalyzing.value &&
          ListeningStateManager.liveChatTurns.value.isNotEmpty()
      }

      assertEquals(null, ListeningStateManager.latestDetectedDoubt.value)
      assertTrue(repo.getAllDoubtsOnce().isEmpty())
      assertTrue(
        "No doubt notification should be sent for private conversation doubts",
        shadowNm.allNotifications.isEmpty()
      )
    } finally {
      Shadows.shadowOf(keyguardManager).setKeyguardLocked(false)
      notificationManager.cancelAll()
      ListeningStateManager.clearTranscript()
    }
  }

  @Test
  @Config(sdk = [34], qualifiers = "w411dp-h915dp")
  fun `dashboardScreen switches operating modes persists preferences and gates classroom listening on consent`(): Unit = kotlinx.coroutines.runBlocking {
    val app = ApplicationProvider.getApplicationContext<Application>()
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
    ListeningStateManager.clearTranscript()

    try {
      composeTestRule.setContent {
        MyApplicationTheme {
          com.example.ui.screens.DashboardScreen(
            onNavigateToHistory = {},
            onNavigateToSettings = {},
            onOpenRealtimeHighlighter = {}
          )
        }
      }
      composeTestRule.waitForIdle()

      composeTestRule.onNodeWithTag("operating_mode_selector_card").assertIsDisplayed()
      composeTestRule.onNodeWithTag("mode_card_personal_learning").assertIsDisplayed()
      composeTestRule.onNodeWithTag("mode_card_universal_conversation").assertIsDisplayed().performClick()
      composeTestRule.waitForIdle()

      assertEquals(
        com.example.ai.OperatingMode.UNIVERSAL_CONVERSATION,
        com.example.ai.OperatingModeController.activeMode.value
      )
      composeTestRule.onNodeWithTag("universal_scope_own_speech_chip").assertIsDisplayed()
      composeTestRule.onNodeWithTag("universal_scope_consenting_chip").assertIsDisplayed().performClick()
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("universal_consent_switch").assertIsDisplayed().performClick()
      composeTestRule.waitForIdle()
      assertTrue(com.example.ai.OperatingModeController.universalConsentGranted.value)

      // Switch to Classroom Intelligence -> requires consent before startListening
      composeTestRule.onNodeWithTag("mode_card_classroom_intelligence").assertIsDisplayed().performClick()
      composeTestRule.waitForIdle()
      assertEquals(
        com.example.ai.OperatingMode.CLASSROOM_INTELLIGENCE,
        com.example.ai.OperatingModeController.activeMode.value
      )
      assertFalse(com.example.ai.OperatingModeController.classroomConsentGranted.value)

      ListeningStateManager.startListening(app)
      assertTrue(
        ListeningStateManager.statusMessage.value?.contains("consent", ignoreCase = true) == true
      )

      composeTestRule.onNodeWithTag("classroom_consent_switch").assertIsDisplayed().performClick()
      composeTestRule.waitForIdle()
      assertTrue(com.example.ai.OperatingModeController.classroomConsentGranted.value)

      // Verify preference survival across re-initialization
      com.example.util.AppPreferencesManager.init(app)
      assertEquals(
        com.example.ai.OperatingMode.CLASSROOM_INTELLIGENCE,
        com.example.util.AppPreferencesManager.operatingMode.value
      )
      assertTrue(com.example.util.AppPreferencesManager.classroomConsentGranted.value)
    } finally {
      app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
      com.example.util.AppPreferencesManager.init(app)
      ListeningStateManager.clearTranscript()
    }
  }

  @Test
  fun `intelligenceJsonValidator rejects malformed json and parses structured doubt classification`() {
    val invalidMissingAnswer = """{"isDoubt": true, "subject": "Math", "topic": "Calculus"}"""
    val invalidResult = com.example.data.model.IntelligenceJsonValidator.validateAndParseAiDoubtJson(
      invalidMissingAnswer,
      "Why do we use the chain rule?"
    )
    assertTrue(invalidResult is com.example.data.model.JsonValidationResult.Invalid)

    val validJson = """
      {
        "isDoubt": true,
        "subject": "Machine Learning",
        "topic": "Backpropagation",
        "mainConcept": "Chain Rule",
        "doubtCategory": "Missing prerequisite",
        "intent": "Understand how gradients flow backwards",
        "importantConcepts": ["Chain Rule", "Gradient Descent"],
        "possiblePrerequisiteConcepts": ["Differentiation", "Derivatives"],
        "recommendedNextAction": "Explain differentiation prerequisite first",
        "doubtType": "Mathematical derivation",
        "doubtSnippet": "I don't get backpropagation without knowing derivatives",
        "quickAnswer": "Backpropagation applies the calculus chain rule to compute loss gradients layer by layer.",
        "detailedAnswer": "Step 1: Differentiate output loss. Step 2: Multiply local Jacobians using the chain rule.",
        "confidence": 0.91
      }
    """.trimIndent()
    val parsed = com.example.ai.ContextAnalysisService.parseJsonOrProseResult(
      rawText = validJson,
      trimmedSegment = "I don't get backpropagation without knowing derivatives",
      surroundingContext = emptyList(),
      factCheckingMode = false,
      groundingSources = emptyList()
    )
    assertNotNull(parsed)
    assertTrue(parsed!!.isDoubt)
    assertEquals(com.example.data.model.DoubtCategory.MISSING_PREREQUISITE, parsed.doubtCategory)
    assertEquals("Chain Rule", parsed.mainConcept)
    assertTrue(parsed.prerequisiteConcepts.contains("Differentiation"))
    assertNotNull(parsed.classification)
    assertEquals(
      com.example.data.model.DoubtCategory.MISSING_PREREQUISITE,
      parsed.classification!!.doubtCategory
    )
  }

  @Test
  @Config(sdk = [34])
  fun `doubtDatabase migration 6 to 7 preserves legacy rows and initializes knowledge graph tables`() = kotlinx.coroutines.runBlocking {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val dbName = "test_migration_6_to_7_${System.nanoTime()}.db"
    val dbFile = app.getDatabasePath(dbName)
    dbFile.parentFile?.mkdirs()

    val rawDb = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(dbFile, null)
    rawDb.execSQL(
      """
      CREATE TABLE IF NOT EXISTS `conversation_sessions` (
        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
        `startTime` INTEGER NOT NULL,
        `endTime` INTEGER NOT NULL,
        `title` TEXT NOT NULL,
        `category` TEXT NOT NULL,
        `transcriptJson` TEXT NOT NULL,
        `transcriptPreview` TEXT NOT NULL,
        `averageDoubtIntensity` REAL NOT NULL,
        `peakDoubtIntensity` REAL NOT NULL,
        `doubtCount` INTEGER NOT NULL,
        `summary` TEXT NOT NULL,
        `customTag` TEXT NOT NULL,
        `isPinned` INTEGER NOT NULL,
        `cloudId` TEXT NOT NULL,
        `updatedAtMillis` INTEGER NOT NULL
      )
      """.trimIndent()
    )
    rawDb.execSQL(
      """
      CREATE TABLE IF NOT EXISTS `doubts` (
        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
        `sessionId` INTEGER NOT NULL,
        `timestamp` INTEGER NOT NULL,
        `doubtSnippet` TEXT NOT NULL,
        `topic` TEXT NOT NULL,
        `quickAnswer` TEXT NOT NULL,
        `detailedAnswer` TEXT NOT NULL,
        `notificationSummary` TEXT NOT NULL,
        `conversationalContext` TEXT NOT NULL,
        `isAmbiguous` INTEGER NOT NULL,
        `clarificationQuestion` TEXT,
        `confidenceScore` REAL NOT NULL,
        `isStarred` INTEGER NOT NULL,
        `subject` TEXT NOT NULL,
        `importantConcepts` TEXT NOT NULL,
        `doubtType` TEXT NOT NULL,
        `intent` TEXT NOT NULL,
        `suggestedOptionsJson` TEXT NOT NULL,
        `referenceMaterials` TEXT NOT NULL,
        `conversationSuggestions` TEXT NOT NULL,
        `userClarificationResponse` TEXT,
        `clarificationHistory` TEXT NOT NULL,
        `preferredStyle` TEXT NOT NULL,
        `clarificationMode` TEXT NOT NULL,
        `isResolvedWithClarification` INTEGER NOT NULL,
        `isFactChecked` INTEGER NOT NULL,
        `verificationStatus` TEXT NOT NULL,
        `verificationSourcesJson` TEXT NOT NULL,
        `customTag` TEXT NOT NULL,
        `oneSentenceSummary` TEXT NOT NULL,
        `cloudId` TEXT NOT NULL,
        `sessionCloudId` TEXT NOT NULL,
        `updatedAtMillis` INTEGER NOT NULL
      )
      """.trimIndent()
    )
    rawDb.execSQL(
      """
      INSERT INTO `conversation_sessions`
      (`id`, `startTime`, `endTime`, `title`, `category`, `transcriptJson`, `transcriptPreview`, `averageDoubtIntensity`, `peakDoubtIntensity`, `doubtCount`, `summary`, `customTag`, `isPinned`, `cloudId`, `updatedAtMillis`)
      VALUES (1, 1760000000000, 1760000060000, 'V6 Calculus Session', 'Mathematics', '["How does chain rule work?"]', 'How does chain rule work?', 0.80, 0.90, 1, 'Chain rule summary', 'Math', 0, 'session_v6_1', 1760000060000)
      """.trimIndent()
    )
    rawDb.version = 6
    rawDb.close()

    val migratedDb = androidx.room.Room.databaseBuilder(
      app,
      com.example.data.local.DoubtDatabase::class.java,
      dbName
    )
      .addMigrations(*com.example.data.local.DoubtDatabase.ALL_MIGRATIONS)
      .allowMainThreadQueries()
      .build()

    try {
      val sessions = migratedDb.conversationSessionDao().getAllSessionsOnce()
      assertEquals(1, sessions.size)
      assertEquals("V6 Calculus Session", sessions.first().title)

      com.example.ai.KnowledgeGraphManager.ensureSeeded(migratedDb.conceptDao())
      val prereqs = com.example.ai.KnowledgeGraphManager.findPrerequisiteChain(
        conceptId = "backpropagation",
        conceptDao = migratedDb.conceptDao()
      )
      assertTrue(
        "Expected differentiation in prerequisite chain for backpropagation",
        prereqs.any { it.conceptId == "differentiation" }
      )
    } finally {
      migratedDb.close()
      dbFile.delete()
    }
  }

  @Test
  fun `learningGapDetector detects missing differentiation prerequisite across chain rule gradient descent and backpropagation`() = kotlinx.coroutines.runBlocking {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val db = androidx.room.Room.inMemoryDatabaseBuilder(
      app,
      com.example.data.local.DoubtDatabase::class.java
    ).allowMainThreadQueries().build()

    try {
      val questions = listOf(
        Triple("How does the chain rule work on composite functions?", "Mathematics", "Chain Rule"),
        Triple("Why does gradient descent move opposite the derivative slope?", "Machine Learning", "Gradient Descent"),
        Triple("I am confused how backpropagation updates earlier network weights", "Machine Learning", "Backpropagation")
      )

      var latestGap: com.example.ai.LearningGapRecommendation? = null
      questions.forEachIndexed { idx, (transcript, subj, topic) ->
        val classification = com.example.data.model.StructuredDoubtClassification(
          originalTranscript = transcript,
          relevantContext = "",
          subject = subj,
          topic = topic,
          mainConcept = topic,
          doubtCategory = com.example.data.model.DoubtCategory.CONCEPTUAL_CONFUSION,
          userIntent = "Understand $topic",
          heuristicConfidence = 0.85f,
          confidenceLabel = "Strong heuristic signal",
          possiblePrerequisiteConcepts = listOf("Differentiation"),
          recommendedNextAction = "Review prerequisites",
          detectedLanguage = "English"
        )
        latestGap = com.example.ai.LearningGapDetector.recordDoubtAndDetectGap(
          classification = classification,
          doubtId = (idx + 1).toLong(),
          sessionId = 10L,
          conceptDao = db.conceptDao(),
          learningProfileDao = db.learningProfileDao()
        )
      }

      assertNotNull("Expected prerequisite gap recommendation after repeated downstream ML/calculus doubts", latestGap)
      assertEquals("differentiation", latestGap!!.missingPrerequisiteId)
      assertTrue(latestGap!!.dependentConceptsTriggered.size >= 2)
      assertTrue(db.learningProfileDao().getAllMasteryOnce().isNotEmpty())
      assertTrue(db.learningProfileDao().getAllEvidenceOnce().any { it.evidenceType == "PREREQUISITE_GAP" })
    } finally {
      db.close()
    }
  }

  @Test
  fun `learningGapRecommendationCard displays prerequisite title and triggers review action`() {
    var clickedReview = false
    val gap = com.example.ai.LearningGapRecommendation(
      targetConceptId = "backpropagation",
      targetConceptTitle = "Backpropagation",
      missingPrerequisiteId = "differentiation",
      missingPrerequisiteTitle = "Differentiation & Derivatives",
      missingPrerequisiteSummary = "Instantaneous rate of change.",
      dependentConceptsTriggered = listOf("Chain Rule", "Gradient Descent", "Backpropagation"),
      severityScore = 0.88f,
      reason = "Repeated doubts across Chain Rule, Gradient Descent, Backpropagation point to Differentiation & Derivatives.",
      recommendationText = "Review prerequisite 'Differentiation & Derivatives' first."
    )
    composeTestRule.setContent {
      MyApplicationTheme {
        com.example.ui.components.LearningGapRecommendationCard(
          recommendation = gap,
          onReviewPrerequisite = { clickedReview = true },
          onDismiss = {}
        )
      }
    }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("learning_gap_banner").assertIsDisplayed()
    composeTestRule.onNodeWithTag("review_prerequisite_gap_button").assertIsDisplayed().performClick()
    assertTrue(clickedReview)
  }

  @Test
  fun `adaptiveLearningAgent selects mode appropriate actions and suppresses interruption on lock screen and universal mode`() {
    val baseClassification = com.example.data.model.StructuredDoubtClassification(
      originalTranscript = "Why does backpropagation need derivatives?",
      relevantContext = "",
      subject = "Machine Learning",
      topic = "Backpropagation",
      mainConcept = "Backpropagation",
      doubtCategory = com.example.data.model.DoubtCategory.CONCEPTUAL_CONFUSION,
      userIntent = "Understand backpropagation",
      heuristicConfidence = 0.88f,
      confidenceLabel = "Strong heuristic signal",
      possiblePrerequisiteConcepts = listOf("Differentiation"),
      recommendedNextAction = "Review Differentiation",
      detectedLanguage = "English"
    )

    val gap = com.example.ai.LearningGapRecommendation(
      targetConceptId = "backpropagation",
      targetConceptTitle = "Backpropagation",
      missingPrerequisiteId = "differentiation",
      missingPrerequisiteTitle = "Differentiation & Derivatives",
      missingPrerequisiteSummary = "Slope of tangent.",
      dependentConceptsTriggered = listOf("Chain Rule", "Backpropagation"),
      severityScore = 0.85f,
      reason = "Shared prerequisite gap in Differentiation & Derivatives.",
      recommendationText = "Learn Differentiation first."
    )

    // 1. Personal Learning Mode + Learning Gap -> TEACH_PREREQUISITE_FIRST
    com.example.ai.OperatingModeController.selectMode(null, com.example.ai.OperatingMode.PERSONAL_LEARNING)
    val personalDecision = com.example.ai.AdaptiveLearningAgent.decideIntervention(
      classification = baseClassification,
      operatingMode = com.example.ai.OperatingMode.PERSONAL_LEARNING,
      learningGap = gap,
      isDeviceLocked = false
    )
    assertEquals(com.example.ai.AgentAction.TEACH_PREREQUISITE_FIRST, personalDecision.selectedAction)
    assertEquals(com.example.ai.ExplanationStrategy.PREREQUISITE_BRIDGE, personalDecision.explanationStrategy)
    assertTrue(personalDecision.recommendUnderstandingCheck)

    // 2. Device Locked -> never auto-speak TTS even in Personal Mode
    val lockedDecision = com.example.ai.AdaptiveLearningAgent.decideIntervention(
      classification = baseClassification,
      operatingMode = com.example.ai.OperatingMode.PERSONAL_LEARNING,
      isDeviceLocked = true
    )
    assertFalse(lockedDecision.allowTtsAutoSpeak)

    // 3. Universal Conversation Mode -> SHORT_PRIVATE_TIP without unsolicited TTS
    val universalPassive = com.example.ai.AdaptiveLearningAgent.decideIntervention(
      classification = baseClassification,
      operatingMode = com.example.ai.OperatingMode.UNIVERSAL_CONVERSATION,
      userExplicitlyRequested = false
    )
    assertEquals(com.example.ai.AgentAction.SHORT_PRIVATE_TIP, universalPassive.selectedAction)
    assertFalse(universalPassive.allowTtsAutoSpeak)

    // 4. Classroom Intelligence Mode -> SILENT_RECORD_ONLY
    val classroomDecision = com.example.ai.AdaptiveLearningAgent.decideIntervention(
      classification = baseClassification,
      operatingMode = com.example.ai.OperatingMode.CLASSROOM_INTELLIGENCE
    )
    assertEquals(com.example.ai.AgentAction.SILENT_RECORD_ONLY, classroomDecision.selectedAction)
    assertFalse(classroomDecision.allowTtsAutoSpeak)

    // 5. Ordinary conversation -> NO_ACTION
    val casualDecision = com.example.ai.AdaptiveLearningAgent.decideIntervention(
      classification = baseClassification.copy(doubtCategory = com.example.data.model.DoubtCategory.ORDINARY_CONVERSATION),
      operatingMode = com.example.ai.OperatingMode.PERSONAL_LEARNING
    )
    assertEquals(com.example.ai.AgentAction.NO_ACTION, casualDecision.selectedAction)
  }

  @Test
  fun `agentExecutionManager persists intervention history records helpfulness and agentExplanationCard displays reasoning`() = kotlinx.coroutines.runBlocking {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val db = androidx.room.Room.inMemoryDatabaseBuilder(
      app,
      com.example.data.local.DoubtDatabase::class.java
    ).allowMainThreadQueries().build()

    try {
      val decision = com.example.ai.AgentDecision(
        operatingMode = com.example.ai.OperatingMode.PERSONAL_LEARNING,
        selectedAction = com.example.ai.AgentAction.WORKED_EXAMPLE,
        explanationStrategy = com.example.ai.ExplanationStrategy.STEP_BY_STEP_EXAMPLE,
        trigger = "Request for an example",
        reason = "Concrete step-by-step walkthrough clarifies algorithmic steps faster.",
        allowTtsAutoSpeak = false,
        recommendUnderstandingCheck = true,
        targetConceptId = "quicksort_mergesort"
      )
      val executed = com.example.ai.AgentExecutionManager.executeAndRecord(
        decision = decision,
        doubtId = 42L,
        sessionId = 7L,
        interventionDao = db.interventionDao()
      )
      assertTrue(executed.completedSafely)
      assertNotNull(executed.persistedRowId)

      com.example.ai.AgentExecutionManager.recordFeedback(
        interventionId = executed.persistedRowId!!,
        helpful = true,
        interventionDao = db.interventionDao()
      )
      val saved = db.interventionDao().getAllInterventionsOnce()
      assertEquals(1, saved.size)
      assertEquals(true, saved.first().wasHelpful)
      assertEquals("WORKED_EXAMPLE", saved.first().action)

      var helpfulVote: Boolean? = null
      var checkClicked = false
      composeTestRule.setContent {
        MyApplicationTheme {
          com.example.ui.components.AgentExplanationCard(
            decision = executed.decision,
            helpfulVote = helpfulVote,
            onVoteHelpful = { helpfulVote = it },
            onStartUnderstandingCheck = { checkClicked = true }
          )
        }
      }
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("agent_decision_card").assertIsDisplayed()
      composeTestRule.onNodeWithTag("agent_why_strategy_toggle").performClick()
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("agent_reasoning_panel").assertIsDisplayed()
      composeTestRule.onNodeWithTag("agent_check_understanding_button").performClick()
      assertTrue(checkClicked)
      composeTestRule.onNodeWithTag("agent_helpful_yes").performClick()
      assertEquals(true, helpfulVote)
    } finally {
      db.close()
    }
  }

  @Test
  fun `understandingEvaluator distinguishes non-evidence from real explanations updates mastery and powers analytics`(): Unit = kotlinx.coroutines.runBlocking {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val db = androidx.room.Room.inMemoryDatabaseBuilder(
      app,
      com.example.data.local.DoubtDatabase::class.java
    ).allowMainThreadQueries().build()

    try {
      // Empty state should report no fabricated metrics
      val emptyAnalytics = com.example.ai.LearningAnalyticsEngine.computeProgressSnapshot(
        masteries = db.learningProfileDao().getAllMasteryOnce(),
        assessments = db.assessmentDao().getAllResultsOnce(),
        doubts = emptyList()
      )
      assertFalse(emptyAnalytics.hasEnoughEvidence)
      assertEquals(null, emptyAnalytics.understoodShare)

      val prompt = com.example.ai.AssessmentQuestionGenerator.generateQuestion(
        conceptId = "gradient_descent",
        conceptTitle = "Gradient Descent",
        subject = "Machine Learning"
      )

      // 1. Passive "yes" / "got it" must NOT count as UNDERSTOOD
      val shallowEval = com.example.ai.UnderstandingEvaluator.evaluateAndPersist(
        prompt = prompt,
        learnerResponse = "yes got it",
        assessmentDao = db.assessmentDao(),
        learningProfileDao = db.learningProfileDao()
      )
      assertEquals(com.example.data.model.UnderstandingStatus.NOT_ENOUGH_EVIDENCE, shallowEval.status)

      // 2. Explicit confusion -> NEEDS_REVISION
      val confusedEval = com.example.ai.UnderstandingEvaluator.evaluateAndPersist(
        prompt = prompt,
        learnerResponse = "I am still confused why we subtract the gradient",
        assessmentDao = db.assessmentDao(),
        learningProfileDao = db.learningProfileDao()
      )
      assertEquals(com.example.data.model.UnderstandingStatus.NEEDS_REVISION, confusedEval.status)

      // 3. Conceptual explanation -> UNDERSTOOD
      val strongEval = com.example.ai.UnderstandingEvaluator.evaluateAndPersist(
        prompt = prompt,
        learnerResponse = "Because the gradient points in the direction of steepest ascent, we subtract it to move toward lower loss and minimize error.",
        assessmentDao = db.assessmentDao(),
        learningProfileDao = db.learningProfileDao()
      )
      assertEquals(com.example.data.model.UnderstandingStatus.UNDERSTOOD, strongEval.status)
      assertNotNull(strongEval.updatedMastery)
      assertTrue(strongEval.updatedMastery!!.verificationPassCount == 1)

      val analytics = com.example.ai.LearningAnalyticsEngine.computeProgressSnapshot(
        masteries = db.learningProfileDao().getAllMasteryOnce(),
        assessments = db.assessmentDao().getAllResultsOnce(),
        doubts = emptyList()
      )
      assertTrue(analytics.hasEnoughEvidence)
      assertEquals(2, analytics.verificationCount) // 1 UNDERSTOOD + 1 NEEDS_REVISION (shallow excluded)
      assertEquals(0.5f, analytics.understoodShare ?: -1f, 0.01f)

      // 4. Verify Compose UI UnderstandingCheckCard interaction
      var submittedText = ""
      composeTestRule.setContent {
        MyApplicationTheme {
          com.example.ui.components.UnderstandingCheckCard(
            prompt = prompt,
            evaluation = strongEval,
            onSubmitResponse = { submittedText = it },
            onDismiss = {}
          )
        }
      }
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("understanding_check_card").assertIsDisplayed()
      composeTestRule.onNodeWithTag("understanding_response_input")
        .performTextInput("It steps opposite gradient to minimize loss")
      composeTestRule.onNodeWithTag("understanding_submit_button").performClick()
      assertTrue(submittedText.contains("minimize loss"))
      composeTestRule.onNodeWithTag("understanding_result_badge")
        .assertTextContains("Understood", substring = true)
    } finally {
      db.close()
    }
  }

  @Test
  @Config(sdk = [34])
  fun `doubtDatabase migration 8 to 10 preserves tables and adds assessments and classroom tables`(): Unit = kotlinx.coroutines.runBlocking {
    val dbName = "test_migration_8_to_10_${System.nanoTime()}.db"
    val app = ApplicationProvider.getApplicationContext<Application>()
    val dbFile = app.getDatabasePath(dbName).apply { parentFile?.mkdirs() }
    app.deleteDatabase(dbName)
    try {
      val sqliteDb = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(dbFile, null)
      sqliteDb.execSQL(
        """
        CREATE TABLE IF NOT EXISTS `conversation_sessions` (
          `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `startTime` INTEGER NOT NULL,
          `endTime` INTEGER NOT NULL, `title` TEXT NOT NULL, `category` TEXT NOT NULL,
          `transcriptJson` TEXT NOT NULL, `transcriptPreview` TEXT NOT NULL,
          `averageDoubtIntensity` REAL NOT NULL, `peakDoubtIntensity` REAL NOT NULL,
          `doubtCount` INTEGER NOT NULL, `summary` TEXT NOT NULL, `customTag` TEXT NOT NULL,
          `isPinned` INTEGER NOT NULL, `cloudId` TEXT NOT NULL, `updatedAtMillis` INTEGER NOT NULL
        )
        """.trimIndent()
      )
      sqliteDb.execSQL(
        """
        CREATE TABLE IF NOT EXISTS `doubts` (
          `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `sessionId` INTEGER NOT NULL,
          `timestamp` INTEGER NOT NULL, `doubtSnippet` TEXT NOT NULL, `topic` TEXT NOT NULL,
          `quickAnswer` TEXT NOT NULL, `detailedAnswer` TEXT NOT NULL, `notificationSummary` TEXT NOT NULL,
          `conversationalContext` TEXT NOT NULL, `isAmbiguous` INTEGER NOT NULL, `clarificationQuestion` TEXT,
          `confidenceScore` REAL NOT NULL, `isStarred` INTEGER NOT NULL, `subject` TEXT NOT NULL,
          `importantConcepts` TEXT NOT NULL, `doubtType` TEXT NOT NULL, `intent` TEXT NOT NULL,
          `suggestedOptionsJson` TEXT NOT NULL, `referenceMaterials` TEXT NOT NULL,
          `conversationSuggestions` TEXT NOT NULL, `userClarificationResponse` TEXT,
          `clarificationHistory` TEXT NOT NULL, `preferredStyle` TEXT NOT NULL,
          `clarificationMode` TEXT NOT NULL, `isResolvedWithClarification` INTEGER NOT NULL,
          `isFactChecked` INTEGER NOT NULL, `verificationStatus` TEXT NOT NULL,
          `verificationSourcesJson` TEXT NOT NULL, `customTag` TEXT NOT NULL,
          `oneSentenceSummary` TEXT NOT NULL, `cloudId` TEXT NOT NULL, `sessionCloudId` TEXT NOT NULL,
          `updatedAtMillis` INTEGER NOT NULL
        )
        """.trimIndent()
      )
      sqliteDb.execSQL("CREATE TABLE IF NOT EXISTS `concept_nodes` (`conceptId` TEXT NOT NULL PRIMARY KEY, `title` TEXT NOT NULL, `subject` TEXT NOT NULL, `summary` TEXT NOT NULL, `keywords` TEXT NOT NULL, `difficultyLevel` INTEGER NOT NULL)")
      sqliteDb.execSQL("CREATE TABLE IF NOT EXISTS `concept_relationships` (`prerequisiteConceptId` TEXT NOT NULL, `dependentConceptId` TEXT NOT NULL, `strength` REAL NOT NULL, `relationType` TEXT NOT NULL, PRIMARY KEY(`prerequisiteConceptId`, `dependentConceptId`))")
      sqliteDb.execSQL("CREATE TABLE IF NOT EXISTS `concept_mastery` (`conceptId` TEXT NOT NULL PRIMARY KEY, `conceptTitle` TEXT NOT NULL, `subject` TEXT NOT NULL, `doubtCount` INTEGER NOT NULL, `resolvedCount` INTEGER NOT NULL, `verificationPassCount` INTEGER NOT NULL, `verificationFailCount` INTEGER NOT NULL, `masteryLevel` REAL NOT NULL, `lastDoubtTimestamp` INTEGER NOT NULL, `lastReviewedTimestamp` INTEGER NOT NULL, `needsRevision` INTEGER NOT NULL, `recommendedPrerequisiteId` TEXT)")
      sqliteDb.execSQL("CREATE TABLE IF NOT EXISTS `learning_evidence` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `conceptId` TEXT NOT NULL, `doubtId` INTEGER, `sessionId` INTEGER, `evidenceType` TEXT NOT NULL, `doubtCategory` TEXT NOT NULL, `summary` TEXT NOT NULL, `timestamp` INTEGER NOT NULL)")
      sqliteDb.execSQL("CREATE TABLE IF NOT EXISTS `intervention_history` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `doubtId` INTEGER, `sessionId` INTEGER, `operatingMode` TEXT NOT NULL, `action` TEXT NOT NULL, `strategy` TEXT NOT NULL, `conceptId` TEXT NOT NULL, `reason` TEXT NOT NULL, `fallbackApplied` INTEGER NOT NULL, `wasHelpful` INTEGER, `timestamp` INTEGER NOT NULL)")
      sqliteDb.version = 8
      sqliteDb.close()

      val migratedDb = androidx.room.Room.databaseBuilder(
        app,
        com.example.data.local.DoubtDatabase::class.java,
        dbName
      ).addMigrations(*com.example.data.local.DoubtDatabase.ALL_MIGRATIONS)
        .allowMainThreadQueries()
        .build()

      try {
        val repo = com.example.data.repository.ClassroomRepository(migratedDb.classroomDao())
        val sessionId = repo.startSession("Migrated Lecture", "CS", consentConfirmed = true)
        assertTrue(sessionId > 0L)
        assertEquals("Migrated Lecture", migratedDb.classroomDao().getLatestClassroomSessionOnce()?.sessionTitle)
      } finally {
        migratedDb.close()
      }
    } finally {
      app.deleteDatabase(dbName)
    }
  }

  @Test
  fun `classroomInsightEngine aggregates anonymised signals redacts PII and powers ClassroomDashboardScreen`(): Unit = kotlinx.coroutines.runBlocking {
    val app = ApplicationProvider.getApplicationContext<Application>()
    com.example.ai.OperatingModeController.setClassroomConsentGranted(app, true)
    val db = com.example.data.local.DoubtDatabase.getInstance(app)
    val repo = com.example.data.repository.ClassroomRepository(db.classroomDao())
    repo.clearAllClassroomData()

    try {
      val sessionId = repo.startSession(
        title = "Neural Networks Lecture",
        subject = "Machine Learning",
        consentConfirmed = true
      )

      val signal1 = com.example.ai.HybridDoubtClassifier.buildClassification(
        segment = "I don't understand activation functions like ReLU",
        surroundingContext = emptyList(),
        analysisResult = null
      )
      val signal2 = com.example.ai.HybridDoubtClassifier.buildClassification(
        segment = "My name is Alice, email alice@example.com — why does ReLU activation function saturate?",
        surroundingContext = emptyList(),
        analysisResult = null
      )
      val signal3 = com.example.ai.HybridDoubtClassifier.buildClassification(
        segment = "How does gradient descent work with backpropagation?",
        surroundingContext = emptyList(),
        analysisResult = null
      )

      com.example.ai.ClassroomInsightEngine.recordAnonymisedSignal(sessionId, signal1, db.classroomDao())
      com.example.ai.ClassroomInsightEngine.recordAnonymisedSignal(sessionId, signal2, db.classroomDao())
      val report = com.example.ai.ClassroomInsightEngine.recordAnonymisedSignal(sessionId, signal3, db.classroomDao())

      assertEquals(3, report.totalConfusionSignals)
      assertTrue(report.revisitRecommendations.any { it.contains("Activation Functions", ignoreCase = true) })
      val clusters = db.classroomDao().getAggregatedDoubtsOnce(sessionId)
      assertTrue(clusters.none { it.representativeQuestion.contains("alice@example.com") })
      assertTrue(clusters.none { it.representativeQuestion.contains("Alice") })

      var backPressed = false
      composeTestRule.setContent {
        MyApplicationTheme {
          com.example.ui.screens.ClassroomDashboardScreen(
            onBack = { backPressed = true }
          )
        }
      }
      composeTestRule.waitUntil(timeoutMillis = 5_000L) {
        composeTestRule.onAllNodes(hasTestTag("classroom_cluster_activation_functions"))
          .fetchSemanticsNodes().isNotEmpty()
      }
      composeTestRule.onNodeWithTag("classroom_dashboard_screen")
        .performScrollToNode(hasTestTag("classroom_report_editor"))
      composeTestRule.onNodeWithTag("classroom_report_editor").assertIsDisplayed()
      composeTestRule.onNodeWithTag("classroom_dashboard_screen")
        .performScrollToNode(hasTestTag("classroom_approve_report_button"))
      composeTestRule.onNodeWithTag("classroom_approve_report_button").performClick()
      composeTestRule.waitUntil(timeoutMillis = 5_000L) {
        kotlinx.coroutines.runBlocking {
          db.classroomDao().getSessionById(sessionId)?.reportStatus == "APPROVED"
        }
      }
      assertEquals("APPROVED", db.classroomDao().getSessionById(sessionId)?.reportStatus)

      composeTestRule.onNodeWithTag("classroom_dashboard_screen")
        .performScrollToNode(hasTestTag("classroom_back_button"))
      composeTestRule.onNodeWithTag("classroom_back_button").performClick()
      assertTrue(backPressed)
    } finally {
      repo.clearAllClassroomData()
      com.example.ai.OperatingModeController.setClassroomConsentGranted(app, false)
    }
  }

  @Test
  @Config(sdk = [34], qualifiers = "w411dp-h915dp")
  fun `nonTypingUser_bareNicknameWake_opensHandsFreeVoiceAndAnswersSpokenDoubt`(): Unit = kotlinx.coroutines.runBlocking {
    val app = ApplicationProvider.getApplicationContext<Application>()
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
    com.example.util.AppPreferencesManager.setWakeWordEnabled(app, true)
    com.example.util.AppPreferencesManager.setWakeWordAutoLaunchVoice(app, true)
    ListeningStateManager.clearTranscript()
    ListeningStateManager.dismissWakeActivationBanner()
    ListeningStateManager.resetWakeCooldownForTesting()
    ListeningStateManager.setAutoReadAloud(false)
    Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.RECORD_AUDIO)

    try {
      // 1. User who cannot type says brand homophone + conversational wake phrase
      val handled = ListeningStateManager.checkAndHandleWakeUtterance(
        utterance = "Hey doubt since, wake up",
        context = app,
        isPartial = false
      )
      assertTrue(handled)
      val banner = ListeningStateManager.wakeActivationBanner.value
      assertNotNull(banner)
      assertEquals("Hey DoubtSense", banner!!.nickname)
      assertEquals("", banner.inlineCommand)
      assertTrue(
        "Conversational wake filler 'wake up' must not be sent as a doubt query",
        ListeningStateManager.liveChatTurns.value.none { it.text.equals("wake up", ignoreCase = true) }
      )

      // 2. Spoken filler phrase inside follow-up capture should re-arm cleanly instead of submitting junk
      val turnCountBefore = ListeningStateManager.liveChatTurns.value.size
      composeTestRule.runOnUiThread {
        ListeningStateManager.chatCaptureListener.onFinalTranscriptReady("Hey DoubtSense, I have a doubt")
      }
      composeTestRule.waitForIdle()
      assertEquals(turnCountBefore, ListeningStateManager.liveChatTurns.value.size)

      // 3. Spoken real doubt delivers doubt detection & explanation with zero typing
      composeTestRule.runOnUiThread {
        ListeningStateManager.chatCaptureListener.onFinalTranscriptReady("Why does warm air rise?")
      }
      composeTestRule.waitUntil(timeoutMillis = 8_000L) {
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        !ListeningStateManager.isAnalyzing.value && ListeningStateManager.threadDoubts.value.isNotEmpty()
      }
      assertTrue(
        ListeningStateManager.liveChatTurns.value.any { it.text.contains("warm air", ignoreCase = true) }
      )
    } finally {
      ListeningStateManager.resetWakeCooldownForTesting()
      ListeningStateManager.dismissWakeActivationBanner()
      ListeningStateManager.clearTranscript()
    }
  }

  @Test
  @Config(sdk = [34], qualifiers = "w411dp-h915dp")
  fun `lockedScreenAnswersInlineWake_executesBackgroundFallbackWhenUiNotMounted`(): Unit = kotlinx.coroutines.runBlocking {
    val app = ApplicationProvider.getApplicationContext<Application>()
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
    com.example.util.AppPreferencesManager.setWakeNickname(app, "Nova")
    com.example.util.AppPreferencesManager.setWakeWordEnabled(app, true)
    com.example.util.AppPreferencesManager.setPreferredVoiceSection(app, com.example.util.VoiceTargetSection.ANSWERS)
    ListeningStateManager.initRepository(app)
    ListeningStateManager.clearTranscript()
    ListeningStateManager.dismissWakeActivationBanner()
    ListeningStateManager.resetWakeCooldownForTesting()
    ListeningStateManager.setAutoReadAloud(false)

    val keyguardManager = app.getSystemService(Context.KEYGUARD_SERVICE) as android.app.KeyguardManager
    Shadows.shadowOf(keyguardManager).setKeyguardLocked(true)

    try {
      val handled = ListeningStateManager.checkAndHandleWakeUtterance(
        utterance = "Hey Nova, why does warm air rise?",
        context = app,
        isPartial = false
      )
      assertTrue(handled)
      assertNotNull(ListeningStateManager.pendingAnswerQuery.value)

      // Without mounting AnswerEngineScreen, fallback consumes & answers after 1200ms
      composeTestRule.waitUntil(timeoutMillis = 12_000L) {
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(350))
        ListeningStateManager.pendingAnswerQuery.value == null &&
          ListeningStateManager.latestDetectedDoubt.value != null
      }
      val answered = ListeningStateManager.latestDetectedDoubt.value
      assertNotNull(answered)
      assertTrue(answered!!.doubtSnippet.contains("warm air", ignoreCase = true))
    } finally {
      Shadows.shadowOf(keyguardManager).setKeyguardLocked(false)
      ListeningStateManager.resetWakeCooldownForTesting()
      ListeningStateManager.dismissWakeActivationBanner()
      ListeningStateManager.clearTranscript()
    }
  }

  @Test
  @Config(sdk = [34], qualifiers = "w411dp-h915dp")
  fun `settingsScreen_speakWakeNicknameButton_displaysAccessibleMicControlWithoutCrashing`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
    ListeningStateManager.stopWakeWordStandby(app, playStopCue = false)
    com.example.util.AppPreferencesManager.setWakeWordEnabled(app, false)
    Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.RECORD_AUDIO)

    composeTestRule.setContent {
      MyApplicationTheme {
        SettingsScreen()
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(hasTestTag("speak_wake_nickname_button"))
    composeTestRule.onNodeWithTag("speak_wake_nickname_button")
      .assertIsDisplayed()
      .performClick()
    composeTestRule.waitForIdle()

    // Ensure graceful fallback without crashing on test runtime without hardware SpeechRecognizer
    composeTestRule.onNodeWithTag("wake_word_settings_card").assertIsDisplayed()
    ListeningStateManager.stopWakeWordStandby(app, playStopCue = false)
  }

  @Test
  @Config(sdk = [34], qualifiers = "w411dp-h915dp")
  fun `headlessBackgroundService_stickyNullIntentRestartAndTaskRemoved_preservesWakeStandby`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
    com.example.util.AppPreferencesManager.setWakeWordEnabled(app, true)
    com.example.util.AppPreferencesManager.setLockScreenAccessEnabled(app, true)
    Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.RECORD_AUDIO)

    val controller = Robolectric.buildService(com.example.service.DoubtSenseListeningService::class.java)
    val service = controller.create().get()
    try {
      // Null-intent OS sticky restart restores wake standby even without MainActivity open
      val stickyFlags = service.onStartCommand(null, 0, 1)
      assertEquals(android.app.Service.START_STICKY, stickyFlags)
      assertTrue(ListeningStateManager.wakeStandbyActive.value)

      // Swiping the app out of Recents preserves standby when wake word is enabled
      service.onTaskRemoved(android.content.Intent())
      assertTrue(ListeningStateManager.wakeStandbyActive.value)

      // When wake word is disabled, null-intent restart stops cleanly
      com.example.util.AppPreferencesManager.setWakeWordEnabled(app, false)
      ListeningStateManager.stopWakeWordStandby(app, playStopCue = false)
      val stopFlags = service.onStartCommand(null, 0, 2)
      assertEquals(android.app.Service.START_NOT_STICKY, stopFlags)
    } finally {
      controller.destroy()
      ListeningStateManager.stopWakeWordStandby(app, playStopCue = false)
    }
  }

  @Test
  @Config(sdk = [34], qualifiers = "w411dp-h915dp")
  fun `bootAndPackageReplacedReceiver_resumesWakeStandbyWhenEnabled`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
    com.example.util.AppPreferencesManager.setWakeWordEnabled(app, true)
    Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.RECORD_AUDIO)
    ListeningStateManager.stopWakeWordStandby(app, playStopCue = false)

    val shadowApp = Shadows.shadowOf(app)
    shadowApp.clearStartedServices()

    val receiver = com.example.receiver.ExportReminderReceiver()
    receiver.onReceive(app, android.content.Intent(android.content.Intent.ACTION_BOOT_COMPLETED))
    val afterBootService = shadowApp.nextStartedService
    assertNotNull("Expected BOOT_COMPLETED to resume wake standby service", afterBootService)
    assertEquals(
      com.example.service.DoubtSenseListeningService.ACTION_START_WAKE_STANDBY,
      afterBootService!!.action
    )
    assertTrue(ListeningStateManager.wakeStandbyActive.value)

    ListeningStateManager.stopWakeWordStandby(app, playStopCue = false)
    shadowApp.clearStartedServices()
    receiver.onReceive(app, android.content.Intent(android.content.Intent.ACTION_MY_PACKAGE_REPLACED))
    val afterReplaceService = shadowApp.nextStartedService
    assertNotNull("Expected MY_PACKAGE_REPLACED to resume wake standby service", afterReplaceService)
    assertEquals(
      com.example.service.DoubtSenseListeningService.ACTION_START_WAKE_STANDBY,
      afterReplaceService!!.action
    )

    ListeningStateManager.stopWakeWordStandby(app, playStopCue = false)
  }

  @Test
  @Config(sdk = [34], qualifiers = "w411dp-h915dp")
  fun `lockedAndAppClosed_bareWakeFollowUpAndColdStartReadAloud_worksHeadless`(): Unit = kotlinx.coroutines.runBlocking {
    val app = ApplicationProvider.getApplicationContext<Application>()
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
    com.example.util.AppPreferencesManager.setWakeNickname(app, "Hey DoubtSense")
    com.example.util.AppPreferencesManager.setWakeWordEnabled(app, true)
    com.example.util.AppPreferencesManager.setWakeWordAutoLaunchVoice(app, true)
    com.example.util.AppPreferencesManager.setLockScreenAccessEnabled(app, true)
    com.example.util.AppPreferencesManager.setNotifySummaries(app, true)
    ListeningStateManager.initRepository(app)
    val repo = ListeningStateManager.getRepository(app)
    repo.clearAll()
    ListeningStateManager.clearTranscript()
    ListeningStateManager.dismissWakeActivationBanner()
    ListeningStateManager.resetWakeCooldownForTesting()
    ListeningStateManager.setUiInForeground(false)
    ListeningStateManager.setAutoReadAloud(true)
    com.example.util.TtsManager.stop()
    Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.RECORD_AUDIO)

    val keyguardManager = app.getSystemService(Context.KEYGUARD_SERVICE) as android.app.KeyguardManager
    Shadows.shadowOf(keyguardManager).setKeyguardLocked(true)
    val powerManager = app.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
    Shadows.shadowOf(powerManager).setIsInteractive(false)
    val notificationManager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    val shadowNm = Shadows.shadowOf(notificationManager)
    notificationManager.cancelAll()

    val serviceController = Robolectric.buildService(com.example.service.DoubtSenseListeningService::class.java)
    val service = serviceController.create().get()
    val shadowApp = Shadows.shadowOf(app)

    try {
      // Arm standby cleanly in background service
      val standbyIntent = android.content.Intent(app, com.example.service.DoubtSenseListeningService::class.java).apply {
        action = com.example.service.DoubtSenseListeningService.ACTION_START_WAKE_STANDBY
      }
      service.onStartCommand(standbyIntent, 0, 1)
      shadowApp.clearStartedServices()

      // 1. User speaks bare nickname while phone is locked and app UI is not open
      val handled = ListeningStateManager.checkAndHandleWakeUtterance(
        utterance = "Hey DoubtSense",
        context = app,
        isPartial = false
      )
      assertTrue(handled)

      val followUpServiceIntent = shadowApp.nextStartedService
      assertNotNull("Expected bare wake while locked to start follow-up inside FGS", followUpServiceIntent)
      assertEquals(
        com.example.service.DoubtSenseListeningService.ACTION_START_WAKE_FOLLOWUP,
        followUpServiceIntent!!.action
      )

      // 2. Service enters follow-up mode and receives a single-concept spoken doubt ("photosynthesis")
      service.onStartCommand(followUpServiceIntent, 0, 2)
      val resultsBundle = android.os.Bundle().apply {
        putStringArrayList(
          android.speech.SpeechRecognizer.RESULTS_RECOGNITION,
          arrayListOf("photosynthesis")
        )
      }
      service.onResults(resultsBundle)

      composeTestRule.waitUntil(timeoutMillis = 10_000L) {
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        ListeningStateManager.latestDetectedDoubt.value != null && !ListeningStateManager.isAnalyzing.value
      }

      val doubt = ListeningStateManager.latestDetectedDoubt.value!!
      assertTrue(doubt.doubtSnippet.contains("photosynthesis", ignoreCase = true))
      val notifId = NotificationHelper.doubtNotificationId(doubt.id)
      val postedNotification = shadowNm.getNotification(notifId)
      assertNotNull("Expected lock-screen doubt prompt notification even with app closed", postedNotification)
      assertFalse("Must not auto-speak unsolicited while phone is locked", com.example.util.TtsManager.isSpeaking.value)

      // 3. User taps Read Aloud from the lock-screen notification without opening MainActivity
      val readIntent = Shadows.shadowOf(postedNotification!!.actions[1].actionIntent).savedIntent
      com.example.receiver.LockScreenDoubtActionReceiver().onReceive(app, readIntent)
      composeTestRule.waitUntil(timeoutMillis = 6_000L) {
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        com.example.util.TtsManager.isSpeaking.value &&
          com.example.util.TtsManager.currentlySpeakingDoubtId.value == doubt.id
      }
    } finally {
      com.example.util.TtsManager.stop()
      serviceController.destroy()
      Shadows.shadowOf(keyguardManager).setKeyguardLocked(false)
      Shadows.shadowOf(powerManager).setIsInteractive(true)
      notificationManager.cancelAll()
      ListeningStateManager.stopWakeWordStandby(app, playStopCue = false)
      ListeningStateManager.resetWakeCooldownForTesting()
      ListeningStateManager.dismissWakeActivationBanner()
      ListeningStateManager.clearTranscript()
    }
  }

  @Test
  @Config(sdk = [34], qualifiers = "w411dp-h915dp")
  fun `foregroundService_liveSensePersistentNotification_supportsPauseResumeStopAndStickyRestart`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
    com.example.util.AppPreferencesManager.setWakeWordEnabled(app, false)
    com.example.util.AppPreferencesManager.setLockScreenAccessEnabled(app, true)
    Shadows.shadowOf(app).grantPermissions(
      android.Manifest.permission.RECORD_AUDIO,
      android.Manifest.permission.POST_NOTIFICATIONS
    )
    ListeningStateManager.stopListening(app)

    val notificationManager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    val shadowNm = Shadows.shadowOf(notificationManager)
    notificationManager.cancelAll()

    val controller = Robolectric.buildService(com.example.service.DoubtSenseListeningService::class.java)
    val service = controller.create().get()
    val shadowService = Shadows.shadowOf(service)

    try {
      // 1. Start Live Sense foreground service -> posts ongoing VISIBILITY_PUBLIC persistent notification
      val startIntent = android.content.Intent(app, com.example.service.DoubtSenseListeningService::class.java).apply {
        action = com.example.service.DoubtSenseListeningService.ACTION_START
      }
      val startFlags = service.onStartCommand(startIntent, 0, 1)
      assertEquals(android.app.Service.START_STICKY, startFlags)
      assertEquals(com.example.service.ListeningState.LISTENING, ListeningStateManager.listeningState.value)

      val fgNotif = shadowNm.getNotification(NotificationHelper.NOTIFICATION_LISTENING_ID)
      assertNotNull("Persistent listening notification must be posted", fgNotif)
      assertEquals(android.app.Notification.VISIBILITY_PUBLIC, fgNotif!!.visibility)
      assertTrue((fgNotif.flags and android.app.Notification.FLAG_ONGOING_EVENT) != 0)
      assertEquals(2, fgNotif.actions.size)
      assertEquals("Pause", fgNotif.actions[0].title.toString())
      assertEquals("Stop", fgNotif.actions[1].title.toString())

      // 2. Notification Pause action -> updates state to PAUSED and flips notification button to Resume
      val pauseIntent = Shadows.shadowOf(fgNotif.actions[0].actionIntent).savedIntent
      service.onStartCommand(pauseIntent, 0, 2)
      assertEquals(com.example.service.ListeningState.PAUSED, ListeningStateManager.listeningState.value)
      val pausedNotif = shadowNm.getNotification(NotificationHelper.NOTIFICATION_LISTENING_ID)!!
      assertEquals("Resume", pausedNotif.actions[0].title.toString())

      // 3. Notification Resume action -> restores LISTENING and Pause button
      val resumeIntent = Shadows.shadowOf(pausedNotif.actions[0].actionIntent).savedIntent
      service.onStartCommand(resumeIntent, 0, 3)
      assertEquals(com.example.service.ListeningState.LISTENING, ListeningStateManager.listeningState.value)
      val resumedNotif = shadowNm.getNotification(NotificationHelper.NOTIFICATION_LISTENING_ID)!!
      assertEquals("Pause", resumedNotif.actions[0].title.toString())

      // 4. Minimize / swipe from recents + OS sticky null-intent restart -> keeps Live Sense alive
      service.onTaskRemoved(android.content.Intent())
      val stickyFlags = service.onStartCommand(null, 0, 4)
      assertEquals(android.app.Service.START_STICKY, stickyFlags)
      assertEquals(com.example.service.ListeningState.LISTENING, ListeningStateManager.listeningState.value)

      // 5. Notification Stop action -> stops service, clears persisted mode & prevents sticky restart
      val stopIntent = Shadows.shadowOf(resumedNotif.actions[1].actionIntent).savedIntent
      val stopFlags = service.onStartCommand(stopIntent, 0, 5)
      assertEquals(android.app.Service.START_NOT_STICKY, stopFlags)
      assertTrue(shadowService.isStoppedBySelf)
      assertEquals(com.example.service.ListeningState.IDLE, ListeningStateManager.listeningState.value)
      assertEquals(
        com.example.util.ActiveListeningSessionMode.NONE,
        com.example.util.AppPreferencesManager.activeListeningSessionMode.value
      )
      assertEquals(android.app.Service.START_NOT_STICKY, service.onStartCommand(null, 0, 6))
    } finally {
      controller.destroy()
      notificationManager.cancelAll()
      ListeningStateManager.stopListening(app)
    }
  }

  @Test
  @Config(sdk = [34], qualifiers = "w411dp-h915dp")
  fun `minimizedApp_doubtChoiceNotification_offersDisplayAndReadAloudAndResumesLiveMic`(): Unit = kotlinx.coroutines.runBlocking {
    val app = ApplicationProvider.getApplicationContext<Application>()
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
    com.example.util.AppPreferencesManager.setNotifySummaries(app, true)
    com.example.util.AppPreferencesManager.setWakeWordEnabled(app, false)
    ListeningStateManager.initRepository(app)
    ListeningStateManager.getRepository(app).clearAll()
    ListeningStateManager.clearTranscript()
    ListeningStateManager.setUiInForeground(false)
    ListeningStateManager.setAutoReadAloud(true)
    com.example.util.TtsManager.stop()
    Shadows.shadowOf(app).grantPermissions(
      android.Manifest.permission.RECORD_AUDIO,
      android.Manifest.permission.POST_NOTIFICATIONS
    )

    val notificationManager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    val shadowNm = Shadows.shadowOf(notificationManager)
    notificationManager.cancelAll()

    val controller = Robolectric.buildService(com.example.service.DoubtSenseListeningService::class.java)
    val service = controller.create().get()
    val shadowApp = Shadows.shadowOf(app)

    try {
      val startIntent = android.content.Intent(app, com.example.service.DoubtSenseListeningService::class.java).apply {
        action = com.example.service.DoubtSenseListeningService.ACTION_START
      }
      service.onStartCommand(startIntent, 0, 1)

      // Speak a technical physics question while app is minimized
      val resultsBundle = android.os.Bundle().apply {
        putStringArrayList(
          android.speech.SpeechRecognizer.RESULTS_RECOGNITION,
          arrayListOf("Why does warm air rise?")
        )
      }
      service.onResults(resultsBundle)

      composeTestRule.waitUntil(timeoutMillis = 10_000L) {
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        ListeningStateManager.latestDetectedDoubt.value != null && !ListeningStateManager.isAnalyzing.value
      }

      val doubt = ListeningStateManager.latestDetectedDoubt.value!!
      val fgNotif = shadowNm.getNotification(NotificationHelper.NOTIFICATION_LISTENING_ID)
      assertNotNull(fgNotif)

      val notifId = NotificationHelper.doubtNotificationId(doubt.id)
      val choiceNotif = shadowNm.getNotification(notifId)
      assertNotNull("Expected minimized choice notification to be posted", choiceNotif)
      assertEquals(android.app.Notification.VISIBILITY_PUBLIC, choiceNotif!!.visibility)
      assertFalse("Must ask user before reading aloud when minimized", com.example.util.TtsManager.isSpeaking.value)

      assertEquals(2, choiceNotif.actions.size)
      assertEquals("Display Answer", choiceNotif.actions[0].title.toString())
      assertEquals("Read Aloud", choiceNotif.actions[1].title.toString())

      // Verify Display Answer intent launches MainActivity with EXTRA_DISPLAY_LOCKED_ANSWER
      val displayIntent = Shadows.shadowOf(choiceNotif.actions[0].actionIntent).savedIntent
      assertEquals(com.example.MainActivity::class.java.name, displayIntent.component?.className)
      assertTrue(displayIntent.getBooleanExtra(com.example.MainActivity.EXTRA_DISPLAY_LOCKED_ANSWER, false))
      assertEquals(doubt.id, displayIntent.getLongExtra(NotificationHelper.EXTRA_DOUBT_ID, -1L))

      // Tap Read Aloud option -> cancels prompt notification, speaks TTS, then resumes Live Sense service
      shadowApp.clearStartedServices()
      val readIntent = Shadows.shadowOf(choiceNotif.actions[1].actionIntent).savedIntent
      com.example.receiver.LockScreenDoubtActionReceiver().onReceive(app, readIntent)

      composeTestRule.waitUntil(timeoutMillis = 6_000L) {
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        com.example.util.TtsManager.isSpeaking.value &&
          com.example.util.TtsManager.currentlySpeakingDoubtId.value == doubt.id
      }
      assertEquals(null, shadowNm.getNotification(notifId))

      // Finish TTS -> LockScreenDoubtActionReceiver must dispatch ACTION_RESUME_SILENT for Live Sense
      com.example.util.TtsManager.stop()
      composeTestRule.waitUntil(timeoutMillis = 6_000L) {
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        var foundResume = false
        while (true) {
          val svc = shadowApp.nextStartedService ?: break
          if (svc.action == com.example.service.DoubtSenseListeningService.ACTION_RESUME_SILENT) {
            foundResume = true
            break
          }
        }
        foundResume
      }

      // Verify Display Answer action dialog renders answer & controls cleanly
      composeTestRule.setContent {
        MyApplicationTheme {
          com.example.ui.DoubtSenseApp(
            displayLockedAnswerDoubtId = doubt.id,
            displayLockedAnswerTrigger = 1
          )
        }
      }
      composeTestRule.waitUntil(timeoutMillis = 6_000L) {
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        try {
          composeTestRule.onNodeWithTag("locked_screen_answer_dialog").assertIsDisplayed()
          true
        } catch (_: AssertionError) {
          false
        }
      }
      composeTestRule.onNodeWithTag("locked_answer_read_aloud_button").performClick()
      composeTestRule.waitForIdle()
      assertTrue(com.example.util.TtsManager.isSpeaking.value)
      com.example.util.TtsManager.stop()
      composeTestRule.onNodeWithTag("locked_answer_close_button").performClick()
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("locked_screen_answer_dialog").assertDoesNotExist()
    } finally {
      com.example.util.TtsManager.stop()
      controller.destroy()
      notificationManager.cancelAll()
      ListeningStateManager.stopListening(app)
      ListeningStateManager.clearTranscript()
    }
  }

  @Test
  @Config(sdk = [34], qualifiers = "w411dp-h915dp")
  fun `lockedScreen_liveSenseService_promptsChoiceNotificationAndResumesAfterReadAloud`(): Unit = kotlinx.coroutines.runBlocking {
    val app = ApplicationProvider.getApplicationContext<Application>()
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
    com.example.util.AppPreferencesManager.setNotifySummaries(app, true)
    com.example.util.AppPreferencesManager.setLockScreenAccessEnabled(app, true)
    com.example.util.AppPreferencesManager.setWakeWordEnabled(app, false)
    ListeningStateManager.initRepository(app)
    ListeningStateManager.getRepository(app).clearAll()
    ListeningStateManager.clearTranscript()
    ListeningStateManager.setUiInForeground(false)
    ListeningStateManager.setAutoReadAloud(true)
    com.example.util.TtsManager.stop()
    Shadows.shadowOf(app).grantPermissions(
      android.Manifest.permission.RECORD_AUDIO,
      android.Manifest.permission.POST_NOTIFICATIONS
    )

    val keyguardManager = app.getSystemService(Context.KEYGUARD_SERVICE) as android.app.KeyguardManager
    Shadows.shadowOf(keyguardManager).setKeyguardLocked(true)
    val powerManager = app.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
    Shadows.shadowOf(powerManager).setIsInteractive(false)
    val notificationManager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    val shadowNm = Shadows.shadowOf(notificationManager)
    notificationManager.cancelAll()

    val controller = Robolectric.buildService(com.example.service.DoubtSenseListeningService::class.java)
    val service = controller.create().get()
    val shadowApp = Shadows.shadowOf(app)

    try {
      val startIntent = android.content.Intent(app, com.example.service.DoubtSenseListeningService::class.java).apply {
        action = com.example.service.DoubtSenseListeningService.ACTION_START
      }
      service.onStartCommand(startIntent, 0, 1)

      val resultsBundle = android.os.Bundle().apply {
        putStringArrayList(
          android.speech.SpeechRecognizer.RESULTS_RECOGNITION,
          arrayListOf("I am confused about how ATP synthase works in mitochondria")
        )
      }
      service.onResults(resultsBundle)

      composeTestRule.waitUntil(timeoutMillis = 10_000L) {
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        ListeningStateManager.latestDetectedDoubt.value != null && !ListeningStateManager.isAnalyzing.value
      }

      val doubt = ListeningStateManager.latestDetectedDoubt.value!!
      val notifId = NotificationHelper.doubtNotificationId(doubt.id)
      val lockNotif = shadowNm.getNotification(notifId)
      assertNotNull("Expected lock-screen choice notification", lockNotif)
      assertEquals(android.app.Notification.VISIBILITY_PUBLIC, lockNotif!!.visibility)
      assertEquals("Display Answer", lockNotif.actions[0].title.toString())
      assertEquals("Read Aloud", lockNotif.actions[1].title.toString())
      assertFalse(com.example.util.TtsManager.isSpeaking.value)

      // Execute Read Aloud while phone stays locked -> speaks TTS then resumes Live Sense mic
      shadowApp.clearStartedServices()
      val readIntent = Shadows.shadowOf(lockNotif.actions[1].actionIntent).savedIntent
      com.example.receiver.LockScreenDoubtActionReceiver().onReceive(app, readIntent)
      composeTestRule.waitUntil(timeoutMillis = 6_000L) {
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        com.example.util.TtsManager.isSpeaking.value &&
          com.example.util.TtsManager.currentlySpeakingDoubtId.value == doubt.id
      }

      com.example.util.TtsManager.stop()
      composeTestRule.waitUntil(timeoutMillis = 6_000L) {
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        var foundResume = false
        while (true) {
          val svc = shadowApp.nextStartedService ?: break
          if (svc.action == com.example.service.DoubtSenseListeningService.ACTION_RESUME_SILENT) {
            foundResume = true
            break
          }
        }
        foundResume
      }
    } finally {
      com.example.util.TtsManager.stop()
      controller.destroy()
      Shadows.shadowOf(keyguardManager).setKeyguardLocked(false)
      Shadows.shadowOf(powerManager).setIsInteractive(true)
      notificationManager.cancelAll()
      ListeningStateManager.stopListening(app)
      ListeningStateManager.clearTranscript()
    }
  }

  @Test
  @Config(sdk = [34], qualifiers = "w411dp-h915dp")
  fun `settingsScreen_adjustsSpeechDetectionSensitivityAndSelectsCustomAiPersona`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
    ListeningStateManager.initRepository(app)
    ListeningStateManager.refreshWakePowerPolicy(app)

    composeTestRule.setContent {
      MyApplicationTheme {
        SettingsScreen()
      }
    }
    composeTestRule.waitForIdle()

    // 1. Adjust Speech Detection Sensitivity presets
    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(hasTestTag("speech_sensitivity_card"))
    composeTestRule.onNodeWithTag("speech_sensitivity_badge")
      .performScrollTo()
      .assertTextContains("Balanced", substring = true)

    composeTestRule.onNodeWithTag("speech_sensitivity_preset_HIGH").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    assertEquals(0.90f, com.example.util.AppPreferencesManager.speechDetectionSensitivity.value, 0.01f)
    composeTestRule.onNodeWithTag("speech_sensitivity_badge")
      .assertTextContains("High • 90%", substring = true)

    composeTestRule.onNodeWithTag("speech_sensitivity_preset_FOCUSED").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    assertEquals(0.30f, com.example.util.AppPreferencesManager.speechDetectionSensitivity.value, 0.01f)
    composeTestRule.onNodeWithTag("speech_sensitivity_badge")
      .assertTextContains("Focused • 30%", substring = true)

    // 2. Select built-in AI Persona and verify preview updates
    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(hasTestTag("ai_persona_settings_card"))
    composeTestRule.onNodeWithTag("ai_persona_chip_CONCISE_ENGINEER").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    assertEquals(
      com.example.util.AiPersonaPreset.CONCISE_ENGINEER,
      com.example.util.AppPreferencesManager.aiPersona.value
    )
    composeTestRule.onNodeWithTag("active_ai_persona_badge")
      .assertTextContains("Concise Engineer", substring = true)

    // 3. Switch to Custom Persona, validate error handling, then save custom instructions
    composeTestRule.onNodeWithTag("ai_persona_chip_CUSTOM").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("custom_persona_editor").performScrollTo().assertIsDisplayed()

    composeTestRule.onNodeWithTag("custom_persona_prompt_input").performScrollTo().performTextReplacement("hi")
    composeTestRule.onNodeWithTag("save_custom_persona_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("custom_persona_error").performScrollTo().assertIsDisplayed()

    composeTestRule.onNodeWithTag("custom_persona_name_input").performScrollTo().performTextReplacement("Exam Coach")
    composeTestRule.onNodeWithTag("custom_persona_prompt_input")
      .performScrollTo()
      .performTextReplacement("Give short formulas and a quick comprehension check.")
    composeTestRule.onNodeWithTag("save_custom_persona_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()

    // 4. Re-initialize preferences from SharedPreferences to verify durable persistence
    com.example.util.AppPreferencesManager.init(app)
    assertEquals(0.30f, com.example.util.AppPreferencesManager.speechDetectionSensitivity.value, 0.01f)
    assertEquals(
      com.example.util.AiPersonaPreset.CUSTOM,
      com.example.util.AppPreferencesManager.aiPersona.value
    )
    assertEquals("Exam Coach", com.example.util.AppPreferencesManager.customPersonaName.value)
    assertEquals(
      "Give short formulas and a quick comprehension check.",
      com.example.util.AppPreferencesManager.customPersonaPrompt.value
    )
    assertTrue(com.example.util.AppPreferencesManager.activePersonaInstruction().contains("Exam Coach"))
  }

  @Test
  @Config(sdk = [34], qualifiers = "w411dp-h915dp")
  fun `lockedScreen_nicknameSwitchOnAndSpokenCommentsExecuteThroughService`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
    com.example.util.AppPreferencesManager.setWakeNickname(app, "Nova")
    com.example.util.AppPreferencesManager.setWakeWordEnabled(app, true)
    com.example.util.AppPreferencesManager.setLockScreenAccessEnabled(app, true)
    com.example.util.AppPreferencesManager.setThemeMode(app, com.example.util.ThemeMode.LIGHT)
    com.example.util.AppPreferencesManager.setSpeechSensitivityPreset(
      app,
      com.example.util.SpeechSensitivityPreset.BALANCED
    )
    ListeningStateManager.initRepository(app)
    ListeningStateManager.clearTranscript()
    ListeningStateManager.dismissWakeActivationBanner()
    ListeningStateManager.resetWakeCooldownForTesting()
    ListeningStateManager.setUiInForeground(false)
    ListeningStateManager.setFactCheckingMode(false)
    ListeningStateManager.selectOperatingMode(app, com.example.ai.OperatingMode.PERSONAL_LEARNING)
    com.example.util.TtsManager.stop()
    Shadows.shadowOf(app).grantPermissions(
      android.Manifest.permission.RECORD_AUDIO,
      android.Manifest.permission.POST_NOTIFICATIONS
    )

    val keyguardManager = app.getSystemService(Context.KEYGUARD_SERVICE) as android.app.KeyguardManager
    Shadows.shadowOf(keyguardManager).setKeyguardLocked(true)
    val powerManager = app.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
    Shadows.shadowOf(powerManager).setIsInteractive(false)
    val notificationManager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    notificationManager.cancelAll()

    val controller = Robolectric.buildService(com.example.service.DoubtSenseListeningService::class.java)
    val service = controller.create().get()
    val shadowApp = Shadows.shadowOf(app)

    fun sendSpeechResult(phrase: String) {
      val bundle = android.os.Bundle().apply {
        putStringArrayList(
          android.speech.SpeechRecognizer.RESULTS_RECOGNITION,
          arrayListOf(phrase)
        )
      }
      service.onResults(bundle)
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
    }

    try {
      // 1. Start service in Wake Standby mode while phone screen is locked
      val standbyIntent = android.content.Intent(app, com.example.service.DoubtSenseListeningService::class.java).apply {
        action = com.example.service.DoubtSenseListeningService.ACTION_START_WAKE_STANDBY
      }
      service.onStartCommand(standbyIntent, 0, 1)
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()

      // 2. Call nickname to SWITCH ON Live Sense while phone is locked
      shadowApp.clearNextStartedActivities()
      shadowApp.clearStartedServices()
      ListeningStateManager.resetWakeCooldownForTesting()
      sendSpeechResult("Hey Nova, switch on live sense")

      val launched = shadowApp.nextStartedActivity
      assertNotNull("Expected nickname switch-on while locked to launch MainActivity", launched)
      assertTrue(launched!!.getBooleanExtra(com.example.MainActivity.EXTRA_WAKE_FROM_LOCKED, false))

      val startServiceIntent = shadowApp.nextStartedService
      assertNotNull("Expected switch-on command to start foreground listening service", startServiceIntent)
      assertEquals(com.example.service.DoubtSenseListeningService.ACTION_START, startServiceIntent!!.action)
      service.onStartCommand(startServiceIntent, 0, 2)
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      assertEquals(com.example.service.ListeningState.LISTENING, ListeningStateManager.listeningState.value)

      // 3. Issue spoken action comments via nickname while locked
      ListeningStateManager.resetWakeCooldownForTesting()
      sendSpeechResult("Hey Nova, switch to dark mode")
      assertEquals(com.example.util.ThemeMode.DARK, com.example.util.AppPreferencesManager.themeMode.value)

      ListeningStateManager.resetWakeCooldownForTesting()
      sendSpeechResult("Hey Nova, turn on fact check")
      assertTrue(ListeningStateManager.factCheckingMode.value)

      ListeningStateManager.resetWakeCooldownForTesting()
      sendSpeechResult("Hey Nova, high sensitivity")
      assertEquals(0.90f, com.example.util.AppPreferencesManager.speechDetectionSensitivity.value, 0.01f)

      // 4. Even with wakeWordEnabled turned OFF while actively listening, calling nickname executes action comment
      com.example.util.AppPreferencesManager.setWakeWordEnabled(app, false)
      ListeningStateManager.onUtteranceFinalized(
        utterance = "Why does convection circulate warm air?",
        context = app,
        isExplicitQuery = true
      )
      composeTestRule.waitUntil(timeoutMillis = 8_000L) {
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        ListeningStateManager.latestDetectedDoubt.value != null && !ListeningStateManager.isAnalyzing.value
      }

      sendSpeechResult("Hey Nova, read the answer aloud")
      assertTrue(
        "Expected spoken read-aloud comment via nickname to speak answer on lock screen",
        com.example.util.TtsManager.isSpeaking.value
      )

      // 5. Re-enable wake word, switch on Answers via nickname while locked, then silence-stop without waking activity
      com.example.util.AppPreferencesManager.setWakeWordEnabled(app, true)
      shadowApp.clearStartedServices()
      ListeningStateManager.resetWakeCooldownForTesting()
      sendSpeechResult("Hey Nova, turn on answers")
      val answerServiceIntent = shadowApp.nextStartedService
      assertNotNull(answerServiceIntent)
      assertEquals(
        com.example.service.DoubtSenseListeningService.ACTION_START_ANSWER_LISTENING,
        answerServiceIntent!!.action
      )
      assertTrue(ListeningStateManager.answerMicActive.value)

      shadowApp.clearNextStartedActivities()
      ListeningStateManager.resetWakeCooldownForTesting()
      sendSpeechResult("Hey Nova, switch off")
      assertFalse(ListeningStateManager.answerMicActive.value)
      org.junit.Assert.assertNull(
        "Silent stop command must not pop MainActivity over lock screen",
        shadowApp.nextStartedActivity
      )
    } finally {
      com.example.util.TtsManager.stop()
      controller.destroy()
      Shadows.shadowOf(keyguardManager).setKeyguardLocked(false)
      Shadows.shadowOf(powerManager).setIsInteractive(true)
      notificationManager.cancelAll()
      ListeningStateManager.stopWakeWordStandby(app, playStopCue = false)
      ListeningStateManager.stopListening(app)
      ListeningStateManager.clearTranscript()
      ListeningStateManager.dismissWakeActivationBanner()
    }
  }

  @Test
  @Config(sdk = [34], qualifiers = "w411dp-h915dp")
  fun `settingsScreen_customizesTriggerKeywordAliasesGreetingRuleAndReset`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    app.getSharedPreferences("doubtsense_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    com.example.util.AppPreferencesManager.init(app)
    ListeningStateManager.initRepository(app)
    ListeningStateManager.clearTranscript()
    ListeningStateManager.dismissWakeActivationBanner()
    ListeningStateManager.resetWakeCooldownForTesting()
    Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.RECORD_AUDIO)

    composeTestRule.setContent {
      MyApplicationTheme {
        SettingsScreen()
      }
    }
    composeTestRule.waitForIdle()

    // 1. Customize primary trigger keyword / nickname
    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(hasTestTag("wake_nickname_input"))
    composeTestRule.onNodeWithTag("wake_nickname_input").performScrollTo().performTextReplacement("Orion")
    composeTestRule.onNodeWithTag("save_wake_nickname_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()

    assertEquals("Orion", com.example.util.AppPreferencesManager.wakeNickname.value)
    composeTestRule.onNodeWithTag("active_trigger_keyword_badge")
      .performScrollTo()
      .assertTextContains("Orion", substring = true)

    // 2. Add custom extra trigger keywords and validate duplicate handling
    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(hasTestTag("wake_alias_keywords_card"))
    composeTestRule.onNodeWithTag("wake_alias_input").performScrollTo().performTextReplacement("Professor")
    composeTestRule.onNodeWithTag("add_wake_alias_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("wake_alias_input").performScrollTo().performTextReplacement("Coach")
    composeTestRule.onNodeWithTag("add_wake_alias_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()

    assertEquals(listOf("Professor", "Coach"), com.example.util.AppPreferencesManager.customTriggerKeywords.value)

    composeTestRule.onNodeWithTag("wake_alias_input").performScrollTo().performTextReplacement("Coach")
    composeTestRule.onNodeWithTag("add_wake_alias_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("wake_alias_error").performScrollTo().assertIsDisplayed()

    // 3. Enable "Require Greeting Prefix" toggle
    composeTestRule.onNodeWithTag("wake_require_greeting_switch").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    assertTrue(com.example.util.AppPreferencesManager.requireWakeGreetingPrefix.value)

    // 4. Verify durable SharedPreferences persistence across re-initialization
    com.example.util.AppPreferencesManager.init(app)
    assertEquals("Orion", com.example.util.AppPreferencesManager.wakeNickname.value)
    assertEquals(listOf("Professor", "Coach"), com.example.util.AppPreferencesManager.customTriggerKeywords.value)
    assertTrue(com.example.util.AppPreferencesManager.requireWakeGreetingPrefix.value)

    // 5. Remove an alias chip and test activating the app using the remaining alternate keyword
    composeTestRule.onNodeWithTag("wake_alias_chip_Coach").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    assertEquals(listOf("Professor"), com.example.util.AppPreferencesManager.customTriggerKeywords.value)

    // Standalone "orion" must be ignored while requireWakeGreetingPrefix == true
    ListeningStateManager.resetWakeCooldownForTesting()
    assertFalse(
      ListeningStateManager.checkAndHandleWakeUtterance(
        utterance = "I looked at the Orion constellation",
        context = app,
        isPartial = false
      )
    )

    // Greeting-prefixed custom extra keyword ("Hey Professor...") activates the app cleanly
    val shadowApp = Shadows.shadowOf(app)
    shadowApp.clearNextStartedActivities()
    ListeningStateManager.resetWakeCooldownForTesting()
    assertTrue(
      ListeningStateManager.checkAndHandleWakeUtterance(
        utterance = "Hey Professor, in answers what is entropy",
        context = app,
        isPartial = false
      )
    )
    assertEquals("Professor", ListeningStateManager.wakeActivationBanner.value?.nickname)
    ListeningStateManager.pendingAnswerQuery.value?.let {
      ListeningStateManager.consumePendingAnswerQuery(it.id)
    }

    // 6. Verify active trigger badge shows +1 extra, then reset back to default trigger keyword settings
    composeTestRule.onNodeWithTag("settings_list")
      .performScrollToNode(hasTestTag("wake_word_settings_card"))
    composeTestRule.onNodeWithTag("active_trigger_keyword_badge")
      .performScrollTo()
      .assertTextContains("+1 extra", substring = true)
    composeTestRule.onNodeWithTag("reset_wake_nickname_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    assertEquals(
      com.example.util.AppPreferencesManager.DEFAULT_WAKE_NICKNAME,
      com.example.util.AppPreferencesManager.wakeNickname.value
    )
    assertTrue(com.example.util.AppPreferencesManager.customTriggerKeywords.value.isEmpty())
    assertFalse(com.example.util.AppPreferencesManager.requireWakeGreetingPrefix.value)

    ListeningStateManager.stopWakeWordStandby(app, playStopCue = false)
    ListeningStateManager.dismissWakeActivationBanner()
    ListeningStateManager.clearTranscript()
  }
}
