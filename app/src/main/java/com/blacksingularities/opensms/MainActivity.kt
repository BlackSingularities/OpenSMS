package com.blacksingularities.opensms

import com.blacksingularities.opensms.feedback.Feedback
import com.blacksingularities.opensms.feedback.CrashReportPrompt
import android.Manifest
import android.app.KeyguardManager
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import android.view.WindowManager
import com.blacksingularities.opensms.data.MessageStore
import com.blacksingularities.opensms.notify.ConversationShortcuts
import android.app.role.RoleManager
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import com.blacksingularities.opensms.mms.MmsSender
import com.blacksingularities.opensms.notify.Notifier
import com.blacksingularities.opensms.ui.AppRoot
import com.blacksingularities.opensms.ui.AppViewModel
import com.blacksingularities.opensms.ui.Screen
import com.blacksingularities.opensms.ui.SettingsPage
import com.blacksingularities.opensms.ui.theme.OpenSmsTheme
import com.blacksingularities.opensms.ui.theme.Palette
import com.blacksingularities.opensms.update.UpdateManager

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    private val roleRequest = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        vm.refreshDefault()
        if (vm.isDefault) askPermissions()
    }

    private val permissionRequest = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        vm.onPermissionsChanged()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        Feedback.install(this, "opensms")
        UpdateManager.clearUpdatedNotification(this)
        setContent {
            OpenSmsTheme {
                // Podgląd zdjęcia jest zawsze czarny, więc ikony paska systemu muszą być na nim jasne.
                val lightBars = Palette.light && vm.screen !is Screen.Media
                LaunchedEffect(lightBars) {
                    val bars = if (lightBars) SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT) else SystemBarStyle.dark(Color.TRANSPARENT)
                    enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
                }
                CrashReportPrompt()
                AppRoot(
                    vm = vm,
                    onRequestDefault = ::requestDefaultRole,
                    onRequestPermissions = { askPermissions() },
                    onUnlock = ::unlock,
                )
            }
        }
        if (savedInstanceState == null) handleIntent(intent)
        if (vm.isDefault) askPermissions(onlyMissing = true)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        vm.onReturn()
    }

    override fun onStop() {
        vm.onBackground()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        // Przy blokadzie aplikacji podgląd w „Ostatnich” i zrzuty ekranu są zasłonięte.
        if (vm.settings.appLock) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        vm.onForeground(true)
    }

    /** Ekran PIN-u/wzoru systemu – gdy okno biometrii nie może się pokazać. */
    private val credentialRequest = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == RESULT_OK) vm.unlocked()
    }

    private fun askCredential() {
        val km = getSystemService(KeyguardManager::class.java)
        @Suppress("DEPRECATION")
        val intent = km?.createConfirmDeviceCredentialIntent(getString(R.string.odblokuj_opensms), getString(R.string.odblokuj_opis))
        // Bez uwierzytelnienia aplikacja zostaje zablokowana – można spróbować ponownie przyciskiem.
        runCatching { credentialRequest.launch(intent!!) }.onFailure { vm.toast = tr(R.string.nie_mozna_odblokowac) }
    }

    /** Odcisk palca, twarz albo PIN/wzór ekranu blokady – to, co użytkownik ma ustawione w systemie. */
    private fun unlock() {
        val km = getSystemService(KeyguardManager::class.java)
        if (km == null || !km.isDeviceSecure) {
            // Bez blokady ekranu nie ma czym się uwierzytelnić – nie zamykamy użytkownika na zewnątrz.
            vm.unlocked()
            return
        }
        val builder = BiometricPrompt.Builder(this)
            .setTitle(getString(R.string.odblokuj_opensms))
            .setSubtitle(getString(R.string.odblokuj_opis))
        if (Build.VERSION.SDK_INT >= 30) {
            builder.setAllowedAuthenticators(
                android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL,
            )
        } else {
            @Suppress("DEPRECATION")
            builder.setDeviceCredentialAllowed(true)
        }
        runCatching {
            builder.build().authenticate(
                CancellationSignal(),
                mainExecutor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                        vm.unlocked()
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                        when (errorCode) {
                            BiometricPrompt.BIOMETRIC_ERROR_HW_UNAVAILABLE,
                            BiometricPrompt.BIOMETRIC_ERROR_HW_NOT_PRESENT,
                            BiometricPrompt.BIOMETRIC_ERROR_NO_BIOMETRICS,
                            BiometricPrompt.BIOMETRIC_ERROR_UNABLE_TO_PROCESS,
                            BiometricPrompt.BIOMETRIC_ERROR_VENDOR,
                            -> askCredential()
                        }
                    }
                },
            )
        }.onFailure { askCredential() }
    }

    override fun onPause() {
        vm.onForeground(false)
        super.onPause()
    }

    private fun requestDefaultRole() {
        val rm = getSystemService(RoleManager::class.java)
        if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_SMS) && !rm.isRoleHeld(RoleManager.ROLE_SMS)) {
            roleRequest.launch(rm.createRequestRoleIntent(RoleManager.ROLE_SMS))
        } else {
            vm.refreshDefault()
        }
    }

    private fun askPermissions(onlyMissing: Boolean = false) {
        val wanted = buildList {
            add(Manifest.permission.READ_CONTACTS)
            add(Manifest.permission.READ_PHONE_STATE)
            add(Manifest.permission.READ_PHONE_NUMBERS)
            add(Manifest.permission.READ_SMS)
            add(Manifest.permission.SEND_SMS)
            add(Manifest.permission.RECEIVE_SMS)
            add(Manifest.permission.RECEIVE_MMS)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val missing = wanted.filter { checkSelfPermission(it) != android.content.pm.PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) {
            if (!onlyMissing) vm.onPermissionsChanged()
            return
        }
        permissionRequest.launch(missing.toTypedArray())
    }

    /** Powiadomienie, smsto:, udostępnianie z innych aplikacji. */
    private fun handleIntent(intent: Intent?) {
        intent ?: return
        val threadId = intent.getLongExtra(Notifier.EXTRA_THREAD, -1)
        if (threadId >= 0) {
            vm.home()
            vm.openThread(threadId)
            return
        }
        if (intent.getBooleanExtra(Notifier.EXTRA_BLOCKED_LOG, false)) {
            vm.home()
            vm.push(Screen.SettingsScreen(SettingsPage.BLOCKED_LOG))
            return
        }
        when (intent.action) {
            Intent.ACTION_SENDTO, Intent.ACTION_VIEW -> {
                val data = intent.data ?: return
                if (data.scheme !in setOf("sms", "smsto", "mms", "mmsto")) return
                val recipients = parseRecipients(data)
                val body = intent.getStringExtra("sms_body") ?: intent.getStringExtra(Intent.EXTRA_TEXT)
                    ?: data.getQueryParameterSafe("body") ?: ""
                vm.home()
                if (recipients.isEmpty()) vm.push(Screen.Compose(text = body)) else vm.openAddresses(recipients, body)
            }
            Intent.ACTION_SEND -> {
                val text = listOfNotNull(intent.getStringExtra(Intent.EXTRA_SUBJECT), intent.getStringExtra(Intent.EXTRA_TEXT)).joinToString("\n")
                val stream = streamExtra(intent)
                val attachments = listOfNotNull(stream).map { MmsSender.describe(this, it) }
                vm.home()
                // Udostępnianie prosto do rozmowy (skrót w arkuszu udostępniania).
                val shared = ConversationShortcuts.threadOf(intent.getStringExtra(Intent.EXTRA_SHORTCUT_ID))
                val addresses = shared?.let { MessageStore(this).threadAddresses(it) }.orEmpty()
                if (addresses.isNotEmpty()) vm.openAddresses(addresses, text, attachments)
                else vm.push(Screen.Compose(text = text, attachments = attachments))
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val uris = streamListExtra(intent)
                vm.home()
                vm.push(Screen.Compose(attachments = uris.take(10).map { MmsSender.describe(this, it) }))
            }
        }
    }

    private fun parseRecipients(data: Uri): List<String> =
        Uri.decode(data.schemeSpecificPart ?: "").substringBefore('?')
            .split(',', ';')
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    private fun Uri.getQueryParameterSafe(key: String): String? =
        runCatching { Uri.parse("x://h?" + (schemeSpecificPart?.substringAfter('?', "") ?: "")).getQueryParameter(key) }.getOrNull()

    @Suppress("DEPRECATION")
    private fun streamExtra(intent: Intent): Uri? =
        if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else intent.getParcelableExtra(Intent.EXTRA_STREAM)

    @Suppress("DEPRECATION")
    private fun streamListExtra(intent: Intent): List<Uri> =
        (if (Build.VERSION.SDK_INT >= 33) intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java) else intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)).orEmpty()
}
