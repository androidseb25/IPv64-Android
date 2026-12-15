package de.rpicloud.ipv64net.main.startup.views

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.navigation.NavHostController
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState
import com.google.accompanist.permissions.shouldShowRationale
import de.rpicloud.ipv64net.R
import de.rpicloud.ipv64net.helper.PreferencesManager
import de.rpicloud.ipv64net.helper.findActivity
import de.rpicloud.ipv64net.helper.views.QRCodeDialogView
import de.rpicloud.ipv64net.helper.views.ShowPermissionDialog
import de.rpicloud.ipv64net.main.activity.MainActivity
import de.rpicloud.ipv64net.models.User
import androidx.compose.ui.res.stringResource
import de.rpicloud.ipv64net.helper.AppStrings

@OptIn(ExperimentalMaterial3Api::class, ExperimentalPermissionsApi::class)
@Composable
fun LoginView(navController: NavHostController, isFromUser: Boolean = false) {

    val context = LocalContext.current
    var showDialog by remember { mutableStateOf(false) }
    var hasHandledResult by remember { mutableStateOf(false) }
    var apiKey by remember { mutableStateOf("") }
    var showRationaleDialog by remember { mutableStateOf(false) }

    // Kamera ist ab API 23 eine Laufzeitberechtigung; nach Erteilung den Scanner direkt öffnen
    val cameraPermissionState = rememberPermissionState(
        permission = Manifest.permission.CAMERA,
        onPermissionResult = { granted ->
            if (granted) {
                hasHandledResult = false
                showDialog = true
            } else {
                // Ohne Rationale nach einer Ablehnung ("Nicht mehr fragen") antwortet das System nicht mehr: Einstellungen öffnen.
                // minSdk 31: bereits die erste Ablehnung liefert Rationale = true, daher kein Merker nötig.
                val activity = context.findActivity()
                if (activity != null && !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.CAMERA)) {
                    Toast.makeText(context, AppStrings.get(R.string.app_login_cam_denied), Toast.LENGTH_LONG).show()
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }
        }
    )

    fun openCamera() {
        hasHandledResult = false
        when {
            cameraPermissionState.status.isGranted -> showDialog = true
            cameraPermissionState.status.shouldShowRationale -> showRationaleDialog = true
            else -> cameraPermissionState.launchPermissionRequest()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(stringResource(R.string.app_tab_login))
                },
                navigationIcon = {
                    if (isFromUser) {
                        IconButton(onClick = { navController.popBackStack() }) {
                            Icon(
                                painter = painterResource(id = R.drawable.arrow_back_24px),
                                contentDescription = stringResource(R.string.app_close)
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = {
                        openCamera()
                    }) {
                        Icon(
                            painter = painterResource(id = R.drawable.qr_code_24px),
                            contentDescription = stringResource(R.string.app_login_scan)
                        )
                    }
                },
                modifier = Modifier.statusBarsPadding()
            )
        },
        modifier = Modifier
            .fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .padding(it)
        ) {
            Column(
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    LoginStep(1, stringResource(R.string.app_login_step1))
                    LoginStep(2, stringResource(R.string.app_login_step2))
                    LoginStep(3, stringResource(R.string.app_login_step3))
                    LoginStep(4, stringResource(R.string.app_login_step4))
                    LoginStep(5, stringResource(R.string.app_login_step5))
                    LoginStep(6, stringResource(R.string.app_login_step6))

                    OutlinedTextField(
                        value = apiKey,
                        singleLine = true,
                        label = { Text(stringResource(R.string.app_acc_api_key)) },
                        textStyle = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 25.dp),
                        onValueChange = { newText -> apiKey = newText },
                    )
                }
                Column(modifier = Modifier.padding(bottom = 32.dp)) {
                    Button(
                        onClick = {
                            // Liste nur einmal lesen (jeder Zugriff liest die Preferences neu)
                            val users = User.list
                            val isContains = users.any { it.ApiKey == apiKey }

                            if (isContains && isFromUser) {
                                Toast.makeText(context, AppStrings.get(R.string.app_login_duplicate), Toast.LENGTH_SHORT).show()
                                return@Button
                            }

                            // Bereits vorhandener Key (z. B. erneuter Login nach Logout): nicht doppelt speichern
                            if (!isContains) {
                                // Ersten freien Namen wählen ("Default User", "Default User 1", ...)
                                var username = "Default User"
                                var index = 1
                                while (users.any { it.Username == username }) {
                                    username = "Default User ${index++}"
                                }

                                // Immer ein neues Objekt (eigene ID), nicht das geteilte User.empty verändern
                                val user = User(
                                    ApiKey = apiKey,
                                    Username = username,
                                    Information = ""
                                )
                                user.save()
                            }

                            if (!isFromUser) {
                                PreferencesManager.saveString(context, "APIKEY", apiKey)
                                val activity = context.findActivity()
                                val intent = Intent(activity, MainActivity::class.java)
                                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                activity?.startActivity(intent)
                                activity?.finish()
                            } else {
                                navController.popBackStack()
                            }
                        },
                        enabled = !apiKey.isEmpty(),
                        modifier = Modifier
                            .padding()
                            .height(53.dp)
                            .fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.app_tab_login))
                    }
                }
            }
        }
    }

    if (showRationaleDialog) {
        ShowPermissionDialog(
            currentPermissionRequest = Manifest.permission.CAMERA,
            cameraPermissionState = cameraPermissionState
        ) {
            showRationaleDialog = false
        }
    }

    if (showDialog) {
        QRCodeDialogView(
            onDismissRequest = {
                if (!hasHandledResult) {
                    hasHandledResult = true
                    showDialog = false
                    apiKey = it
                }
            }
        )
    }
}
// Nummerierter Schritt; Textteile zwischen ** werden fett dargestellt
@Composable
private fun LoginStep(number: Int, text: String) {
    Text(buildAnnotatedString {
        withStyle(style = SpanStyle(fontWeight = FontWeight.Bold)) {
            append("$number. ")
        }
        text.split("**").forEachIndexed { i, part ->
            if (i % 2 == 1) withStyle(style = SpanStyle(fontWeight = FontWeight.Bold)) { append(part) } else append(part)
        }
    }, modifier = Modifier.padding(top = 16.dp))
}
