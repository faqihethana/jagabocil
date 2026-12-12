package com.jagabocil.app

import android.app.Application
import android.content.Context
import android.media.MediaPlayer
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.File
import javax.crypto.Cipher
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody

class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val store = SessionStore(application)
    val api = Api(store.token())
    internal var savedAccounts by mutableStateOf(store.accounts()); private set
    private var activeAccountId by mutableStateOf(store.activeAccountId())
    internal val activeAccount get() = savedAccounts.firstOrNull { loggedIn && it.id == activeAccountId }
    internal var accountForPassword by mutableStateOf<SavedAccount?>(null); private set
    private var pendingBiometric: BiometricRequest? = null
    private data class BiometricRequest(val account: SavedAccount, val enabling: Boolean)
    internal val quran = QuranLibrary(application)
    internal val bookTemplates: List<Story> by lazy {
        application.assets.open("book-catalog.json").bufferedReader().use { api.json.decodeFromString(it.readText()) }
    }
    val infrared = Infrared(application)
    val wifiTv = WifiTv(application)
    internal val tvRemote = TvWifiRemote(application, wifiTv)
    private val parentTvPreferences = application.getSharedPreferences("parent_tv_remote", Context.MODE_PRIVATE)
    private val tvNames = application.getSharedPreferences("tv_names", Context.MODE_PRIVATE)
    private var savedTvNames by mutableStateOf(tvNames.all.toMap())
    private var parentTvSettings by mutableStateOf<TvSettings?>(null)
    internal val parentTvTarget get() = activeAccount?.takeIf { it.role == "parent" }?.let { account ->
        parentTvSettings?.let { TvTarget("parent:${account.id}", it) }
    }
    private val tvTimers = TvWatchTimers(application)
    private var activeTvTimers by mutableStateOf(tvTimers.list())
    private val timerObserver = tvTimers.observe { activeTvTimers = tvTimers.list() }
    internal var tvAlarmAllowed by mutableStateOf(tvTimers.canSchedule()); private set
    private val tvDiscovery = TvDiscovery(application, wifiTv)
    private val notifications = ReviewNotifications(application)
    var notificationsEnabled by mutableStateOf(notifications.enabled); private set
    var recoveryCode by mutableStateOf<String?>(null); private set
    var tvPairCodeNeeded by mutableStateOf(false); private set
    private var foreground = true
    private val recorder = AudioRecorder(application)
    private var player: MediaPlayer? = null
    private var playbackFile: File? = null
    private var ticker: Job? = null
    private var refreshJob: Job? = null
    private var lastLoadedAt = 0L
    private var recordedSurahId: String? = null
    private var recordedRevision: Int? = null
    private var recordedBookId: String? = null
    private var recordedTask: Pair<ReadingTask, Int>? = null
    private var loadedStoryOwner: String? = null
    private var clockOffset = 0L
    var dashboard by mutableStateOf<Dashboard?>(null); private set
    var busy by mutableStateOf(false); private set
    var checkingReadingResult by mutableStateOf(false); private set
    var message by mutableStateOf<String?>(null)
    var recording by mutableStateOf(false); private set
    var seconds by mutableIntStateOf(0); private set
    var uploading by mutableStateOf(false); private set
    var uploadError by mutableStateOf<String?>(null); private set
    var sentRecordingId by mutableStateOf<String?>(null); private set
    fun acknowledgeSent(id: String) { if (sentRecordingId == id) sentRecordingId = null }
    private val onboarding = application.getSharedPreferences("child-onboarding", android.content.Context.MODE_PRIVATE)
    var awaitingFirstReading by mutableStateOf(onboarding.getStringSet("waiting", emptySet()).orEmpty().toSet())
        private set
    private fun rememberWaiting(ids: Set<String>) {
        if (ids == awaitingFirstReading) return
        awaitingFirstReading = ids
        onboarding.edit { putStringSet("waiting", ids) }
    }
    var recordedFile by mutableStateOf<File?>(null); private set
    var playing by mutableStateOf<String?>(null); private set
    var selectedSurahId by mutableStateOf<String?>(null); private set
    var readingBook by mutableStateOf(false); private set
    internal var selectedBook by mutableStateOf<Story?>(null); private set
    private var selectedTaskId by mutableStateOf<String?>(null)
    internal var generatedStories by mutableStateOf<Map<String, Story>>(emptyMap()); private set
    var tvPaired by mutableStateOf(false); private set
    internal val needsTvSetup: Boolean
        get() {
            val data = dashboard ?: return false
            if (data.role != "child") return false
            val child = data.children.firstOrNull() ?: return false
            return when {
                child.awaitsTv -> true
                child.tvTransport == "infrared" -> !infrared.available
                else -> !tvPaired
            }
        }
    var tvPairError by mutableStateOf<String?>(null); private set
    private var tvReturnScreen = "home"
    private var profileRemoteReturnScreen = "home"
    private var accountReturnScreen = "home"
    private var accountPickerReturn = "home"
    private var booksReturnScreen = "home"
    private var reviewFromNotification: String? = null
    private var tutorialReturnScreen = "home"
    var screen by mutableStateOf(when {
        loggedIn -> "home"
        savedAccounts.isNotEmpty() -> "account-picker"
        !onboarding.getBoolean("tutorial-seen", false) -> "tutorial"
        else -> "home"
    })

    fun openTutorial() {
        if (screen == "tutorial" || busy || recording || recordedFile != null) return
        tutorialReturnScreen = screen
        screen = "tutorial"
    }

    fun closeTutorial() {
        onboarding.edit { putBoolean("tutorial-seen", true) }
        screen = tutorialReturnScreen
    }

    val loggedIn get() = api.token.isNotEmpty()
    fun serverNow() = System.currentTimeMillis() + clockOffset

    init {
        application.cacheDir.listFiles()?.filter { it.name.startsWith("ngaji-") || it.name.startsWith("listen-") }?.forEach { it.delete() }
        viewModelScope.launch(Dispatchers.IO) { runCatching { tvTimers.restore() } }
        if (loggedIn) {
            notifications.schedule()
            refresh()
        }
    }
    private fun action(onError: ((String) -> Unit)? = null, clearOnUnauthorized: Boolean = true, work: suspend () -> Unit) {
        if (busy || pendingBiometric != null) return
        refreshJob?.cancel()
        refreshJob = null
        busy = true
        viewModelScope.launch {
            try { work() }
            catch (e: Exception) {
                if (e is CancellationException) throw e
                if (clearOnUnauthorized && e is ApiError && e.status == 401 && loggedIn) clearSession()
                val error = if (e is java.io.IOException) "JagaBocil belum bisa terhubung. Periksa koneksi internet lalu coba lagi."
                    else e.message ?: "Ada kendala. Coba lagi, ya."
                if (onError == null) message = error else onError(error)
            } finally { busy = false }
        }
    }
    private fun clearSession() {
        activeAccount?.takeIf { it.biometricSession != null }?.let(::invalidateBiometric)
        dashboard?.takeIf { it.role == "child" }?.children?.firstOrNull()?.tvTarget()?.let(tvRemote::forget)
        store.clear()
        api.token = ""
        activeAccountId = null
        resetSessionState()
        screen = if (savedAccounts.isEmpty()) "home" else "account-picker"
    }
    private fun resetSessionState() {
        sentRecordingId = null
        dashboard = null
        recoveryCode = null
        selectedSurahId = null
        readingBook = false
        selectedBook = null
        selectedTaskId = null
        generatedStories = emptyMap()
        loadedStoryOwner = null
        tvPaired = false
        tvPairError = null
        parentTvSettings = null
        tvReturnScreen = "home"
        profileRemoteReturnScreen = "home"
        accountReturnScreen = "home"
        accountPickerReturn = "home"
        booksReturnScreen = "home"
        lastLoadedAt = 0L
        reviewFromNotification = null
        accountForPassword = null
        screen = "home"
        discardRecording()
        tvRemote.cancelPair()
        tvPairCodeNeeded = false
        notifications.clearSession()
    }
    private suspend fun load() {
        val token = api.token
        val result = api.dashboard()
        coroutineContext.ensureActive()
        applyDashboard(result, token)
    }
    internal suspend fun applyDashboard(result: Dashboard, token: String) {
        val current = activeAccount
        val username = result.username ?: result.children.firstOrNull()?.username.takeIf { result.role == "child" }
        if (current == null && !username.isNullOrBlank()) {
            val account = SavedAccount(result.role, username, result.name)
            store.save(token, account)
            activeAccountId = account.id
            savedAccounts = store.accounts()
        } else if (current != null && current.name != result.name) {
            store.remember(current.copy(name = result.name))
            savedAccounts = store.accounts()
        }
        clockOffset = result.serverTime - System.currentTimeMillis()
        lastLoadedAt = SystemClock.elapsedRealtime()
        if (result.role == "parent") rememberWaiting(awaitingFirstReading - result.recitations.map { it.childId }.toSet())
        val previous = dashboard
        if (previous == null || previous != result.copy(serverTime = previous.serverTime)) dashboard = result
        if (result.role == "child") {
            val child = result.children.firstOrNull()
            if (previous?.children?.firstOrNull()?.tvTarget() != child?.tvTarget()) {
                cancelTvPair()
                tvPairError = null
            }
            tvPaired = child?.tvTarget()?.let(tvRemote::paired) == true
            if (child?.readingAssignment != "free") {
                selectedSurahId = null
                selectedBook = null
                readingBook = false
            }
        }
        if (result.role == "parent") {
            parentTvSettings = activeAccount?.let { account ->
                parentTvPreferences.getString(account.id, null)?.let { encoded ->
                    runCatching { api.json.decodeFromString<TvSettings>(encoded) }.getOrNull()
                }
            }
        }
        reviewFromNotification?.let { id ->
            reviewFromNotification = null
            if (result.role == "parent") screen = "review:$id"
        }
        if (notificationsEnabled) withContext(Dispatchers.IO) { notifications.observe(result, token) }
    }
    fun refresh() { if (foreground && loggedIn) action { load() } }
    fun checkReadingResult(recitationId: String) {
        if (!foreground || !loggedIn || dashboard?.role != "child") return
        action {
            checkingReadingResult = true
            try {
                load()
                val recitation = dashboard?.recitations?.firstOrNull { it.id == recitationId }
                when (recitation?.status) {
                    "pending" -> message = "Belum ada keputusan. Bacaanmu masih menunggu diperiksa orang tua."
                    null -> message = "Rekaman ini sudah tidak tersedia."
                    else -> Unit
                }
            } finally {
                checkingReadingResult = false
            }
        }
    }
    private fun refreshQuietly() {
        if (!foreground || !loggedIn || busy || pendingBiometric != null || recording || recordedFile != null || refreshJob?.isActive == true) return
        refreshJob = viewModelScope.launch {
            try {
                load()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (error is ApiError && error.status == 401) {
                    clearSession()
                    message = error.message
                }
            }
        }
    }
    fun pollUpdates() {
        val data = dashboard ?: return
        if (SystemClock.elapsedRealtime() - lastLoadedAt < 15_000) return
        val readingScreen = screen in listOf("home", "history", "child-reading") || screen == "tv-setup" && !tvPairCodeNeeded
        if (data.role == "parent" && (readingScreen || screen.startsWith("review:")) ||
            data.role == "child" && (readingScreen && (data.readingAssignments || data.recitations.any { it.status == "pending" }) ||
                screen == "books" && data.readingAssignments)) {
            refreshQuietly()
        }
    }
    fun authenticate(username: String, password: String, child: Boolean, register: Boolean) = action(clearOnUnauthorized = false) {
        val path = if (child) "/auth/child/login" else if (register) "/auth/register" else "/auth/login"
        val auth = api.json.decodeFromString<Auth>(api.request(path, "POST",
            api.body("username" to username.trim(), "password" to password), authenticated = false))
        val result = Api(auth.token).dashboard()
        val account = SavedAccount(auth.role, result.username ?: username.trim(), auth.name)
        store.save(auth.token, account)
        store.removeBiometricKey(account)
        activateAccount(account, auth.token, result)
    }
    private suspend fun activateAccount(account: SavedAccount, token: String, data: Dashboard) {
        resetSessionState()
        api.token = token
        activeAccountId = account.id
        savedAccounts = store.accounts()
        applyDashboard(data, token)
        notifications.schedule()
    }
    internal fun openAccountPicker() {
        if (busy || recording || recordedFile != null) return
        stopPlayback()
        accountPickerReturn = screen
        screen = "account-picker"
    }
    internal fun closeAccountPicker() {
        if (!busy) screen = accountPickerReturn
    }
    internal fun openPasswordLogin(account: SavedAccount? = null) {
        if (busy) return
        accountForPassword = account
        screen = "account-login"
    }
    internal fun beginBiometric(account: SavedAccount, enabling: Boolean): Cipher? {
        if (busy || pendingBiometric != null || (enabling && activeAccount?.id != account.id)) return null
        return try {
            val cipher = store.biometricCipher(account, enabling)
            refreshJob?.cancel()
            pendingBiometric = BiometricRequest(account, enabling)
            cipher
        } catch (_: Exception) {
            if (enabling) {
                store.removeBiometricKey(account)
                message = "Biometrik belum bisa diaktifkan. Coba lagi."
            } else {
                invalidateBiometric(account)
                openPasswordLogin(account)
                message = "Biometrik perlu disiapkan ulang. Masuk dengan kata sandi."
            }
            null
        }
    }
    internal fun cancelBiometric(usePassword: Boolean, error: String? = null) {
        val request = pendingBiometric ?: return
        pendingBiometric = null
        if (usePassword && !request.enabling) openPasswordLogin(request.account)
        if (error != null) message = error
    }
    internal fun completeBiometric(cipher: Cipher) {
        val request = pendingBiometric ?: return
        pendingBiometric = null
        val account = request.account
        if (request.enabling) {
            action {
                store.protect(api.token, account, cipher)
                savedAccounts = store.accounts()
                message = "Login biometrik sudah aktif."
            }
        } else action(clearOnUnauthorized = false) {
            val token = try { store.authenticate(account, cipher) } catch (_: java.security.GeneralSecurityException) {
                requirePassword(account, "Biometrik perlu disiapkan ulang. Masuk dengan kata sandi.")
                return@action
            }
            val data = try { Api(token).dashboard() } catch (error: ApiError) {
                if (error.status != 401) throw error
                requirePassword(account, "Sesi habis. Masuk dengan kata sandi.")
                return@action
            }
            store.activateUnlocked(token, account)
            activateAccount(account, token, data)
        }
    }
    private fun requirePassword(account: SavedAccount, reason: String) {
        invalidateBiometric(account)
        accountForPassword = account.copy(biometricSession = null)
        screen = "account-login"
        message = reason
    }
    internal fun disableBiometric() = action {
        val account = activeAccount ?: return@action
        store.save(api.token, account.copy(biometricSession = null))
        store.removeBiometricKey(account)
        savedAccounts = store.accounts()
        message = "Login biometrik sudah dinonaktifkan."
    }
    private fun invalidateBiometric(account: SavedAccount) {
        store.remember(account.copy(biometricSession = null))
        store.removeBiometricKey(account)
        savedAccounts = store.accounts()
    }
    fun setNotifications(enabled: Boolean) {
        if (!enabled) {
            notifications.disable()
            notificationsEnabled = false
            return
        }
        val data = dashboard ?: return
        if (!notifications.permitted()) {
            message = "Izinkan notifikasi JagaBocil di pengaturan Android."
            return
        }
        notifications.enable(data.copy(serverTime = serverNow()), api.token)
        notificationsEnabled = true
    }
    fun createRecoveryCode(password: String, onError: (String) -> Unit, onComplete: () -> Unit) = action(onError) {
        recoveryCode = api.json.decodeFromString<RecoveryCode>(
            api.request("/auth/recovery-code", "POST", api.body("password" to password))
        ).code
        dashboard = dashboard?.copy(recoveryConfigured = true)
        onComplete()
    }
    fun dismissRecoveryCode() { recoveryCode = null }
    fun startCheckout(openBrowser: (String) -> Unit) = action {
        val result = api.json.decodeFromString<BillingResult>(api.request("/billing/checkout", "POST"))
        dashboard = dashboard?.copy(billing = result.billing)
        val url = result.checkoutUrl
        if (url != null) {
            val uri = url.toUri()
            check(uri.scheme == "https" && uri.host == "app.sandbox.midtrans.com" && uri.userInfo == null) {
                "Alamat checkout Midtrans tidak valid."
            }
            openBrowser(url)
        } else message = billingMessage(result.billing)
    }
    fun checkPayment() = action {
        val result = api.json.decodeFromString<BillingResult>(api.request("/billing/sync", "POST"))
        dashboard = dashboard?.copy(billing = result.billing)
        message = billingMessage(result.billing)
    }
    private fun billingMessage(billing: Billing) = when {
        billing.pending -> "Pembayaran belum terkonfirmasi. Cek lagi sebentar."
        (billing.expiresAt ?: 0L) > serverNow() -> "JagaBocil Plus Sandbox aktif."
        else -> "Belum ada pembayaran terkonfirmasi. Mulai checkout jika ingin mencoba lagi."
    }
    fun recover(username: String, code: String, password: String, onError: (String) -> Unit, onComplete: () -> Unit) = action(onError, clearOnUnauthorized = false) {
        api.request("/auth/recover", "POST",
            api.body("username" to username, "code" to code, "password" to password), authenticated = false)
        onComplete()
        message = "Kata sandi sudah diganti. Silakan masuk dengan kata sandi baru."
    }
    fun logout() = action {
        stopPlayback(); discardRecording()
        runCatching { api.request("/auth/logout", "POST") }
        activeAccount?.let(store::forget)
        savedAccounts = store.accounts()
        clearSession()
    }
    fun addChild(name: String, username: String, password: String, onCreated: () -> Unit) = action {
        val child = api.json.decodeFromString<UpdatedChild>(api.request("/children/accounts", "POST",
            api.body("name" to name, "username" to username, "password" to password))).child
        dashboard = dashboard?.let { it.copy(children = (it.children + child).sortedBy { profile -> profile.name }) }
        rememberWaiting(awaitingFirstReading + child.id)
        onCreated()
        message = "Akun ${child.name} siap. Masuk di HP anak dengan username dan kata sandinya."
    }
    fun saveChildAccount(child: Child, username: String, password: String, onError: (String) -> Unit, onSaved: () -> Unit) = action(onError) {
        val updated = api.json.decodeFromString<UpdatedChild>(api.request("/children/${child.id}/account", "PUT",
            api.body("username" to username, "password" to password))).child
        dashboard = dashboard?.let { data -> data.copy(children = data.children.map { if (it.id == updated.id) updated else it }) }
        onSaved()
        message = "Login ${updated.name} sudah disimpan."
    }
    fun policy(child: Child, p: Policy) = action {
        api.request("/children/${child.id}/policy", "PUT", api.json.encodeToString(p).toRequestBody("application/json".toMediaType()))
        load()
        message = "Aturan disimpan. Anak perlu merekam bacaan baru."
        if (screen == "settings:${child.id}") screen = "child-profile:${child.id}"
    }
    internal fun saveReadingTask(child: Child, fields: List<Pair<String, String>>, onSaved: () -> Unit) = action {
        val updated = api.json.decodeFromString<UpdatedChild>(api.request("/children/${child.id}/reading-task", "PUT",
            api.body(*fields.toTypedArray()))).child
        dashboard = dashboard?.let { data -> data.copy(children = data.children.map { if (it.id == updated.id) updated else it }) }
        onSaved()
        message = "Tugas bacaan ${child.name} disimpan."
        load()
    }
    internal fun saveReadingTasks(child: Child, tasks: List<ReadingTask>, onSaved: () -> Unit) = action {
        val body = api.json.encodeToString(ReadingTaskPlan(tasks)).toRequestBody("application/json".toMediaType())
        val updated = api.json.decodeFromString<UpdatedChild>(api.request("/children/${child.id}/reading-tasks", "PUT", body)).child
        dashboard = dashboard?.let { data -> data.copy(children = data.children.map { if (it.id == updated.id) updated else it }) }
        onSaved()
        message = "Tugas bacaan ${child.name} disimpan."
        load()
    }
    fun revoke(id: String) = action { api.request("/children/$id/devices", "DELETE"); load(); message = "Perangkat anak diputus dan izin dicabut." }
    fun deleteChild(child: Child, onError: (String) -> Unit) = action(onError) {
        try {
            api.request("/children/${child.id}", "DELETE")
        } catch (error: ApiError) {
            if (error.status != 404) throw error
            load()
            if (dashboard?.children?.any { it.id == child.id } == true) throw error
        }
        stopPlayback()
        rememberWaiting(awaitingFirstReading - child.id)
        tvRemote.forget(child.tvTarget())
        savedAccounts.firstOrNull { it.role == "child" && it.username.equals(child.username, ignoreCase = true) }?.let(store::forget)
        savedAccounts = store.accounts()
        dashboard = dashboard?.let { data ->
            data.copy(
                children = data.children.filterNot { it.id == child.id },
                recitations = data.recitations.filterNot { it.childId == child.id },
            )
        }
        if (screen == "child-profile:${child.id}") screen = "family"
        message = "Profil ${child.name} sudah dihapus."
    }
    fun review(id: String, approve: Boolean) = action {
        api.request("/recitations/$id/review", "POST", api.body("decision" to if (approve) "approve" else "reject")); load()
        if (screen == "review:$id") { stopPlayback(); screen = "home" }
        message = if (approve) dashboard?.approvalMessage(id, serverNow()) ?: "Bacaan disetujui." else "Permintaan untuk membaca ulang sudah dikirim."
    }
    fun openReview(id: String) {
        if (!loggedIn) return
        val data = dashboard
        if (data == null) { reviewFromNotification = id; refresh(); return }
        reviewFromNotification = null
        if (data.role != "parent") return
        screen = "review:$id"
        if (data.recitations.none { it.id == id }) refreshQuietly()
    }
    fun deleteRecording(id: String) = action {
        stopPlayback()
        api.request("/recitations/$id", "DELETE")
        load()
        if (screen == "review:$id") screen = "home"
    }
    fun openAccountSettings() {
        accountReturnScreen = screen
        screen = "account"
    }
    internal fun openBiometricSettings() {
        accountReturnScreen = screen
        screen = "biometric-settings"
    }
    fun closeAccountSettings() { screen = accountReturnScreen }
    fun openBooks(returnTo: String = "home") {
        booksReturnScreen = returnTo
        screen = "books"
    }
    fun closeBooks() { screen = booksReturnScreen }
    fun selectSurah(id: String) {
        if (recording || recordedFile != null || busy ||
            dashboard?.children?.firstOrNull()?.readingAssignment != "free" || quran.chapter(id)?.ayahs == null) return
        selectedSurahId = id
        readingBook = false
        screen = "child-reading"
    }
    internal fun selectBook(book: Story) {
        if (recording || recordedFile != null || busy || dashboard?.role != "child" ||
            dashboard?.children?.firstOrNull()?.readingAssignment != "free") return
        if (readingStep(false, false, dashboard?.recitations.orEmpty(), serverNow()) != ReadingStep.Read) {
            message = "Bacaan untuk izin TV masih aktif. Cek statusnya di Beranda."
            return
        }
        selectedBook = book
        readingBook = true
        screen = "child-reading"
    }
    internal fun selectedTask(child: Child) = child.readingTasks.find { it.id == selectedTaskId }
    internal fun openTask(task: ReadingTask) {
        if (busy || recording || recordedFile != null) return
        val data = dashboard ?: return
        if (data.children.firstOrNull()?.readingTasks?.any { it.id == task.id } != true ||
            data.activeTaskRecitations.any { it.taskId == task.id }) return
        selectedTaskId = task.id
        screen = "child-reading"
    }
    internal suspend fun loadGeneratedStories(childId: String) {
        if (loadedStoryOwner == childId) return
        val session = api.token
        val books = api.generatedStories()
        coroutineContext.ensureActive()
        if (session != api.token || dashboard?.children?.firstOrNull()?.id != childId) return
        generatedStories = books.mapNotNull { book -> book.templateId?.let { it to book } }.toMap() + generatedStories
        loadedStoryOwner = childId
    }
    internal suspend fun generateStory(templateId: String) {
        val session = api.token
        val book = api.writeStory(templateId)
        coroutineContext.ensureActive()
        if (session == api.token) generatedStories = generatedStories + (templateId to book)
    }
    fun startRecording() {
        if (busy || recording || recordedFile != null) return
        val data = dashboard ?: return
        if (data.role != "child" || needsTvSetup) return
        val child = data.children.firstOrNull() ?: return
        val assigned = child.readingAssignment != "free"
        val task = selectedTask(child)
        if (child.readingAssignment == "plan" &&
            (task == null || data.activeTaskRecitations.any { it.taskId == task.id })) return
        val useBook = task?.kind == "book" || child.readingAssignment == "book" || (!assigned && data.bookLibrary && readingBook)
        val book = if (useBook && !assigned) selectedBook ?: return else null
        if (useBook && assigned && task?.text == null && child.bookReading == null) return
        val revision = if (useBook || data.readingAssignments) child.tvRevision ?: return else null
        val surahId = task?.surahId ?: if (assigned) child.surahId else selectedSurahId ?: child.surahId
        val chapter = if (useBook) null else quran.chapter(surahId)?.takeIf { it.ayahs != null } ?: return
        val maxSeconds = chapter?.maxRecordingSeconds ?: 180
        try {
            stopPlayback()
            recorder.start(maxSeconds)
            recordedSurahId = chapter?.id
            recordedRevision = revision
            recordedBookId = book?.id
            recordedTask = task?.let { it to child.readingCycle }
            recordedFile = null; seconds = 0; recording = true
            val started = SystemClock.elapsedRealtime()
            ticker = viewModelScope.launch {
                while (recording) {
                    delay(200); seconds = ((SystemClock.elapsedRealtime() - started) / 1000).toInt()
                    if (seconds >= maxSeconds - 5) finishRecording()
                }
            }
        } catch (_: Exception) { message = "Mikrofon belum bisa dipakai. Cek izin mikrofon, lalu coba lagi." }
    }
    fun finishRecording() {
        if (!recording) return
        ticker?.cancel(); recording = false
        try { recordedFile = recorder.stop() } catch (_: Exception) { recordedFile = null; message = "Rekaman terlalu singkat atau terputus. Yuk, ulangi." }
    }
    fun discardRecording() {
        stopPlayback(); ticker?.cancel(); recording = false; recorder.discard()
        uploadError = null
        recordedFile = null; recordedSurahId = null; recordedRevision = null; recordedBookId = null; recordedTask = null; seconds = 0
    }
    fun foregrounded() {
        val wasActive = foreground
        foreground = true
        val alarmAllowed = tvTimers.canSchedule()
        if (alarmAllowed && !tvAlarmAllowed) viewModelScope.launch(Dispatchers.IO) { runCatching { tvTimers.restore() } }
        tvAlarmAllowed = alarmAllowed
        if (!wasActive && SystemClock.elapsedRealtime() - lastLoadedAt >= 15_000) {
            if (dashboard == null) refresh() else refreshQuietly()
        }
    }
    fun backgrounded() { foreground = false; refreshJob?.cancel(); cancelTvPair(); if (recording) { discardRecording(); message = "Rekaman dihentikan saat aplikasi ditutup. Silakan rekam ulang." }; stopPlayback() }
    fun cancelTvPair() { tvRemote.cancelPair(); tvPairCodeNeeded = false }
    internal suspend fun discoverTvs() = tvDiscovery.find()

    private fun TvTarget.nameKey() = with(settings) {
        "$credentialScope|$tvTransport|$tvBrand|$tvPlatform|$tvHost|${if (wakeOnly) tvMac else ""}"
    }

    internal fun tvName(target: TvTarget) = savedTvNames[target.nameKey()] as? String

    internal fun saveTvName(target: TvTarget, name: String) {
        val clean = name.filterNot(Char::isISOControl).trim().take(64)
        if (clean.isBlank()) return
        tvNames.edit { putString(target.nameKey(), clean) }
        savedTvNames = tvNames.all.toMap()
    }

    fun openTvSetup() {
        if (busy || recording || recordedFile != null) return
        tvPairError = null
        tvReturnScreen = screen
        screen = "tv-setup"
    }

    fun leaveTvSetup() {
        cancelTvPair()
        screen = tvReturnScreen
    }

    internal fun saveTv(settings: TvSettings, connect: Boolean = false, name: String? = null) = action {
        cancelTvPair()
        tvPairError = null
        val selected = dashboard?.children?.singleOrNull()
        val child = if (selected != null && selected.tvTarget().settings == settings) {
            selected
        } else {
            val body = api.json.encodeToString(settings).toRequestBody("application/json".toMediaType())
            api.json.decodeFromString<UpdatedChild>(api.request("/child/tv", "PUT", body)).child
        }
        dashboard = dashboard?.copy(children = listOf(child))
        val target = child.tvTarget()
        if (name != null && tvName(target) == null) saveTvName(target, name)
        tvPaired = tvRemote.paired(target)
        if (connect && foreground && !tvPaired) connectTv(target)
        else message = "Pilihan TV disimpan."
    }

    fun pairTv(c: Child) = action { connectTv(c.tvTarget()) }
    private suspend fun connectTv(target: TvTarget) {
        message = if (target.settings.tvPlatform == "androidtv") "Meminta kode dari TV…"
            else "Nyalakan TV dan setujui JagaBocil pada layar TV jika diminta."
        tvPairError = null
        val paired = try {
            tvRemote.pair(target)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            val detail = if (error is java.io.IOException) "Layanan remote di ${target.settings.tvHost} belum menjawab."
                else error.message ?: "TV belum berhasil dipasangkan."
            if (needsTvSetup) {
                message = null
                tvPairError = detail
            } else {
                message = detail
            }
            return
        }
        if (!foreground) { cancelTvPair(); return }
        tvPairCodeNeeded = !paired
        if (paired) {
            tvPaired = true
            message = "TV terhubung ke HP ini."
        }
    }
    fun finishTvPair(code: String) = action {
        try {
            tvRemote.finishPair(code)
            tvPaired = true
            message = "Android TV terhubung."
        } finally {
            tvPairCodeNeeded = false
        }
    }
    internal fun childPower(command: TvPower) {
        val data = dashboard ?: return
        if (!foreground || data.role != "child" || screen != "tv-setup" || needsTvSetup) return
        val child = data.children.firstOrNull() ?: return
        if (command == TvPower.Off) {
            action { turnOff(child.tvTarget()) }
            return
        }
        val permit = data.remotePermit(serverNow())
        if (permit == null) {
            message = "Tunggu persetujuan bacaan untuk menyalakan TV."
            return
        }
        power(permit.recitationId, toggle = command == TvPower.Toggle)
    }

    internal fun openParentTvRemote() {
        if (!busy && dashboard?.role == "parent") screen = "parent-remote"
    }

    internal fun openProfileTvRemote(child: Child) {
        if (busy || dashboard?.role != "parent") return
        profileRemoteReturnScreen = screen
        screen = "parent-remote:${child.id}"
    }

    internal fun leaveParentTvRemote() {
        if (busy) return
        cancelTvPair()
        screen = if (screen.startsWith("parent-remote:")) profileRemoteReturnScreen else "home"
    }

    internal fun saveParentTv(settings: TvSettings, name: String? = null) = action {
        val account = activeAccount?.takeIf { it.role == "parent" && dashboard?.role == "parent" } ?: return@action
        cancelTvPair()
        parentTvPreferences.edit { putString(account.id, api.json.encodeToString(settings)) }
        parentTvSettings = settings
        val target = parentTvTarget ?: return@action
        if (name != null && tvName(target) == null) saveTvName(target, name)
        if (!settings.infrared && !settings.wakeOnly && !tvRemote.paired(target) && foreground) connectTv(target)
        else message = "TV dipilih untuk remote orang tua."
    }

    internal fun pairParentTv() = action {
        parentRemoteTarget()?.let { connectTv(it) }
    }

    internal fun pressTvKey(key: TvRemoteKey) = action {
        val data = dashboard ?: return@action
        val target = if (data.role == "child") {
            if (!foreground || screen != "tv-setup" || needsTvSetup) return@action
            data.children.firstOrNull()?.tvTarget()
        } else parentRemoteTarget()
        if (target == null) return@action
        sendTvKey(target, key)
    }

    private suspend fun sendTvKey(target: TvTarget, key: TvRemoteKey) {
        val route = screen
        val tv = target.settings
        require(key.availableFor(tv)) { "Tombol ini belum didukung koneksi TV." }
        if (tv.infrared) {
            withContext(Dispatchers.IO) { infrared.send(tv.tvBrand, key) }
        } else {
            val command = tvRemote.prepareRemoteKey(target, key)
            try {
                check(foreground && screen == route) { "Pengiriman tombol dibatalkan." }
                command.send()
            } finally {
                withContext(Dispatchers.IO) { command.close() }
            }
        }
    }

    private fun parentRemoteChild(): Child? = dashboard?.takeIf {
        it.role == "parent" && screen.startsWith("parent-remote:")
    }?.children?.firstOrNull { it.id == screen.substringAfter(':') && !it.awaitsTv }

    private fun parentRemoteTarget(): TvTarget? {
        if (!foreground || dashboard?.role != "parent") return null
        return if (screen == "parent-remote") parentTvTarget else parentRemoteChild()?.tvTarget()
    }

    internal fun parentPower(power: TvPower) = action {
        val target = parentRemoteTarget() ?: return@action
        val tv = target.settings
        val child = parentRemoteChild()
        when (power) {
            TvPower.Toggle -> {
                require(tv.supportsToggle && child?.tvWatchMinutes == null) { "Gunakan Nyalakan TV atau Matikan TV." }
                if (tv.infrared) withContext(Dispatchers.IO) { infrared.power(tv.tvBrand) }
                else withContext(Dispatchers.IO) { tvRemote.prepareToggle(target).use { it.send() } }
                message = "Perintah Power dikirim."
            }
            TvPower.On -> {
                child?.let(::checkTvTimerReady)
                val command = tvRemote.prepare(target)
                try {
                    check(parentRemoteTarget() == target) { "Pengiriman tombol dibatalkan." }
                    if (child != null) armTvTimer(child, child.tvWatchMinutes)
                    command.send()
                    message = "Perintah nyalakan TV dikirim."
                } finally { withContext(Dispatchers.IO) { command.close() } }
            }
            TvPower.Off -> turnOff(target)
        }
    }

    private suspend fun turnOff(target: TvTarget) {
        val tv = target.settings
        require(!tv.infrared && !tv.wakeOnly) { "Koneksi ini tidak punya perintah khusus untuk mematikan TV." }
        tvRemote.turnOff(tv.tvPlatform, tv.tvHost, tvRemote.pairedCredential(target))
        message = "Perintah matikan TV dikirim."
    }

    internal fun tvAlarmPermissionIntent() = tvTimers.permissionIntent()
    internal fun tvOffAt(child: Child): Long? = activeTvTimers.firstOrNull { it.matches(child) }?.let {
        System.currentTimeMillis() + tvTimers.remaining(it)
    }

    private fun checkTvTimerReady(child: Child) {
        if (child.tvWatchMinutes == null) return
        check(tvTimers.canSchedule()) { "Aktifkan Alarm & pengingat untuk menjalankan timer TV." }
        val running = tvTimers.list().firstOrNull { it.matches(child) } ?: return
        check(tvTimers.remaining(running) > 0) { "Timer sedang mematikan TV ini. Coba lagi sebentar." }
    }

    private suspend fun armTvTimer(child: Child, minutes: Int?) {
        if (minutes == null) return
        checkTvTimerReady(child)
        withContext(Dispatchers.IO) {
            if (tvTimers.list().none { it.matches(child) }) tvTimers.arm(child, minutes, tvRemote.pairedCredential(child.tvTarget()))
        }
    }

    fun checkTv(c: Child) = action {
        if (c.tvTransport == "wifi") {
            tvRemote.checkConnection(c.tvTarget())
            message = if (c.tvPlatform == "wol") {
                "Wi-Fi dan MAC siap untuk Wake-on-LAN. Coba nyalakan TV dari standby setelah mendapat izin."
            } else {
                "Koneksi TV berhasil. Izin power tetap utuh."
            }
        } else {
            infrared.check(c.tvBrand)
            message = "Infrared 38 kHz siap di HP ini. Coba tombol power setelah mendapat izin."
        }
    }
    fun upload() = action(onError = { error ->
        if (recordedFile != null) uploadError = error else message = error
    }) {
        val file = recordedFile ?: return@action
        uploadError = null
        uploading = true
        val result = try {
            api.json.decodeFromString<UploadedRecitation>(
                api.upload(file, recordedSurahId, recordedRevision, recordedBookId, recordedTask?.first?.id, recordedTask?.second),
            ).recitation
        } catch (error: ApiError) {
            if (error.status == 409) {
                discardRecording()
                load()
            }
            throw error
        } finally { uploading = false }
        discardRecording()
        sentRecordingId = result.id
        dashboard = dashboard?.let { data ->
            data.copy(
                recitations = listOf(result) + data.recitations.filter { it.id != result.id },
                activeTaskRecitations = if (result.taskId == null) data.activeTaskRecitations
                    else listOf(result) + data.activeTaskRecitations.filter { it.taskId != result.taskId },
            )
        }
        screen = "home"
        if (result.status != "pending") message = "Rekaman bacaan terkirim."
    }
    fun play(rec: Recitation) = action {
        if (playing == rec.id) { stopPlayback(); return@action }
        stopPlayback()
        val file = File.createTempFile("listen-", ".m4a", getApplication<Application>().cacheDir)
        playbackFile = file
        api.audio(rec.id, file)
        player = MediaPlayer().apply {
            setDataSource(file.absolutePath); prepare(); start()
            setOnCompletionListener { stopPlayback() }
            setOnErrorListener { _, _, _ -> stopPlayback(); message = "Rekaman belum bisa diputar."; true }
        }
        playing = rec.id
    }
    fun previewRecording() {
        if (playing == "local") { stopPlayback(); return }
        stopPlayback()
        runCatching {
            val file = recordedFile ?: return
            player = MediaPlayer().apply {
                setDataSource(file.absolutePath); prepare(); start()
                setOnCompletionListener { stopPlayback() }
                setOnErrorListener { _, _, _ -> stopPlayback(); true }
            }
            playing = "local"
        }.onFailure { stopPlayback(); message = "Rekaman belum bisa diputar. Coba rekam ulang." }
    }
    fun stopPlayback() { player?.release(); player = null; playing = null; playbackFile?.delete(); playbackFile = null }
    fun power(recitationId: String, toggle: Boolean = false) = action {
        val data = dashboard?.takeIf { it.role == "child" } ?: return@action
        val c = data.children.firstOrNull() ?: return@action
        val target = c.tvTarget()
        if (toggle) require(target.settings.supportsToggle && c.tvWatchMinutes == null) { "Gunakan Nyalakan TV atau Matikan TV." }
        checkTvTimerReady(c)
        val command = when {
            target.settings.infrared -> null
            toggle -> tvRemote.prepareToggle(target)
            else -> tvRemote.prepare(target)
        }
        try {
            check(foreground) { "Permintaan dibatalkan karena aplikasi ditutup." }
            if (command == null) infrared.check(c.tvBrand)
            val result = api.json.decodeFromString<Permit>(api.request("/tv/authorize", "POST",
                api.json.encodeToString(PowerRequest(recitationId, c.tvTransport, c.tvRevision, c.tvWatchMinutes != null && tvTimers.canSchedule())).toRequestBody("application/json".toMediaType())))
            require(result.authorized && result.expiresAt > serverNow()) { "Izin kedaluwarsa. Minta persetujuan baru." }
            check(foreground) { "Permintaan dibatalkan saat aplikasi ditutup. Izin yang sudah digunakan tidak dikembalikan." }
            require(result.tvTransport == c.tvTransport) { "Metode koneksi TV berubah. Muat ulang pengaturan." }
            if (result.tvTransport == "wifi") {
                require(command != null && c.tvMac == result.tvMac && c.tvPlatform == result.tvPlatform && c.tvHost == result.tvHost) { "Alamat TV berubah. Muat ulang pengaturan." }
                require(c.tvWatchMinutes == result.tvWatchMinutes) { "Durasi timer TV berubah. Muat ulang pengaturan." }
                armTvTimer(c, result.tvWatchMinutes)
                command.send()
                message = if (toggle) "Perintah Power dikirim." else "Permintaan nyalakan dikirim lewat Wi-Fi. Cek layar TV; dukungan standby berbeda pada tiap model."
            } else { infrared.power(result.tvBrand); message = "Sinyal power dikirim. Arahkan bagian infrared HP ke TV." }
        }
        finally { withContext(Dispatchers.IO) { runCatching { command?.close() } }; load() }
    }
    override fun onCleared() { timerObserver.close(); cancelTvPair(); discardRecording(); stopPlayback(); super.onCleared() }
}
