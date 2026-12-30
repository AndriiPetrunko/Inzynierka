package com.example.plantsid

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class WateringSchedule(
    now: Long = System.currentTimeMillis(),
    private val zone: TimeZone = TimeZone.getDefault()
) {

    companion object {
        private const val DAY_MS = 86_400_000L
    }

    enum class Kind {
        OVERDUE,
        DUE_TODAY,
        UPCOMING,
        WATERED,
        INCOMPLETE,
        INVALID_DATE
    }

    data class Status(
        val kind: Kind,
        val text: String,
        val daysLeft: Long? = null,
        val nextDate: String? = null
    ) {

        val canWater: Boolean
            get() = kind != Kind.WATERED &&
                    kind != Kind.INVALID_DATE

        val needsWatering: Boolean
            get() = kind == Kind.OVERDUE ||
                    kind == Kind.DUE_TODAY
    }

    private val dateFormat = SimpleDateFormat(
        "dd.MM.yyyy",
        Locale.forLanguageTag("pl-PL")
    ).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }

    private val today = localDay(now)

    // Obliczanie dnia kalendarzowego.
    // Uwzględnia lokalną strefę czasową i zmianę czasu.

    private fun localDay(timestamp: Long): Long {

        return Math.floorDiv(
            timestamp + zone.getOffset(timestamp),
            DAY_MS
        )
    }

    private fun formatDay(day: Long): String {

        return dateFormat.format(
            Date(day * DAY_MS)
        )
    }

    fun formatDate(timestamp: Long): String {

        return formatDay(
            localDay(timestamp)
        )
    }

    fun status(plant: MyPlant): Status {

        val lastWatered = plant.lastWateredAt

        val interval = plant.wateringDays
            ?.takeIf { it in 1..365 }

        // Brak daty ostatniego podlewania.

        if (lastWatered == null) {

            return Status(
                kind = Kind.INCOMPLETE,

                text = if (interval == null) {
                    "Brak harmonogramu podlewania"
                } else {
                    "Brak daty ostatniego podlewania"
                }
            )
        }

        val lastDay = localDay(lastWatered)

        // Zabezpieczenie przed błędną datą.

        if (lastDay > today) {

            return Status(
                kind = Kind.INVALID_DATE,
                text = "Popraw datę ostatniego podlewania"
            )
        }

        // Roślina została podlana, ale nie ma
        // ustawionej częstotliwości podlewania.

        if (interval == null) {

            return if (lastDay == today) {

                Status(
                    kind = Kind.WATERED,
                    text = "Podlano dzisiaj"
                )

            } else {

                Status(
                    kind = Kind.INCOMPLETE,
                    text = "Ustaw częstotliwość podlewania"
                )
            }
        }

        val nextDay = lastDay + interval

        val daysLeft = nextDay - today

        val nextDate = formatDay(nextDay)

        return when {

            lastDay == today -> {

                Status(
                    kind = Kind.WATERED,
                    text = "Podlano dzisiaj",
                    daysLeft = daysLeft,
                    nextDate = nextDate
                )
            }

            daysLeft == -1L -> {

                Status(
                    kind = Kind.OVERDUE,
                    text = "Podlewanie zaległe o 1 dzień",
                    daysLeft = daysLeft,
                    nextDate = nextDate
                )
            }

            daysLeft < 0L -> {

                Status(
                    kind = Kind.OVERDUE,
                    text = "Podlewanie zaległe o ${-daysLeft} dni",
                    daysLeft = daysLeft,
                    nextDate = nextDate
                )
            }

            daysLeft == 0L -> {

                Status(
                    kind = Kind.DUE_TODAY,
                    text = "Podlewanie dzisiaj",
                    daysLeft = daysLeft,
                    nextDate = nextDate
                )
            }

            daysLeft == 1L -> {

                Status(
                    kind = Kind.UPCOMING,
                    text = "Podlewanie jutro",
                    daysLeft = daysLeft,
                    nextDate = nextDate
                )
            }

            else -> {

                Status(
                    kind = Kind.UPCOMING,
                    text = "Podlewanie za $daysLeft dni",
                    daysLeft = daysLeft,
                    nextDate = nextDate
                )
            }
        }
    }
}