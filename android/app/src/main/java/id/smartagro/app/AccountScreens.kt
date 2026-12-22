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
import androidx.compose.foundation.background
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.util.Locale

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
    }, subtitle = if (!allowed) "Pengiriman diblokir oleh Android" else "Diperiksa berkala saat HP terhubung ke internet", glyph = PhosphorPaths.Bell, glyphColor = palette.tint)
    if (!allowed) Cell("Pengaturan notifikasi Android", onClick = { context.startActivity(CareNotifications.settingsIntent(context)) })
    if (enabled && !allowed) Cell("Matikan pemeriksaan berkala", onClick = { CareNotifications.setEnabled(context, false) })
    if (enabled) {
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

@Composable
internal fun AccountScreen(state: AppState, model: AgroViewModel) {
    val p = palette
    val uri = rememberSafeUriHandler()
    var confirmingLogout by rememberSaveable { mutableStateOf(false) }
    var alertsRequested by remember(state.email) { mutableStateOf(false) }
    LaunchedEffect(state.screen, state.demo, state.email, state.busy) {
        if (state.screen == Screen.Account && !state.demo && !state.busy && state.email.isNotBlank() && !alertsRequested && state.alertPreferences == null && !state.alertsUnavailable) {
            alertsRequested = true
            model.loadAlertPreferences()
        }
    }
    TitledScreen("Akun", actions = { RefreshAction(state, model) }) {
        notices(state)
        if (state.demo) {
            // As Settings invites "Sign in to your iPhone": the first row is the way to an account.
            item(key = "demo-card") {
                Group {
                    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Masuk") { model.logout() }.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Box(Modifier.size(60.dp).clip(CircleShape).background(p.soft), contentAlignment = Alignment.BottomCenter) {
                            Nagi(Modifier.width(46.dp).offset(y = 8.dp))
                        }
                        Column(Modifier.weight(1f)) {
                            Text("Masuk ke Tane", style = T.title3, color = p.tint)
                            Text("Anda sedang memakai data latihan. Masuk untuk memantau pot Anda sendiri.", style = T.subhead, color = p.secondary,
                                modifier = Modifier.padding(top = 2.dp))
                        }
                        Icon(icon(PhosphorPaths.CaretRightBold), null, Modifier.size(14.dp), tint = p.tertiary)
                    }
                }
            }
            item(key = "demo-wallet") {
                Spacer(Modifier.height(12.dp))
                Group(inset = 60.dp) {
                    Cell("Dompet ${Sinar.NAME}", value = "Contoh", glyph = PhosphorPaths.Sun, glyphColor = p.sun,
                        onClick = { model.navigate(Screen.Rewards) })
                }
            }
            item(key = "appearance") { AppearanceGroup(state) }
            item(key = "about") { AboutGroup() }
            if (BuildConfig.DEBUG) item(key = "debug") {
                Group {
                    Cell("Putar perkenalan (Debug)", glyph = PhosphorPaths.Sparkle, glyphColor = p.secondary, onClick = { model.navigate(Screen.Intro) })
                    Cell("Galeri komponen (Debug)", glyph = PhosphorPaths.Swatches, glyphColor = p.secondary, onClick = { model.navigate(Screen.Gallery) })
                }
            }
            // Ending practice is a destructive row at the end, like Sign Out in Settings, not a full-width red button.
            item(key = "demo-end") {
                Spacer(Modifier.height(20.dp))
                Group { Cell("Akhiri latihan", destructive = true, onClick = model::logout) }
            }
        } else {
            item(key = "profile") {
                val shownName = state.displayName.ifBlank { state.email.substringBefore('@') }.ifBlank { "Pemilik kebun" }
                Group {
                    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Buka profil") { model.navigate(Screen.Profile) }.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        AvatarImage(state.avatar, shownName, 56.dp)
                        Column(Modifier.weight(1f)) {
                            Text(shownName, style = T.title3, color = p.ink)
                            Text(state.email, style = T.subhead, color = p.secondary)
                        }
                        Icon(icon(PhosphorPaths.CaretRightBold), null, Modifier.size(14.dp), tint = p.tertiary)
                    }
                }
            }
            item(key = "workspace-group") {
                SectionTitle("Produk & hadiah")
                val pts = state.rewardBalance?.available?.let { "${grouped(it)} ${Sinar.NAME}" } ?: if (state.rewardLoaded) "0 ${Sinar.NAME}" else "Memuat…"
                Group(inset = 60.dp) {
                    Cell(
                        "Produk, QR & transfer",
                        subtitle = "${state.products.size} produk · ${state.units.size} unit aktif",
                        glyph = PhosphorPaths.Package,
                        glyphColor = p.tint,
                        onClick = { model.navigate(Screen.ManageProducts) },
                    )
                    Cell(
                        "Dompet ${Sinar.NAME}",
                        value = pts,
                        glyph = PhosphorPaths.Sun,
                        glyphColor = p.sun,
                        onClick = { model.navigate(Screen.Rewards) },
                    )
                    Cell(
                        "Bukti kepemilikan",
                        subtitle = "Riwayat pencatatan kepemilikan on-chain",
                        glyph = PhosphorPaths.LinkSimple,
                        glyphColor = p.water,
                        onClick = { model.navigate(Screen.Proofs) },
                    )
                }
            }
            item(key = "apk-update") { UpdateAvailableRow() }
            item(key = "alert-preferences") {
                SectionTitle("Peringatan")
                val alerts = state.alertPreferences
                Group(footer = "Jenis berlaku untuk email dan notifikasi di HP. Email hanya dikirim ke alamat terkonfirmasi.") {
                    if (alerts == null) {
                        if (state.busy) Footnote("Memuat pengaturan…")
                        else EmptyState("Peringatan belum tersedia", "Pengaturan belum bisa dibaca.", "Coba lagi", image = R.drawable.art_galat, onAction = model::loadAlertPreferences)
                    } else {
                        ToggleCell("Peringatan email", alerts.emailEnabled, { on -> model.setAlertPreferences(on, alerts.kinds) }, enabled = !state.busy)
                        careKinds.forEach { (kind, label) ->
                            ToggleCell(label, kind in alerts.kinds, { on -> model.setAlertPreferences(alerts.emailEnabled, if(on) alerts.kinds + kind else alerts.kinds - kind) }, enabled = !state.busy)
                        }
                    }
                }
            }
            item(key = "appearance") { AppearanceGroup(state) }
            item(key = "security-group") {
                SectionTitle("Keamanan")
                val mfaLabel = state.security?.let { if (it.mfaEnabled) "Verifikasi dua langkah aktif" else "Verifikasi dua langkah mati" }
                Group(inset = 60.dp) {
                    Cell(
                        "Keamanan akun",
                        value = mfaLabel,
                        glyph = PhosphorPaths.ShieldCheck,
                        glyphColor = p.tint,
                        onClick = { model.navigate(Screen.Security) },
                    )
                    if (!state.demo) PhoneAlerts()
                    Cell(
                        "Buka profil di website",
                        glyph = PhosphorPaths.ArrowUpRight,
                        glyphColor = p.secondary,
                        onClick = { uri.openUri(WEB + "#profil") },
                    )
                    if (BuildConfig.DEBUG) {
                        Cell("Galeri komponen (Debug)", glyph = PhosphorPaths.Swatches, glyphColor = p.secondary, onClick = { model.navigate(Screen.Gallery) })
                        // A new account's introduction, without making one on the production backend debug talks to.
                        Cell("Putar perkenalan (Debug)", glyph = PhosphorPaths.Sparkle, glyphColor = p.secondary, onClick = { model.navigate(Screen.Intro) })
                    }
                }
            }
            item(key = "about") { AboutGroup() }
            item(key = "privacy") {
                Spacer(Modifier.height(20.dp))
                Group(footer = "Penghapusan juga bisa diminta lewat web: live.smart-agro-demo.pages.dev/#hapus-akun") {
                    Cell("Hapus akun", destructive = true, enabled = !state.busy, onClick = { model.navigate(Screen.DeleteAccount) })
                }
            }
            item(key = "signout") {
                Spacer(Modifier.height(16.dp))
                Group {
                    Cell("Keluar dari akun", glyph = PhosphorPaths.SignOut, glyphColor = p.warn, destructive = true, onClick = { confirmingLogout = true })
                }
            }
        }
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

