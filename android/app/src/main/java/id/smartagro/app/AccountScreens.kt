package id.smartagro.app

import android.content.ClipData
import android.content.ClipboardManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.Instant

internal fun copySensitiveText(context: Context, label: String, text: String) {
    val cm = context.getSystemService(ClipboardManager::class.java) ?: return
    val clip = ClipData.newPlainText(label, text)
    if (Build.VERSION.SDK_INT >= 33) {
        clip.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
    }
    cm.setPrimaryClip(clip)
    if (Build.VERSION.SDK_INT < 33) {
        Toast.makeText(context, "Gunakan clipboard di aplikasi tepercaya, lalu kosongkan.", Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun PhoneAlerts() {
    val context = LocalContext.current
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var enabled by remember { mutableStateOf(CareNotifications.enabled(context)) }
    var allowed by remember { mutableStateOf(CareNotifications.allowed(context)) }
    var checked by remember { mutableStateOf(CareNotifications.lastCheck(context)) }
    DisposableEffect(context, owner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) allowed = CareNotifications.allowed(context)
        }
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            enabled = CareNotifications.enabled(context)
            checked = CareNotifications.lastCheck(context)
        }
        owner.lifecycle.addObserver(observer)
        val prefs = CareNotifications.prefs(context)
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { owner.lifecycle.removeObserver(observer); prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        CareNotifications.setEnabled(context, granted)
        allowed = CareNotifications.allowed(context)
    }
    ToggleCell("Notifikasi di HP", enabled && allowed, { on ->
        if (on && Build.VERSION.SDK_INT >= 33 && androidx.core.content.ContextCompat.checkSelfPermission(context,
            android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) ask.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        else if (on && !allowed) {
            CareNotifications.setEnabled(context, true)
            context.startActivity(CareNotifications.settingsIntent(context))
        } else CareNotifications.setEnabled(context, on)
    }, subtitle = if (!allowed) "Pengiriman diblokir oleh Android" else "Diperiksa berkala saat ada internet")
    if (!allowed) Cell("Pengaturan notifikasi Android", onClick = { context.startActivity(CareNotifications.settingsIntent(context)) })
    if (enabled && !allowed) Cell("Matikan pemeriksaan berkala", onClick = { CareNotifications.setEnabled(context, false) })
}

/** Everything about news in one sheet: where it appears, by email or not, which kinds, and a check on demand. */
@Composable private fun NewsSheet(state: AppState, model: AgroViewModel, pot: Pot?, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val checked = remember { CareNotifications.lastCheck(context) }
    AgroSheet("Kabar", onDismiss, expanded = !state.demo) {
        IslandPicture(pot, Appearance.island && rememberIslandAllowed().value, Modifier.padding(horizontal = 56.dp).fillMaxWidth())
        val alerts = state.alertPreferences
        Group {
            if (!state.demo) PhoneAlerts()
            IslandToggle(state)
            if (alerts != null && !state.demo) ToggleCell("Kabar lewat email", alerts.emailEnabled, { on -> model.setAlertPreferences(on, alerts.kinds) }, enabled = !state.busy)
            else if (!state.demo && !state.busy) Cell("Muat pengaturan kabar", onClick = model::loadAlertPreferences)
        }
        if (alerts != null && !state.demo) {
            SectionTitle("Yang dikabarkan")
            Group(footer = "Berlaku untuk HP dan email. Email hanya dikirim ke alamat yang sudah dikonfirmasi.") {
                careKinds.forEach { (kind, label) ->
                    ToggleCell(label, kind in alerts.kinds, { on -> model.setAlertPreferences(alerts.emailEnabled, if (on) alerts.kinds + kind else alerts.kinds - kind) }, enabled = !state.busy)
                }
            }
        }
        if (!state.demo && CareNotifications.enabled(context)) { Spacer(Modifier.height(12.dp)); Group { CheckNow(checked) } }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable private fun CheckNow(checked: Instant?) {
    val context = LocalContext.current
    run {
        val work = remember(context) { androidx.work.WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(CareNotifications.MANUAL) }.collectAsState(emptyList()).value
        val pending = work.any { !it.state.isFinished }
        val last = checked?.let { "Pemeriksaan terakhir berhasil pada ${time(it)}." } ?: "Belum ada pemeriksaan yang berhasil."
        val status = when {
            work.any { it.state == androidx.work.WorkInfo.State.RUNNING } -> "Sedang memeriksa."
            pending -> "Menunggu jaringan atau giliran Android."
            work.any { it.state == androidx.work.WorkInfo.State.FAILED } -> "Pemeriksaan manual gagal. Coba lagi."
            else -> ""
        }
        Cell("Periksa pot sekarang", subtitle = listOf(last, status).filter(String::isNotBlank).joinToString(" "),
            enabled = !pending, onClick = { CareNotifications.checkNow(context) })
    }
}

private enum class AccountPart { Tools, News, About, Credits, Share }

/** Akun, on the same ground as the pots: the card with its owner's name ([SinarPocket]), then each part as the thing it is ([ToolStrip] and on), and a short list of the rest. */
@Composable
internal fun AccountScreen(state: AppState, model: AgroViewModel) {
    val now = rememberNow()
    val context = LocalContext.current
    var confirmingLogout by rememberSaveable { mutableStateOf(false) }
    var part by rememberSaveable { mutableStateOf<AccountPart?>(null) }
    var tool by rememberSaveable { mutableStateOf<String?>(null) }
    var alertsRequested by remember(state.email) { mutableStateOf(false) }
    LaunchedEffect(state.screen, state.demo, state.email, state.busy) {
        if (state.screen == Screen.Account && !state.demo && !state.busy && state.email.isNotBlank() && !alertsRequested && state.alertPreferences == null && !state.alertsUnavailable) {
            alertsRequested = true
            model.loadAlertPreferences()
            if (state.careShares == null) model.loadCareShares()
        }
    }
    val pots = remember(state, now) { gardenPots(state, model, now) }
    val tools = pots.filter { it.unitId != null }
    fun show(next: AccountPart) { UiSounds.play(context, UiSounds.Cue.Open); part = next }
    TitledScreen("Akun", actions = { RefreshAction(state, model) }) {
        notices(state)
        item(key = "wallet") {
            val sample = remember(state.demo) { if (state.demo) sampleWallet(java.time.LocalDate.now()).first.available else null }
            SinarPocket(sample ?: state.rewardBalance?.available ?: if (state.rewardLoaded) 0L else null, if (state.demo) "Contoh" else state.owner,
                if (state.demo) "Contoh isi dompet" else if (state.rewardBalance == null && !state.rewardLoaded) "Memuat saldo" else "Dari matahari yang ditangkap alat Anda") { model.navigate(Screen.Rewards) }
        }
        item(key = "who") {
            Group {
                if (state.demo) Cell("Masuk ke Tane", subtitle = "Untuk merawat pot Anda sendiri", onClick = model::logout)
                else Cell("Profil", subtitle = if (pots.isEmpty()) state.email else "Merawat ${pots.size} pot", onClick = { model.navigate(Screen.Profile) })
            }
        }
        if (!state.demo) item(key = "apk-update") { UpdateAvailableRow() }
        if (tools.isNotEmpty() || !state.demo) item(key = "tools") { ToolStrip(toolSentence(tools, now)) { show(AccountPart.Tools) } }
        item(key = "news") { NewsStrip(pots.firstOrNull { it.attention == Attention.NeedsWater } ?: pots.firstOrNull(), Appearance.island && rememberIslandAllowed().value) { show(AccountPart.News) } }
        item(key = "looks") {
            SectionTitle("Tampilan dan suara")
            AppearancePicker()
            Group { SoundToggle() }
        }
        item(key = "rest") {
            Spacer(Modifier.height(12.dp))
            Group {
                if (!state.demo) Cell("Keamanan akun", onClick = { model.navigate(Screen.Security) },
                    subtitle = state.security?.let { if (it.mfaEnabled) "Verifikasi dua langkah aktif" else "Verifikasi dua langkah belum aktif" })
                if (!state.demo && state.careShares?.mayShare == true) Cell("Bagikan cara merawat", subtitle = "Untuk pemilik tanaman yang sama", onClick = { show(AccountPart.Share) })
                Cell("Tentang Tane", onClick = { show(AccountPart.About) })
            }
        }
        if (BuildConfig.DEBUG) item(key = "debug") { DebugGroup(state, model) }
        // Leaving is a plain row at the end, like Sign Out in Settings, not a full-width red button.
        item(key = "leave") {
            Spacer(Modifier.height(20.dp))
            if (state.demo) Group { Cell("Akhiri latihan", destructive = true, onClick = model::logout) }
            else Group(footer = "Penghapusan juga bisa diminta lewat web: live.smart-agro-demo.pages.dev/#hapus-akun") {
                Cell("Keluar dari akun", onClick = { confirmingLogout = true }, chevron = false)
                Cell("Hapus akun", destructive = true, enabled = !state.busy, onClick = { model.navigate(Screen.DeleteAccount) })
            }
        }
    }
    val close = { UiSounds.play(context, UiSounds.Cue.Close); part = null }
    when (part) {
        AccountPart.Tools -> tools.firstOrNull { it.id == tool }.let { one -> AgroSheet(one?.name ?: "Alat", { tool = null; close() },
            action = if (one != null) "Semua" else null, onAction = { tool = null }, expanded = true) {
            if (one != null) { ToolSheet(one, now); return@AgroSheet }
            Footnote(toolSentence(tools, now))
            if (tools.isNotEmpty()) Group { tools.sortedByDescending { needsLook(it, now) }.forEach { pot -> key(pot.id) { ToolRow(pot, now) { UiSounds.play(context, UiSounds.Cue.Press); tool = pot.id } } } }
            if (!state.demo) {
                Spacer(Modifier.height(12.dp))
                Group {
                    Cell("Kelola alat", subtitle = "Kode QR, kepemilikan, dan pemindahan", onClick = { part = null; model.navigate(Screen.ManageProducts) })
                    Cell("Bukti kepemilikan", subtitle = "Catatan publik siapa pemilik alat", onClick = { part = null; model.navigate(Screen.Proofs) })
                }
            }
            Spacer(Modifier.height(20.dp))
        } }
        AccountPart.News -> NewsSheet(state, model, pots.firstOrNull { it.attention == Attention.NeedsWater } ?: pots.firstOrNull(), close)
        AccountPart.About -> AboutSheet(close) { part = AccountPart.Credits }
        AccountPart.Credits -> CreditsSheet(close)
        AccountPart.Share -> ShareCareSheet(state, model, close)
        null -> Unit
    }

    if (confirmingLogout) {
        AgroSheet("Keluar dari akun", { confirmingLogout = false }) {
            Footnote("Anda akan keluar dari ponsel ini. Anda selalu dapat masuk kembali kapan saja.")
            PrimaryButton(
                "Ya, keluar",
                { confirmingLogout = false; model.logout() },
                Modifier.padding(16.dp).fillMaxWidth(),
                destructive = true,
                enabled = !state.busy,
            )
        }
    }
}

/** Whose garden it is, as printed on the name label and the card. */
internal val AppState.owner get() = displayName.ifBlank { email.substringBefore('@') }.ifBlank { "Pemilik kebun" }

/** Silent for over six hours, never heard from, or running low. */
private fun needsLook(pot: Pot, now: Instant): Boolean {
    val at = pot.health?.at ?: return true
    return java.time.Duration.between(at, now).toHours() >= 6 || (pot.health.battery?.volts ?: 9.0) < 3.4
}

/** What the account knows about its devices, in one sentence. */
private fun toolSentence(tools: List<Pot>, now: Instant): String = when (val ask = tools.count { needsLook(it, now) }) {
    0 -> if (tools.isEmpty()) "Belum ada alat." else "Semuanya mengirim kabar."
    tools.size -> if (ask == 1) "Perlu dilihat." else "Semuanya perlu dilihat."
    else -> "$ask perlu dilihat, sisanya mengirim kabar."
}

/** A device by the name of its pot: when it last sent, and whether its battery needs looking at. */
@Composable private fun ToolRow(pot: Pot, now: Instant, onClick: () -> Unit) {
    val p = palette
    val stack = largeText()
    val battery = pot.health?.battery?.volts?.let { if (it < 3.4) "Baterai lemah" else "Baterai cukup" }
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Lihat alat", onClick = onClick).semantics(mergeDescendants = true) { }.padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(Modifier.weight(1f)) {
            Text(pot.name, style = T.body.copy(fontWeight = FontWeight.Medium), color = p.ink)
            Text(ago(pot.health?.at, now), Modifier.padding(top = 2.dp), style = T.subhead, color = p.secondary)
            if (stack && battery != null) Text(battery, Modifier.padding(top = 2.dp), style = T.subhead, color = if (battery.endsWith("lemah")) p.warn else p.secondary)
        }
        if (!stack && battery != null) Text(battery, style = T.subhead, color = if (battery.endsWith("lemah")) p.warn else p.secondary)
    }
}

/** Whether Android lets the news through; asked again whenever the app comes back from the phone's settings. */
@Composable private fun rememberIslandAllowed(): MutableState<Boolean> {
    val context = LocalContext.current
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val state = remember { mutableStateOf(LiveIslandNotifications.hasPermission(context)) }
    var allowed by state
    DisposableEffect(context, owner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) allowed = LiveIslandNotifications.hasPermission(context)
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    return state
}

@Composable internal fun IslandToggle(state: AppState) {
    val context = LocalContext.current
    var allowed by rememberIslandAllowed()
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        Appearance.markIslandPromptAnswered(context, true)
        Appearance.setIsland(context, granted)
        allowed = LiveIslandNotifications.hasPermission(context)
    }
    ToggleCell("Kabar pot di bilah atas", Appearance.island && allowed, { on ->
        Appearance.markIslandPromptAnswered(context, true)
        if (on && Build.VERSION.SDK_INT >= 33 && androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED) ask.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        else {
            Appearance.setIsland(context, on)
            if (on && !allowed) context.startActivity(LiveIslandNotifications.settingsIntent(context))
        }
    }, subtitle = when {
        Appearance.island && !allowed -> "Izin notifikasi belum aktif"
        LiveIslandNotifications.isHyperOs() -> "Muncul sebentar di HyperIsland saat ada kabar"
        else -> "Muncul sebentar saat ada kabar, lalu menutup sendiri"
    })
    Cell("Pengaturan notifikasi HP", onClick = { context.startActivity(LiveIslandNotifications.settingsIntent(context)) })
}

@Composable private fun SoundToggle() {
    val context = LocalContext.current
    ToggleCell("Suara", Appearance.sounds, { on ->
        Appearance.setSounds(context, on)
        if (on) UiSounds.play(context, UiSounds.Cue.Confirm)
    }, subtitle = "Ikut volume media, diam saat HP senyap")
}

/** Debug builds only: ways to see screens and news without waiting for them. */
@Composable private fun DebugGroup(state: AppState, model: AgroViewModel) {
    val context = LocalContext.current
    var streak by rememberSaveable { mutableStateOf(false) }
    SectionTitle("Uji (Debug)")
    Group {
        Cell("Uji kabar island", onClick = {
            if (LiveIslandNotifications.hasPermission(context)) LiveIslandNotifications.notifyPreview(context, state)
            else context.startActivity(LiveIslandNotifications.settingsIntent(context))
        })
        Cell("Uji perayaan", onClick = { streak = true })
        Cell("Putar perkenalan (Debug)", onClick = { model.navigate(Screen.Intro) })
        Cell("Galeri komponen (Debug)", onClick = { model.navigate(Screen.Gallery) })
    }
    if (streak) StreakCelebration(StreakBadge.Tunas, null) { streak = false }
}

@Composable private fun AboutSheet(onDismiss: () -> Unit, onCredits: () -> Unit) {
    val uri = rememberSafeUriHandler()
    AgroSheet("Tentang Tane", onDismiss) {
        Column(Modifier.fillMaxWidth().padding(bottom = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(R.drawable.porcelain_sprout), null, Modifier.height(132.dp))
            Text("Versi ${BuildConfig.VERSION_NAME}", Modifier.padding(top = 8.dp), style = T.subhead, color = palette.secondary)
        }
        Group {
            Cell("Kebijakan privasi", onClick = { uri.openUri("https://live.smart-agro-demo.pages.dev/privasi.html") })
            Cell("Tane di website", onClick = { uri.openUri(WEB) })
            Cell("Kredit suara dan gambar", onClick = onCredits)
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable private fun CreditsSheet(onDismiss: () -> Unit) = AgroSheet("Kredit suara dan gambar", onDismiss, expanded = true) {
    Footnote("Suara dari Freesound lewat Openverse, dipotong dan diratakan volumenya.")
    Footnote("Kalimba: \"Kalimba note 8 / C\" dan \"Kalimba note 9 / D\" oleh iainmccurdy (CC BY 4.0) · \"Kalimba (note G)\" oleh sergeeo (CC BY 3.0)")
    Footnote("Air: \"Watering the plant with cup 01\" oleh CaKon (CC BY 4.0) · \"Water To Glass\" oleh Black_River_Phonogram · \"Single Water Drop\" oleh paespedro · \"water drop 1\" oleh beskhu (CC0)")
    Footnote("Hujan dan guruh: \"Rain, on leaves, close up\" oleh TRP · \"Distant Thunder 3\" oleh Fission9 (CC0)")
    Footnote("Sentuhan: \"tapping amphora-10\" oleh Thalamus_Lab (CC BY 3.0) · \"Wood Knock Clean Close\" oleh Geoff-Bremner-Audio · \"cup_02\" oleh Nightflame (CC0)")
    Footnote("Gambar tanaman, lencana dan ilustrasi dibuat khusus untuk Tane.")
}

@Composable
internal fun SecurityScreen(state: AppState, model: AgroViewModel) {
    val p = palette
    val context = LocalContext.current
    val sec = state.security
    val rec = state.recoveryStatus
    var disablingMfa by rememberSaveable { mutableStateOf(false) }
    var generatingCodes by rememberSaveable { mutableStateOf(false) }
    var settingPassword by rememberSaveable { mutableStateOf(false) }
    val saveCodes = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri: Uri? ->
        if (uri != null) {
            val codes = model.state.generatedRecoveryCodes
            if (codes == null) model.reportDocumentError("Buka kembali kode pemulihan sebelum menyimpan.")
            else model.writeDocument(uri, codes.joinToString("\n"))
        }
    }

    LaunchedEffect(state.demo, state.email) {
        if (!state.demo && state.email.isNotBlank() && !state.securityLoaded) {
            model.loadSecurity()
        }
    }

    TitledScreen("Keamanan", subtitle = state.email, back = "Akun", onBack = model::back, actions = { RefreshAction(state, model) }) {
        notices(state)
        if (sec == null && state.messageIsError && !state.busy) item(key = "security-error") {
            EmptyState("Keamanan belum dimuat", "Periksa koneksi lalu coba lagi.", "Coba lagi", image = R.drawable.art_galat, onAction = model::loadSecurity)
        }
        sec?.holdUntil?.takeIf { it.isAfter(Instant.now()) }?.let { until ->
            item(key = "hold") {
                Banner("Penahanan keamanan aktif hingga ${time(until)}. Tindakan sensitif sementara dibatasi.", Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            }
        }
        if (sec != null) item(key = "seals") { LockSeals(sec.mfaEnabled) }
        item(key = "mfa") {
            SectionTitle("Verifikasi dua langkah")
            Group(inset = 60.dp, footer = "Gunakan aplikasi autentikator (TOTP) untuk melindungi penukaran hadiah dan akses akun.") {
                if (sec?.mfaEnabled == true) {
                    Cell("Autentikator TOTP", value = "Aktif", glyph = PhosphorPaths.ShieldCheck, chevron = false)
                    Cell("Nonaktifkan autentikator", glyph = PhosphorPaths.Key, glyphColor = p.warn, destructive = true, enabled = !state.busy, onClick = { disablingMfa = true })
                } else {
                    Cell("Aktifkan autentikator TOTP", subtitle = "Pindai QR atau salin kunci rahasia", glyph = PhosphorPaths.ShieldCheck, enabled = !state.busy, onClick = { model.beginTotpSetup() })
                }
                Cell(
                    "Kode pemulihan",
                    subtitle = rec?.let { "${it.remaining} dari ${it.total} kode tersisa" } ?: "Kode cadangan satu kali pakai",
                    glyph = PhosphorPaths.Keyhole,
                    enabled = !state.busy && (sec?.mfaEnabled == true),
                    onClick = { generatingCodes = true },
                )
            }
        }
        item(key = "pw") {
            SectionTitle("Kata sandi & perangkat")
            Group(inset = 60.dp, footer = "Akun Google juga dapat mengatur kata sandi di sini agar dapat masuk memakai email.") {
                Cell("Atur atau ganti kata sandi", glyph = PhosphorPaths.LockSimple, enabled = !state.busy, onClick = { settingPassword = true })
                Cell("Keluar dari semua perangkat lain", glyph = PhosphorPaths.SignOut, glyphColor = p.warn, enabled = !state.busy, onClick = { model.signOutOtherSessions() })
            }
        }
        if (sec != null && sec.events.isNotEmpty()) {
            item(key = "events") {
                SectionTitle("Aktivitas keamanan terbaru")
                Group {
                    sec.events.take(20).forEach { ev ->
                        Cell(ev.kind.replace('_', ' ').replaceFirstChar { it.uppercase() }, subtitle = ev.detail, value = time(ev.createdAt), chevron = false)
                    }
                }
            }
        }
    }

    state.totpEnrollment?.let { enrollment ->
        var otpCode by remember(enrollment.id) { mutableStateOf("") }
        AgroSheet("Aktifkan autentikator", model::dismissTotpSetup) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Pindai QR ini di aplikasi autentikator (Google Authenticator / 1Password / Apple Passwords).", style = T.subhead, color = p.secondary, textAlign = TextAlign.Center)
                Spacer(Modifier.height(14.dp))
                QrMatrixBox(enrollment.uri, "Kode QR autentikator dua langkah", Modifier.size(196.dp))
                Spacer(Modifier.height(12.dp))
                Text(enrollment.secret, style = T.subhead.copy(fontFamily = FontFamily.Monospace), color = p.ink, textAlign = TextAlign.Center)
                PlainButton("Salin kunci rahasia", { copySensitiveText(context, "Kunci 2FA Tane", enrollment.secret) }, path = PhosphorPaths.Copy)
                Spacer(Modifier.height(8.dp))
            }
            Group(footer = "Masukkan kode 6 angka yang tampil di aplikasi autentikator.") {
                FieldRow("Kode 6 angka", otpCode, { otpCode = it.filter(Char::isDigit).take(6) }, "123456", keyboard = KeyboardType.NumberPassword, ime = ImeAction.Done)
            }
            PrimaryButton(
                if (state.busy) "Mengonfirmasi…" else "Aktifkan verifikasi 2 langkah",
                {
                    val code = otpCode
                    otpCode = ""
                    model.confirmTotpSetup(enrollment.id, code)
                },
                Modifier.padding(16.dp).fillMaxWidth(),
                enabled = otpCode.length == 6 && !state.busy,
                busy = state.busy,
            )
        }
    }

    if (disablingMfa) {
        var code by remember { mutableStateOf("") }
        AgroSheet("Nonaktifkan 2FA", { disablingMfa = false }) {
            Group(footer = "Masukkan kode 6 angka dari autentikator Anda saat ini.") {
                FieldRow("Kode autentikator", code, { code = it.filter(Char::isDigit).take(6) }, "123456", keyboard = KeyboardType.NumberPassword, ime = ImeAction.Done)
            }
            PrimaryButton(
                "Nonaktifkan 2FA",
                { model.disableMfa(code) { disablingMfa = false } },
                Modifier.padding(16.dp).fillMaxWidth(),
                destructive = true,
                enabled = code.length == 6 && !state.busy,
                busy = state.busy,
            )
        }
    }

    if (generatingCodes) {
        var code by remember { mutableStateOf("") }
        AgroSheet("Buat kode pemulihan baru", { generatingCodes = false }) {
            Group(footer = "Kode pemulihan lama otomatis tidak berlaku.") {
                FieldRow("Kode autentikator", code, { code = it.filter(Char::isDigit).take(6) }, "123456", keyboard = KeyboardType.NumberPassword, ime = ImeAction.Done)
            }
            PrimaryButton(
                "Buat 10 kode pemulihan",
                { generatingCodes = false; model.generateRecoveryCodes(code) },
                Modifier.padding(16.dp).fillMaxWidth(),
                enabled = code.length == 6 && !state.busy,
                busy = state.busy,
            )
        }
    }

    state.generatedRecoveryCodes?.let { codes ->
        AgroSheet("Simpan kode pemulihan", model::clearGeneratedRecoveryCodes) {
            Banner("Setiap kode hanya berlaku satu kali. File .txt berisi kode tanpa enkripsi. Pilih lokasi pribadi dan jauhkan dari folder bersama.", Modifier.padding(horizontal = 16.dp))
            Spacer(Modifier.height(10.dp))
            Panel {
                codes.chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        pair.forEach { c -> Text(c, style = T.headline.copy(fontFamily = FontFamily.Monospace), color = p.ink) }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TintedButton("Salin semua", { copySensitiveText(context, "Kode pemulihan Tane", codes.joinToString("\n")) }, Modifier.weight(1f), path = PhosphorPaths.Copy)
                PrimaryButton(
                    "Simpan .txt",
                    { saveCodes.launch("smart-agro-recovery-codes.txt") },
                    Modifier.weight(1f),
                    path = PhosphorPaths.DownloadSimple,
                )
            }
        }
    }

    if (settingPassword) {
        var newPassword by remember { mutableStateOf("") }
        var confirmPassword by remember { mutableStateOf("") }
        val ok = newPassword.length >= 10 && newPassword == confirmPassword && !state.busy
        AgroSheet("Atur kata sandi", { settingPassword = false }) {
            Group(footer = "Minimal 10 karakter.") {
                FieldRow("Sandi baru", newPassword, { newPassword = it.take(256) }, "Minimal 10 karakter", secure = true)
                FieldRow("Konfirmasi", confirmPassword, { confirmPassword = it.take(256) }, "Ketik ulang", secure = true, ime = ImeAction.Done)
            }
            PrimaryButton(
                "Simpan kata sandi",
                {
                    val pw = newPassword
                    newPassword = ""; confirmPassword = ""
                    model.updateAccountPassword(pw) { settingPassword = false }
                },
                Modifier.padding(16.dp).fillMaxWidth(),
                enabled = ok,
                busy = state.busy,
            )
        }
    }
}
