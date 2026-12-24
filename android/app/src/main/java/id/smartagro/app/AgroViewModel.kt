package id.smartagro.app

import android.app.Application
import androidx.core.content.edit
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** The account (lowercased email) whose introduction is still to be shown on this phone. */
private const val INTRO_KEY = "intro-for"
/** Web, iPhone and this phone share one account: re-read the server when Tane returns, at most every 30 s. */
internal fun returnRefreshDue(signedIn: Boolean, busy: Boolean, elapsedMs: Long) = signedIn && !busy && elapsedMs >= 30_000
enum class Screen { Login, Mfa, Intro, Products, Dashboard, History, Recap, Account, Rewards, Proofs, Garden, Security, ManageProducts, Gallery, Profile, DeleteAccount, DeletionPending }
/** Where the signed-out owner is: the welcome cover, Masuk/Daftar form, the emailed signup code, or the two reset steps. */
enum class AuthStep { Welcome, SignIn, SignUp, SignupCode, ResetEmail, ResetCode }
data class DeviceSetupReadings(val device: OwnedDevice, val readings: List<Reading>)
/** A care note waiting out its undo window before it is sent. */
data class PendingCare(val unitId: String, val kind: String, val at: Instant, val amountMl: Double?)
enum class RewardLoad { Idle, Loading, Ready, Failed }

data class RewardSection<T : Any>(val data: T? = null, val status: RewardLoad = RewardLoad.Idle) {
    fun loaded(result: Result<T>): RewardSection<T> = result.fold(
        onSuccess = { RewardSection(it,RewardLoad.Ready) },
        onFailure = { copy(status = RewardLoad.Failed) },
    )
    fun warning(label: String): String? = when {
        status != RewardLoad.Failed -> null
        data == null -> "$label belum dapat dimuat. Coba segarkan."
        else -> "$label belum dapat diperbarui. Menampilkan data sebelumnya."
    }
}

data class AppState(
    val islandUnitId: String? = null,
    /** An account inside its 14-day deletion grace period (it may only cancel), and the result of asking to delete. */
    val deletion: AccountDeletion? = null, val deletionScheduled: AccountDeletion? = null,
    /** The profile photo's bytes (WebP, JPEG or PNG as stored); null shows initials. */
    val avatar: ByteArray? = null,
    val screen: Screen = Screen.Login, val busy: Boolean = false, val message: String? = null, val messageIsError: Boolean = false,
    val auth: AuthStep = AuthStep.Welcome, val authEmail: String = "",
    val resetCodeRequested: Boolean = false,
    val soilMonth: SoilMonthState? = null,
    val cycleCareReady: Boolean = false,
    /** The pot Aktivitas is about; null is the whole garden. */
    val activityPot: String? = null,
    val historySensor: Sensor = Sensor.Moisture,
    val historyRange: HistoryRange = HistoryRange.Day, val historyChartWindow: HistoryWindow? = null,
    val products: List<Product> = emptyList(), val units: List<PlantUnit> = emptyList(),
    val overviews: List<Overview> = emptyList(), val selectedProduct: Product? = null,
    val selectedUnit: PlantUnit? = null, val history: List<Reading> = emptyList(), val historyLoaded: Boolean = false, val historyWindow: HistoryWindow? = null, val historySnapshot: Instant? = null, val historyCursor: HistoryCursor? = null,
    val displayName: String = "", val rewardBalance: RewardBalance? = null, val rewardLoaded: Boolean = false,
    val rewards: RewardWorkspace? = null, val proofs: List<ChainProof> = emptyList(), val proofsLoaded: Boolean = false,
    /** The sky over each place in the open, for Hari ini; the full forecast of one plant stays in [weather]. */
    val skies: Map<String, WeatherSnapshot> = emptyMap(),
    val weather: WeatherSnapshot? = null, val weatherSiteId: String? = null, val weatherBusy: Boolean = false, val weatherMessage: String? = null,
    val explanation: UnitExplanation? = null, val explanationUnitId: String? = null, val explanationDeviceId: String? = null,
    val explanationBusy: Boolean = false, val askingAdvice: Boolean = false, val explanationMessage: String? = null,
    val garden: Garden? = null, val gardenPlant: GardenPlant? = null, val catalogLoaded: Boolean = false, val email: String = "", val demo: Boolean = false, val demoAdvice: Map<String, Advice> = emptyMap(), val demoScenarios: Map<String, String> = emptyMap(),
    val archivedUnits: List<PlantUnit> = emptyList(), val devices: List<OwnedDevice> = emptyList(), val unitEvents: Map<String, List<UnitLifecycleEvent>> = emptyMap(),
    val deviceSetupReadings: DeviceSetupReadings? = null,
    val careJournal: List<CareEntry> = emptyList(), val careUnitId: String? = null, val careLoaded: Boolean = false,
    val careSnapshot: Instant? = null, val careNext: HistoryCursor? = null,
    val historyComparison: MeasurementComparison? = null, val comparisonUnitId: String? = null,
    val community: CommunityKnowledge? = null, val communitySpeciesId: Int? = null,
    val communityError: String? = null, val dashboardFromGarden: Boolean = false, val gardenFromDashboard: Boolean = false,
    val security: AccountSecurity? = null, val securityLoaded: Boolean = false, val recoveryStatus: RecoveryCodeStatus? = null,
    val totpEnrollment: TotpEnrollment? = null, val generatedRecoveryCodes: List<String>? = null,
    val publicStatus: ProductPublicStatus? = null, val publicStatusSerial: String = "",
    val activationChallenge: ActivationChallenge? = null, val activeTransfer: TransferOffer? = null, val activeTransferProductId: String? = null,
    val transferReauthProductId: String? = null,
    val unitProfiles: List<PublishedUnitProfile> = emptyList(), val unitProfilesLoaded: Boolean = false,
    val profileDetails: PublishedProfileDetails? = null,
    val ownershipRecoveries: List<OwnershipRecovery> = emptyList(), val recoveriesLoaded: Boolean = false,
    val casesSection: RewardSection<List<RewardCase>> = RewardSection(),
    val energySection: RewardSection<EnergyEvidence> = RewardSection(),
    val pendingCare: PendingCare? = null, val pendingCareSending: Boolean = false,
    val updatedAt: Instant? = null,
    val carePlants: List<CarePlant> = emptyList(), val deviceIssues: List<DeviceIssue> = emptyList(), val cachedAt: Instant? = null,
    val wateringOutlook: WateringOutlook? = null, val wateringRises: List<WateringRise> = emptyList(),
    val unitHealth: UnitHealth? = null, val careDetailsUnit: String? = null,
    val alertPreferences: AlertPreferences? = null, val alertsUnavailable: Boolean = false,
    val careShares: CareShares? = null,
) {
    val rewardCases get() = casesSection.data.orEmpty()
    val energyEvidence get() = energySection.data
    val rewardExtrasError get() = listOfNotNull(casesSection.warning("Data banding"), energySection.warning("Bukti energi"))
        .joinToString(" ").ifEmpty { null }
    val historyHasMore: Boolean get() = historyWindow != null
    fun plantCode(unit: PlantUnit): String = garden?.plants?.firstOrNull { it.unitId==unit.id && it.endedOn==null }?.tag ?: unitCode(unit,units)
    val weatherSite: GardenSite? get() {
        val plant=if(screen==Screen.Garden) gardenPlant else garden?.plants?.firstOrNull { it.unitId==selectedUnit?.id && it.endedOn==null && it.unitId!=null }
        return garden?.sites?.find { it.id==plant?.siteId }
    }
}
/** A practice reading every ten seconds, each half an hour of garden time. */
internal const val PRACTICE_READING_MS = 10_000L
/** Practice soil stops drying here: dry enough to ask for water, not a pot left for dead. */
internal const val PRACTICE_DRIEST = 20.0

internal const val CONNECTION_ERROR = "Koneksi terputus atau data tidak dapat dimuat. Coba lagi."

internal fun AppState.backScreen(): Screen? = when (screen) {
    Screen.Mfa -> if (!busy) Screen.Login else null
    Screen.Dashboard -> if (dashboardFromGarden && gardenPlant != null) Screen.Garden else Screen.Products
    Screen.Garden -> if (gardenFromDashboard && selectedUnit != null) Screen.Dashboard else Screen.Products
    Screen.Recap -> Screen.History
    Screen.History, Screen.Account -> Screen.Products
    Screen.DeleteAccount -> if (deletionScheduled == null) Screen.Account else null
    Screen.Rewards, Screen.Proofs, Screen.Security, Screen.ManageProducts, Screen.Gallery, Screen.Profile -> Screen.Account
    else -> null
}

