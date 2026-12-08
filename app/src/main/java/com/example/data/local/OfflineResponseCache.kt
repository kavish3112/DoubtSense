package com.example.data.local

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.example.ai.AnswerEngineResult
import com.example.data.model.DoubtItem
import com.example.data.model.VerificationSource
import com.example.util.AppPreferencesManager
import com.example.util.SemanticSearchHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Two-tier local offline cache for previously answered questions:
 * 1) Fast 10-item recent cache in SharedPreferences (`getCachedResults`, preserved for instant startup).
 * 2) Full persistent JSON file cache (`doubtsense_offline_answers.json`, up to 200 answered doubts)
 *    allowing full history browsing, search, and offline question lookup without an internet connection.
 */
object OfflineResponseCache {
    private const val PREFS_NAME = "doubtsense_offline_cache"
    private const val KEY_CACHED_RESULTS = "cached_results_json"
    private const val HISTORY_CACHE_FILE_NAME = "doubtsense_offline_answers.json"
    const val MAX_CACHED_ITEMS = 10
    const val MAX_HISTORY_CACHE_ITEMS = 200
    const val MIN_SEMANTIC_MATCH_SCORE = 2.0

    private val cacheLock = Any()

    private val retiredContextIds = HashSet<Int>()

    @Volatile
    private var cachedAppContextId: Int = 0
    @Volatile
    private var quickMemoryCache: List<AnswerEngineResult>? = null
    @Volatile
    private var historyMemoryCache: List<AnswerEngineResult>? = null
    @Volatile
    private var lastSyncedDoubtsFingerprint: Int = 0

    private val _offlineHistoryFlow = MutableStateFlow<List<AnswerEngineResult>>(emptyList())
    val offlineHistoryFlow: StateFlow<List<AnswerEngineResult>> = _offlineHistoryFlow.asStateFlow()

    private val _quickCacheCountFlow = MutableStateFlow(0)
    val quickCacheCountFlow: StateFlow<Int> = _quickCacheCountFlow.asStateFlow()

    private fun ensureContextScopeLocked(context: Context): Boolean {
        val appCtxId = System.identityHashCode(context.applicationContext)
        if (appCtxId in retiredContextIds) {
            return false
        }
        if (cachedAppContextId != appCtxId) {
            if (cachedAppContextId != 0) {
                retiredContextIds.add(cachedAppContextId)
            }
            cachedAppContextId = appCtxId
            quickMemoryCache = null
            historyMemoryCache = null
            lastSyncedDoubtsFingerprint = 0
        }
        return true
    }

    fun cacheResult(context: Context, result: AnswerEngineResult) {
        if (result.query.isBlank() && result.quickAnswer.isBlank() && result.detailedAnswer.isBlank()) return
        synchronized(cacheLock) {
            if (!ensureContextScopeLocked(context)) return
            val currentQuick = readQuickCacheLocked(context).toMutableList()
            currentQuick.removeAll { matchesSameEntry(it, result) }
            currentQuick.add(0, result)
            val trimmedQuick = currentQuick.take(MAX_CACHED_ITEMS)
            if (trimmedQuick != quickMemoryCache) {
                saveQuickListLocked(context, trimmedQuick)
            }
            _quickCacheCountFlow.value = trimmedQuick.size

            val currentFull = readDiskHistoryLocked(context).toMutableList()
            val existing = currentFull.firstOrNull { matchesSameEntry(it, result) }
            val merged = mergeEntry(existing, result)
            currentFull.removeAll { matchesSameEntry(it, result) }
            currentFull.add(0, merged)
            val trimmedFull = currentFull
                .sortedByDescending { it.timestamp }
                .take(MAX_HISTORY_CACHE_ITEMS)
            if (trimmedFull != historyMemoryCache) {
                saveDiskHistoryLocked(context, trimmedFull)
            }
            _offlineHistoryFlow.value = trimmedFull
        }
    }

