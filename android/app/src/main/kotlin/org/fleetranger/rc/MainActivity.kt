package org.fleetranger.rc

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The app's screen: pairing until this controller is paired, then who's
 * flying, then DJI Pilot 2. The controller opens it at startup once it is
 * chosen as the startup app.
 */
class MainActivity : ComponentActivity() {
    private lateinit var pilots: Pilots
    private lateinit var server: Server
    private var serverUrl by mutableStateOf<String?>(null)
    private var paired by mutableStateOf(false)
    private var opensAtStartup by mutableStateOf(true)
    /** About DJI Pilot 2's flight logs, when the app can't get at them. */
    private var logsNotice by mutableStateOf<LogsNotice?>(null)
    /** A search found the logs: say so until the app is left. */
    private var foundBySearch = false
    /** Searches started, so a look at the folders older than a search is dropped. */
    private var searches = 0
    private var pilotList by mutableStateOf(PilotList.EMPTY)
    private var last by mutableStateOf<Choice?>(null)
    private lateinit var sync: SyncSettings
    private var showSettings by mutableStateOf(false)
    /** The settings' tab to open with, e.g. the app's from the update hint. */
    private var settingsTab by mutableStateOf(SettingsTab.Sync)
    private lateinit var updates: Updates
    private var update by mutableStateOf<Server.AppVersion?>(null)
    private var updatesListener: SharedPreferences.OnSharedPreferenceChangeListener? = null
    /** Opened from the settings, and back to them. */
    private var showLogs by mutableStateOf(false)
    private var currentNetwork by mutableStateOf<String?>(null)
    private var canSeeNetworkNames by mutableStateOf(false)
    private var syncStatus by mutableStateOf<SyncStatus?>(null)
    /** Kept, or Android forgets the listener. */
    private var syncListener: SharedPreferences.OnSharedPreferenceChangeListener? = null

    /** Android only names the Wi-Fi network for apps with the location permission. */
    private val askForNetworkNames =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { refreshNetwork() }

