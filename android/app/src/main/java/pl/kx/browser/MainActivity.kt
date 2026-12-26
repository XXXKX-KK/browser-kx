package pl.kx.browser

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.speech.RecognizerIntent
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import pl.kx.browser.tv.RemoteControl
import pl.kx.browser.ui.BrowserApp

class MainActivity : ComponentActivity(), ActivityHost {
    private lateinit var browser: Browser
    private lateinit var remote: RemoteControl

    private var onPermissions: ((Boolean) -> Unit)? = null
    private var onFiles: ((List<Uri>) -> Unit)? = null
    private var onSpeech: ((String?) -> Unit)? = null

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
            // Przy lokalizacji wystarczy przybliżona, stąd „którekolwiek”, a nie „wszystkie”.
            onPermissions?.invoke(results.values.any { it })
            onPermissions = null
        }
    private val fileLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { finishPicking(listOfNotNull(it)) }
    private val filesLauncher =
        registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments(), ::finishPicking)
    private val speechLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            onSpeech?.invoke(result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull())
            onSpeech = null
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dark = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(dark, dark)
        browser = (application as KxApp).browser
        remote = RemoteControl(browser, resources.displayMetrics.density)
        setContent { BrowserApp(browser, remote, onExit = { moveTaskToBack(true) }) }
        if (savedInstanceState == null) openFrom(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openFrom(intent)
    }

    /** Link kliknięty w innej aplikacji otwiera się w nowej karcie. */
    private fun openFrom(intent: Intent) {
        if (intent.action != Intent.ACTION_VIEW) return
        val url = intent.dataString ?: return
        val scheme = intent.data?.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") return
        browser.newTab()
        browser.open(url)
    }

    override fun onStart() {
        super.onStart()
        browser.host = this
        browser.onForeground()
    }

    override fun onStop() {
        browser.onBackground()
        super.onStop()
    }

    override fun onDestroy() {
        if (browser.host === this) browser.host = null
        super.onDestroy()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) remote.release()
    }

    // Lint myli się tu od lat: nadpisanie tej metody w Activity jest dozwolone.
    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        remote.onKey(event) || super.dispatchKeyEvent(event)

    override fun requestPermissions(permissions: List<String>, onResult: (Boolean) -> Unit) {
        val missing = permissions.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        when {
            missing.isEmpty() -> onResult(true)
            onPermissions != null -> onResult(false)
            else -> {
                onPermissions = onResult
                permissionLauncher.launch(missing.toTypedArray())
            }
        }
    }

    override fun pickFiles(mimeTypes: List<String>, multiple: Boolean, onResult: (List<Uri>) -> Unit) {
        if (onFiles != null) return onResult(emptyList())
        onFiles = onResult
        // Strony podają też rozszerzenia (".pdf"), których systemowe okno wyboru nie rozumie.
        val types = mimeTypes.filter { '/' in it }.ifEmpty { listOf("*/*") }.toTypedArray()
        try {
            if (multiple) filesLauncher.launch(types) else fileLauncher.launch(types)
        } catch (e: ActivityNotFoundException) {
            finishPicking(emptyList())
            browser.showMessage("To urządzenie nie ma okna wyboru plików.")
        }
    }

    private fun finishPicking(uris: List<Uri>) {
        onFiles?.invoke(uris)
        onFiles = null
    }

    override fun recognizeSpeech(request: Intent, onResult: (String?) -> Unit): Boolean = try {
        speechLauncher.launch(request)
        onSpeech = onResult
        true
    } catch (e: ActivityNotFoundException) {
        false
    }

    override fun startSafely(intent: Intent): Boolean = try {
        startActivity(intent)
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        false
    }
}