    /**
     * Hydrates the persistent offline answer cache from Room [DoubtItem] records so answers
     * generated in Live Sense, Answer Engine, or synced earlier remain accessible offline.
     */
    fun syncFromDoubts(context: Context, doubts: List<DoubtItem>) {
        val answered = doubts.filter {
            it.doubtSnippet.isNotBlank() && (it.quickAnswer.isNotBlank() || it.detailedAnswer.isNotBlank())
        }
        if (answered.isEmpty()) return

        var fp = answered.size
        for (d in answered) {
            fp = 31 * fp + d.id.hashCode()
            fp = 31 * fp + d.timestamp.hashCode()
            fp = 31 * fp + d.isStarred.hashCode()
            fp = 31 * fp + d.customTag.hashCode()
            fp = 31 * fp + d.oneSentenceSummary.hashCode()
            fp = 31 * fp + d.quickAnswer.hashCode()
        }

        synchronized(cacheLock) {
            if (!ensureContextScopeLocked(context)) return
            if (fp == lastSyncedDoubtsFingerprint && historyMemoryCache != null) {
                return
            }

            val existingFull = readDiskHistoryLocked(context).toMutableList()
            var changed = false
            answered.forEach { doubt ->
                val incoming = AnswerEngineResult.fromDoubtItem(doubt)
                val idx = existingFull.indexOfFirst { matchesSameEntry(it, incoming) }
                if (idx >= 0) {
                    val merged = mergeEntry(existingFull[idx], incoming)
                    if (merged != existingFull[idx]) {
                        existingFull[idx] = merged
                        changed = true
                    }
                } else {
                    existingFull.add(incoming)
                    changed = true
                }
            }
            val sortedFull = existingFull
                .sortedByDescending { it.timestamp }
                .take(MAX_HISTORY_CACHE_ITEMS)

            if (changed || _offlineHistoryFlow.value.size != sortedFull.size) {
                if (changed) {
                    saveDiskHistoryLocked(context, sortedFull)
                } else {
                    historyMemoryCache = sortedFull
                }
                _offlineHistoryFlow.value = sortedFull
            }

            // Keep the 10-item quick cache synchronized if it has fewer items than available
            val existingQuick = readQuickCacheLocked(context)
            if (existingQuick.size < MAX_CACHED_ITEMS && sortedFull.isNotEmpty()) {
                val mergedQuick = (existingQuick + sortedFull)
                    .distinctBy { normalizeQueryKey(it) }
                    .take(MAX_CACHED_ITEMS)
                if (mergedQuick != existingQuick) {
                    saveQuickListLocked(context, mergedQuick)
                    _quickCacheCountFlow.value = mergedQuick.size
                }
            }
            lastSyncedDoubtsFingerprint = fp
        }
    }

    fun getCachedResults(context: Context): List<AnswerEngineResult> {
        synchronized(cacheLock) {
            if (!ensureContextScopeLocked(context)) return emptyList()
            val list = readQuickCacheLocked(context)
            if (_quickCacheCountFlow.value != list.size) {
                _quickCacheCountFlow.value = list.size
            }
            return list
        }
    }

    fun getAllCachedHistory(context: Context): List<AnswerEngineResult> {
        synchronized(cacheLock) {
            if (!ensureContextScopeLocked(context)) return emptyList()
            val disk = readDiskHistoryLocked(context)
            val quick = readQuickCacheLocked(context)
            val merged = buildList {
                val seen = HashSet<String>()
                (disk + quick).sortedByDescending { it.timestamp }.forEach { item ->
                    val key = normalizeQueryKey(item)
                    if (seen.add(key)) add(item)
                }
            }.take(MAX_HISTORY_CACHE_ITEMS)
            if (_offlineHistoryFlow.value != merged) {
                _offlineHistoryFlow.value = merged
            }
            if (_quickCacheCountFlow.value != quick.size) {
                _quickCacheCountFlow.value = quick.size
            }
            return merged
        }
    }