@Composable private fun AppearanceGroup(state: AppState) {
    SectionTitle("Tampilan")
    Group(footer = "Geser mataharinya untuk mode gelap. Ukuran teks mengikuti pengaturan HP.") { AppearancePicker() }
    val context = LocalContext.current
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var allowed by remember { mutableStateOf(LiveIslandNotifications.hasPermission(context)) }
    var previewStreak by rememberSaveable { mutableStateOf(false) }
    var previewHint by remember { mutableStateOf<String?>(null) }
    DisposableEffect(context, owner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                allowed = LiveIslandNotifications.hasPermission(context)
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    val askIsland = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        Appearance.markIslandPromptAnswered(context, true)
        Appearance.setIsland(context, granted)
        allowed = LiveIslandNotifications.hasPermission(context)
    }
    val hyperOs = remember { LiveIslandNotifications.isHyperOs() }
    val footer = if (hyperOs) {
        "Muncul otomatis di HyperIsland saat ada kabar baru, lalu menutup sendiri. Aktifkan notifikasi mengambang di pengaturan HP bila belum tampil."
    } else {
        "Muncul otomatis di island atau bilah atas HP saat ada kabar baru, lalu menutup sendiri tanpa menumpuk."
    }
    Group(footer = previewHint ?: footer) {
        ToggleCell(
            "Kabar pot di bilah atas",
            Appearance.island && allowed,
            { on ->
                Appearance.markIslandPromptAnswered(context, true)
                previewHint = null
                if (on && Build.VERSION.SDK_INT >= 33 &&
                    androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) !=
                    android.content.pm.PackageManager.PERMISSION_GRANTED
                ) {
                    askIsland.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                } else if (on && !allowed) {
                    Appearance.setIsland(context, true)
                    context.startActivity(LiveIslandNotifications.settingsIntent(context))
                } else {
                    Appearance.setIsland(context, on)
                }
            },
            subtitle = if (Appearance.island && !allowed) "Izin notifikasi belum aktif" else "Muncul otomatis saat ada kabar baru",
        )
        if (BuildConfig.DEBUG) Cell(
            "Uji kabar island",
            subtitle = "Kirim contoh kabar ke island HP selama 10 detik",
            onClick = {
                if (!LiveIslandNotifications.hasPermission(context)) {
                    if (Build.VERSION.SDK_INT >= 33 &&
                        androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) !=
                        android.content.pm.PackageManager.PERMISSION_GRANTED
                    ) {
                        askIsland.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        context.startActivity(LiveIslandNotifications.settingsIntent(context))
                    }
                } else {
                    val sent = LiveIslandNotifications.notifyPreview(context, state)
                    previewHint = if (sent) "Contoh kabar dikirim ke island HP." else "Izin notifikasi belum aktif di pengaturan HP."
                }
            },
        )
        ToggleCell("Suara", Appearance.sounds, { on ->
            Appearance.setSounds(context, on)
            if (on) UiSounds.play(context, UiSounds.Cue.Confirm)
        }, subtitle = "Ikut volume media; diam saat HP senyap atau Jangan Ganggu")
        if (BuildConfig.DEBUG) Cell("Uji perayaan", onClick = { previewStreak = true })
        Cell(
            "Pengaturan notifikasi HP",
            onClick = { context.startActivity(LiveIslandNotifications.settingsIntent(context)) },
        )
    }
    if (BuildConfig.DEBUG && previewStreak) StreakCelebration(StreakBadge.Tunas, null) { previewStreak = false }
}

