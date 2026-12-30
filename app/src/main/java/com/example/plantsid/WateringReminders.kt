package com.example.plantsid

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Calendar
import java.util.Locale

object WateringReminders {

    const val CHANNEL_ID = "plants_watering"

    const val ACTION_REMINDER =
        "com.example.plantsid.WATERING_REMINDER"

    const val EXTRA_OPEN_COLLECTION =
        "open_my_plants_owner"

    private const val EXTRA_OWNER =
        "reminder_owner"

    private const val EXTRA_TIME =
        "reminder_time"

    private const val PREFS_NAME =
        "watering_reminders"

    private const val ACTIVE_OWNER =
        "active_owner"

    private const val SCHEDULED_TIME =
        "scheduled_time"

    private const val ALARM_REQUEST = 5001

    private const val NOTIFICATION_ID = 5002

    private const val TEST_NOTIFICATION_ID = 5003

    private const val DEFAULT_MINUTES = 9 * 60

    private fun prefs(context: Context) =
        context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE
        )

    private fun notificationManager(
        context: Context
    ): NotificationManager {

        return context.getSystemService(
            Context.NOTIFICATION_SERVICE
        ) as NotificationManager
    }

    private fun alarmManager(
        context: Context
    ): AlarmManager {

        return context.getSystemService(
            Context.ALARM_SERVICE
        ) as AlarmManager
    }

    // ========================================
    // USTAWIENIA UŻYTKOWNIKA
    // ========================================

    fun isEnabled(
        context: Context,
        owner: String
    ): Boolean {

        return prefs(context).getBoolean(
            "enabled_$owner",
            false
        )
    }

    fun getMinutes(
        context: Context,
        owner: String
    ): Int {

        return prefs(context).getInt(
            "minutes_$owner",
            DEFAULT_MINUTES
        ).coerceIn(0, 1439)
    }

    fun formatTime(minutes: Int): String {

        return String.format(
            Locale.ROOT,
            "%02d:%02d",
            minutes / 60,
            minutes % 60
        )
    }

    fun setTime(
        context: Context,
        owner: String,
        hour: Int,
        minute: Int
    ): Boolean {

        if (
            FavoritesManager.currentUser(context)
            != owner
        ) {
            return false
        }

        if (hour !in 0..23 || minute !in 0..59) {
            return false
        }

        prefs(context).edit()
            .putInt(
                "minutes_$owner",
                hour * 60 + minute
            )
            .apply()

        return if (isEnabled(context, owner)) {

            sync(context, force = true)

        } else {

            true
        }
    }

    fun setEnabled(
        context: Context,
        owner: String,
        enabled: Boolean
    ): Boolean {

        if (
            FavoritesManager.currentUser(context)
            != owner
        ) {
            return false
        }

        if (enabled && !canNotify(context)) {
            return false
        }

        prefs(context).edit()
            .putBoolean(
                "enabled_$owner",
                enabled
            )
            .apply()

        if (!enabled) {

            cancel(context)

            return true
        }

        val scheduled = sync(
            context,
            force = true
        )

        if (!scheduled) {

            prefs(context).edit()
                .putBoolean(
                    "enabled_$owner",
                    false
                )
                .apply()

            cancel(context)
        }

        return scheduled
    }

    // ========================================
    // KANAŁ POWIADOMIEŃ
    // ========================================

    fun createChannel(context: Context) {

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return
        }

        val channel = NotificationChannel(
            CHANNEL_ID,
            "Podlewanie roślin",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {

            description =
                "Przypomnienia o terminach podlewania roślin"

            enableVibration(true)

            enableLights(true)

            lightColor = Color.parseColor("#256443")
        }

        notificationManager(context)
            .createNotificationChannel(channel)
    }

    fun hasPermission(context: Context): Boolean {

        if (
            Build.VERSION.SDK_INT <
            Build.VERSION_CODES.TIRAMISU
        ) {
            return true
        }

        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun canNotify(context: Context): Boolean {

        if (!hasPermission(context)) {
            return false
        }

        createChannel(context)

        val manager = notificationManager(context)

        if (!manager.areNotificationsEnabled()) {
            return false
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {

            val channel =
                manager.getNotificationChannel(
                    CHANNEL_ID
                )

            if (
                channel == null ||
                channel.importance ==
                NotificationManager.IMPORTANCE_NONE
            ) {
                return false
            }
        }

        return true
    }

    // ========================================
    // OBLICZANIE TERMINU PRZYPOMNIENIA
    // ========================================

    private fun nextTime(
        now: Long,
        minutes: Int
    ): Long {

        for (day in 0..1) {

            val calendar = Calendar.getInstance().apply {

                timeInMillis = now

                add(Calendar.DAY_OF_MONTH, day)

                set(
                    Calendar.HOUR_OF_DAY,
                    minutes / 60
                )

                set(
                    Calendar.MINUTE,
                    minutes % 60
                )

                set(Calendar.SECOND, 0)

                set(Calendar.MILLISECOND, 0)
            }

            if (calendar.timeInMillis > now) {

                return calendar.timeInMillis
            }
        }

        error("Nie udało się obliczyć terminu.")
    }

    private fun dayKey(timestamp: Long): Int {

        val calendar = Calendar.getInstance().apply {
            timeInMillis = timestamp
        }

        return calendar.get(Calendar.YEAR) * 1000 +
                calendar.get(Calendar.DAY_OF_YEAR)
    }

    // ========================================
    // PLANOWANIE PRZYPOMNIENIA
    // ========================================

    private fun alarmIntent(
        context: Context
    ): Intent {

        return Intent(
            context,
            WateringReminderReceiver::class.java
        ).apply {

            action = ACTION_REMINDER
        }
    }

    fun sync(
        context: Context,
        force: Boolean = false
    ): Boolean {

        val app = context.applicationContext

        val owner =
            FavoritesManager.currentUser(app)

        val preferences = prefs(app)

        val previousOwner =
            preferences.getString(
                ACTIVE_OWNER,
                null
            )

        if (previousOwner != owner) {
            cancel(app)
        }

        if (
            owner == null ||
            !isEnabled(app, owner) ||
            !canNotify(app)
        ) {

            cancel(app)

            return false
        }

        return try {

            val now = System.currentTimeMillis()

            val minutes = getMinutes(app, owner)

            val previousTime =
                preferences.getLong(
                    SCHEDULED_TIME,
                    0L
                )

            val existingAlarm =
                PendingIntent.getBroadcast(
                    app,
                    ALARM_REQUEST,
                    alarmIntent(app),
                    PendingIntent.FLAG_NO_CREATE or
                            PendingIntent.FLAG_IMMUTABLE
                )

            // Zachowujemy istniejący alarm, jeżeli system
            // jeszcze go nie dostarczył.

            if (
                !force &&
                previousOwner == owner &&
                existingAlarm != null &&
                previousTime > 0L &&
                (
                        previousTime > now ||
                                (
                                        dayKey(previousTime) == dayKey(now) &&
                                                now - previousTime < 7_200_000L
                                        )
                        )
            ) {
                return true
            }

            val triggerTime = nextTime(
                now,
                minutes
            )

            val intent = alarmIntent(app).apply {

                putExtra(EXTRA_OWNER, owner)

                putExtra(EXTRA_TIME, triggerTime)
            }

            val pendingIntent =
                PendingIntent.getBroadcast(
                    app,
                    ALARM_REQUEST,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or
                            PendingIntent.FLAG_IMMUTABLE
                )

            alarmManager(app).setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerTime,
                pendingIntent
            )

            preferences.edit()
                .putString(ACTIVE_OWNER, owner)
                .putLong(SCHEDULED_TIME, triggerTime)
                .apply()

            true

        } catch (e: Exception) {

            Log.e(
                "WateringReminders",
                "Błąd planowania przypomnienia",
                e
            )

            cancel(app)

            false
        }
    }

    // ========================================
    // ANULOWANIE PRZYPOMNIEŃ
    // ========================================

    fun cancel(context: Context) {

        val app = context.applicationContext

        val pendingIntent =
            PendingIntent.getBroadcast(
                app,
                ALARM_REQUEST,
                alarmIntent(app),
                PendingIntent.FLAG_NO_CREATE or
                        PendingIntent.FLAG_IMMUTABLE
            )

        if (pendingIntent != null) {

            alarmManager(app).cancel(
                pendingIntent
            )

            pendingIntent.cancel()
        }

        val manager = notificationManager(app)

        manager.cancel(NOTIFICATION_ID)

        manager.cancel(TEST_NOTIFICATION_ID)

        prefs(app).edit()
            .remove(ACTIVE_OWNER)
            .remove(SCHEDULED_TIME)
            .apply()
    }

    // ========================================
    // ODBIÓR ALARMU
    // ========================================

    fun receiveAlarm(
        context: Context,
        intent: Intent
    ): String? {

        val owner = intent.getStringExtra(
            EXTRA_OWNER
        ) ?: return null

        val expectedTime = intent.getLongExtra(
            EXTRA_TIME,
            0L
        )

        val preferences = prefs(context)

        val scheduledTime =
            preferences.getLong(
                SCHEDULED_TIME,
                0L
            )

        if (
            FavoritesManager.currentUser(context)
            != owner
        ) {

            sync(context)

            return null
        }

        if (!isEnabled(context, owner)) {

            cancel(context)

            return null
        }

        if (
            expectedTime <= 0L ||
            expectedTime != scheduledTime
        ) {
            return null
        }

        val now = System.currentTimeMillis()

        if (expectedTime > now) {

            sync(context, force = true)

            return null
        }

        // Najpierw planujemy kolejne przypomnienie.
        // Następnie sprawdzamy dzisiejsze rośliny.

        sync(context, force = true)

        if (dayKey(expectedTime) != dayKey(now)) {
            return null
        }

        if (!canNotify(context)) {
            return null
        }

        return owner
    }

    // ========================================
    // WYSYŁANIE POWIADOMIENIA
    // ========================================

    suspend fun sendNotification(
        context: Context,
        owner: String,
        test: Boolean = false
    ): Boolean {

        val app = context.applicationContext

        if (
            FavoritesManager.currentUser(app)
            != owner ||
            !isEnabled(app, owner)
        ) {
            return false
        }

        val plants = withContext(Dispatchers.IO) {

            val dao = MyPlantsDatabase
                .getDatabase(app)
                .myPlantDao()

            val allPlants =
                dao.observePlants(owner).first()

            val schedule = WateringSchedule()

            allPlants.mapNotNull { plant ->

                val status = schedule.status(plant)

                if (status.needsWatering) {

                    Pair(
                        status.daysLeft ?: 0L,
                        plant.nickname
                    )

                } else {

                    null
                }

            }.sortedBy {

                it.first

            }.map {

                it.second
            }
        }

        if (plants.isEmpty() && !test) {

            notificationManager(app)
                .cancel(NOTIFICATION_ID)

            return false
        }

        return withContext(Dispatchers.Main.immediate) {

            if (
                FavoritesManager.currentUser(app)
                != owner ||
                !isEnabled(app, owner) ||
                !canNotify(app)
            ) {

                return@withContext false
            }

            val today = dayKey(
                System.currentTimeMillis()
            )

            val lastNotification =
                prefs(app).getInt(
                    "last_notification_$owner",
                    -1
                )

            // Maksymalnie jedno automatyczne
            // powiadomienie dziennie.

            if (!test && lastNotification == today) {

                return@withContext false
            }

            val title = if (test) {

                "PlantsID – powiadomienie testowe"

            } else {

                "PlantsID – czas sprawdzić rośliny"
            }

            val names = plants
                .take(3)
                .joinToString(", ")

            val message = when {

                plants.isEmpty() -> {

                    "Powiadomienia działają. " +
                            "Dzisiaj żadna roślina nie wymaga kontroli."
                }

                plants.size == 1 -> {

                    "Sprawdź dzisiaj roślinę „$names”."
                }

                plants.size <= 3 -> {

                    "Rośliny do sprawdzenia " +
                            "(${plants.size}): $names."
                }

                else -> {

                    "Rośliny do sprawdzenia " +
                            "(${plants.size}): $names " +
                            "i ${plants.size - 3} więcej."
                }
            }

            val openIntent = Intent(
                app,
                MainActivity::class.java
            ).apply {

                flags =
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP

                putExtra(
                    EXTRA_OPEN_COLLECTION,
                    owner
                )
            }

            val openPendingIntent =
                PendingIntent.getActivity(
                    app,
                    5010,
                    openIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or
                            PendingIntent.FLAG_IMMUTABLE
                )

            val notification =
                NotificationCompat.Builder(
                    app,
                    CHANNEL_ID
                )
                    .setSmallIcon(
                        R.drawable.ic_water_reminder
                    )
                    .setContentTitle(title)
                    .setContentText(message)
                    .setStyle(
                        NotificationCompat.BigTextStyle()
                            .bigText(
                                "$message\n\n" +
                                        "Dotknij, aby otworzyć kolekcję."
                            )
                    )
                    .setColor(
                        Color.parseColor("#256443")
                    )
                    .setPriority(
                        NotificationCompat.PRIORITY_DEFAULT
                    )
                    .setCategory(
                        NotificationCompat.CATEGORY_REMINDER
                    )
                    .setVisibility(
                        NotificationCompat.VISIBILITY_PRIVATE
                    )
                    .setAutoCancel(true)
                    .setContentIntent(openPendingIntent)
                    .setTimeoutAfter(
                        12L * 60L * 60L * 1000L
                    )
                    .build()

            val id = if (test) {

                TEST_NOTIFICATION_ID

            } else {

                NOTIFICATION_ID
            }

            if (
                Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(
                    app,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {

                return@withContext false
            }

            try {

                notificationManager(app).notify(
                    id,
                    notification
                )

                if (!test) {

                    prefs(app).edit()
                        .putInt(
                            "last_notification_$owner",
                            today
                        )
                        .apply()
                }

                true

            } catch (_: SecurityException) {

                false
            }
        }
    }
}

// ========================================
// ODBIORNIK SYSTEMOWY
// ========================================

class WateringReminderReceiver : BroadcastReceiver() {

    override fun onReceive(
        context: Context,
        intent: Intent
    ) {

        val app = context.applicationContext

        when (intent.action) {

            Intent.ACTION_BOOT_COMPLETED,

            Intent.ACTION_MY_PACKAGE_REPLACED,

            Intent.ACTION_TIME_CHANGED,

            Intent.ACTION_TIMEZONE_CHANGED -> {

                WateringReminders.sync(
                    app,
                    force = true
                )
            }

            WateringReminders.ACTION_REMINDER -> {

                val owner =
                    WateringReminders.receiveAlarm(
                        app,
                        intent
                    ) ?: return

                val pendingResult = goAsync()

                CoroutineScope(
                    Dispatchers.IO
                ).launch {

                    try {

                        withTimeoutOrNull(7500L) {

                            WateringReminders
                                .sendNotification(
                                    app,
                                    owner
                                )
                        }

                    } catch (e: CancellationException) {

                        throw e

                    } catch (e: Exception) {

                        Log.e(
                            "WateringReceiver",
                            "Błąd wysyłania powiadomienia",
                            e
                        )

                    } finally {

                        pendingResult.finish()
                    }
                }
            }
        }
    }
}