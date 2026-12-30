package com.example.plantsid

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.os.Bundle
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import androidx.core.os.bundleOf
import androidx.core.view.MenuProvider
import androidx.lifecycle.Lifecycle

class PlantsApplication :
    Application(),
    Application.ActivityLifecycleCallbacks {

    override fun onCreate() {

        super.onCreate()

        registerActivityLifecycleCallbacks(this)
    }

    override fun onActivityCreated(
        activity: Activity,
        savedInstanceState: Bundle?
    ) {

        if (activity !is MainActivity) {
            return
        }

        // Dodanie ustawień przypomnień do menu.

        activity.addMenuProvider(
            ReminderMenuProvider(activity),
            activity,
            Lifecycle.State.STARTED
        )

        // Obsługa kliknięcia powiadomienia,
        // gdy aplikacja jest już otwarta.

        activity.addOnNewIntentListener { newIntent ->

            if (
                newIntent.hasExtra(
                    WateringReminders.EXTRA_OPEN_COLLECTION
                )
            ) {

                activity.intent = newIntent
            }
        }
    }

    override fun onActivityResumed(
        activity: Activity
    ) {

        if (activity is LoginActivity) {

            WateringReminders.sync(this)

            return
        }

        if (activity !is MainActivity) {
            return
        }

        val owner =
            FavoritesManager.currentUser(this)

        if (owner == null) {

            WateringReminders.cancel(this)

            activity.startActivity(
                Intent(
                    activity,
                    LoginActivity::class.java
                ).apply {

                    flags =
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                                Intent.FLAG_ACTIVITY_CLEAR_TASK
                }
            )

            activity.finish()

            return
        }

        // Przywrócenie harmonogramu
        // dla zalogowanego użytkownika.

        WateringReminders.sync(this)

        // Obsługa otwarcia aplikacji
        // z poziomu powiadomienia.

        val intent = activity.intent ?: return

        val requestedOwner =
            intent.getStringExtra(
                WateringReminders.EXTRA_OPEN_COLLECTION
            ) ?: return

        // Usuwamy argument, aby kolekcja nie otwierała
        // się ponownie przy każdym powrocie do aplikacji.

        intent.removeExtra(
            WateringReminders.EXTRA_OPEN_COLLECTION
        )

        if (requestedOwner != owner) {
            return
        }

        activity.window.decorView.post {

            if (
                activity.isFinishing ||
                activity.isDestroyed
            ) {
                return@post
            }

            if (
                FavoritesManager.currentUser(activity)
                != owner
            ) {
                return@post
            }

            val manager =
                activity.supportFragmentManager

            if (manager.isStateSaved) {
                return@post
            }

            val settings =
                manager.findFragmentByTag(
                    "reminder_settings"
                ) as? ReminderSettingsDialog

            settings?.dismiss()

            if (
                manager.findFragmentByTag(
                    "my_plants"
                ) == null
            ) {

                MyPlantsDialog().show(
                    manager,
                    "my_plants"
                )
            }
        }
    }

    override fun onActivityStarted(
        activity: Activity
    ) = Unit

    override fun onActivityPaused(
        activity: Activity
    ) = Unit

    override fun onActivityStopped(
        activity: Activity
    ) = Unit

    override fun onActivitySaveInstanceState(
        activity: Activity,
        outState: Bundle
    ) = Unit

    override fun onActivityDestroyed(
        activity: Activity
    ) = Unit
}

// ========================================
// DODATKOWA POZYCJA W MENU
// ========================================

private class ReminderMenuProvider(
    private val activity: MainActivity
) : MenuProvider {

    private val reminderId =
        View.generateViewId()

    override fun onCreateMenu(
        menu: Menu,
        menuInflater: MenuInflater
    ) {

        if (menu.findItem(reminderId) != null) {
            return
        }

        menu.add(
            Menu.NONE,
            reminderId,
            90,
            "Przypomnienia"
        ).apply {

            setShowAsAction(
                MenuItem.SHOW_AS_ACTION_NEVER
            )

            setOnMenuItemClickListener {

                openSettings()

                true
            }
        }
    }

    override fun onMenuItemSelected(
        menuItem: MenuItem
    ): Boolean {

        if (menuItem.itemId != reminderId) {
            return false
        }

        openSettings()

        return true
    }

    private fun openSettings() {

        if (
            activity.isFinishing ||
            activity.isDestroyed
        ) {
            return
        }

        val progress = activity.findViewById<View>(
            R.id.layoutProgress
        )

        if (progress?.isShown == true) {
            return
        }

        val owner =
            FavoritesManager.currentUser(
                activity
            ) ?: return

        val manager =
            activity.supportFragmentManager

        if (manager.isStateSaved) {
            return
        }

        if (
            manager.findFragmentByTag(
                "reminder_settings"
            ) != null
        ) {
            return
        }

        val dialog = ReminderSettingsDialog().apply {

            arguments = bundleOf(
                "owner" to owner
            )
        }

        dialog.showNow(
            manager,
            "reminder_settings"
        )
    }
}