class AgroViewModel @JvmOverloads internal constructor(
    application: Application,
    val config: BackendConfig = BackendConfig(BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_ANON_KEY, allowEmulatorHost = BuildConfig.DEBUG),
    private val api: AgroApi = AgroApi(config, SessionStore(application, config.url)),
) : AndroidViewModel(application) {
    private var careOwnerId: String? = null
    private fun islandPins(demo: Boolean) =
        IslandPinStore(prefs, config.url, if (demo) null else requireNotNull(careOwnerId))

    fun setIslandPin(unitId: String, pin: Boolean) {
        if (state.selectedUnit?.id != unitId || state.units.none { it.id == unitId }) return
        if (!state.demo && (careOwnerId == null || state.cachedAt != null || state.busy)) return
        if (!pin && state.islandUnitId != unitId) return
        val id = unitId.takeIf { pin }
        islandPins(state.demo).set(id)
        state = state.copy(islandUnitId = id)
        saveEvents.tryEmit(Unit)
    }

    private var pendingCsv: Pair<String, String>? = null
    private val accountFlows = AccountWorkflows(api)
    private val overviewCache = OverviewCache(java.io.File(application.filesDir, "care-cache"))
    private fun clearCareData(forgetSession: Boolean = false) = synchronized(SessionStore.lock) {
        cancelSoilMonth()
        clearPendingCare(pendingRequestId)
        careOwnerId = null
        if (forgetSession) SessionStore(getApplication(), config.url).clear()
        overviewCache.clear()
        CareNotifications.setEnabled(getApplication(), false)
        CareWidget.refresh(getApplication())
    }
    private fun restoreOverview() {
        if (state.email.isBlank() || state.demo) return
        val cached = overviewCache.load(config.url + ":" + state.email) ?: return
        runCatching {
            state = state.withCached(JSONObject(cached.json)).copy(cachedAt = cached.at, catalogLoaded = true)
        }
    }
    private val prefs get() = getApplication<Application>().getSharedPreferences("smart-agro", 0)
    var state by mutableStateOf(AppState())
        private set
    private val saveEvents = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    internal val saves: kotlinx.coroutines.flow.SharedFlow<Unit> = saveEvents
    private val operations = kotlinx.coroutines.sync.Mutex()
    private var weatherJob: kotlinx.coroutines.Job? = null
    private var weatherGeneration = 0
    private var historyGeneration = 0
    var restoringSession by mutableStateOf(config.valid)
        private set

    var overviewLoadingSince by mutableStateOf<Long?>(null)
        private set
    private var pendingJob: kotlinx.coroutines.Job? = null
    private var pendingRequestId: String? = null

    init {
        if (config.valid) run {
            try {
                if (!api.resume()) return@run
                val session = requireNotNull(api.session)
                state = state.copy(screen = if (introPending(session.email)) Screen.Intro else Screen.Products, email = session.email,
                    displayName = session.displayName)
            } finally {
                restoringSession = false
            }
            load()
        }
    }

    private fun run(action: suspend () -> Unit) {
        val account=state.email;val demo=state.demo
        viewModelScope.launch {
          operations.withLock {
            if(state.email!=account || state.demo!=demo) return@withLock
            state = state.copy(busy = true, message = null, messageIsError = false)
            try { action() }
            catch (error: CancellationException) { throw error }
            catch (error: Exception) {
                if (error is ApiFailure && error.expired) { clearCareData(true); api.clear(); state = AppState(message = error.message, messageIsError = true) }
                else state = state.copy(messageIsError = true, message = when (error) {
                    is ApiFailure, is IllegalArgumentException -> error.message
                    else -> CONNECTION_ERROR
                })
            } finally { state = state.copy(busy = false) }
          }
        }
    }
    /**
     * A complete sign-in, however it happened. A new account ([fresh] after the emailed code, or a Google account Auth just
     * created) gets Nagi's introduction first; it stays pending for that account until finished or skipped, so a closed
     * app resumes it. An account that existed before goes straight to Hari ini.
     */
    private suspend fun signedIn(complete: Boolean, fresh: Boolean = false) {
        if (!complete) { state = state.copy(screen = Screen.Mfa); return }
        accountFlows.cancelPasswordReset()
        val session = api.session!!
        if (fresh || session.isNew) prefs.edit { putString(INTRO_KEY, session.email.lowercase()) }
        state = state.copy(screen = if (introPending(session.email)) Screen.Intro else Screen.Products, email = session.email,
            displayName = session.displayName, auth = AuthStep.Welcome)
        load()
    }
    private fun introPending(email: String) = email.isNotBlank() && prefs.getString(INTRO_KEY, null) == email.lowercase()
    /** Leaves the introduction for Hari ini; [name] (null when skipped) is saved when it differs from the profile's. */
    fun finishIntro(name: String?) {
        prefs.edit { remove(INTRO_KEY) }
        state = state.copy(screen = Screen.Products)
        val wanted = name?.trim()?.takeIf { it.isNotEmpty() && it != state.displayName } ?: return
        if (!state.demo) run { state = state.copy(displayName = api.updateName(wanted)) }
    }
    fun selectHistorySensor(sensor: Sensor) { state = state.copy(historySensor = sensor) }
    fun selectHistoryRange(range: HistoryRange) {
        if (range == state.historyRange) return
        historyGeneration++
        state = state.copy(historyRange = range, historyLoaded = state.demo, historyChartWindow = null, message = null,
            history = if (state.demo) state.history else emptyList(), historySnapshot = null, historyCursor = null, historyWindow = null)
    }
    fun login(email: String, password: String, captchaToken: String? = null) = run { signedIn(api.login(email.trim(), password, captchaToken)) }
    fun googleLogin(context: android.content.Context) = run {
        val credential = googleCredential(context, BuildConfig.GOOGLE_WEB_CLIENT_ID)
        signedIn(api.loginIdToken(credential.first,credential.second))
    }
    fun verify(code: String) = run { api.verifyMfa(code); signedIn(true) }
    /** A lost authenticator: one recovery code removes it, as on the web (APP-01). */
    fun recoverMfa(code: String) = run {
        signedIn(accountFlows.recoverMfa(code))
        if (state.screen == Screen.Mfa) state = state.copy(message = "Kode pemulihan diterima. Masukkan kode dari autentikator Anda yang lain.")
    }
    /** Moves between the sign-in steps; leaving the reset steps forgets the reset. */
    fun authStep(step: AuthStep, email: String = state.authEmail) {
        if (state.busy) return
        val keepReset = step == AuthStep.ResetCode || step == AuthStep.ResetEmail
        if (!keepReset) accountFlows.cancelPasswordReset()
        state = state.copy(auth = step, authEmail = email.trim(), message = null, resetCodeRequested = keepReset && state.resetCodeRequested)
    }
    fun signup(name: String, email: String, password: String, captchaToken: String? = null) = run {
        try {
            when (accountFlows.signup(email, password, name, captchaToken)) {
                SignupResult.ConfirmEmail -> state = state.copy(auth = AuthStep.SignupCode, authEmail = email.trim())
                SignupResult.SignedIn -> signedIn(true, fresh = true)
                SignupResult.MfaRequired -> signedIn(false)
            }
        } catch (error: ApiFailure) {
            if (error.code !in listOf("email_exists", "user_already_exists")) throw error
            state = state.copy(auth = AuthStep.SignIn, authEmail = email.trim(), message = "Email ini sudah terdaftar. Silakan masuk.")
        }
    }
    fun verifySignup(code: String) = run { signedIn(accountFlows.verifySignupCode(state.authEmail, code), fresh = true) }
    fun resendSignup(captchaToken: String? = null) = run {
        accountFlows.resendSignupCode(state.authEmail, captchaToken)
        state = state.copy(message = "Kode baru dikirim ke ${state.authEmail}.")
    }
    fun requestReset(email: String, captchaToken: String? = null) = run {
        val sameEmail = email.trim().equals(state.authEmail, ignoreCase = true)
        if (!sameEmail) state = state.copy(authEmail = email.trim(), resetCodeRequested = false)
        accountFlows.requestPasswordReset(email, captchaToken)
        state = state.copy(auth = AuthStep.ResetCode, resetCodeRequested = true)
    }
    /** The code is spent on the first try; a retry after a failed password write reuses the accepted code. */
    fun finishReset(code: String, password: String) = run {
        if (!accountFlows.recovered) accountFlows.beginPasswordReset(code)
        val result = accountFlows.setRecoveredPassword(password)
        saveEvents.tryEmit(Unit)
        state = state.copy(auth = AuthStep.SignIn, resetCodeRequested = false, message = if (result == PasswordResetResult.PasswordChanged) "Kata sandi diganti. Masuk dengan sandi baru."
            else "Kata sandi diganti. Masuk dengan sandi baru.")
    }

    private suspend fun load(successMessage: String? = null) {
        overviewLoadingSince = android.os.SystemClock.elapsedRealtime()
        try {
            loadOverview(successMessage)
        } catch (e: java.io.IOException) {
            state = state.copy(cachedAt = state.cachedAt ?: state.updatedAt)
            throw e
        } finally {
            overviewLoadingSince = null
        }
    }

    private suspend fun loadOverview(successMessage: String?) {
        if (!state.catalogLoaded) restoreOverview()
        // Asked first: an account waiting to be deleted is refused everywhere else, which would read as an expired session.
        // A backend without the deletion migration (404) has nothing pending; only an expired session stops loading.
        val pendingDeletion = try { parseDeletion(api.rpc("my_account_deletion")) } catch (error: ApiFailure) { if (error.expired) throw error; null }
        pendingDeletion?.let { waiting ->
            clearCareData()
            state = state.copy(deletion = waiting, screen = Screen.DeletionPending, catalogLoaded = true, message = null)
            return
        }
        careOwnerId = api.rpc("ensure_my_account").getJSONObject("account").id("id")
        val draftWarning = restoreCareDraft()
        val avatar = try { parseAvatar(api.rpc("my_avatar")) } catch (error: ApiFailure) { if (error.expired) throw error; state.avatar }
        val productsJson = api.rpc("my_products")
        val products = parseProducts(productsJson)
        // Core product data is committed together.
        val unitsJson = api.rpc("my_units")
        val owned = parseOwnedUnitsWorkspace(unitsJson)
        val units = owned.active
        val readingsJson = api.rpc("my_unit_overview")
        val overviews = parseOverviews(readingsJson)
        // Supplementary like the garden: a server without my_overview (cloud before the A-F release) still loads the account.
        val careJson = fetchOptional { api.rpc("my_overview").also { parseCarePlants(it) } }.getOrNull()
        val carePlants = careJson?.let(::parseCarePlants) ?: state.carePlants
        val deviceIssues = careJson?.let(::parseDeviceIssues) ?: state.deviceIssues
        var gardenJson: JSONObject? = null
        val gardenResult = fetchOptional { parseGarden(api.rpc("my_garden").also { gardenJson = it }) }
        val garden = gardenResult.getOrElse { state.garden }
        // Null on a server without the cycle_care migration: the notes button of a pot without a sensor then stays away.
        val cycleCare = fetchOptional { api.readCycleCare() }.getOrNull()
        val gardenWarning = if (gardenResult.isFailure) {
            if (garden == null) "Data kebun belum dapat dimuat. Coba segarkan."
            else "Data kebun belum dapat diperbarui. Menampilkan data sebelumnya."
        } else null
        val selected = products.find { it.id == state.selectedProduct?.id }
        val unit = units.find { it.id == state.selectedUnit?.id && it.productId == selected?.id }
        val nextScreen = if ((state.screen == Screen.Dashboard && selected == null) || (state.screen == Screen.Garden && garden?.plants?.none { it.id==state.gardenPlant?.id } != false)) Screen.Products else state.screen
        val activeUnit = unit ?: units.firstOrNull()
        val activeProduct = selected ?: activeUnit?.let { u -> products.find { it.id == u.productId } }
        if (activeUnit?.id != state.selectedUnit?.id) cancelSoilMonth()
        historyGeneration++
        state = state.copy(catalogLoaded = true, deletion = null, avatar = avatar, garden = garden, gardenPlant = garden?.plants?.find { it.id==state.gardenPlant?.id }, products = products, units = units,
            archivedUnits = owned.archived, devices = owned.devices, overviews = overviews, carePlants = carePlants, deviceIssues = deviceIssues, cachedAt = null, updatedAt = Instant.now(),
            islandUnitId = islandPins(demo = false).read(units),
            deviceSetupReadings = state.deviceSetupReadings?.takeIf { it.device in owned.devices },
            selectedProduct = activeProduct, selectedUnit = activeUnit, history = emptyList(), historyLoaded = false,
            historyWindow = null, historySnapshot = null, historyCursor = null, historyChartWindow = null,
            cycleCareReady = cycleCare != null,
            careJournal = ((cycleCare ?: state.careJournal.filter { cycleOf(it.unitId) != null }) + state.careJournal.filter { e -> units.any { it.id == e.unitId } })
                .sortedByDescending { it.observedAt }, careLoaded = activeUnit?.id == state.careUnitId && state.careLoaded,
            careSnapshot = state.careSnapshot.takeIf { activeUnit?.id == state.careUnitId },
            careNext = state.careNext.takeIf { activeUnit?.id == state.careUnitId },
            historyComparison = if (activeUnit?.id == state.comparisonUnitId) state.historyComparison else null,
            screen = nextScreen, message = listOfNotNull(successMessage, draftWarning, gardenWarning).joinToString(" ").ifEmpty { null },
            messageIsError = draftWarning != null || gardenWarning != null)
        overviewCache.save(config.url + ":" + state.email, JSONObject().put("products", productsJson).put("units", unitsJson)
            .put("readings", readingsJson).put("care", careJson).put("garden", gardenJson).toString(), Instant.now())
        CareWidget.refresh(getApplication())
    }
    fun demo() {
        if (state.busy) return
        try {
            val base = readDemo(getApplication())
            val firstUnit = base.units.firstOrNull()
            val firstProduct = firstUnit?.let { u -> base.products.find { it.id == u.productId } } ?: base.products.firstOrNull()
            cancelSoilMonth()
            state = base.copy(
                islandUnitId = islandPins(demo = true).read(base.units),
                selectedProduct = firstProduct,
                selectedUnit = firstUnit,
                history = firstUnit?.let { demoHistory(getApplication(), it.id) }.orEmpty(),
                historyLoaded = true,
                careUnitId = firstUnit?.id,
                careLoaded = true,
            )
            startPracticeReadings(practiceDrying(getApplication<Application>()))
        }
        catch (_: Exception) { state = state.copy(messageIsError = true, message = "Skenario latihan tidak dapat dibaca.") }
    }

    private var practiceReadings: kotlinx.coroutines.Job? = null
    /**
     * Practice only: a new reading every [PRACTICE_READING_MS]. Pots that were drying keep drying at their scenario's pace,
     * so "Cabai teras" (drying fast) asks for water within a few readings and the island announces it as real news would;
     * watering lifts it and it dries again. This is the demo's trigger: no button, just the garden going on.
     */
    private fun startPracticeReadings(drying: Map<String, Double>) {
        practiceReadings?.cancel()
        if (drying.isEmpty()) return
        val answered = state.careJournal.mapTo(HashSet()) { it.id }
        practiceReadings = viewModelScope.launch {
            while (true) {
                kotlinx.coroutines.delay(PRACTICE_READING_MS)
                if (!state.demo) break
                val now = Instant.now()
                val poured = state.careJournal.filter { it.kind == "watering" && answered.add(it.id) }.groupBy { it.unitId }
                    .mapValues { (_, notes) -> notes.sumOf { it.amountMl ?: 250.0 } / 10 }
                // The scenario's advice described its original reading, not this one.
                state = state.copy(demoAdvice = state.demoAdvice - drying.keys - poured.keys, overviews = state.overviews.map { o ->
                    if (o.id == state.pendingCare?.unitId) return@map o // just watered, not yet noted: it must not go on drying
                    val step = poured[o.id] ?: drying[o.id] ?: return@map o
                    o.copy(at = now, readings = o.readings.map { r ->
                        if (r.sensor == Sensor.Moisture && r.value != null) r.copy(value = (r.value + step).coerceIn(PRACTICE_DRIEST, 92.0), at = now) else r.copy(at = now)
                    })
                })
            }
        }
    }
    fun refreshCurrent() {
        when(state.screen) {
            Screen.History -> { loadHistory(); loadCareJournal() }
            Screen.Account -> loadRewards()
            Screen.Rewards -> loadRewards()
            Screen.Proofs -> loadProofs()
            Screen.Security -> loadSecurity()
            Screen.ManageProducts -> { refresh(); loadRecoveries() }
            else -> refresh()
        }
    }
    // ponytail: pull on return instead of realtime; add a Supabase Realtime channel if people expect live updates.
    private var lastReturnRefresh = android.os.SystemClock.elapsedRealtime()
    fun refreshOnReturn(now: Long = android.os.SystemClock.elapsedRealtime()) {
        if (state.demo || !returnRefreshDue(state.email.isNotBlank(), state.busy, now - lastReturnRefresh)) return
        lastReturnRefresh = now
        refreshCurrent()
    }
    fun refresh() { if (!state.demo) run {
        load()
        loadWeather()
    } }
    fun select(product: Product) {
        val unit = state.units.firstOrNull { it.productId == product.id }
        if (unit == null) {
            state = state.copy(selectedProduct = product, screen = Screen.ManageProducts,
                message = "Belum ada unit sensor untuk ${product.serial}. Buat unit di bawah terlebih dahulu.", messageIsError = false)
            return
        }
        if (unit.id != state.selectedUnit?.id) cancelSoilMonth()
        historyGeneration++
        state = state.copy(screen = Screen.Dashboard, dashboardFromGarden = state.screen == Screen.Garden, gardenFromDashboard = false,
            selectedProduct = product, selectedUnit = unit,
            history = if (state.demo) demoHistory(getApplication(), unit.id) else emptyList(),
            historyLoaded = state.demo, historyWindow = null, historySnapshot = null, historyCursor = null, historyChartWindow = null,
            careUnitId = unit.id, careLoaded = state.demo, careSnapshot = null, careNext = null,
            historyComparison = null, comparisonUnitId = null, message = null)
    }
    fun selectUnit(unit: PlantUnit) {
        val product = state.products.find { it.id == unit.productId } ?: return
        if (unit.id != state.selectedUnit?.id) cancelSoilMonth()
        historyGeneration++
        state = state.copy(selectedProduct = product, selectedUnit = unit, history = if (state.demo) demoHistory(getApplication(), unit.id) else emptyList(),
            historyLoaded = state.demo, historyWindow = null, historySnapshot = null, historyCursor = null, historyChartWindow = null,
            careUnitId = unit.id, careLoaded = state.demo, careSnapshot = null, careNext = null,
            historyComparison = null, comparisonUnitId = null, message = null)
    }
    fun openHistoryFor(unit: PlantUnit, sensor: Sensor) {
        if (state.units.none { it.id == unit.id }) return
        if (state.selectedUnit?.id != unit.id) selectUnit(unit)
        state = state.copy(screen = Screen.History, historySensor = sensor, activityPot = unit.id, message = null)
    }
    fun showActivityOf(pot: String?) {
        state = state.copy(activityPot = pot)
        state.units.find { it.id == pot && it.id != state.selectedUnit?.id }?.let(::selectUnit)
    }
    private var soilMonthJob: kotlinx.coroutines.Job? = null

    private fun cancelSoilMonth() {
        soilMonthJob?.cancel()
        state = state.copy(soilMonth = null)
    }

    fun loadSoilMonth(unitId: String, month: YearMonth) {
        cancelSoilMonth()
        val request = SoilMonthState(unitId, month, loading = true)
        state = state.copy(soilMonth = request)
        soilMonthJob = viewModelScope.launch {
            // Each request owns its state, even when revisiting the same unit and month.
            fun checkCurrent() {
                if (state.soilMonth !== request) throw CancellationException()
            }
            try {
                val zone = ZoneId.systemDefault()
                val now = Instant.now()
                val today = now.atZone(zone).toLocalDate()
                val days = if (state.demo) {
                    val readings = if (unitId == state.selectedUnit?.id) state.history else demoHistory(getApplication(), unitId)
                    val waterings = shownJournal(state, now).filter { it.unitId == unitId && it.kind == "watering" }
                    soilMonth(readings, waterings.map { it.observedAt }, month, today, zone)
                } else {
                    val readings = mutableListOf<Reading>()
                    val waterings = mutableListOf<Instant>()
                    val start = month.atDay(1).atStartOfDay(zone).toInstant()
                    var end = minOf(now, month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant())
                    // A clock change can make a calendar month longer than 31 x 24 hours.
                    while (true) {
                        val window = historyWindowEndingAt(end, start) ?: break
                        val (rows, snapshot) = collectHistoryReadings { cutoff, cursor ->
                            checkCurrent()
                            api.readMeasurementHistory(unitId, window, cutoff, cursor, limit = 500)
                        }
                        rows.filterTo(readings) { it.sensor == Sensor.Moisture }
                        var cursor: HistoryCursor? = null
                        do {
                            checkCurrent()
                            val page = api.readCareJournal(unitId, window, snapshot, cursor, limit = 100)
                            page.entries.filter { it.kind == "watering" }.mapTo(waterings) { it.observedAt }
                            cursor = page.next
                        } while (cursor != null)
                        end = window.from
                    }
                    withContext(Dispatchers.Default) { soilMonth(readings, waterings, month, today, zone) }
                }
                checkCurrent()
                state = state.copy(soilMonth = request.copy(days = days, loading = false))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                checkCurrent()
                state = state.copy(soilMonth = request.copy(loading = false, error = "Riwayat tanah belum bisa dimuat. Coba lagi."))
            }
        }
    }

    fun loadHistory() = loadHistoryPage(false)
    fun loadOlderHistory() = loadHistoryPage(true)
    private fun loadHistoryPage(older: Boolean) {
        val unit = state.selectedUnit ?: return
        if (state.demo) return
        val generation = if (older) historyGeneration else ++historyGeneration
        val pendingWindow = state.historyWindow
        val pendingCursor = state.historyCursor
        fun current() = generation == historyGeneration && state.selectedUnit?.id == unit.id &&
            (!older || pendingWindow == state.historyWindow && pendingCursor == state.historyCursor)
        run {
            if (!current()) return@run
            val ownershipStart = state.products.find { it.id == unit.productId }?.ownershipStart
            try {
                if (!older) {
                    val window = state.historyRange.window(Instant.now())
                    val (readings, snapshot) = collectHistoryReadings { snapshot, cursor ->
                        if (!current()) throw CancellationException()
                        api.readMeasurementHistory(unit.id, window, snapshot, cursor, limit = 500)
                    }
                    if (!current()) return@run
                    state = state.copy(history = readings, historyLoaded = true, historyChartWindow = window,
                        historySnapshot = snapshot, historyCursor = null,
                        historyWindow = historyWindowEndingAt(window.from, ownershipStart))
                } else {
                    val window = pendingWindow ?: return@run
                    val page = api.readMeasurementHistory(unit.id, window, state.historySnapshot, pendingCursor, limit = 120)
                    if (!current()) return@run
                    state = state.copy(history = state.history + page.readings.map { it.reading },
                        historySnapshot = page.snapshot, historyCursor = page.next,
                        historyWindow = if (page.next != null) window else historyWindowEndingAt(window.from, ownershipStart))
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (current() || error is ApiFailure && error.expired) throw error
            }
        }
    }
    fun openGarden(plant: GardenPlant) {
        if(state.garden?.plants?.none { it.id==plant.id }!=false) return
        state=state.copy(screen=Screen.Garden,gardenPlant=plant,gardenFromDashboard=false,community=null,communitySpeciesId=null,communityError=null,message=null)
    }
    fun openGardenFromDetail(plant: GardenPlant) {
        if(state.garden?.plants?.none { it.id==plant.id }!=false) return
        state=state.copy(screen=Screen.Garden,gardenPlant=plant,gardenFromDashboard=true,dashboardFromGarden=false,community=null,communitySpeciesId=null,communityError=null,message=null)
    }
    /** Detail and auth routes require the typed open/sign-in methods that initialize their data. */
    fun navigate(screen: Screen) {
        require(screen in listOf(Screen.Products,Screen.History,Screen.Recap,Screen.Account,Screen.Rewards,Screen.Proofs,Screen.Security,Screen.ManageProducts,Screen.Profile,Screen.DeleteAccount) || screen in listOf(Screen.Gallery, Screen.Intro) && BuildConfig.DEBUG)
        state=state.copy(screen=screen,message=null)
    }
    fun openUnit(unit: PlantUnit) {
        if (state.units.none { it.id==unit.id }) return
        val product=state.products.find { it.id==unit.productId } ?: return
        select(product); selectUnit(unit)
    }
    fun renameUnit(label: String) {
      val unit=state.selectedUnit ?: return
      run {
        val name=label.trim()
        require(name.isNotEmpty() && name.length<=120 && name.none(Char::isISOControl)) { "Isi nama tanaman, maksimal 120 karakter." }
        if (!state.demo) api.rpc("rename_my_unit",JSONObject().put("p_unit_id",unit.id).put("p_label",name))
        val renamed=unit.copy(name=name)
        state=state.copy(units=state.units.map { if(it.id==unit.id) renamed else it },selectedUnit=if(state.selectedUnit?.id==unit.id) renamed else state.selectedUnit,message="Nama tanaman disimpan${if(state.demo) " selama latihan" else ""}.")
        saveEvents.tryEmit(Unit)
      }
    }
    /** A live session, not just a remembered email (Hari ini loads the Sinar balance only then). */
    val signedIn get() = api.session != null
    fun loadRewards() = run {
        if (state.demo) return@run
        state = state.copy(casesSection = state.casesSection.copy(status = RewardLoad.Loading),
            energySection = state.energySection.copy(status = RewardLoad.Loading))
        val catalog = fetchOptional { parseRewards(api.rpc("reward_workspace")) }
        val rewards = catalog.getOrNull()
        state = state.copy(rewardBalance = rewards?.balance ?: state.rewardBalance,
            rewards = rewards ?: state.rewards, rewardLoaded = catalog.isSuccess)
        val cases = fetchOptional { api.rewardCases() }
        state = state.copy(casesSection = state.casesSection.loaded(cases))
        val energy = fetchOptional { api.energyEvidence() }
        state = state.copy(energySection = state.energySection.loaded(energy))
        val warning = listOfNotNull("Katalog hadiah belum dapat dimuat. Coba segarkan.".takeIf { catalog.isFailure },
            state.rewardExtrasError).joinToString(" ").ifEmpty { null }
        state = state.copy(message = warning, messageIsError = warning != null)
    }
    /** The photo is already cropped and encoded on the phone ([avatarBytes]); the server checks type and size again. */
    fun loadEnergySummary(days: Int = 7, onLoaded: (EnergySummary) -> Unit) = run {
        require(!state.demo && state.email.isNotBlank())
        onLoaded(api.energySummary(days))
    }
    fun loadUnitProfiles(onLoaded: (List<PublishedUnitProfile>) -> Unit = {}) = run {
        require(!state.demo && state.email.isNotBlank())
        val profiles = api.publishedUnitProfiles()
        state = state.copy(unitProfiles = profiles, unitProfilesLoaded = true)
        onLoaded(profiles)
    }
    fun loadProfileDetails(versionId: String) = run {
        require(!state.demo && state.email.isNotBlank())
        state = state.copy(profileDetails = api.publishedProfileDetails(versionId))
    }
    fun clearProfileDetails() { state = state.copy(profileDetails = null) }
    fun assignUnitProfile(unitId: String, profileVersionId: String, onDone: () -> Unit = {}) = run {
        require(!state.demo && state.units.any { it.id == unitId })
        api.assignUnitProfile(unitId, profileVersionId)
        state = state.copy(profileDetails = null)
        onDone()
        saveEvents.tryEmit(Unit)
        load("Profil agronomi unit diperbarui.")
    }
    fun createSensorUnit(productId: String, profileId: String, label: String, onCreated: (String) -> Unit = {}) = run {
        require(!state.demo && state.products.any { it.id == productId })
        val id = api.createSensorUnit(productId, profileId, label)
        saveEvents.tryEmit(Unit)
        onCreated(id)
        load("Unit sensor dibuat.")
    }
    // The sheet owns the coroutine, so closing it or switching pots cancels the wait.
    suspend fun askMascot(account: String, unitId: String, topic: String): MascotReply {
        fun current() = account.isNotBlank() && !state.demo && state.email == account && state.units.any { it.id == unitId }
        check(current())
        if (topic == "Cuaca?") {
            val plant = state.garden?.plants?.singleOrNull { it.unitId == unitId && it.endedOn == null }
            val site = state.garden?.sites?.singleOrNull { it.id == plant?.siteId }
            if (site == null || site.placement !in listOf("outdoor", "rooftop") || site.latitude == null || site.longitude == null)
                return MascotReply(unitId, "Belum ada lokasi luar ruangan untuk pot ini.", "local")
            val weather = state.weather?.takeIf { state.weatherSiteId == site.id } ?: api.weather(site.latitude, site.longitude)
            check(current())
            return MascotReply(unitId, "Open-Meteo · ${weather.condition}, suhu udara ${weather.tempC} °C.", "weather")
        }
        val answer = try {
            api.askMascot(unitId, topic)
        } catch (error: ApiFailure) {
            if (error.expired && current()) {
                clearCareData(true)
                api.clear()
                state = AppState(message = error.message, messageIsError = true)
            }
            throw error
        }
        check(current() && answer.unitId == unitId)
        return answer
    }
    fun setAvatar(bytes: ByteArray, mime: String) = run {
        require(!state.demo) { "Masuk ke akun untuk mengubah profil." }
        api.rpc("set_my_avatar", JSONObject().put("p_mime", mime).put("p_data", java.util.Base64.getEncoder().encodeToString(bytes)))
        state = state.copy(avatar = bytes, message = "Foto profil disimpan.")
        saveEvents.tryEmit(Unit)
    }
    fun clearAvatar() = run {
        api.rpc("clear_my_avatar")
        state = state.copy(avatar = null, message = "Foto dihapus. Inisial dipakai lagi.")
        saveEvents.tryEmit(Unit)
    }
    /** Re-verification for deleting the account: a fresh authenticator code with 2FA, otherwise signing in again. */
    fun reverifyForDeletion(password: String?, code: String?, captchaToken: String?, onDone: () -> Unit) = run {
        when {
            code != null -> api.verifyMfa(code)
            password != null -> require(api.login(state.email, password, captchaToken)) { "Akun ini memakai autentikator: masukkan kodenya." }
            else -> error("Verifikasi belum diisi.")
        }
        onDone()
    }
    fun reverifyGoogleForDeletion(context: android.content.Context, onDone: () -> Unit) = run {
        val credential = googleCredential(context, BuildConfig.GOOGLE_WEB_CLIENT_ID)
        require(api.loginIdToken(credential.first, credential.second)) { "Akun ini memakai autentikator: masukkan kodenya." }
        onDone()
    }
    /** Every session ends on the server when it accepts; this phone forgets its copy and shows when the purge is due. */
    fun requestDeletion() = run {
        val scheduled = parseDeletion(api.rpc("request_account_deletion").optJSONObject("deletion")) ?: throw IllegalArgumentException("Status penghapusan akun tidak valid.")
        if (careOwnerId != null) {
            careDrafts().clearForAccountDeletion()
            PotTones(getApplication()).clear()
            islandPins(demo = false).set(null)
        }
        clearCareData(true)
        api.clear()
        state = state.copy(deletionScheduled = scheduled)
    }
    fun finishDeletion() { state = AppState() }
    fun cancelDeletion() = run {
        val back = api.rpc("cancel_account_deletion").optJSONArray("restored")?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty()
        state = state.copy(deletion = null, screen = Screen.Products)
        load(if (back.isEmpty()) "Penghapusan dibatalkan." else "Penghapusan dibatalkan. ${back.joinToString()} kembali ke akun Anda.")
    }
    fun updateName(raw: String) = run {
        require(!state.demo) { "Masuk ke akun untuk mengubah profil." }
        val name=api.updateName(raw)
        state=state.copy(displayName=name,message="Nama profil disimpan.")
        saveEvents.tryEmit(Unit)
    }
    fun reserveReward(item: RewardItem, otp: String) = run {
        require(!state.demo && state.rewardLoaded && state.rewards?.catalog?.any { it.id==item.id && it.canReserve(state.rewards!!.balance) }==true) { "Muat ulang katalog dan saldo terlebih dahulu." }
        val status=api.reserveReward(item.id,otp)
        if (status == "reserved") saveEvents.tryEmit(Unit)
        state=state.copy(message=if(status=="reserved") "Stok dan Sinar direservasi. Sinar didebit saat operator mencatat realisasi." else "Permintaan sebelumnya: ${redemptionLabels[status]}. Muat ulang untuk melihat status terbaru.",rewardLoaded=false)
        val rewards=parseRewards(api.rpc("reward_workspace"))
        state=state.copy(rewards=rewards,rewardBalance=rewards.balance,rewardLoaded=true)
    }
    fun cancelReward(id: String) = run {
        require(!state.demo && state.rewardLoaded && state.rewards?.redemptions?.any { it.id==id && it.status=="reserved" }==true) { "Reservasi tidak tersedia." }
        api.cancelReward(id)
        saveEvents.tryEmit(Unit)
        state=state.copy(message="Reservasi dibatalkan. Stok dan Sinar yang ditahan dilepas.",rewardLoaded=false)
        val rewards=parseRewards(api.rpc("reward_workspace"))
        state=state.copy(rewards=rewards,rewardBalance=rewards.balance,rewardLoaded=true)
    }
    fun restartRewardRequest(itemId: String) = run {
        require(!state.demo && state.rewards?.redemptions?.none { it.status=="reserved" && it.catalogItemId==itemId }==true) {
            "Masih ada reservasi item ini. Selesaikan atau batalkan reservasi sebelumnya terlebih dahulu."
        }
        api.resetRewardRequest(itemId)
        state=state.copy(message="Identitas lokal disisihkan. Periksa penukaran sebelumnya di website; permintaan berikutnya adalah reservasi baru.")
    }
    private val skyAsked = mutableMapOf<String, Long>()
    /** Asks for the sky over [siteId] at most every half hour. Without an answer Hari ini simply gives no rain advice. */
    fun loadPracticeSky() {
        if (!state.demo || android.os.Build.FINGERPRINT == "robolectric") return
        val now = android.os.SystemClock.elapsedRealtime()
        if (skyAsked[REAL_SKY_POT]?.let { now - it < 1_800_000 } == true && REAL_SKY_POT in state.skies) return
        skyAsked[REAL_SKY_POT] = now
        viewModelScope.launch {
            try {
                val sky = fetchPracticeSky()
                if (state.demo) state = state.copy(skies = state.skies + (REAL_SKY_POT to sky))
            } catch (error: CancellationException) { throw error }
            catch (_: Exception) { } // The example sky stays.
        }
    }
    fun loadSky(siteId: String?) {
        val site = state.garden?.sites?.find { it.id == siteId } ?: return
        if (state.demo || site.placement == "indoor" || site.latitude == null || site.longitude == null) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (site.id in state.skies && skyAsked[site.id]?.let { now - it < 1_800_000 } == true) return
        skyAsked[site.id] = now
        val account = state.email
        viewModelScope.launch {
            try {
                val sky = api.weather(site.latitude, site.longitude)
                if (state.email == account) state = state.copy(skies = state.skies + (site.id to sky))
            } catch (error: CancellationException) { throw error }
            catch (_: Exception) { if (state.email == account) { skyAsked.remove(site.id); state = state.copy(skies = state.skies - site.id) } }
        }
    }
    fun loadWeather() {
        weatherJob?.cancel()
        val generation=++weatherGeneration
        val account=state.email
        val site=state.weatherSite
        state=state.copy(weather=null,weatherSiteId=site?.id,weatherBusy=false,weatherMessage=null)
        if(state.demo || site==null) return
        if(site.placement=="indoor" || site.latitude==null || site.longitude==null) {
            state=state.copy(weatherMessage=if(site.placement=="indoor") "Tanaman dalam ruangan tidak memakai cuaca luar." else "Koordinat lokasi belum diatur. Atur di website untuk melihat prakiraan.")
            return
        }
        state=state.copy(weatherBusy=true)
        weatherJob=viewModelScope.launch {
            try {
                val weather=api.weather(site.latitude,site.longitude)
                if(generation==weatherGeneration && state.email==account) state=state.copy(weather=weather)
            } catch(error: CancellationException) { throw error }
            catch(error: Exception) {
                if(generation==weatherGeneration && state.email==account) {
                    if(error is ApiFailure && error.expired) { api.clear();state=AppState(message=error.message,messageIsError=true) }
                    else state=state.copy(weatherMessage="Prakiraan belum dapat dimuat. Coba lagi; bacaan sensor tetap tersedia.")
                }
            } finally { if(generation==weatherGeneration && state.email==account) state=state.copy(weatherBusy=false) }
        }
    }
    fun loadExplanation() {
        val unitId=state.selectedUnit?.id ?: return
        if(state.demo) return
        run {
            if(state.selectedUnit?.id!=unitId) return@run
            val sameUnit = state.explanationUnitId == unitId
            state=state.copy(explanation=state.explanation.takeIf { sameUnit }, explanationUnitId=unitId,
                explanationDeviceId=state.explanationDeviceId.takeIf { sameUnit }, explanationBusy=true, explanationMessage=null)
            try {
                val devices=api.rpc("my_device_units").array("units").objects(300)
                val candidates=devices.filter { it.id("unit_id")==unitId && it.optString("device_status")=="active" }
                val placed=candidates.filter { it.optBoolean("placed") }
                val device=(placed.ifEmpty { candidates }).singleOrNull()
                if(device==null) {
                    if(state.selectedUnit?.id==unitId) state=state.copy(explanationDeviceId=null, explanationMessage=if(candidates.isEmpty()) "Belum ada perangkat aktif pada unit ini." else "Ada beberapa perangkat pada unit ini. Atur penempatannya di website sebelum meminta penjelasan.")
                    return@run
                }
                val deviceId=device.id("device_id")
                val snapshots=parseUnitExplanations(api.rpc("unit_explanations",JSONObject().put("p_unit_id",unitId).put("p_device_id",deviceId)))
                require(snapshots.all { it.unitId==unitId && it.deviceId==deviceId }) { "Bukti penjelasan tidak sesuai dengan unit." }
                if(state.selectedUnit?.id==unitId) state=state.copy(explanation=snapshots.firstOrNull(),explanationDeviceId=deviceId)
            } catch(error: CancellationException) { throw error }
            catch(error: Exception) {
                if(error is ApiFailure && error.expired) throw error
                if(state.selectedUnit?.id==unitId) state=state.copy(explanationMessage="Penjelasan belum dapat dimuat. Coba lagi; bacaan sensor tetap tersedia.")
            } finally { state=state.copy(explanationBusy=false) }
        }
    }
    fun explain(question: String) {
        val unitId=state.selectedUnit?.id ?: return
        val deviceId=state.explanationDeviceId ?: return
        val text=question.trim()
        run {
            if(state.selectedUnit?.id!=unitId || state.explanationDeviceId!=deviceId || state.demo) return@run
            require(text.length<=500) { "Pertanyaan maksimal 500 karakter." }
            state=state.copy(explanationBusy=true,askingAdvice=true,explanationMessage=null)
            try {
                val result=api.explain(unitId,deviceId,text)
                if(state.selectedUnit?.id==unitId) state=state.copy(explanation=result)
            } catch(error: CancellationException) { throw error }
            catch(error: Exception) {
                if(error is ApiFailure && error.expired) throw error
                if(state.selectedUnit?.id==unitId) state=state.copy(explanationMessage="Penjelasan belum dapat disimpan. Coba lagi dengan pertanyaan yang sama untuk melanjutkan permintaan.")
            } finally { state=state.copy(explanationBusy=false,askingAdvice=false) }
        }
    }
    fun loadProofs() = run {
        if (state.demo) return@run
        val proofs=parseProofs(api.rpc("my_chain_proofs"))
        state=state.copy(proofs=proofs,proofsLoaded=true)
    }
    fun back() {
        if (state.busy && state.screen==Screen.Mfa) return
        when (state.screen) {
            Screen.Login -> when (state.auth) {
                AuthStep.SignIn, AuthStep.SignUp -> authStep(AuthStep.Welcome)
                AuthStep.SignupCode -> authStep(AuthStep.SignUp)
                AuthStep.ResetEmail -> authStep(AuthStep.SignIn)
                AuthStep.ResetCode -> authStep(AuthStep.ResetEmail)
                AuthStep.Welcome -> Unit
            }
            Screen.Mfa -> { api.cancelMfa(); state = AppState() }
            Screen.DeletionPending -> Unit
            Screen.Rewards, Screen.Proofs, Screen.Security, Screen.ManageProducts, Screen.Gallery, Screen.Profile, Screen.DeleteAccount -> state = state.copy(screen = Screen.Account,
                totpEnrollment = null, generatedRecoveryCodes = null, activeTransfer = null, activeTransferProductId = null,
                transferReauthProductId = null, profileDetails = null, activationChallenge = null, message = null)
            Screen.Dashboard -> state = state.copy(
                screen = requireNotNull(state.backScreen()),
                dashboardFromGarden = false, message = null,
            )
            Screen.Garden -> state = state.copy(
                screen = requireNotNull(state.backScreen()),
                gardenFromDashboard = false, message = null,
            )
            Screen.Recap -> state = state.copy(screen = Screen.History)
            Screen.History, Screen.Account -> state = state.copy(screen = Screen.Products, message = null)
            else -> Unit
        }
    }

    // -------------------------------------------------------- Kebun, siklus, mode belajar & komunitas

    fun createGardenWithOptionalPlant(
        name: String, kind: String, placement: String, zones: List<String>,
        lat: Double?, lon: Double?, speciesId: Int?, nickname: String?, plantedOn: LocalDate, onDone: () -> Unit,
    ) = run {
        require(!state.demo) { "Masuk ke akun untuk menambah pot atau kebun." }
        val site = NewGardenSite(name, kind, placement, zones, lat, lon)
        val siteHash = payloadHash(name, kind, placement, zones.joinToString("|"), lat, lon)
        val created = api.withIdempotentRequest("garden-site", "new-site", siteHash) { reqId -> api.createGardenSite(reqId, site) }
        state = state.copy(garden = parseGarden(api.rpc("my_garden")))
        if (speciesId != null) {
            val slotId = created.slotIds.first()
            val plantHash = payloadHash(slotId, speciesId, plantedOn, nickname)
            api.withIdempotentRequest("plant-slot", slotId, plantHash) { reqId ->
                api.plantGardenSlot(reqId, slotId, speciesId, plantedOn, nickname)
            }
            state = state.copy(garden = parseGarden(api.rpc("my_garden")), message = "${name.trim()} dibuat dan mulai ditanami.")
        } else {
            state = state.copy(message = "${name.trim()} ditambahkan ke kebun Anda.")
        }
        saveEvents.tryEmit(Unit)
        onDone()
    }

    fun plantInSlot(slotId: String, speciesId: Int, on: LocalDate, nickname: String?, onDone: () -> Unit = {}) = run {
        require(!state.demo) { "Masuk ke akun untuk menanam zona." }
        val hash = payloadHash(slotId, speciesId, on, nickname)
        val change = api.withIdempotentRequest("plant-slot", slotId, hash) { reqId ->
            api.plantGardenSlot(reqId, slotId, speciesId, on, nickname)
        }
        val garden = parseGarden(api.rpc("my_garden"))
        val nextPlant = garden.plants.find { it.id == change.cycle.id }
        state = state.copy(garden = garden, gardenPlant = nextPlant ?: state.gardenPlant,
            screen = if (nextPlant != null) Screen.Garden else state.screen,
            message = if (change.idempotent) "Tanaman sudah tercatat di zona ini." else "Mulai menanam ${SpeciesCatalog.byCode(speciesId)?.name ?: "tanaman"} (${change.cycle.code}).")
        saveEvents.tryEmit(Unit)
        onDone()
    }

    fun switchGardenPlant(slotId: String, speciesId: Int, on: LocalDate, outcome: String, nickname: String?, onDone: () -> Unit = {}) = run {
        require(!state.demo) { "Masuk ke akun untuk mengganti tanaman." }
        val hash = payloadHash(slotId, speciesId, on, outcome, nickname)
        val change = api.withIdempotentRequest("switch-plant", slotId, hash) { reqId ->
            api.switchGardenPlant(reqId, slotId, speciesId, on, outcome, nickname)
        }
        val garden = parseGarden(api.rpc("my_garden"))
        val nextPlant = garden.plants.find { it.id == change.cycle.id }
        state = state.copy(garden = garden, gardenPlant = nextPlant, community = null,
            message = "Siklus lama ditutup ($outcome); tanaman baru dimulai.")
        saveEvents.tryEmit(Unit)
        onDone()
    }

    fun setSlotSharing(slotId: String, share: Boolean) = run {
        require(!state.demo) { "Masuk ke akun untuk mengatur berbagi komunitas." }
        val withdrawn = api.setSlotSharing(slotId, share)
        state = state.copy(garden = parseGarden(api.rpc("my_garden")),
            message = if (share) "Berbagi siklus diaktifkan untuk zona ini."
            else if (withdrawn > 0) "Berbagi dimatikan; $withdrawn data siklus ditarik dari komunitas."
            else "Berbagi siklus dimatikan.")
        saveEvents.tryEmit(Unit)
    }

    fun shareGardenCycle(cycleId: String, intervalDays: Double, moistureLow: Double, moistureHigh: Double, onDone: () -> Unit = {}) = run {
        require(!state.demo) { "Masuk ke akun untuk berbagi pola siklus." }
        val hash = payloadHash(cycleId, intervalDays, moistureLow, moistureHigh)
        api.withIdempotentRequest("share-cycle", cycleId, hash) { reqId ->
            api.shareCycle(reqId, cycleId, intervalDays, moistureLow, moistureHigh)
        }
        state = state.copy(garden = parseGarden(api.rpc("my_garden")), message = "Pola perawatan dibagikan ke pengetahuan komunitas (anonim).")
        saveEvents.tryEmit(Unit)
        onDone()
    }

    fun unshareGardenCycle(cycleId: String) = run {
        require(!state.demo) { "Masuk ke akun untuk menarik data." }
        api.unshareCycle(cycleId)
        state = state.copy(garden = parseGarden(api.rpc("my_garden")), message = "Pola siklus ini ditarik dari pengetahuan komunitas.")
    }

    fun loadCommunityKnowledge(speciesId: Int) = run {
        require(!state.demo) { "Pengetahuan komunitas tersedia setelah masuk." }
        state = state.copy(communityError = null)
        try {
            val knowledge = api.communityKnowledge(speciesId)
            state = state.copy(community = knowledge, communitySpeciesId = speciesId)
        } catch (error: CancellationException) { throw error }
        catch (error: Exception) {
            if (error is ApiFailure && error.expired) throw error
            state = state.copy(communityError = "Data komunitas belum dapat dimuat.")
        }
    }

    // -------------------------------------------------------- Jurnal, histori, perbandingan & CSV

    // The journal cursor belongs to the selected pot. Keep the other pots for the home and monthly totals.
    internal suspend fun loadCareDays() {
        if (state.demo || state.cachedAt != null || state.email.isBlank()) return
        val owner = careOwnerId ?: return
        val zone = java.time.ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val monthStart = today.withDayOfMonth(1).minusMonths(if (today.dayOfMonth <= 7) 1 else 0)
        val pending = state.units.associateWith<PlantUnit, CareJournalPage?> { null }.toMutableMap()
        // A long run can span several pages and alternate between pots. Read through its first gap.
        do {
            val days = careStreak(state.careJournal, today, zone).current
            val start = minOf(monthStart, today.minusDays(days + 1L))
            var advanced = false
            for ((unit, previous) in pending.toMap()) {
                if (previous != null && previous.entries.last().observedAt.atZone(zone).toLocalDate() < start) continue
                if (owner != careOwnerId || state.demo || unit !in state.units) return
                val page = try {
                    api.readCareJournal(unit.id, snapshot = previous?.snapshot, cursor = previous?.next, limit = 100)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Supplementary history may be offline. The journal screen handles explicit retries.
                    return
                }
                if (owner != careOwnerId || state.demo || unit !in state.units) return
                state = state.copy(careJournal = (state.careJournal + page.entries).distinctBy { it.id })
                if (page.next == null) pending.remove(unit) else pending[unit] = page
                advanced = true
            }
        } while (advanced && pending.isNotEmpty())
    }

    fun loadOlderCareJournal() = loadCareJournal(older = true)
    fun loadCareJournal(unitId: String? = state.selectedUnit?.id, older: Boolean = false) {
        val target = unitId ?: return
        if (state.demo) {
            state = state.copy(careUnitId = target, careLoaded = true)
            return
        }
        run {
            if (state.selectedUnit?.id != target) return@run
            val cursor = if (older) state.careNext.takeIf { state.careUnitId == target } ?: return@run else null
            val page = api.readCareJournal(target, snapshot = state.careSnapshot.takeIf { older }, cursor = cursor)
            if (state.selectedUnit?.id == target) {
                val entries = (page.entries + state.careJournal).distinctBy { it.id }
                state = state.copy(careJournal = entries, careUnitId = target, careLoaded = true,
                    careSnapshot = page.snapshot, careNext = page.next)
            }
        }
    }

    fun recordCare(unitId: String, kind: String, observedAt: Instant, amountMl: Double?, notes: String, onDone: () -> Unit = {}) =
        saveCare(unitId,kind,observedAt,amountMl,notes,null,onDone)

    private fun saveCare(unitId: String, kind: String, observedAt: Instant, amountMl: Double?, notes: String,
                         draft: CareDraft?, onDone: () -> Unit) {
        if (state.demo) {
            val before = state.careJournal
            val synthetic = CareEntry(java.util.UUID.randomUUID().toString(), unitId, kind, observedAt, observedAt, amountMl, notes.trim())
            state = state.copy(careJournal = listOf(synthetic) + state.careJournal, careUnitId = unitId, careLoaded = true,
                message = "Catatan perawatan disimpan selama latihan.")
            careSaved(before)
            onDone()
            return
        }
        run {
            val hash = payloadHash(unitId, kind, observedAt, amountMl, notes.trim())
            val entry = if (draft != null) {
                val store = careDrafts()
                if (!store.begin(draft.requestId)) return@run
                try {
                    api.appendCareJournal(unitId,draft.requestId,kind,observedAt,amountMl,notes)
                } catch (error: ApiFailure) {
                    if (!error.expired && error.status == 200 && error.code in setOf("unit_unavailable","cycle_unavailable","use_unit_journal","invalid_request","request_conflict")
                        && store.remove(draft.requestId)) {
                        clearPendingCare(draft.requestId)
                    }
                    throw error
                }
            } else api.withIdempotentRequest("care-journal", unitId, hash) { reqId ->
                api.appendCareJournal(unitId, reqId, kind, observedAt, amountMl, notes)
            }
            val before = state.careJournal
            state = state.copy(careJournal = (listOf(entry) + before.filterNot { it.id == entry.id }).sortedByDescending { it.observedAt })
            if (state.selectedUnit?.id == unitId) {
                state = state.copy(careUnitId = unitId, wateringRises = state.wateringRises.filter { it.to != observedAt }, message = "Catatan perawatan disimpan.")
            }
            careSaved(before)
            onDone()
        }
    }

    internal var celebration by mutableStateOf<StreakBadge?>(null)
        private set

    internal fun finishCelebration() { celebration = null }

    private fun careSaved(before: List<CareEntry>) {
        val today = LocalDate.now()
        val streak = careStreak(state.careJournal, today)
        val badge = streak.badge
        if (badge != null && careStreak(before, today).current < badge.days) {
            val owner = if (state.demo) "demo" else "${config.url}:$careOwnerId"
            val key = "streak-$owner-${badge.days}"
            if (!prefs.getBoolean(key, false)) {
                prefs.edit { putBoolean(key, true) }
                celebration = badge
                return
            }
        }
        saveEvents.tryEmit(Unit)
    }

    private fun careDrafts() = CareDraftStore(getApplication<Application>().getSharedPreferences("pending-journal",0), config.url, requireNotNull(careOwnerId) { "Muat ulang akun sebelum mencatat perawatan." })

    private fun clearPendingCare(id: String?) {
        if (pendingRequestId != id) return
        pendingJob?.cancel()
        pendingJob = null
        pendingRequestId = null
        state = state.copy(pendingCare = null, pendingCareSending = false)
    }

    private fun restoreCareDraft(): String? {
        if (state.pendingCare != null || state.demo) return null
        var warning: String? = null
        try {
            careDrafts().restore { warning = "Draf perawatan rusak. Salinan disimpan di HP dan catatan belum dikirim." }
                ?.let { scheduleCare(it.care,it.sendAfter,it.sending,it.requestId) }
        } catch (_: Exception) {
            warning = "Draf perawatan di HP belum dapat dipulihkan. Coba segarkan."
        }
        return warning
    }

    private fun scheduleCare(care: PendingCare, deadline: Long, sending: Boolean = false, requestId: String? = null) {
        pendingJob?.cancel()
        pendingRequestId = requestId
        state = state.copy(pendingCare = care, pendingCareSending = sending)
        pendingJob = viewModelScope.launch {
            kotlinx.coroutines.delay((deadline-System.currentTimeMillis()).coerceIn(0L,5000L))
            pendingJob = null
            commitPendingCare()
        }
    }

    fun recordCareWithUndo(unitId: String, kind: String, amountMl: Double?, observedAt: Instant = Instant.now()) {
        if (state.pendingCare != null) return
        if (!state.demo && kind == "watering" && amountMl == null) {
            state.units.find { it.id == unitId }?.let(::openUnit)
            state = state.copy(message = "Pilih takaran air di Detail pot atau catat lewat Aktivitas.")
            return
        }
        val care = PendingCare(unitId,kind,observedAt,amountMl)
        if (state.demo) { scheduleCare(care,System.currentTimeMillis()+5000); return }
        try {
            require(state.email.isNotBlank() && (state.units.any { it.id == unitId } || state.garden?.plants?.any { cycleTarget(it.id) == unitId } == true))
            careJournalBody(unitId,unitId,kind,observedAt,amountMl,"")
            val draft = careDrafts().enqueue(care,System.currentTimeMillis())
            scheduleCare(care,draft.sendAfter,requestId = draft.requestId)
        } catch (error: Exception) {
            state = state.copy(message = error.message ?: "Catatan belum tersimpan di HP.", messageIsError = true)
        }
    }
    fun undoCare() {
        if (state.pendingCareSending) return
        val id = pendingRequestId
        if (id != null && !careDrafts().remove(id, undo = true)) return
        clearPendingCare(id)
    }
    fun retryPendingCare() { if (!state.busy) commitPendingCare() }
    private fun commitPendingCare() {
        val pending = state.pendingCare ?: return
        val store = if (state.demo) null else careDrafts()
        val draft = if (store == null) null else store.read()?.takeIf { it.requestId == pendingRequestId } ?: return
        state = state.copy(pendingCareSending = true)
        saveCare(pending.unitId,pending.kind,pending.at,pending.amountMl,"",draft) {
            if (draft == null || requireNotNull(store).remove(draft.requestId)) clearPendingCare(draft?.requestId)
        }
    }

    /** Practice only: the next synthetic reading after a watering, so the stage can show the water arriving. */
    fun simulateDemoReading(unitId: String) {
        if (!state.demo) return
        val now = Instant.now()
        // The practice scenario's advice described the original reading, not the simulated one.
        state = state.copy(demoAdvice = state.demoAdvice - unitId, overviews = state.overviews.map { o ->
            if (o.id != unitId) o else o.copy(at = now, readings = o.readings.map { r ->
                if (r.sensor == Sensor.Moisture && r.value != null) r.copy(value = minOf(92.0, r.value + 24.0), at = now) else r.copy(at = now)
            })
        })
    }

    fun compareMeasurements(unitId: String, first: HistoryWindow, second: HistoryWindow) = run {
        require(!state.demo) { "Perbandingan rentang membutuhkan akun aktif." }
        val cmp = api.compareMeasurementHistory(unitId, first, second)
        state = state.copy(historyComparison = cmp, comparisonUnitId = unitId)
    }

    fun exportMeasurementsCsv(unitId: String, window: HistoryWindow, onCsv: (HistoryCsv) -> Unit) = run {
        require(!state.demo) { "Masuk dulu untuk mengunduh data." }
        val csv = api.exportMeasurementHistoryCsv(unitId, window)
        state = state.copy(message = "Data siap: ${csv.rows} bacaan.")
        onCsv(csv)
    }

    fun prepareCsvDocument(csv: HistoryCsv) { pendingCsv = state.email to csv.content }
    fun finishCsvDocument(uri: android.net.Uri?) {
        val content = pendingCsv?.takeIf { it.first == state.email }?.second
        pendingCsv = null
        if (uri != null && content != null) writeDocument(uri, content)
        else if (uri != null) reportDocumentError("Unduhan sudah tidak tersedia. Coba unduh lagi.")
    }
    fun reportDocumentError(message: String) {
        state = state.copy(message = message, messageIsError = true)
    }
    fun writeDocument(uri: android.net.Uri, text: String) = run {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val stream = getApplication<Application>().contentResolver.openOutputStream(uri)
                ?: throw IllegalArgumentException("File tidak dapat dibuka untuk ditulis.")
            stream.bufferedWriter(Charsets.UTF_8).use { it.write(text) }
        }
        state = state.copy(message = "File tersimpan.")
        saveEvents.tryEmit(Unit)
    }

    // -------------------------------------------------------- Keamanan akun

    fun loadSecurity() = run {
        require(!state.demo) { "Keamanan akun tersedia setelah masuk." }
        val sec = accountFlows.security()
        val rec = accountFlows.recoveryCodeStatus()
        state = state.copy(security = sec, recoveryStatus = rec, securityLoaded = true)
    }

    fun beginTotpSetup() = run {
        require(!state.demo)
        val factor = accountFlows.enrollMfa()
        state = state.copy(totpEnrollment = factor)
    }

    fun dismissTotpSetup() { state = state.copy(totpEnrollment = null) }

    fun confirmTotpSetup(factorId: String, code: String) = run {
        accountFlows.confirmMfa(factorId, code)
        val sec = accountFlows.security()
        val rec = accountFlows.recoveryCodeStatus()
        state = state.copy(totpEnrollment = null, security = sec, recoveryStatus = rec, message = "Verifikasi dua langkah diaktifkan.")
        saveEvents.tryEmit(Unit)
    }

    fun disableMfa(code: String, onDone: () -> Unit = {}) = run {
        accountFlows.removeMfa(code)
        val sec = accountFlows.security()
        val rec = accountFlows.recoveryCodeStatus()
        state = state.copy(security = sec, recoveryStatus = rec, message = "Verifikasi dua langkah dinonaktifkan.")
        saveEvents.tryEmit(Unit)
        onDone()
    }

    fun generateRecoveryCodes(code: String) = run {
        val codes = accountFlows.createRecoveryCodes(code)
        val rec = accountFlows.recoveryCodeStatus()
        state = state.copy(generatedRecoveryCodes = codes, recoveryStatus = rec, message = "Simpan ${codes.size} kode pemulihan sekarang. Kode hanya tampil sekali.")
    }

    fun clearGeneratedRecoveryCodes() { state = state.copy(generatedRecoveryCodes = null) }

    fun updateAccountPassword(password: String, onDone: () -> Unit = {}) = run {
        accountFlows.setPassword(password)
        val sec = accountFlows.security()
        state = state.copy(security = sec, message = "Kata sandi akun diperbarui.")
        onDone()
        saveEvents.tryEmit(Unit)
    }

    fun signOutOtherSessions() = run {
        accountFlows.signOutOthers()
        val sec = accountFlows.security()
        state = state.copy(security = sec, message = "Sesi di perangkat lain telah dikeluarkan.")
    }

    // -------------------------------------------------------- Produk, QR, unit & pemulihan

    fun checkPublicProduct(serial: String) = run {
        require(!state.demo) { "Pemeriksaan registri membutuhkan akun aktif." }
        val clean = serial.trim().uppercase()
        val status = api.productPublicStatus(clean)
        state = state.copy(publicStatus = status, publicStatusSerial = status.serial, activationChallenge = null)
    }

    fun requestProductChallenge(serial: String) = run {
        require(!state.demo)
        val clean = serial.trim().uppercase()
        val challenge = api.activationChallenge(clean)
        state = state.copy(activationChallenge = challenge, publicStatusSerial = clean)
    }

    fun clearActivationChallenge() { state = state.copy(activationChallenge = null) }

    fun claimScannedProduct(nonceId: String, sealedCode: String, signature: String, onDone: () -> Unit = {}) = run {
        api.claimProduct(nonceId, sealedCode, signature.trim())
        saveEvents.tryEmit(Unit)
        state = state.copy(activationChallenge = null, publicStatus = null)
        onDone()
        load("Produk berhasil diklaim ke akun Anda.")
    }

    fun archiveUnit(unitId: String) = run {
        require(!state.demo)
        api.archiveUnit(unitId)
        saveEvents.tryEmit(Unit)
        load("Unit diarsipkan. Riwayat bacaan tetap tersimpan.")
    }

    fun restoreUnit(unitId: String) = run {
        require(!state.demo)
        api.restoreUnit(unitId)
        saveEvents.tryEmit(Unit)
        load("Unit dipulihkan ke daftar aktif.")
    }

    fun placeDevice(deviceId: String, unitId: String?) = run {
        require(!state.demo)
        require(state.devices.any { it.id == deviceId && it.status == "active" }) { "Pemasangan hanya tersedia untuk perangkat aktif." }
        val reporting = api.placeDevice(deviceId, unitId)
        saveEvents.tryEmit(Unit)
        load(when {
            unitId == null -> "Perangkat dilepas dari unit. Unit tetap aktif."
            reporting -> "Perangkat terpasang. Bacaan berikutnya tercatat di unit ini."
            else -> "Perangkat terpasang, tetapi belum ada bacaan terbaru darinya. Nyalakan perangkat dan pastikan tersambung ke Wi-Fi; data masuk pada kiriman berikutnya."
        })
    }

    fun checkDeviceSetup(device: OwnedDevice) = run {
        val unitId = device.unitId ?: return@run
        require(!state.demo && device.status == "active" && device in state.devices)
        val now = Instant.now()
        val from = maxOf(device.placedAt ?: now, now.minusSeconds(86_400))
        val to = now.plusSeconds(60)
        val rows = if (from < to) api.readMeasurementHistory(unitId, HistoryWindow(from, to), limit = 500).readings else emptyList()
        if (device in state.devices) {
            val readings = rows.filter { it.deviceId == device.id }.map { it.reading }
            state = state.copy(deviceSetupReadings = DeviceSetupReadings(device, readings.distinctBy { it.sensor }))
        }
    }

    fun loadUnitLifecycleEvents(unitId: String) = run {
        require(!state.demo)
        val events = api.unitHistory(unitId)
        state = state.copy(unitEvents = state.unitEvents + (unitId to events))
    }

    fun createProductTransfer(productId: String) = run {
        require(!state.demo)
        try {
            val offer = api.createTransferOffer(productId)
            state = state.copy(activeTransfer = offer, activeTransferProductId = productId, transferReauthProductId = null)
        } catch (error: ApiFailure) {
            if (error.code != "reauth_required") throw error
            val sec = if (!state.securityLoaded) fetchOptional { accountFlows.security() }.getOrNull() else state.security
            state = state.copy(
                transferReauthProductId = productId,
                security = sec ?: state.security,
                securityLoaded = state.securityLoaded || sec != null,
                message = null,
                messageIsError = false,
            )
        }
    }

    fun dismissTransferReauth() { state = state.copy(transferReauthProductId = null) }

    fun reverifyForTransfer(productId: String, password: String?, code: String?, captchaToken: String?) = run {
        require(!state.demo)
        when {
            code != null -> api.verifyMfa(code)
            password != null -> require(api.login(state.email, password, captchaToken)) { "Akun ini memakai autentikator: masukkan kodenya." }
            else -> error("Verifikasi belum diisi.")
        }
        val offer = api.createTransferOffer(productId)
        state = state.copy(activeTransfer = offer, activeTransferProductId = productId, transferReauthProductId = null)
    }

    fun reverifyGoogleForTransfer(productId: String, context: android.content.Context) = run {
        require(!state.demo)
        val credential = googleCredential(context, BuildConfig.GOOGLE_WEB_CLIENT_ID)
        require(api.loginIdToken(credential.first, credential.second)) { "Akun ini memakai autentikator: masukkan kodenya." }
        val offer = api.createTransferOffer(productId)
        state = state.copy(activeTransfer = offer, activeTransferProductId = productId, transferReauthProductId = null)
    }

    fun cancelProductTransfer(productId: String) = run {
        require(!state.demo)
        val ok = api.cancelTransferOffer(productId)
        state = state.copy(activeTransfer = null, activeTransferProductId = null,
            message = if (ok) "Penawaran transfer dibatalkan." else "Tidak ada penawaran transfer aktif.")
    }

    fun dismissTransferDisplay() { state = state.copy(activeTransfer = null, activeTransferProductId = null) }

    fun acceptProductTransfer(serial: String, code: String, onDone: () -> Unit = {}) = run {
        require(!state.demo)
        api.acceptTransfer(serial, code)
        saveEvents.tryEmit(Unit)
        onDone()
        load("Produk ${serial.trim().uppercase()} berhasil dipindahkan ke akun Anda.")
    }

    fun loadRecoveries() = run {
        if (state.demo) return@run
        val list = api.ownershipRecoveries()
        state = state.copy(ownershipRecoveries = list, recoveriesLoaded = true)
    }

    fun submitOwnershipRecovery(serial: String, statement: String, evidence: List<RecoveryEvidence>, onDone: () -> Unit = {}) = run {
        require(!state.demo)
        val cleanSerial = serial.trim().uppercase()
        val hash = payloadHash(cleanSerial, statement.trim(), evidence.joinToString("|") { it.toJson().toString() })
        api.withIdempotentRequest("ownership-recovery", cleanSerial, hash) { reqId ->
            api.openOwnershipRecovery(reqId, cleanSerial, statement, evidence)
        }
        val list = api.ownershipRecoveries()
        state = state.copy(ownershipRecoveries = list, recoveriesLoaded = true, message = "Permohonan pemulihan kepemilikan dikirim.")
        onDone()
    }

    fun withdrawOwnershipRecovery(caseId: String) = run {
        require(!state.demo)
        api.withdrawOwnershipRecovery(caseId)
        val list = api.ownershipRecoveries()
        state = state.copy(ownershipRecoveries = list, message = "Permohonan pemulihan ditarik.")
    }

    // -------------------------------------------------------- Banding reward

    fun submitRewardAppeal(statement: String, energyWindowId: String? = null, redemptionId: String? = null, onDone: () -> Unit = {}) = run {
        require(!state.demo)
        val key = energyWindowId ?: redemptionId ?: "appeal"
        val hash = payloadHash(statement.trim(), energyWindowId, redemptionId)
        api.withIdempotentRequest("reward-appeal", key, hash) { reqId ->
            api.openRewardAppeal(reqId, statement, energyWindowId, redemptionId)
        }
        val cases = fetchOptional { api.rewardCases() }
        state = state.copy(casesSection = state.casesSection.loaded(cases))
        state = state.copy(message = listOfNotNull("Permohonan peninjauan reward dikirim.",state.rewardExtrasError).joinToString(" "),
            messageIsError = state.rewardExtrasError != null)
        onDone()
    }


    fun loadCareDetails(unitId: String) = run {
        val body = JSONObject().put("p_unit_id", unitId).put("p_timezone", careZone())
        val outlook = missingRpcAsNull { parseOutlook(api.rpc("my_watering_outlook", body)) }
        val rises = missingRpcAsNull { parseRises(api.rpc("my_unlogged_rises", JSONObject().put("p_unit_id", unitId))) }.orEmpty()
        val health = missingRpcAsNull { parseUnitHealth(api.rpc("my_unit_health", body)) }
        state = state.copy(careDetailsUnit = unitId, wateringOutlook = outlook, wateringRises = rises, unitHealth = health)
    }
    fun dismissRise(unitId: String, rise: WateringRise) = run {
        careOk(api.rpc("dismiss_my_rise", JSONObject().put("p_unit_id", unitId).put("p_at", rise.to.toString())))
        state = state.copy(wateringRises = state.wateringRises.filter { it != rise })
    }
    fun loadAlertPreferences() = run {
        val saved = missingRpcAsNull { parseAlertPreferences(api.rpc("my_alert_preferences")) }
        // Remembered for the session, so the Akun screen does not ask (and announce it) again on every visit.
        state = if (saved != null) state.copy(alertPreferences = saved, alertsUnavailable = false)
            else state.copy(alertsUnavailable = true, message = "Pengaturan peringatan belum tersedia di server ini.")
    }
    private suspend fun fetchCareShares(): CareShares? = missingRpcAsNull {
        val id = api.rpc("ensure_my_account").getJSONObject("account").getString("id")
        parseCareShares(api.rpc("knowledge_workspace"), id)
    }
    /** Asked once when Akun opens. Not being told is no trouble of the person's: the row simply stays away until the next visit. */
    fun loadCareShares() = run {
        if (state.demo) return@run
        val shares = try { fetchCareShares() } catch (error: ApiFailure) { if (error.expired) throw error else null } catch (_: java.io.IOException) { null }
        state = state.copy(careShares = shares ?: state.careShares)
    }
    internal fun shareCare(draft: ShareDraft, fixing: CareShare?) = run {
        draft.missing()?.let { throw IllegalArgumentException(it) }
        val body = JSONObject().put("p_source_license", draft.method.trim()).put("p_evidence_ref", draft.evidence.trim()).put("p_parameters", draft.numbers()).put("p_permission", true)
        if (fixing != null) api.rpc("revise_profile_contribution", body.put("p_id", fixing.id).put("p_revision", fixing.revision))
        else {
            val known = state.careShares?.profiles?.entries?.firstOrNull { it.value.equals(draft.species.trim(), ignoreCase = true) }?.key
            api.rpc("submit_profile_contribution", body.put("p_profile_id", known ?: JSONObject.NULL).put("p_species", draft.species.trim()).put("p_scope", draft.scope.trim()))
        }
        state = state.copy(careShares = fetchCareShares())
        saveEvents.tryEmit(Unit)
    }
    fun setAlertPreferences(email: Boolean, kinds: Set<String>) = run {
        require(kinds.all { it in careKinds })
        val saved = parseAlertPreferences(api.rpc("set_my_alert_preferences", JSONObject().put("p_email_enabled", email).put("p_kinds", org.json.JSONArray(kinds.toList()))))
        state = state.copy(alertPreferences = saved)
        saveEvents.tryEmit(Unit)
    }
    fun assignSlotUnit(slotId: String, unitId: String?) = run {
        careOk(api.rpc("set_my_slot_unit", JSONObject().put("p_slot_id", slotId).put("p_unit_id", unitId ?: JSONObject.NULL)))
        saveEvents.tryEmit(Unit)
        load("Perangkat tanaman diperbarui.")
    }

    fun logout() = run {
        clearCareData(true)
        pendingCsv = null
        weatherJob?.cancel(); weatherGeneration++
        getApplication<Application>().getSharedPreferences("weather-cities", 0).edit().clear().apply()
        // The hourly check belongs to this account; the next one turns it on again for theirs.
        if (CareNotifications.enabled(getApplication())) CareNotifications.setEnabled(getApplication(), false)
        if (state.demo) { state = AppState(); return@run }
        try { androidx.credentials.CredentialManager.create(getApplication()).clearCredentialState(androidx.credentials.ClearCredentialStateRequest()) }
        catch (error: CancellationException) { throw error }
        catch (_: androidx.credentials.exceptions.ClearCredentialException) { /* Local and server logout must still run. */ }

        try { if (!state.demo) api.logout(); state = AppState() }
        catch (error: CancellationException) { throw error }
        catch (_: Exception) { state = AppState(messageIsError = true, message = "Anda sudah keluar dari HP ini. Tane sedang tidak tersambung, jadi akun di tempat lain akan keluar sendiri nanti.") }
    }
}

internal suspend fun <T> fetchOptional(fetch: suspend () -> T): Result<T> = try {
    Result.success(fetch())
} catch (error: CancellationException) {
    throw error
} catch (error: Exception) {
    if (error is ApiFailure && error.expired) throw error
    Result.failure(error)
}