    /** Reading DJI Pilot 2's flight logs: the storage permission, or a chosen folder. */
    private var hasLogAccess by mutableStateOf(false)
    /** Asked before and not allowed: Android won't ask again, or no folder was chosen. */
    private var logAccessRefused by mutableStateOf(false)
    private val askForLogs =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            onboarding().edit().putBoolean("asked_for_logs", true).apply()
            startUploads()
        }
    /**
     * Android 11 and later: the folder with the logs, in Android's folder
     * picker, for onboarding and the settings alike. Looking through the
     * folder takes a moment, so off the main thread; the onboarding screen
     * says "no folder chosen" only once that is known.
     */
    private val chooseLogFolder =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
            lifecycleScope.launch {
                val picked = tree?.let { withContext(Dispatchers.IO) { FlightLogs(this@MainActivity).choose(it) } }
                onboarding().edit().putBoolean("asked_for_folder", true).apply()
                if (picked == FlightLogs.Picked.Unreadable) {
                    Toast.makeText(this@MainActivity, FlightLogs.CANT_READ_FOLDER, Toast.LENGTH_LONG).show()
                }
                startUploads()
            }
        }
    /**
     * A chosen folder without logs, until the pilot keeps it or chooses
     * another: as [FlightLogs.unconfirmed] has it, which alone remembers it.
     */
    private var emptyFolder by mutableStateOf<FlightLogs.Picked.Empty?>(null)
    /** Android 11 and later: the folder the logs are read from, for the settings. */
    private var logFolder by mutableStateOf<String?>(null)

    /**
     * Set on pairing, until someone chose which logs to upload. Controllers
     * paired before this step existed never had it, and keep their setting.
     */
    private var choosingLogs by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Like DJI Pilot 2, the screen stays on while the app is in front.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        pilots = Pilots(this)
        server = Server(this)
        sync = SyncSettings(this)
        syncStatus = SyncStatus.read(this)
        syncListener = SyncStatus.listen(this) { syncStatus = it }
        updates = Updates(this)
        update = updates.available
        updatesListener = Updates.listen(this) { update = updates.available }
        // Downloaded from the install's download page: the APK knows the address.
        if (server.url == null) Setup.server(this)?.let { server.url = it }
        serverUrl = server.url
        paired = server.paired
        choosingLogs = onboarding().getBoolean("choose_logs", false)
        setUp(intent)
        setContent {
            when {
                !paired -> Pairing(server, serverUrl, onServer = { url ->
                    server.url = url
                    serverUrl = url
                }, onPaired = {
                    // Until someone chooses, only today's logs upload. Set
                    // at once, so the choice still comes if the app is left
                    // before Continue.
                    sync.syncFrom = LocalDate.now()
                    onboarding().edit().putBoolean("choose_logs", true).apply()
                    choosingLogs = true
                }, onContinue = {
                    paired = true
                    refreshPilots()
                    startUploads()
                })
                !hasLogAccess -> LogAccessScreen(
                    folderPicker = FlightLogs.usesFolderPicker,
                    refused = logAccessRefused,
                    onContinue = {
                        if (FlightLogs.usesFolderPicker) {
                            pickLogFolder()
                        } else {
                            askForLogs.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
                        }
                    },
                    onOpenAppSettings = {
                        if (FlightLogs.usesFolderPicker) {
                            pickLogFolder()
                        } else {
                            startActivity(
                                Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.fromParts("package", packageName, null),
                                ),
                            )
                        }
                    },
                )
                choosingLogs -> SyncFromScreen(onChoose = { from ->
                    sync.syncFrom = from
                    onboarding().edit().putBoolean("choose_logs", false).apply()
                    choosingLogs = false
                    startUploads()
                })
                showLogs ->LogsScreen(syncStatus, onBack = { showLogs = false })
                showSettings -> SettingsScreen(
                    settings = sync,
                    serverUrl = serverUrl,
                    currentNetwork = currentNetwork,
                    canSeeNetworkNames = canSeeNetworkNames,
                    onAllowNetworkNames = {
                        askForNetworkNames.launch(Manifest.permission.ACCESS_FINE_LOCATION)
                    },
                    onUnpair = ::unpair,
                    onChanged = ::startUploads,
                    onShowLogs = { showLogs = true },
                    onBack = { showSettings = false },
                    syncStatus = syncStatus,
                    initialTab = settingsTab,
                    server = server,
                    updates = updates,
                    update = update,
                    logFolder = logFolder,
                    onChangeFolder = ::pickLogFolder,
                )
                else -> PilotScreen(
                    list = pilotList,
                    last = last,
                    opensAtStartup = opensAtStartup,
                    logsNotice = logsNotice,
                    onSearchLogs = ::searchLogs,
                    onChoose = ::fly,
                    onSelect = ::select,
                    onOpenStartupSettings = { DjiPilot.openSettings(this) },
                    onSettings = {
                        refreshNetwork()
                        settingsTab = SettingsTab.Sync
                        showSettings = true
                    },
                    syncStatus = syncStatus,
                    update = update,
                    onUpdate = {
                        settingsTab = SettingsTab.App
                        showSettings = true
                    },
                )
            }
            // Over any screen, the settings too: the one place that asks.
            emptyFolder?.let { empty ->
                // Back, like choosing another, doesn't keep the folder (carbon-expert).
                val drop = {
                    FlightLogs(this).drop(empty.id)
                    startUploads()
                }
                EmptyFolderDialog(
                    name = empty.name,
                    onUse = {
                        FlightLogs(this).keep(empty.id)
                        startUploads()
                    },
                    onChooseAnother = {
                        drop()
                        pickLogFolder()
                    },
                    onDismiss = drop,
                )
            }
        }
    }

    /**
     * Uploads run once the controller is paired, may read the logs and someone
     * chose which. Without access, the onboarding screen explains Android's
     * question before asking.
     */
    private fun startUploads() {
        if (FlightLogs.usesFolderPicker) {
            val logs = FlightLogs(this)
            logFolder = logs.folder()
            emptyFolder = logs.unconfirmed()
        }
        hasLogAccess = FlightLogs.mayRead(this)
        // Its own flag for the folder: Android 11 controllers asked for the
        // storage permission before, which doesn't reach the logs there.
        val asked = if (FlightLogs.usesFolderPicker) "asked_for_folder" else "asked_for_logs"
        logAccessRefused = !hasLogAccess && onboarding().getBoolean(asked, false)
        if (paired && hasLogAccess && !choosingLogs) UploadService.start(this)
        refreshLogsNotice()
    }

    private fun onboarding() = getSharedPreferences("onboarding", MODE_PRIVATE)

    private fun pickLogFolder() {
        try {
            chooseLogFolder.launch(FlightLogs(this).pickerStart())
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, FlightLogs.NO_FOLDER_PICKER, Toast.LENGTH_LONG).show()
        }
    }

    /**
     * Follows the connection while the app is in front, for the settings:
     * Wi-Fi often connects only after the return from Android's settings.
     * The upload service follows it by itself.
     */
    private val networkWatch = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = runOnUiThread { refreshNetwork() }

        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) =
            runOnUiThread { refreshNetwork() }

        override fun onLost(network: Network) = runOnUiThread { refreshNetwork() }
    }

    override fun onStart() {
        super.onStart()
        getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(networkWatch)
    }

    override fun onStop() {
        getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(networkWatch)
        foundBySearch = false
        super.onStop()
    }

    private fun refreshNetwork() {
        canSeeNetworkNames = sync.canSeeNetworkNames()
        currentNetwork = sync.currentNetwork()
    }

    /**
     * Unpairs on the server, and forgets the token here whatever happens, so
     * the controller asks for a pairing code again. If the server can't be reached,
     * an admin can still remove the pairing there.
     */
    private fun unpair() {
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) { server.unpair() }
            } catch (_: IOException) {
                // Forgotten here anyway; see above.
            }
            showSettings = false
            paired = false
        }
    }

    override fun onDestroy() {
        syncListener?.let { SyncStatus.stopListening(this, it) }
        updatesListener?.let { Updates.stopListening(this, it) }
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setUp(intent)
    }

    /** Looks whether the app gets at the logs, for the main screen's notice. */
    private fun refreshLogsNotice() {
        if (!paired || !hasLogAccess) {
            logsNotice = null
            return
        }
        val searchesBefore = searches
        lifecycleScope.launch {
            val check = withContext(Dispatchers.IO) { FlightLogs(this@MainActivity).check() }
            val searching = when (val shown = logsNotice) {
                is LogsNotice.NotFound -> shown.searching
                is LogsNotice.NothingFound -> shown.searching
                else -> false
            }
            // A search started meanwhile: its result counts, not this older look.
            if (searching || searches != searchesBefore) return@launch
            logsNotice = if (foundBySearch && check.access == FlightLogs.Access.Found) {
                LogsNotice.Found
            } else {
                LogsNotice.of(check, ErrorReports.support(this@MainActivity))
            }
        }
    }

    /** The pilot asked to search the controller for the logs. */
    private fun searchLogs() {
        searches++
        logsNotice = when (val shown = logsNotice) {
            is LogsNotice.NothingFound -> shown.copy(searching = true)
            else -> LogsNotice.NotFound(searching = true)
        }
        lifecycleScope.launch {
            val logs = FlightLogs(this@MainActivity)
            val (found, check) = withContext(Dispatchers.IO) {
                val found = logs.search()
                found to logs.check()
            }
            ErrorReports.searched(this@MainActivity, found, check)
            foundBySearch = found != null
            logsNotice = if (found != null) {
                LogsNotice.Found
            } else {
                LogsNotice.of(check, ErrorReports.support(this@MainActivity))
            }
            if (found != null) startUploads()
        }
    }

    // Again on every return, e.g. from the settings or from DJI Pilot 2.
    override fun onResume() {
        super.onResume()
        opensAtStartup = DjiPilot.opensAtStartup(this)
        refreshNetwork()
        startUploads()
        pilotList = pilots.current
        last = pilots.last()
        if (paired) {
            refreshPilots()
            checkForUpdate()
        }
    }

    /**
     * Asks the server for a newer release whenever the app comes to the front
     * (user's request), so the hint shows soon after a release rather than at
     * the next daily check. Offline, the last answer stays.
     */
    private fun checkForUpdate() {
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) { updates.check(server) }
            } catch (_: IOException) {
                // Not reachable now.
            }
        }
    }

    /**
     * Downloads the pilot list; offline, the stored one stays. A refused token
     * means the controller was unpaired: back to pairing.
     */
    private fun refreshPilots() {
        lifecycleScope.launch {
            val downloaded = try {
                withContext(Dispatchers.IO) { server.pilots() }
            } catch (_: IOException) {
                return@launch
            }
            if (downloaded == null) {
                paired = false
                return@launch
            }
            pilots.current = downloaded
            pilotList = downloaded
            last = pilots.last()
        }
    }

    /**
     * The download page's link, fleetranger://setup?server=https://…, tells the
     * app which install it belongs to. A different install means pairing again.
     */
    private fun setUp(intent: Intent?) {
        // From the upload notification, when logs wait for an approved network.
        if (intent?.getBooleanExtra(EXTRA_SETTINGS, false) == true && paired) {
            refreshNetwork()
            settingsTab = SettingsTab.Sync
            showSettings = true
        }
        val link: Uri = intent?.data ?: return
        if (link.scheme != "fleetranger" || link.host != "setup") return
        val url = link.getQueryParameter("server")?.trimEnd('/') ?: return
        if (!url.startsWith("https://") && !(BuildConfig.DEBUG && url.startsWith("http://"))) return
        if (url != server.url) {
            server.url = url
            serverUrl = url
            paired = false
        }
    }

    companion object {
        /** Opens the settings, e.g. from the upload notification. */
        const val EXTRA_SETTINGS = "settings"
    }

    /**
     * A pilot and group chosen in the list fly from now on, and are the last
     * choice next time.
     */
    private fun select(choice: Choice?) {
        pilots.choose(choice)
        last = pilots.last()
    }

    private fun fly(choice: Choice?) {
        pilots.choose(choice)
        if (!DjiPilot.open(this)) {
            Toast.makeText(this, "DJI Pilot 2 isn’t installed.", Toast.LENGTH_LONG).show()
        }
    }
}