@Composable private fun AboutGroup() {
    val p = palette
    val uri = rememberSafeUriHandler()
    var credits by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    SectionTitle("Tentang Tane")
    Group(inset = 60.dp) {
        Cell("Kebijakan privasi", glyph = PhosphorPaths.LockSimple, glyphColor = p.secondary,
            onClick = { uri.openUri("https://live.smart-agro-demo.pages.dev/privasi.html") })
        Cell("Tane di website", glyph = PhosphorPaths.ArrowUpRight, glyphColor = p.secondary, onClick = { uri.openUri(WEB) })
        Cell("Kredit suara dan gambar", glyph = PhosphorPaths.Info, glyphColor = p.secondary, onClick = {
            UiSounds.play(context, UiSounds.Cue.Open)
            credits = true
        })
        Cell("Versi", glyph = PhosphorPaths.Info, glyphColor = p.secondary, value = BuildConfig.VERSION_NAME, chevron = false)
    }
    if (credits) AgroSheet("Kredit suara dan gambar", { credits = false }, expanded = true) {
        Footnote("Suara dari Freesound lewat Openverse, dipotong dan diratakan volumenya.")
        Footnote("\"Wooden hit short soft\" oleh jorickhoofd (CC BY 4.0) · \"Pop down impact_4\" oleh newlocknew (CC BY 4.0) · \"Complete Chime\" oleh FoolBoyMedia (CC BY 4.0)")
        Footnote("\"Soft UI Button Click\" oleh Jummit · \"Metal tick 1\" oleh kubawolanin · \"UI Series: Hollow pop\" oleh brandondelehoy · \"digital_whoosh_soft\" oleh ludvique · \"Single Water Drop\" oleh paespedro · \"Water drop / Splash\" oleh bxyorna · \"Chime Notification\" oleh Jofae · \"Sparkling Star 01\" oleh MATRIXXX_ (semua CC0)")
        Footnote("Gambar tanaman, lencana dan ilustrasi dibuat khusus untuk Tane.")
    }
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
        item(key = "mfa") {
            SectionTitle("Verifikasi dua langkah")
            Group(inset = 60.dp, footer = "Gunakan aplikasi autentikator (TOTP) untuk melindungi penukaran hadiah dan akses akun.") {
                if (sec?.mfaEnabled == true) {
                    Cell("Autentikator TOTP", value = "Aktif", glyph = PhosphorPaths.ShieldCheck, glyphColor = p.tint, chevron = false)
                    Cell("Nonaktifkan autentikator", glyph = PhosphorPaths.Key, glyphColor = p.warn, destructive = true, enabled = !state.busy, onClick = { disablingMfa = true })
                } else {
                    Cell("Aktifkan autentikator TOTP", subtitle = "Pindai QR atau salin kunci rahasia", glyph = PhosphorPaths.ShieldCheck, glyphColor = p.tint, enabled = !state.busy, onClick = { model.beginTotpSetup() })
                }
                Cell(
                    "Kode pemulihan",
                    subtitle = rec?.let { "${it.remaining} dari ${it.total} kode tersisa" } ?: "Kode cadangan satu kali pakai",
                    glyph = PhosphorPaths.Keyhole,
                    glyphColor = p.secondary,
                    enabled = !state.busy && (sec?.mfaEnabled == true),
                    onClick = { generatingCodes = true },
                )
            }
        }
        item(key = "pw") {
            SectionTitle("Kata sandi & perangkat")
            Group(inset = 60.dp, footer = "Akun Google juga dapat mengatur kata sandi di sini agar dapat masuk memakai email.") {
                Cell("Atur atau ganti kata sandi", glyph = PhosphorPaths.LockSimple, glyphColor = p.tint, enabled = !state.busy, onClick = { settingPassword = true })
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