    fun findBestCachedMatch(
        context: Context,
        query: String,
        additionalLocalDoubts: List<DoubtItem> = emptyList(),
        minSemanticScore: Double = MIN_SEMANTIC_MATCH_SCORE
    ): AnswerEngineResult? {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) return null

        val cachedPool = getAllCachedHistory(context)
        val extraPool = additionalLocalDoubts
            .filter { it.doubtSnippet.isNotBlank() && (it.quickAnswer.isNotBlank() || it.detailedAnswer.isNotBlank()) }
            .map { AnswerEngineResult.fromDoubtItem(it) }

        val combined = buildList {
            val seen = HashSet<String>()
            (cachedPool + extraPool).forEach { item ->
                val key = normalizeQueryKey(item)
                if (seen.add(key)) add(item)
            }
        }
        if (combined.isEmpty()) return null

        val exact = combined.firstOrNull { it.query.trim().equals(cleanQuery, ignoreCase = true) }
        if (exact != null) return exact

        val scored = combined.mapNotNull { item ->
            val text = "${item.query} ${item.topic} ${item.subject} ${item.quickAnswer} ${item.keyConcepts.joinToString(" ")}"
            val score = SemanticSearchHelper.scoreMatch(text, cleanQuery)
            if (score >= minSemanticScore) item to score else null
        }.sortedByDescending { it.second }

