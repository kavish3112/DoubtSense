package com.example.util

import android.Manifest
import android.app.ActivityOptions
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.receiver.ExportReminderReceiver

object NotificationHelper {
    const val CHANNEL_LISTENING_ID = "doubtsense_listening_channel"
    const val CHANNEL_ANSWERS_ID = "doubtsense_answers_channel"
    const val CHANNEL_EXPORT_REMINDERS_ID = "doubtsense_export_reminders_channel"
    const val CHANNEL_WAKE_ACTIVATION_ID = "doubtsense_wake_channel"
    const val NOTIFICATION_LISTENING_ID = 1001
    const val NOTIFICATION_WAKE_WORD_ID = 1002
    const val NOTIFICATION_WAKE_RESUME_ID = 1003
    const val NOTIFICATION_ANSWER_BASE_ID = 2000
    const val NOTIFICATION_EXPORT_REMINDER_ID = 3001

    const val ACTION_STOP = "com.example.doubtsense.ACTION_STOP"
    const val ACTION_PAUSE = "com.example.doubtsense.ACTION_PAUSE"
    const val ACTION_RESUME = "com.example.doubtsense.ACTION_RESUME"
    const val EXTRA_DOUBT_ID = "extra_doubt_id"
    const val EXTRA_DOUBT_TOPIC = "extra_doubt_topic"
    const val EXTRA_DOUBT_ANSWER = "extra_doubt_answer"
    const val EXTRA_OPEN_HISTORY = "extra_open_history"

    fun createNotificationChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            val listeningChannel = NotificationChannel(
                CHANNEL_LISTENING_ID,
                "DoubtSense Active Listening",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows persistent status while DoubtSense is actively listening in background"
                setShowBadge(false)
            }

            val answersChannel = NotificationChannel(
                CHANNEL_ANSWERS_ID,
                "Doubt Answers & Explanations",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerts when a doubt is detected and an answer is ready"
                enableVibration(true)
                setShowBadge(true)
            }

            val exportRemindersChannel = NotificationChannel(
                CHANNEL_EXPORT_REMINDERS_ID,
                "Backup & Export Reminders",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Periodic reminders to export and back up your conversation history"
                setShowBadge(true)
            }

            val wakeChannel = NotificationChannel(
                CHANNEL_WAKE_ACTIVATION_ID,
                "DoubtSense Voice Wake Activation",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerts and opens DoubtSense when you call its custom nickname"
                enableVibration(true)
                setShowBadge(true)
            }

