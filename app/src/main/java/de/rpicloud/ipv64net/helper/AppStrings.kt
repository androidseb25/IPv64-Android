package de.rpicloud.ipv64net.helper

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDelegate
import java.util.Locale

/**
 * Zugriff auf Texte außerhalb von Compose (Models, Helper, Callbacks, Service). In Composables stattdessen
 * stringResource verwenden. Die Sprache folgt der gewählten App-Sprache, sonst dem System. [init] ruft jeder
 * Einstiegspunkt (Activities, Messaging-Service) auf.
 */
object AppStrings {
    @Volatile
    private var app: Context? = null

    @Volatile
    private var cached: Pair<Locale, Context>? = null

    fun init(context: Context) {
        app = context.applicationContext
    }

    /**
     * Von AppCompat gewählte Sprache, nur unter API 33. Ab API 33 setzt das System die App-Sprache selbst in die
     * Ressourcen; getApplicationLocales wäre dort ein Binder-Aufruf je Text.
     */
    private fun selected(): Locale? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) null else AppCompatDelegate.getApplicationLocales().get(0)

    /** Gewählte App-Sprache, sonst die Systemsprache. */
    fun locale(): Locale = selected() ?: app?.resources?.configuration?.locales?.get(0) ?: Locale.getDefault()

    /** [base] mit der gewählten App-Sprache (z. B. für Benachrichtigungen aus dem Service). */
    fun localized(base: Context): Context {
        val selected = selected() ?: return base
        if (base === app) cached?.let { (locale, ctx) -> if (locale == selected) return ctx }
        val config = Configuration(base.resources.configuration).apply { setLocale(selected) }
        return base.createConfigurationContext(config).also { if (base === app) cached = selected to it }
    }

    /** Text mit expliziter [context] (ohne vorheriges [init]). */
    fun get(context: Context, @StringRes id: Int, vararg args: Any): String = localized(context).getString(id, *args)

    fun get(@StringRes id: Int, vararg args: Any): String {
        val context = app ?: return "#$id"
        return localized(context).getString(id, *args)
    }
}
