package com.ismartcoding.plain.rust

import com.ismartcoding.plain.lib.JsonHelper
import com.ismartcoding.plain.Prefs
import com.ismartcoding.plain.SubscriptionObservers
import com.ismartcoding.plain.i18n.Res
import com.ismartcoding.plain.i18n.family
import com.ismartcoding.plain.i18n.important
import com.ismartcoding.plain.i18n.light_music
import com.ismartcoding.plain.i18n.movie
import com.ismartcoding.plain.i18n.note_sample1
import com.ismartcoding.plain.i18n.personal
import com.ismartcoding.plain.i18n.todo
import com.ismartcoding.plain.i18n.welcome_text
import com.ismartcoding.plain.i18n.work

import com.ismartcoding.plain.platform.system.*
import com.ismartcoding.plain.rust.graphql.RustGraphqlSubscriptions
import com.ismartcoding.plain.rust.native.RustNativeBindings
import com.ismartcoding.plain.rust.host.RustHostApiHandler
import com.ismartcoding.plain.ui.i18n.LocaleHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.concurrent.Volatile

object RustRuntime {
    private val lock = PlatformLock()
    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile var isCoreInitialized: Boolean = false
        private set

    val dataDir: String by lazy { dataDirPath() }
    @Volatile private var logPath: String? = null
    val logFile: String get() = checkNotNull(logPath) { "Rust log path is not initialized" }
    @Volatile private var sharedPreviewPath: String? = null
    val sharedPreviewDir: String get() = checkNotNull(sharedPreviewPath) { "Rust shared preview cache is not initialized" }

    private val legacyUpgradePrompt = MutableStateFlow<RustStartupResult?>(null)
    internal val pendingLegacyUpgrade = legacyUpgradePrompt.asStateFlow()

    internal fun dismissLegacyUpgradePrompt() {
        legacyUpgradePrompt.value = null
    }

    private var sessionToken: String? = null
    private var collectorsStarted = false

    fun start() = lock.withLock {
        val token = sessionToken ?: generateChaCha20Key().also { sessionToken = it }
        val config = if (isCoreInitialized) rustStartupConfig else rustStartupConfig.copy(
            starterData = StarterData(
                welcomeMessage = LocaleHelper.getString(Res.string.welcome_text),
                samples = StarterSamples(
                    roomDatabaseDirectory = roomDatabaseDirectory(),
                    sampleNote = LocaleHelper.getString(Res.string.note_sample1),
                    lightMusic = LocaleHelper.getString(Res.string.light_music),
                    movie = LocaleHelper.getString(Res.string.movie),
                    family = LocaleHelper.getString(Res.string.family),
                    important = LocaleHelper.getString(Res.string.important),
                    todo = LocaleHelper.getString(Res.string.todo),
                    personal = LocaleHelper.getString(Res.string.personal),
                    work = LocaleHelper.getString(Res.string.work),
                ),
            ),
        )
        val result = JsonHelper.jsonDecode<RustStartupResult>(RustNativeBindings.startCore(
            dataDir, token, JsonHelper.jsonEncode(config)))
        check(result.errorCode.isEmpty()) { result.error }
        require(result.logFile.startsWith('/')) { "Rust log file path required" }
        require(result.sharedPreviewDir.startsWith('/')) { "Rust shared preview cache path required" }
        logPath = result.logFile
        sharedPreviewPath = result.sharedPreviewDir
        if (!collectorsStarted) {
            Prefs.load()
            legacyUpgradePrompt.value = result.takeIf { it.offerLegacyUpgrade || it.legacyUpgradeError != null }
            isCoreInitialized = true
            RustHostApiHandler.start(scope)
            RustGraphqlSubscriptions.start(scope)
            SubscriptionObservers.start(scope)
            collectorsStarted = true
        }
    }
}