            manager.createNotificationChannel(listeningChannel)
            manager.createNotificationChannel(answersChannel)
            manager.createNotificationChannel(exportRemindersChannel)
            manager.createNotificationChannel(wakeChannel)
        }
    }

    fun buildListeningNotification(
        context: Context,
        isPaused: Boolean,
        transcriptSnippet: String? = null,
        wakeNickname: String? = null,
        isWakeStandbyOnly: Boolean = false,
        targetSection: VoiceTargetSection = VoiceTargetSection.LIVE_SENSE,
        isPowerSaverIdleThrottled: Boolean = false,
        awaitingWakeFollowUp: Boolean = false
    ): Notification {
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (targetSection == VoiceTargetSection.ANSWERS) {
                putExtra(MainActivity.EXTRA_SHORTCUT_ACTION, MainActivity.ACTION_SHORTCUT_NEW_DOUBT)
            }
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(context, com.example.service.DoubtSenseListeningService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            context,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val toggleActionIntent = Intent(context, com.example.service.DoubtSenseListeningService::class.java).apply {
            action = if (isPaused) ACTION_RESUME else ACTION_PAUSE
        }
        val togglePending = PendingIntent.getService(
            context,
            2,
            toggleActionIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cleanNick = wakeNickname?.trim().orEmpty()
        val lockNote = if (AppPreferencesManager.lockScreenAccessEnabled.value) {
            " (works even when locked)"
        } else {
            ""
        }
        val powerNote = if (isPowerSaverIdleThrottled) " • Power Saver Idle" else ""
        val statusText = when {
            isPaused -> "Listening paused. Tap Resume to continue monitoring."
            awaitingWakeFollowUp -> "Awakened${if (cleanNick.isNotBlank()) " by \"$cleanNick\"" else ""} — speak your question now$lockNote."
            !transcriptSnippet.isNullOrBlank() -> "Hearing: \"$transcriptSnippet\""
            isWakeStandbyOnly && cleanNick.isNotBlank() ->
                "Wake standby (${targetSection.label}) — say \"$cleanNick\" anytime$lockNote$powerNote."
            targetSection == VoiceTargetSection.ANSWERS && cleanNick.isNotBlank() ->
                "Answer mic active — speak doubts or call \"$cleanNick\"$lockNote$powerNote."
            targetSection == VoiceTargetSection.ANSWERS ->
                "Answer mic active — speak your doubt anytime$lockNote$powerNote."
            cleanNick.isNotBlank() ->
                "Live Sense active — listening for doubts & \"$cleanNick\"$lockNote$powerNote."
            else -> "Live Sense actively listening for doubts$lockNote$powerNote..."
        }

        val toggleTitle = if (isPaused) "Resume" else "Pause"
        val titleText = when {
            isPaused -> "DoubtSense: Paused"
            awaitingWakeFollowUp -> "DoubtSense: Speak Your Doubt..."
            isWakeStandbyOnly && cleanNick.isNotBlank() ->
                if (isPowerSaverIdleThrottled) "DoubtSense Wake Power Saver (\"$cleanNick\")"
                else "DoubtSense Wake Ready (\"$cleanNick\")"
            targetSection == VoiceTargetSection.ANSWERS -> "DoubtSense: Answers Mic Active"
            else -> "DoubtSense: Live Sense Listening"
        }

        return NotificationCompat.Builder(context, CHANNEL_LISTENING_ID)
            .setSmallIcon(R.drawable.doubtsense_logo)
            .setContentTitle(titleText)
            .setContentText(statusText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(statusText))
            .setContentIntent(pendingIntent)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, toggleTitle, togglePending)
            .addAction(0, "Stop", stopPending)
            .build()
    }

    fun showWakeWordActivatedNotification(
        context: Context,
        nickname: String,
        inlineCommand: String,
        launchIntent: Intent,
        targetSection: VoiceTargetSection = VoiceTargetSection.LIVE_SENSE,
        useFullScreenIntent: Boolean = false
    ) {
        createNotificationChannels(context)
        val pendingIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            @Suppress("DEPRECATION")
            val options = ActivityOptions.makeBasic().apply {
                setPendingIntentCreatorBackgroundActivityStartMode(
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                )
            }
            PendingIntent.getActivity(
                context,
                NOTIFICATION_WAKE_WORD_ID,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                options.toBundle()
            )
        } else {
            PendingIntent.getActivity(
                context,
                NOTIFICATION_WAKE_WORD_ID,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        val body = if (inlineCommand.isNotBlank()) {
            "[${targetSection.label}] Answering: \"$inlineCommand\""
        } else {
            "DoubtSense (${targetSection.label}) is awake and ready for your question."
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_WAKE_ACTIVATION_ID)
            .setSmallIcon(R.drawable.doubtsense_logo)
            .setContentTitle("Awakened by \"$nickname\"")
            .setContentText(body)
            .setContentIntent(pendingIntent)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)

        if (useFullScreenIntent) {
            builder
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setFullScreenIntent(pendingIntent, true)
        }

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_WAKE_WORD_ID, builder.build())
    }

    fun showWakeResumePromptNotification(context: Context, nickname: String) {
        createNotificationChannels(context)
        val resumeIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_RESUME_WAKE_STANDBY, true)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            NOTIFICATION_WAKE_RESUME_ID,
            resumeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val cleanNick = nickname.ifBlank { AppPreferencesManager.DEFAULT_WAKE_NICKNAME }
        val title = context.getString(R.string.wake_resume_notif_title)
        val body = context.getString(R.string.wake_resume_notif_body, cleanNick)
        val actionLabel = context.getString(R.string.wake_resume_notif_action)

        val notification = NotificationCompat.Builder(context, CHANNEL_WAKE_ACTIVATION_ID)
            .setSmallIcon(R.drawable.doubtsense_logo)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(pendingIntent)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .addAction(0, actionLabel, pendingIntent)
            .build()

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        try {
            manager.notify(NOTIFICATION_WAKE_RESUME_ID, notification)
        } catch (_: SecurityException) {
        }
    }

    fun showDoubtAnswerNotification(
        context: Context,
        doubtId: Long,
        topic: String,
        quickAnswer: String,
        doubtSnippet: String
    ) {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_DOUBT_ID, doubtId)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            doubtId.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val summaryText = "💡 $topic: $quickAnswer"

        val notification = NotificationCompat.Builder(context, CHANNEL_ANSWERS_ID)
            .setSmallIcon(R.drawable.doubtsense_logo)
            .setContentTitle("💡 Answer: $topic")
            .setContentText(quickAnswer)
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .setBigContentTitle("💡 $topic")
                    .setSummaryText("Doubt Answer")
                    .bigText("Doubt: \"$doubtSnippet\"\n\n$quickAnswer")
            )
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        try {
            manager.notify((NOTIFICATION_ANSWER_BASE_ID + (doubtId % 1000)).toInt(), notification)
        } catch (_: SecurityException) {
        }
    }

    fun doubtNotificationId(doubtId: Long): Int =
        (NOTIFICATION_ANSWER_BASE_ID + (doubtId % 1000)).toInt()

    fun cancelDoubtNotification(context: Context, doubtId: Long) {
        if (doubtId <= 0L) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.cancel(doubtNotificationId(doubtId))
    }

    /**
     * Posts a public high-priority notification when a doubt is sensed while the device screen
     * is off/locked or the app is minimized, asking the user whether to display the answer on
     * screen or read the answer aloud.
     */
    fun showLockScreenDoubtPromptNotification(
        context: Context,
        doubtId: Long,
        topic: String,
        quickAnswer: String,
        doubtSnippet: String,
        isDeviceLocked: Boolean = true
    ) {
        createNotificationChannels(context)
        val notificationId = doubtNotificationId(doubtId)

        val displayIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_DOUBT_ID, doubtId)
            putExtra(MainActivity.EXTRA_WAKE_FROM_LOCKED, isDeviceLocked)
            putExtra(MainActivity.EXTRA_DISPLAY_LOCKED_ANSWER, true)
        }
        val displayPendingIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            @Suppress("DEPRECATION")
            val options = ActivityOptions.makeBasic().apply {
                setPendingIntentCreatorBackgroundActivityStartMode(
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                )
            }
            PendingIntent.getActivity(
                context,
                (NOTIFICATION_ANSWER_BASE_ID * 10 + (doubtId % 1000)).toInt(),
                displayIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                options.toBundle()
            )
        } else {
            PendingIntent.getActivity(
                context,
                (NOTIFICATION_ANSWER_BASE_ID * 10 + (doubtId % 1000)).toInt(),
                displayIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        val readAloudIntent = Intent(
            context,
            com.example.receiver.LockScreenDoubtActionReceiver::class.java
        ).apply {
            action = com.example.receiver.LockScreenDoubtActionReceiver.ACTION_READ_DOUBT_ALOUD
            putExtra(EXTRA_DOUBT_ID, doubtId)
            putExtra(EXTRA_DOUBT_TOPIC, topic)
            putExtra(EXTRA_DOUBT_ANSWER, quickAnswer)
        }
        val readAloudPendingIntent = PendingIntent.getBroadcast(
            context,
            (NOTIFICATION_ANSWER_BASE_ID * 20 + (doubtId % 1000)).toInt(),
            readAloudIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cleanTopic = topic.ifBlank { "Technical Concept" }
        val cleanSnippet = doubtSnippet.ifBlank { cleanTopic }
        val title = context.getString(R.string.lock_notif_doubt_sensed_title, cleanTopic)
        val summaryText = if (isDeviceLocked) {
            context.getString(R.string.bg_notif_doubt_summary_locked)
        } else {
            context.getString(R.string.bg_notif_doubt_summary_minimized)
        }
        val shortPrompt = if (isDeviceLocked) {
            context.getString(R.string.lock_notif_doubt_choice_short)
        } else {
            context.getString(R.string.bg_notif_doubt_choice_short)
        }
        val fullPrompt = if (isDeviceLocked) {
            context.getString(R.string.lock_notif_doubt_choice_full, cleanSnippet)
        } else {
            context.getString(R.string.bg_notif_doubt_choice_full, cleanSnippet)
        }
        val displayLabel = context.getString(R.string.lock_notif_action_display_answer)
        val readAloudLabel = context.getString(R.string.lock_notif_action_read_aloud)

        val notification = NotificationCompat.Builder(context, CHANNEL_ANSWERS_ID)
            .setSmallIcon(R.drawable.doubtsense_logo)
            .setContentTitle(title)
            .setContentText(shortPrompt)
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .setBigContentTitle(title)
                    .setSummaryText(summaryText)
                    .bigText(fullPrompt)
            )
            .setContentIntent(displayPendingIntent)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .addAction(0, displayLabel, displayPendingIntent)
            .addAction(0, readAloudLabel, readAloudPendingIntent)
            .build()

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        try {
            manager.notify(notificationId, notification)
        } catch (_: SecurityException) {
        }
    }

    /**
     * Posts a local notification reminding the user to export their conversation history.
     * Returns true if notification permission is granted and the notification was dispatched.
     */
    fun showExportReminderNotification(
        context: Context,
        daysSinceLastExport: Int?,
        sessionCount: Int,
        doubtCount: Int
    ): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }

        createNotificationChannels(context)

        val openHistoryIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_HISTORY, true)
        }
        val openHistoryPending = PendingIntent.getActivity(
            context,
            NOTIFICATION_EXPORT_REMINDER_ID,
            openHistoryIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val snoozeIntent = Intent(context, ExportReminderReceiver::class.java).apply {
            action = ExportReminderReceiver.ACTION_SNOOZE_EXPORT_REMINDER
        }
        val snoozePending = PendingIntent.getBroadcast(
            context,
            NOTIFICATION_EXPORT_REMINDER_ID + 1,
            snoozeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val message = when {
            daysSinceLastExport == null ->
                "You have $sessionCount session(s) and $doubtCount doubt(s) not backed up yet. Export a PDF or text copy to keep them safe."
            daysSinceLastExport <= 0 ->
                "Keep your study logs safe! Tap to export your $sessionCount session(s) and $doubtCount doubt(s) as PDF or text."
            else ->
                "It has been $daysSinceLastExport day(s) since your last backup. Export $sessionCount session(s) & $doubtCount doubt(s) now."
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_EXPORT_REMINDERS_ID)
            .setSmallIcon(R.drawable.doubtsense_logo)
            .setContentTitle("Back Up Your Conversation History")
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setContentIntent(openHistoryPending)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .addAction(0, "Export Logs", openHistoryPending)
            .addAction(0, "Remind Later", snoozePending)
            .build()

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_EXPORT_REMINDER_ID, notification)
        return true
    }

    fun cancelExportReminderNotification(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.cancel(NOTIFICATION_EXPORT_REMINDER_ID)
    }
}
