package com.example.plantsid

import android.Manifest
import android.app.Dialog
import android.app.NotificationManager
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatDialogFragment
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

class ReminderSettingsDialog :
    AppCompatDialogFragment() {

    private lateinit var owner: String

    private lateinit var statusText: TextView

    private lateinit var timeButton: MaterialButton

    private lateinit var toggleButton: MaterialButton

    private lateinit var testButton: MaterialButton

    private lateinit var settingsButton: MaterialButton

    private var testing = false

    private var timePicker: TimePickerDialog? = null

    private val permissionLauncher =
        registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->

            if (!isAdded) {
                return@registerForActivityResult
            }

            if (granted) {

                enableReminders()

            } else {

                toast(
                    "Brak zgody na powiadomienia. " +
                            "Możesz ją nadać w ustawieniach telefonu."
                )

                refresh()
            }
        }

    private fun toast(message: String) {

        context?.let {

            Toast.makeText(
                it,
                message,
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun dp(value: Int): Int {

        return (
                value * resources.displayMetrics.density
                ).toInt()
    }

    override fun onCreateDialog(
        savedInstanceState: Bundle?
    ): Dialog {

        val context = requireContext()

        owner = requireArguments()
            .getString("owner")
            .orEmpty()

        WateringReminders.createChannel(context)

        val scrollView = ScrollView(context)

        val container = LinearLayout(context).apply {

            orientation = LinearLayout.VERTICAL

            setPadding(
                dp(22),
                dp(12),
                dp(22),
                dp(16)
            )
        }

        scrollView.addView(container)

        fun addView(
            view: View,
            marginTop: Int = 10
        ) {

            val params = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {

                topMargin = dp(marginTop)
            }

            container.addView(view, params)
        }

        fun createButton(
            label: String
        ): MaterialButton {

            return MaterialButton(context).apply {

                text = label

                textSize = 16f

                isAllCaps = false

                minHeight = dp(52)

                cornerRadius = dp(24)

                backgroundTintList =
                    ColorStateList.valueOf(
                        Color.parseColor("#256443")
                    )

                setTextColor(Color.WHITE)
            }
        }

        statusText = TextView(context).apply {

            gravity = Gravity.CENTER

            textSize = 16f

            setTypeface(
                typeface,
                Typeface.BOLD
            )

            setPadding(
                dp(14),
                dp(14),
                dp(14),
                dp(14)
            )
        }

        addView(statusText)

        val description = TextView(context).apply {

            text =
                "PlantsID sprawdzi terminy podlewania " +
                        "Twoich roślin i wyśle jedno zbiorcze " +
                        "powiadomienie, jeżeli któraś z nich " +
                        "będzie wymagała kontroli."

            textSize = 15f

            setLineSpacing(
                dp(3).toFloat(),
                1f
            )
        }

        addView(description, 14)

        val timeLabel = TextView(context).apply {

            text = "Godzina przypomnienia"

            textSize = 16f

            setTypeface(
                typeface,
                Typeface.BOLD
            )
        }

        addView(timeLabel, 20)

        timeButton = createButton("09:00").apply {

            backgroundTintList =
                ColorStateList.valueOf(
                    Color.parseColor("#E3F2E7")
                )

            setTextColor(
                Color.parseColor("#256443")
            )

            textSize = 22f
        }

        addView(timeButton, 6)

        val timeDescription = TextView(context).apply {

            text =
                "Dotknij godziny, aby ją zmienić. " +
                        "System Android może nieznacznie " +
                        "opóźnić dostarczenie powiadomienia."

            textSize = 13f
        }

        addView(timeDescription, 6)

        toggleButton = createButton(
            "Włącz przypomnienia"
        )

        addView(toggleButton, 18)

        testButton = createButton(
            "Wyślij próbne powiadomienie"
        ).apply {

            backgroundTintList =
                ColorStateList.valueOf(
                    Color.parseColor("#E3F2E7")
                )

            setTextColor(
                Color.parseColor("#256443")
            )
        }

        addView(testButton, 4)

        settingsButton = createButton(
            "Ustawienia powiadomień telefonu"
        ).apply {

            backgroundTintList =
                ColorStateList.valueOf(
                    Color.parseColor("#F0F2F1")
                )

            setTextColor(
                Color.parseColor("#43574D")
            )
        }

        addView(settingsButton, 4)

        val info = TextView(context).apply {

            text =
                "Terminy wynikają z ustawień każdej " +
                        "rośliny. Przed podlaniem sprawdź " +
                        "wilgotność podłoża."

            textSize = 13f
        }

        addView(info, 16)

        timeButton.setOnClickListener {

            showTimePicker()
        }

        toggleButton.setOnClickListener {

            if (
                WateringReminders.isEnabled(
                    context,
                    owner
                )
            ) {

                disableReminders()

            } else {

                requestEnable()
            }
        }

        testButton.setOnClickListener {

            sendTestNotification()
        }

        settingsButton.setOnClickListener {

            openSystemSettings()
        }

        refresh()

        return AlertDialog.Builder(context)
            .setTitle("Przypomnienia")
            .setView(scrollView)
            .setPositiveButton("Zamknij", null)
            .create()
    }

    override fun onResume() {

        super.onResume()

        if (
            !::owner.isInitialized ||
            !::statusText.isInitialized
        ) {
            return
        }

        if (
            FavoritesManager.currentUser(
                requireContext()
            ) != owner
        ) {

            dismissAllowingStateLoss()

            return
        }

        WateringReminders.sync(requireContext())

        refresh()
    }

    override fun onDestroyView() {

        timePicker?.dismiss()

        timePicker = null

        super.onDestroyView()
    }

    // ========================================
    // ODŚWIEŻANIE INTERFEJSU
    // ========================================

    private fun refresh() {

        if (
            !isAdded ||
            !::statusText.isInitialized
        ) {
            return
        }

        val context = requireContext()

        val enabled =
            WateringReminders.isEnabled(
                context,
                owner
            )

        val allowed =
            WateringReminders.canNotify(context)

        val minutes =
            WateringReminders.getMinutes(
                context,
                owner
            )

        timeButton.text =
            WateringReminders.formatTime(minutes)

        val backgroundColor: String

        val textColor: String

        when {

            enabled && allowed -> {

                statusText.text =
                    "Przypomnienia są włączone"

                backgroundColor = "#DDF3E4"

                textColor = "#176139"
            }

            enabled && !allowed -> {

                statusText.text =
                    "Powiadomienia zablokowane przez Androida"

                backgroundColor = "#FDE8E7"

                textColor = "#A32620"
            }

            else -> {

                statusText.text =
                    "Przypomnienia są wyłączone"

                backgroundColor = "#EDF0EE"

                textColor = "#53645A"
            }
        }

        statusText.setTextColor(
            Color.parseColor(textColor)
        )

        statusText.background =
            GradientDrawable().apply {

                shape = GradientDrawable.RECTANGLE

                cornerRadius = dp(14).toFloat()

                setColor(
                    Color.parseColor(backgroundColor)
                )
            }

        toggleButton.text = if (enabled) {

            "Wyłącz przypomnienia"

        } else {

            "Włącz przypomnienia"
        }

        toggleButton.backgroundTintList =
            ColorStateList.valueOf(
                Color.parseColor(
                    if (enabled) {
                        "#FDE8E7"
                    } else {
                        "#256443"
                    }
                )
            )

        toggleButton.setTextColor(
            if (enabled) {
                Color.parseColor("#A32620")
            } else {
                Color.WHITE
            }
        )

        testButton.isVisible =
            enabled && allowed

        testButton.isEnabled = !testing

        testButton.text = if (testing) {

            "Wysyłanie…"

        } else {

            "Wyślij próbne powiadomienie"
        }

        settingsButton.isVisible =
            !allowed || enabled
    }

    // ========================================
    // WYBÓR GODZINY
    // ========================================

    private fun showTimePicker() {

        val context = requireContext()

        val currentMinutes =
            WateringReminders.getMinutes(
                context,
                owner
            )

        timePicker = TimePickerDialog(
            context,

            { _, hour, minute ->

                val success =
                    WateringReminders.setTime(
                        context,
                        owner,
                        hour,
                        minute
                    )

                if (success) {

                    toast(
                        "Zapisano godzinę " +
                                WateringReminders.formatTime(
                                    hour * 60 + minute
                                )
                    )

                } else {

                    toast(
                        "Nie udało się zaplanować przypomnienia. " +
                                "Sprawdź ustawienia powiadomień."
                    )
                }

                refresh()
            },

            currentMinutes / 60,

            currentMinutes % 60,

            true
        )

        timePicker?.setTitle(
            "Wybierz godzinę przypomnienia"
        )

        timePicker?.show()
    }

    // ========================================
    // UPRAWNIENIA
    // ========================================

    private fun requestEnable() {

        val context = requireContext()

        if (
            Build.VERSION.SDK_INT >=
            Build.VERSION_CODES.TIRAMISU &&
            !WateringReminders.hasPermission(context)
        ) {

            permissionLauncher.launch(
                Manifest.permission.POST_NOTIFICATIONS
            )

            return
        }

        if (!WateringReminders.canNotify(context)) {

            AlertDialog.Builder(context)

                .setTitle(
                    "Powiadomienia są zablokowane"
                )

                .setMessage(
                    "Aby otrzymywać przypomnienia, " +
                            "zezwól aplikacji PlantsID na " +
                            "wyświetlanie powiadomień."
                )

                .setNegativeButton(
                    "Anuluj",
                    null
                )

                .setPositiveButton(
                    "Otwórz ustawienia"
                ) { _, _ ->

                    openSystemSettings()
                }

                .show()

            return
        }

        enableReminders()
    }

    private fun enableReminders() {

        val success =
            WateringReminders.setEnabled(
                requireContext(),
                owner,
                true
            )

        if (success) {

            toast(
                "Przypomnienia zostały włączone."
            )

        } else {

            toast(
                "Nie udało się włączyć przypomnień. " +
                        "Sprawdź uprawnienia aplikacji."
            )
        }

        refresh()
    }

    private fun disableReminders() {

        WateringReminders.setEnabled(
            requireContext(),
            owner,
            false
        )

        toast(
            "Przypomnienia zostały wyłączone."
        )

        refresh()
    }

    // ========================================
    // POWIADOMIENIE TESTOWE
    // ========================================

    private fun sendTestNotification() {

        if (testing) return

        testing = true

        refresh()

        val app = requireContext().applicationContext

        lifecycleScope.launch {

            try {

                val success =
                    WateringReminders.sendNotification(
                        context = app,
                        owner = owner,
                        test = true
                    )

                if (success) {

                    toast(
                        "Wysłano powiadomienie testowe."
                    )

                } else {

                    toast(
                        "Sprawdź uprawnienia do powiadomień."
                    )
                }

            } catch (e: CancellationException) {

                throw e

            } catch (_: Exception) {

                toast(
                    "Nie udało się wysłać powiadomienia."
                )

            } finally {

                testing = false

                refresh()
            }
        }
    }

    // ========================================
    // USTAWIENIA SYSTEMOWE
    // ========================================

    private fun openSystemSettings() {

        val context = requireContext()

        try {

            val manager =
                context.getSystemService(
                    Context.NOTIFICATION_SERVICE
                ) as NotificationManager

            val intent = if (
                Build.VERSION.SDK_INT >=
                Build.VERSION_CODES.O
            ) {

                val channelBlocked =
                    manager.areNotificationsEnabled() &&
                            manager.getNotificationChannel(
                                WateringReminders.CHANNEL_ID
                            )?.importance ==
                            NotificationManager.IMPORTANCE_NONE

                if (channelBlocked) {

                    Intent(
                        Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS
                    ).apply {

                        putExtra(
                            Settings.EXTRA_APP_PACKAGE,
                            context.packageName
                        )

                        putExtra(
                            Settings.EXTRA_CHANNEL_ID,
                            WateringReminders.CHANNEL_ID
                        )
                    }

                } else {

                    Intent(
                        Settings.ACTION_APP_NOTIFICATION_SETTINGS
                    ).apply {

                        putExtra(
                            Settings.EXTRA_APP_PACKAGE,
                            context.packageName
                        )
                    }
                }

            } else {

                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS
                ).apply {

                    data = Uri.parse(
                        "package:${context.packageName}"
                    )
                }
            }

            startActivity(intent)

        } catch (_: Exception) {

            try {

                startActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse(
                            "package:${context.packageName}"
                        )
                    )
                )

            } catch (_: Exception) {

                toast(
                    "Otwórz ustawienia telefonu, " +
                            "wybierz PlantsID i włącz powiadomienia."
                )
            }
        }
    }
}