        return scored.firstOrNull()?.first
    }

    fun removeCachedByDoubtId(context: Context, doubtId: Long, query: String? = null) {
        val cleanQuery = query?.trim().orEmpty()
        if (doubtId <= 0L && cleanQuery.isBlank()) return
        synchronized(cacheLock) {
            if (!ensureContextScopeLocked(context)) return
            fun shouldRemove(item: AnswerEngineResult): Boolean {
                if (doubtId > 0L && item.doubtId == doubtId) return true
                return cleanQuery.isNotBlank() && item.query.trim().equals(cleanQuery, ignoreCase = true)
            }

            val updatedQuick = readQuickCacheLocked(context).filterNot(::shouldRemove)
            saveQuickListLocked(context, updatedQuick)
            _quickCacheCountFlow.value = updatedQuick.size

            val updatedFull = readDiskHistoryLocked(context).filterNot(::shouldRemove)
            saveDiskHistoryLocked(context, updatedFull)
            _offlineHistoryFlow.value = updatedFull
            lastSyncedDoubtsFingerprint = 0
        }
    }

    fun updateCachedMetadata(
        context: Context,
        doubtId: Long,
        isStarred: Boolean? = null,
        customTag: String? = null,
        oneSentenceSummary: String? = null,
        query: String? = null
    ) {
        val cleanQuery = query?.trim().orEmpty()
        if (doubtId <= 0L && cleanQuery.isBlank()) return
        synchronized(cacheLock) {
            if (!ensureContextScopeLocked(context)) return
            fun matchesTarget(item: AnswerEngineResult): Boolean {
                if (doubtId > 0L && item.doubtId == doubtId) return true
                return cleanQuery.isNotBlank() && item.query.trim().equals(cleanQuery, ignoreCase = true)
            }

            fun patch(list: List<AnswerEngineResult>): List<AnswerEngineResult> = list.map { item ->
                if (matchesTarget(item)) {
                    item.copy(
                        isStarred = isStarred ?: item.isStarred,
                        customTag = customTag ?: item.customTag,
                        oneSentenceSummary = oneSentenceSummary ?: item.oneSentenceSummary
                    )
                } else {
                    item
                }
            }

            val updatedQuick = patch(readQuickCacheLocked(context))
            saveQuickListLocked(context, updatedQuick)

            val updatedFull = patch(readDiskHistoryLocked(context))
            saveDiskHistoryLocked(context, updatedFull)
            _offlineHistoryFlow.value = updatedFull
            lastSyncedDoubtsFingerprint = 0
        }
    }

    fun clearCache(context: Context) {
        synchronized(cacheLock) {
            val newCtxId = System.identityHashCode(context.applicationContext)
            if (cachedAppContextId != 0 && cachedAppContextId != newCtxId) {
                retiredContextIds.add(cachedAppContextId)
            }
            retiredContextIds.remove(newCtxId)
            cachedAppContextId = newCtxId
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_CACHED_RESULTS)
                .apply()
            runCatching { historyCacheFile(context).delete() }
            quickMemoryCache = emptyList()
            historyMemoryCache = emptyList()
            lastSyncedDoubtsFingerprint = 0
            _quickCacheCountFlow.value = 0
            _offlineHistoryFlow.value = emptyList()
        }
    }

    fun isNetworkAvailable(context: Context): Boolean {
        return try {
            val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return true
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return true
            if (android.os.Build.FINGERPRINT.contains("robolectric", ignoreCase = true)) {
                @Suppress("DEPRECATION")
                return cm.activeNetworkInfo?.isConnected == true
            }
            false
        } catch (_: Exception) {
            true
        }
    }

    fun isOfflineActive(context: Context): Boolean {
        return AppPreferencesManager.offlineMode.value || !isNetworkAvailable(context)
    }

    private fun readQuickCacheLocked(context: Context): List<AnswerEngineResult> {
        quickMemoryCache?.let { return it }
        val raw = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_CACHED_RESULTS, null)
        val parsed = if (raw.isNullOrBlank()) emptyList() else parseJsonArray(raw)
        quickMemoryCache = parsed
        return parsed
    }

    private fun saveQuickListLocked(context: Context, items: List<AnswerEngineResult>) {
        val trimmed = items.take(MAX_CACHED_ITEMS)
        quickMemoryCache = trimmed
        val arr = JSONArray()
        trimmed.forEach { arr.put(toJson(it)) }
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CACHED_RESULTS, arr.toString())
            .apply()
    }

    private fun historyCacheFile(context: Context): File {
        return File(context.applicationContext.filesDir, HISTORY_CACHE_FILE_NAME)
    }

    private fun readDiskHistoryLocked(context: Context): List<AnswerEngineResult> {
        historyMemoryCache?.let { return it }
        val file = historyCacheFile(context)
        val parsed = if (!file.exists()) {
            emptyList()
        } else {
            runCatching {
                parseJsonArray(file.readText(Charsets.UTF_8))
            }.getOrDefault(emptyList())
        }
        historyMemoryCache = parsed
        return parsed
    }

    private fun saveDiskHistoryLocked(context: Context, items: List<AnswerEngineResult>) {
        val trimmed = items.take(MAX_HISTORY_CACHE_ITEMS)
        historyMemoryCache = trimmed
        runCatching {
            val target = historyCacheFile(context)
            target.parentFile?.mkdirs()
            val arr = JSONArray()
            trimmed.forEach { arr.put(toJson(it)) }
            val temp = File(target.parentFile, "${HISTORY_CACHE_FILE_NAME}.tmp")
            temp.writeText(arr.toString(), Charsets.UTF_8)
            if (!temp.renameTo(target)) {
                target.writeText(arr.toString(), Charsets.UTF_8)
                temp.delete()
            }
        }
    }

    private fun parseJsonArray(raw: String): List<AnswerEngineResult> {
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    add(fromJson(obj))
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun matchesSameEntry(a: AnswerEngineResult, b: AnswerEngineResult): Boolean {
        if (a.doubtId > 0L && b.doubtId > 0L && a.doubtId == b.doubtId) return true
        return a.query.trim().equals(b.query.trim(), ignoreCase = true)
    }

    private fun normalizeQueryKey(item: AnswerEngineResult): String {
        val q = item.query.trim().lowercase()
        return if (q.isNotBlank()) "q:$q" else "id:${item.doubtId}"
    }

    private fun mergeEntry(existing: AnswerEngineResult?, incoming: AnswerEngineResult): AnswerEngineResult {
        if (existing == null) return incoming
        return incoming.copy(
            doubtId = if (incoming.doubtId > 0L) incoming.doubtId else existing.doubtId,
            isStarred = incoming.isStarred || existing.isStarred,
            customTag = incoming.customTag.ifBlank { existing.customTag },
            oneSentenceSummary = incoming.oneSentenceSummary.ifBlank { existing.oneSentenceSummary },
            sources = incoming.sources.ifEmpty { existing.sources },
            keyConcepts = incoming.keyConcepts.ifEmpty { existing.keyConcepts },
            smartReplies = incoming.smartReplies.ifEmpty { existing.smartReplies }
        )
    }

    private fun toJson(item: AnswerEngineResult): JSONObject {
        val conceptsArr = JSONArray()
        item.keyConcepts.forEach { conceptsArr.put(it) }

        val sourcesArr = JSONArray()
        item.sources.forEach { src ->
            sourcesArr.put(
                JSONObject().apply {
                    put("title", src.title)
                    put("url", src.url)
                    put("excerpt", src.excerpt)
                }
            )
        }

        val repliesArr = JSONArray()
        item.smartReplies.forEach { repliesArr.put(it) }

        return JSONObject().apply {
            put("doubtId", item.doubtId)
            put("query", item.query)
            put("subject", item.subject)
            put("topic", item.topic)
            put("quickAnswer", item.quickAnswer)
            put("detailedAnswer", item.detailedAnswer)
            put("keyConcepts", conceptsArr)
            put("confidence", item.confidence.toDouble())
            put("groundingLabel", item.groundingLabel)
            put("isFactChecked", item.isFactChecked)
            put("verificationStatus", item.verificationStatus)
            put("sources", sourcesArr)
            put("capturedViaVoice", item.capturedViaVoice)
            put("timestamp", item.timestamp)
            put("customTag", item.customTag)
            put("isStarred", item.isStarred)
            put("oneSentenceSummary", item.oneSentenceSummary)
            put("responseLanguage", item.responseLanguage)
            put("smartReplies", repliesArr)
        }
    }

    private fun fromJson(obj: JSONObject): AnswerEngineResult {
        val concepts = buildList {
            val arr = obj.optJSONArray("keyConcepts")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i)
                    if (v.isNotBlank()) add(v)
                }
            }
        }
        val sources = buildList {
            val arr = obj.optJSONArray("sources")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val s = arr.optJSONObject(i) ?: continue
                    add(
                        VerificationSource(
                            title = s.optString("title"),
                            url = s.optString("url"),
                            excerpt = s.optString("excerpt")
                        )
                    )
                }
            }
        }
        val smartReplies = buildList {
            val arr = obj.optJSONArray("smartReplies")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i)
                    if (v.isNotBlank()) add(v)
                }
            }
        }
        return AnswerEngineResult(
            doubtId = obj.optLong("doubtId", 0L),
            query = obj.optString("query"),
            subject = obj.optString("subject", "General Knowledge"),
            topic = obj.optString("topic", "Cached Answer"),
            quickAnswer = obj.optString("quickAnswer"),
            detailedAnswer = obj.optString("detailedAnswer"),
            keyConcepts = concepts,
            confidence = obj.optDouble("confidence", 0.85).toFloat(),
            groundingLabel = obj.optString("groundingLabel", "Offline Cache"),
            isFactChecked = obj.optBoolean("isFactChecked", false),
            verificationStatus = obj.optString("verificationStatus", "Offline Cached Response"),
            sources = sources,
            capturedViaVoice = obj.optBoolean("capturedViaVoice", false),
            timestamp = obj.optLong("timestamp", System.currentTimeMillis()),
            customTag = obj.optString("customTag", "Education"),
            isStarred = obj.optBoolean("isStarred", false),
            oneSentenceSummary = obj.optString("oneSentenceSummary", ""),
            responseLanguage = obj.optString("responseLanguage", "English"),
            smartReplies = smartReplies
        )
    }
}
