package de.rpicloud.ipv64net.main.views

import android.content.Context
import android.content.Intent
import android.widget.Toast
import de.rpicloud.ipv64net.helper.PreferencesManager
import de.rpicloud.ipv64net.helper.findActivity
import de.rpicloud.ipv64net.main.startup.activity.LoginActivity
import de.rpicloud.ipv64net.models.User
import de.rpicloud.ipv64net.models.UserRemovalResult
import de.rpicloud.ipv64net.R
import de.rpicloud.ipv64net.helper.AppStrings

// SavedStateHandle-Schlüssel: Meldung, die die Account-Liste nach dem Entfernen als Snackbar zeigt
internal const val ACCOUNT_REMOVED_MESSAGE = "ACCOUNT_REMOVED_MESSAGE"

// Text für den Bestätigungsdialog; nennt die Folgen, falls der aktive Account entfernt wird
internal fun accountRemovalConfirmText(user: User, isActive: Boolean, remaining: List<User>): String {
    val base = AppStrings.get(R.string.app_account_remove_base, user.Username)
    if (!isActive) return base
    val next = remaining.firstOrNull { it.id != user.id }
    return if (next != null) {
        "$base\n\n" + AppStrings.get(R.string.app_account_remove_switch, next.Username)
    } else {
        "$base\n\n" + AppStrings.get(R.string.app_account_remove_last)
    }
}

// Meldung nach dem Entfernen (null, wenn nichts anzuzeigen ist)
internal fun accountRemovalMessage(user: User, result: UserRemovalResult): String? = when (result) {
    UserRemovalResult.NotFound -> null
    UserRemovalResult.Removed -> AppStrings.get(R.string.app_account_removed, user.Username)
    is UserRemovalResult.SwitchedTo -> AppStrings.get(R.string.app_account_removed_switched, user.Username, result.user.Username)
    UserRemovalResult.LoggedOut -> AppStrings.get(R.string.app_account_removed_logout, user.Username)
}

/**
 * Entfernt [user] nur lokal (keine Server-API). War es der letzte Account, geht es direkt zum Login;
 * sonst wird [onRemaining] mit der anzuzeigenden Meldung (null, wenn nichts anzuzeigen ist) aufgerufen.
 */
internal fun removeAccount(ctx: Context, user: User, onRemaining: (message: String?) -> Unit) {
    val result = User.remove(user.id)
    val message = accountRemovalMessage(user, result)
    if (result == UserRemovalResult.LoggedOut) {
        logoutAfterLastAccountRemoved(ctx, message)
    } else {
        onRemaining(message)
    }
}

/**
 * Logout nach dem Entfernen des letzten Accounts, entspricht dem Logout in [SettingsView]:
 * Sperrbildschirm aus, zurück zur LoginActivity. APIKEY und Caches hat [User.remove] bereits geleert.
 */
private fun logoutAfterLastAccountRemoved(ctx: Context, message: String?) {
    // SettingsView setzt den Schalter über compose-preference (Default-SharedPreferences) und spiegelt ihn
    // in PreferencesManager; hier beide Speicherorte direkt zurücksetzen
    PreferencesManager.saveBool(ctx, "LOCKSCREEN_ENABLED", false)
    ctx.getSharedPreferences("${ctx.packageName}_preferences", Context.MODE_PRIVATE)
        .edit()
        .putBoolean("LOCKSCREEN_ENABLED", false)
        .apply()

    if (message != null) {
        Toast.makeText(ctx.applicationContext, message, Toast.LENGTH_LONG).show()
    }

    val activity = ctx.findActivity()
    val intent = Intent(activity, LoginActivity::class.java)
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    activity?.startActivity(intent)
    activity?.finish()
}
