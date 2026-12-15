package de.rpicloud.ipv64net.main.startup.activity

import android.annotation.SuppressLint
import de.rpicloud.ipv64net.BuildConfig
import android.content.Intent
import android.content.Intent.FLAG_ACTIVITY_NEW_TASK
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import de.rpicloud.ipv64net.helper.PreferencesManager
import de.rpicloud.ipv64net.helper.SecNtfyHelper
import de.rpicloud.ipv64net.helper.WHATS_NEW_SEEN
import de.rpicloud.ipv64net.main.activity.MainActivity
import de.rpicloud.ipv64net.models.LaunchScreens
import de.rpicloud.ipv64net.helper.AppStrings

@SuppressLint("CustomSplashScreen")
class LaunchActivity : AppCompatActivity() {

    private lateinit var activeScreen: LaunchScreens

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppStrings.init(applicationContext)

        val apiKey: String = PreferencesManager.loadString(applicationContext, "APIKEY")
        val secntfyUrl = PreferencesManager.loadString(applicationContext, "SECNTFY_API_URL")
        val secntfyAppKey = PreferencesManager.loadString(applicationContext, "SECNTFY_APP_KEY")

        if (secntfyUrl.isEmpty() || secntfyAppKey.isEmpty()) {
            PreferencesManager.saveString(applicationContext, "SECNTFY_API_URL", "https://api.secntfy.app")
            PreferencesManager.saveString(applicationContext, "SECNTFY_APP_KEY", "NTFY-APP-Mx0Ggr0DsWozTxVwGFfUj9uaAdkC7eVGR4u8wSYLDNw")
        }

        // Debug mit -PmockApi: Push-Registrierung an den Mock-Server statt api.secntfy.app
        if (BuildConfig.MOCK_API.isNotEmpty()) {
            PreferencesManager.saveString(applicationContext, "SECNTFY_API_URL", BuildConfig.MOCK_API + "/secntfy")
        }

        // Register FCM token with SecNtfy on app launch
        SecNtfyHelper.registerDeviceToken(applicationContext)

        // Frische Installation (noch nicht angemeldet): What's new gilt als gesehen
        if (apiKey.isEmpty()) PreferencesManager.saveInt(applicationContext, WHATS_NEW_SEEN, BuildConfig.VERSION_CODE)

        activeScreen = if (apiKey.isEmpty())
            LaunchScreens.LOGIN
        else {
            LaunchScreens.MAIN
        }

        val intent = Intent(applicationContext, LaunchActivity::class.java)
        intent.addFlags(FLAG_ACTIVITY_NEW_TASK)

        when (activeScreen) {
            LaunchScreens.LOGIN -> intent.setClass(applicationContext, LoginActivity::class.java)
            else -> {
                intent.setClass(applicationContext, MainActivity::class.java)
            }
        }

        applicationContext.startActivity(intent)
        finish()
    }
}
