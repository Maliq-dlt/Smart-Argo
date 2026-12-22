package id.smartagro.app

import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

@Composable
internal fun ProductsManageScreen(
    state: AppState,
    model: AgroViewModel,
    initialSerial: String? = null,
    google: Boolean = false,
    onSerialUsed: () -> Unit = {},
) {
    var deviceSetupOpen by remember { mutableStateOf(false) }
    if (deviceSetupOpen) DeviceSetupSheet { deviceSetupOpen = false }
    val p = palette
    val context = LocalContext.current
    val now = rememberNow()
    var tab by rememberSaveable { mutableIntStateOf(if (state.products.isEmpty()) 1 else 0) }
    var setupDeviceId by rememberSaveable { mutableStateOf<String?>(null) }
    var serialInput by rememberSaveable { mutableStateOf("") }
    var scanWarning by rememberSaveable { mutableStateOf<String?>(null) }
    var sealedCode by remember { mutableStateOf("") }
    var signature by remember { mutableStateOf("") }
    var transferInSerial by rememberSaveable { mutableStateOf("") }
    var transferInCode by remember { mutableStateOf("") }
    var recoverySerial by rememberSaveable { mutableStateOf("") }
    var recoveryStatement by rememberSaveable { mutableStateOf("") }
    var recoveryEvidenceRef by rememberSaveable { mutableStateOf("") }
    var recoveryEvidenceKind by rememberSaveable { mutableStateOf("receipt") }
    var creatingForProduct by remember { mutableStateOf<Product?>(null) }
    var inspectingUnitProfile by remember { mutableStateOf<PlantUnit?>(null) }
    var renamingUnit by remember { mutableStateOf<PlantUnit?>(null) }
    var archivingUnit by remember { mutableStateOf<PlantUnit?>(null) }
    var placing by remember { mutableStateOf<Pair<OwnedDevice, PlantUnit>?>(null) }
    var unplacing by remember { mutableStateOf<Pair<OwnedDevice, PlantUnit>?>(null) }
    var pendingCameraUri by rememberSaveable { mutableStateOf<Uri?>(null) }

    val haptics = rememberHaptics()
    fun handleQrString(raw: String) {
        val parsed = runCatching { parseProductScan(raw) }.getOrNull()
        if (parsed == null) {
            haptics.reject()
            scanWarning = "QR tidak memuat nomor seri Tane yang valid."
        } else {
            serialInput = parsed.serial
            scanWarning = if (parsed.hasExtraParameters) "Parameter tambahan pada tautan QR diabaikan demi keamanan; hanya nomor seri yang dipakai." else null
            model.checkPublicProduct(parsed.serial)
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = pendingCameraUri
        pendingCameraUri = null
        if (ok && uri != null) {
            val decoded = decodeQrFromUri(context, uri)
            if (decoded != null) handleQrString(decoded)
            else { haptics.reject(); scanWarning = "QR tidak terbaca pada foto. Pastikan fokus dan cahaya cukup, atau ketik nomor seri." }
        }
    }
    val photoLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val decoded = decodeQrFromUri(context, uri)
            if (decoded != null) handleQrString(decoded)
            else { haptics.reject(); scanWarning = "QR tidak ditemukan pada gambar tersebut." }
        }
    }
    fun photographQr() {
        try {
            val target = tempCameraQrUri(context)
            pendingCameraUri = target
            cameraLauncher.launch(target)
        } catch (_: android.content.ActivityNotFoundException) {
            pendingCameraUri = null
            scanWarning = "Aplikasi kamera tidak tersedia. Pilih foto QR atau isi nomor seri."
        } catch (_: SecurityException) {
            pendingCameraUri = null
            scanWarning = "Kamera tidak dapat dibuka. Pilih foto QR atau isi nomor seri."
        }
    }
    // Google's scanner reads the code live and needs no camera permission. Without Google Play services or its scanner
    // module (first use downloads it), the photo route below still works.
    fun scanQr() {
        val scanner = runCatching {
            GmsBarcodeScanning.getClient(context, GmsBarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE).enableAutoZoom().build())
        }.getOrNull() ?: return photographQr()
        scanner.startScan()
            .addOnSuccessListener { code -> code.rawValue?.let(::handleQrString) ?: run { haptics.reject(); scanWarning = "QR tidak memuat teks." } }
            .addOnFailureListener { photographQr() }
    }

    LaunchedEffect(initialSerial) {
        // A packaging link fills the form once; opening Produk later must not jump back to it.
        initialSerial?.let { serialInput = it; tab = 1; if (!state.demo) model.checkPublicProduct(it); onSerialUsed() }
    }

    LaunchedEffect(tab, state.demo, state.email) {
        if (tab == 2 && !state.demo && state.email.isNotBlank() && !state.recoveriesLoaded) {
            model.loadRecoveries()
        }
    }

    val link = remember { FirstLink() }
    TitledScreen(
        "Produk & kepemilikan", modifier = link.overlay(),
        subtitle = "${state.products.size} produk · ${state.units.size} unit aktif",
        back = "Akun",
        onBack = model::back,
        actions = { RefreshAction(state, model) },
    ) {
        notices(state)
        if (!state.demo) item(key = "device-wifi-setup") {
            Group { Cell("Siapkan Wi-Fi & kalibrasi", subtitle = "Sambung ke jaringan alat pada label", onClick = { deviceSetupOpen = true }) }
        }
        item(key = "product-tabs") {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                Segmented(listOf("Unit", "QR", "Transfer"), tab, { tab = it })
            }
        }
        when (tab) {
            0 -> {
                val expandableProducts = if (state.demo) emptyList() else state.products.filter { prod ->
                    val activeCount = state.units.count { it.productId == prod.id }
                    val limit = if (prod.variant == "single_pot") 1 else 32
                    activeCount < limit
                }
                if (expandableProducts.isNotEmpty()) {
                    item(key = "create-units-section") {
                        SectionTitle("Tambah unit sensor")
                        Group {
                            expandableProducts.forEach { prod ->
                                val count = state.units.count { it.productId == prod.id }
                                val limit = if (prod.variant == "single_pot") 1 else 32
                                Cell(
                                    "${prod.label} · ${prod.serial}",
                                    subtitle = if (count == 0) "Belum ada unit aktif · Ketuk untuk membuat" else "$count/$limit unit aktif · Tambah unit baru",
                                    glyph = PhosphorPaths.PlusBold,
                                    glyphColor = p.tint,
                                    enabled = !state.busy,
                                    onClick = { creatingForProduct = prod },
                                )
                            }
                        }
                    }
                }
                item(key = "active-units-title") {
                    SectionTitle("Unit aktif (${state.units.size})")
                    if (!state.demo && state.units.isNotEmpty()) {
                        Footnote("Pasang perangkat setelah bacaan pertamanya masuk. Untuk pindah pot, pasang di unit baru atau lepas dulu; perangkat tidak perlu di-flash ulang.")
                    }
                }
                if (state.units.isEmpty()) {
                    item {
                        val product = expandableProducts.firstOrNull()
                        if (state.messageIsError && !state.catalogLoaded) EmptyState("Produk belum dimuat", "Periksa koneksi lalu coba lagi.", "Coba lagi", image = R.drawable.art_galat, onAction = model::refreshCurrent)
                        else EmptyState("Belum ada unit aktif", "Hubungkan alat untuk mulai membaca kondisi pot.",
                            if (product == null) "Buka QR" else "Tambah unit") {
                            if (product == null) tab = 1 else creatingForProduct = product
                        }
                    }
                } else {
                    state.units.forEach { u ->
                        val devs = state.devices.filter { it.productId == u.productId }
                        val evs = state.unitEvents[u.id]
                        item(key = "manage-${u.id}") {
                            Panel(Modifier.padding(bottom = 10.dp)) {
                                Text(u.name, style = T.title3, color = p.ink)
                                Text(
                                    listOfNotNull(u.crop, u.profileVersion?.let { "v$it" }, state.plantCode(u)).joinToString(" · "),
                                    style = T.subhead,
                                    color = p.secondary,
                                )
                                Spacer(Modifier.height(10.dp))
                                Group(link.group(devs.any { it.unitId == u.id && it.id == link.device })) {
                                    Cell("Ubah nama", glyph = PhosphorPaths.PencilSimple, glyphColor = p.tint, enabled = !state.busy, onClick = { renamingUnit = u })
                                    if (!state.demo) {
                                        Cell(
                                            "Profil agronomi",
                                            value = u.profileVersion?.let { "v$it" },
                                            subtitle = "Lihat sumber bukti & ganti versi profil",
                                            glyph = PhosphorPaths.Leaf,
                                            glyphColor = p.tint,
                                            enabled = !state.busy,
                                            onClick = { inspectingUnitProfile = u },
                                        )
                                    }
                                    devs.forEach { d ->
                                        val placedHere = d.unitId == u.id
                                        Cell(
                                            "Perangkat ${d.id.take(8)}",
                                            subtitle = when {
                                                placedHere -> "Terpasang pada unit ini"
                                                d.unitId != null -> "Terpasang di unit lain"
                                                else -> "Belum terpasang"
                                            },
                                            glyph = PhosphorPaths.Package,
                                            glyphColor = p.secondary,
                                            chevron = false,
                                        )
                                        if (!placedHere && d.status == "active" && !state.demo) {
                                            Cell(
                                                if (d.unitId == null) "Verifikasi & pasang" else "Pindahkan ke sini",
                                                subtitle = "Bacaan berikutnya tercatat di ${u.name}",
                                                enabled = !state.busy,
                                                onClick = { placing = d to u },
                                            )
                                        }
                                        if (placedHere && d.status == "active" && !state.demo) {
                                            val expanded = setupDeviceId == d.id
                                            val check = remember(d.id) { mutableStateOf<LayoutCoordinates?>(null) }
                                            Cell(
                                                if (expanded) "Tutup pemeriksaan" else "Periksa pemasangan",
                                                Modifier.onGloballyPositioned { check.value = it },
                                                subtitle = if (expanded) null else "Cek bacaan di ${u.name}",
                                                glyph = PhosphorPaths.DropFill,
                                                enabled = !state.busy,
                                                onClick = {
                                                    setupDeviceId = if (expanded) null else d.id
                                                    link.refresh = false
                                                    link.anchor = check.value
                                                    if (!expanded) model.checkDeviceSetup(d)
                                                },
                                            )
                                            if (expanded) {
                                                val setup = state.deviceSetupReadings?.takeIf { it.device == d }
                                                val ready = setup?.readings.orEmpty().filter {
                                                    sensorStatus(it, now, stale = false, revoked = false) == SensorStatus.Ready
                                                }.mapTo(mutableSetOf()) { it.sensor }
                                                LaunchedEffect(d.id, ready, state.demo) {
                                                    val prefs = context.getSharedPreferences("first-link", 0)
                                                    firstLinkKey(d.id, state.demo, ready, prefs::contains)?.let {
                                                        prefs.edit().putBoolean(it, true).apply()
                                                        if (!link.refresh) link.anchor = check.value
                                                        link.play(d.id)
                                                    }
                                                }
                                                if (ready.containsAll(Sensor.entries)) link.row(d.id)
                                                Sensor.entries.forEach { sensor ->
                                                    val sample = setup?.readings?.firstOrNull { it.sensor == sensor }
                                                    val status = sensorStatus(sample, now, stale = false, revoked = false)
                                                    Cell(
                                                        sensor.label,
                                                        value = sample?.value?.takeIf { status == SensorStatus.Ready }?.let { reading(sensor, it) },
                                                        subtitle = when {
                                                            sample != null -> "${status.label} · Diukur ${time(sample.at)}"
                                                            state.busy -> "Memeriksa…"
                                                            setup == null -> "Belum diperiksa"
                                                            else -> "Belum ada bacaan setelah penempatan dalam 24 jam terakhir"
                                                        },
                                                        chevron = false,
                                                    )
                                                }
                                                val refresh = remember(d.id) { mutableStateOf<LayoutCoordinates?>(null) }
                                                Cell("Segarkan bacaan sensor", Modifier.onGloballyPositioned { refresh.value = it },
                                                    enabled = !state.busy, onClick = {
                                                        link.refresh = true
                                                        link.anchor = refresh.value
                                                        model.checkDeviceSetup(d)
                                                    })
                                            }
                                            Cell(
                                                "Lepas perangkat dari unit ini",
                                                subtitle = "Unit tetap aktif, perangkat bisa dipasang ulang kapan saja",
                                                destructive = true,
                                                enabled = !state.busy,
                                                onClick = { unplacing = d to u },
                                            )
                                        }
                                    }
                                    Cell("Riwayat aktivitas unit", glyph = PhosphorPaths.ClockCounterClockwise, glyphColor = p.secondary, enabled = !state.busy, onClick = { model.loadUnitLifecycleEvents(u.id) })
                                    val hasPlacement = devs.any { it.unitId == u.id }
                                    Cell(
                                        "Arsipkan unit",
                                        subtitle = if (hasPlacement) "Perangkat di unit ini ikut dilepas." else null,
                                        glyph = PhosphorPaths.Archive, glyphColor = p.warn, destructive = true,
                                        enabled = !state.busy, onClick = { archivingUnit = u },
                                    )
                                }
                                evs?.let { events ->
                                    Spacer(Modifier.height(8.dp))
                                    events.take(8).forEach { ev ->
                                        Text("• ${ev.action.replace('_', ' ')} (${time(ev.createdAt)})", style = T.footnote, color = p.secondary)
                                    }
                                }
                            }
                        }
                    }
                }
                if (state.archivedUnits.isNotEmpty()) {
                    item(key = "archived-title") { SectionTitle("Unit diarsipkan (${state.archivedUnits.size})") }
                    item(key = "archived-list") {
                        Group {
                            state.archivedUnits.forEach { u ->
                                Cell(
                                    u.name,
                                    subtitle = "${u.crop} · diarsipkan",
                                    trailing = { PlainButton("Pulihkan", { model.restoreUnit(u.id) }, enabled = !state.busy) },
                                    chevron = false,
                                )
                            }
                        }
                    }
                }
            }
            1 -> {
                item(key = "qr-scan") {
                    SectionTitle("Pindai QR atau cek nomor seri")
                    Footnote("Gunakan QR kemasan untuk klaim produk. Setelah diklaim, tempatkan perangkat di tab Unit.")
                    scanWarning?.let { Banner(it, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), error = true) }
                    Group {
                        FieldRow("Nomor seri", serialInput, { serialInput = it.take(120) }, "SA-...", keyboard = KeyboardType.Ascii, capitalize = true, ime = ImeAction.Search, onIme = { model.checkPublicProduct(serialInput) })
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TintedButton(
                            "Kamera QR",
                            { scanQr() },
                            Modifier.weight(1f),
                            enabled = !state.busy,
                            path = PhosphorPaths.Camera,
                        )
                        TintedButton("Foto QR", { photoLauncher.launch("image/*") }, Modifier.weight(1f), enabled = !state.busy, path = PhosphorPaths.Image)
                    }
                    PrimaryButton(
                        if (state.busy) "Memeriksa…" else "Periksa status registri",
                        { model.checkPublicProduct(serialInput) },
                        Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
                        enabled = serialInput.trim().isNotEmpty() && !state.busy,
                        busy = state.busy,
                    )
                }
                state.publicStatus?.let { st ->
                    item(key = "public-status") {
                        Spacer(Modifier.height(10.dp))
                        Panel {
                            Text("${st.serial} · ${if (st.variant == "single_pot") "Satu pot" else "Kebun"}", style = T.title3, color = p.ink)
                            val desc = when {
                                st.registryStatus == "revoked" -> "Dicabut oleh penerbit. Jangan diaktifkan."
                                st.registryStatus == "pending" -> "Terdaftar namun belum aktif di registri."
                                st.claimed -> "Sudah dimiliki sebuah akun. Gunakan kode transfer untuk oper kepemilikan."
                                else -> "Terdaftar dan siap diklaim dengan kode kemasan & tanda tangan perangkat."
                            }
                            Text(desc, style = T.body, color = p.secondary, modifier = Modifier.padding(top = 4.dp))
                            Text(if (st.issuerVerified) "Manifest penerbit terverifikasi di server." else "Manifest penerbit belum terverifikasi.", style = T.footnote, color = p.secondary, modifier = Modifier.padding(top = 6.dp))
                            if (!st.claimed && st.registryStatus == "active") {
                                PrimaryButton("Minta challenge aktivasi", { model.requestProductChallenge(st.serial) }, Modifier.padding(top = 12.dp).fillMaxWidth(), enabled = !state.busy)
                            }
                        }
                    }
                }
                state.activationChallenge?.let { ch ->
                    item(key = "claim-challenge") {
                        Spacer(Modifier.height(10.dp))
                        Panel {
                            Text("Bukti perangkat (${state.publicStatusSerial})", style = T.title3, color = p.ink)
                            Text("Challenge berlaku s/d ${time(ch.expiresAt)}:", style = T.footnote, color = p.secondary, modifier = Modifier.padding(top = 4.dp))
                            Text(ch.challenge, style = T.footnote.copy(fontFamily = FontFamily.Monospace), color = p.ink, modifier = Modifier.padding(vertical = 8.dp))
                            PlainButton("Salin challenge", { copySensitiveText(context, "Challenge Tane", ch.challenge) }, path = PhosphorPaths.Copy)
                            Group(Modifier.padding(horizontal = 0.dp, vertical = 6.dp)) {
                                FieldRow("Kode tersegel", sealedCode, { sealedCode = it.take(256) }, "Dari kemasan", secure = true, enabled = !state.busy)
                                FieldRow("Tanda tangan", signature, { signature = it.take(96) }, "Base64 Ed25519", ime = ImeAction.Done, enabled = !state.busy)
                            }
                            PrimaryButton(
                                "Verifikasi & klaim produk",
                                {
                                    model.claimScannedProduct(ch.nonceId, sealedCode, signature) {
                                        sealedCode = ""; signature = ""; tab = 0
                                    }
                                },
                                Modifier.padding(top = 8.dp).fillMaxWidth(),
                                enabled = sealedCode.isNotBlank() && signature.isNotBlank() && !state.busy,
                                busy = state.busy,
                            )
                            PlainButton("Tutup challenge", model::clearActivationChallenge)
                        }
                    }
                }
            }
            else -> {
                item(key = "transfer-out") {
                    SectionTitle("Transfer produk keluar")
                    if (state.products.isEmpty()) EmptyState("Belum ada produk", "Daftarkan produk sebelum memindahkannya.", "Buka QR") { tab = 1 }
                    else Group {
                        state.products.forEach { prod ->
                            Cell(
                                "${prod.label} · ${prod.serial}",
                                trailing = { PlainButton("Buat kode", { model.createProductTransfer(prod.id) }, enabled = !state.busy) },
                                chevron = false,
                            )
                        }
                    }
                    state.activeTransfer?.let { offer ->
                        Spacer(Modifier.height(10.dp))
                        Panel {
                            Text("Kode transfer aktif (hanya untuk penerima):", style = T.headline, color = p.ink)
                            Text(offer.code, style = T.title3.copy(fontFamily = FontFamily.Monospace), color = p.tint, modifier = Modifier.padding(vertical = 8.dp))
                            Text("Berlaku hingga ${time(offer.expiresAt)}", style = T.footnote, color = p.secondary)
                            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TintedButton("Salin kode", { copySensitiveText(context, "Kode transfer Tane", offer.code) }, Modifier.weight(1f), path = PhosphorPaths.Copy)
                                state.activeTransferProductId?.let { pid ->
                                    PlainButton("Batalkan", { model.cancelProductTransfer(pid) }, destructive = true)
                                }
                            }
                        }
                    }
                }
                item(key = "transfer-in") {
                    SectionTitle("Terima transfer produk")
                    Group {
                        FieldRow("Nomor seri", transferInSerial, { transferInSerial = it.take(120) }, "SA-...", keyboard = KeyboardType.Ascii, capitalize = true, enabled = !state.busy)
                        FieldRow("Kode 32 hex", transferInCode, { transferInCode = it.take(64) }, "Kode satu kali", secure = true, ime = ImeAction.Done, enabled = !state.busy)
                    }
                    PrimaryButton(
                        "Terima kepemilikan",
                        {
                            model.acceptProductTransfer(transferInSerial, transferInCode) {
                                transferInSerial = ""; transferInCode = ""
                            }
                        },
                        Modifier.padding(16.dp).fillMaxWidth(),
                        enabled = transferInSerial.isNotBlank() && transferInCode.isNotBlank() && !state.busy,
                        busy = state.busy,
                    )
                }
                item(key = "recovery") {
                    SectionTitle("Pemulihan kepemilikan")
                    val evidenceKinds = listOf(
                        "receipt" to "Nota",
                        "photo" to "Foto",
                        "serial_label" to "Label seri",
                        "activation_card" to "Kartu aktivasi",
                        "other" to "Lainnya",
                    )
                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(
                        Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        evidenceKinds.forEach { (kind, label) ->
                            Pill(label, recoveryEvidenceKind == kind) { recoveryEvidenceKind = kind }
                        }
                    }
                    val statementLen = recoveryStatement.trim().codePointCount(0, recoveryStatement.trim().length)
                    Group(footer = "Ajukan jika akses perangkat atau akun pemilik sebelumnya hilang dengan bukti pembelian. Penjelasan minimal 20 karakter ($statementLen/20).") {
                        FieldRow("Nomor seri", recoverySerial, { recoverySerial = it.take(120) }, "SA-...", keyboard = KeyboardType.Ascii, capitalize = true)
                        FieldRow("Referensi bukti", recoveryEvidenceRef, { recoveryEvidenceRef = it.take(240) }, "Nomor nota / keterangan bukti", ime = ImeAction.Next)
                        FieldRow("Penjelasan", recoveryStatement, { recoveryStatement = it.take(1000) }, "Jelaskan kronologi (min. 20 karakter)", singleLine = false, ime = ImeAction.Done)
                    }
                    PrimaryButton(
                        "Kirim permohonan pemulihan",
                        {
                            val ev = listOf(RecoveryEvidence(recoveryEvidenceKind, recoveryEvidenceRef.trim()))
                            model.submitOwnershipRecovery(recoverySerial, recoveryStatement, ev) {
                                recoverySerial = ""; recoveryStatement = ""; recoveryEvidenceRef = ""
                            }
                        },
                        Modifier.padding(16.dp).fillMaxWidth(),
                        enabled = recoverySerial.isNotBlank() && recoveryEvidenceRef.isNotBlank() && statementLen >= 20 && !state.busy,
                        busy = state.busy,
                    )
                    if (state.ownershipRecoveries.isNotEmpty()) {
                        Group {
                            state.ownershipRecoveries.forEach { rc ->
                                Cell(
                                    rc.serial,
                                    subtitle = "${rc.status} · ${time(rc.createdAt)}" + (rc.decisionReason?.let { "\n$it" } ?: ""),
                                    trailing = if (rc.status in listOf("open", "in_review")) ({
                                        PlainButton("Tarik", { model.withdrawOwnershipRecovery(rc.id) }, destructive = true, enabled = !state.busy)
                                    }) else null,
                                    chevron = false,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    renamingUnit?.let { target ->
        var nextLabel by rememberSaveable(target.id) { mutableStateOf(target.name) }
        AgroSheet("Ubah nama unit", { renamingUnit = null }) {
            Group {
                FieldRow("Nama unit", nextLabel, { nextLabel = it.take(120) }, target.name, ime = ImeAction.Done)
            }
            PrimaryButton(
                "Simpan nama",
                {
                    model.selectUnit(target)
                    model.renameUnit(nextLabel)
                    renamingUnit = null
                },
                Modifier.padding(16.dp).fillMaxWidth(),
                enabled = nextLabel.trim().isNotEmpty() && !state.busy,
            )
        }
    }

    // A confirmation that says where the next readings go, not a gate: the device may be off while it is moved.
    placing?.let { (device, target) ->
        val from = device.unitId?.let { id -> state.units.find { it.id == id }?.name ?: "unit lain" }
        AgroSheet(if (from == null) "Pasang di ${target.name}?" else "Pindahkan ke ${target.name}?", { placing = null }) {
            Footnote(if (from == null) "Bacaan berikutnya dari perangkat ${device.id.take(8)} tercatat di ${target.name}. Pastikan sensornya sudah ditancapkan di pot ini."
                else "Bacaan berikutnya tercatat di ${target.name}. Riwayat di $from tetap tersimpan. Pindahkan juga sensornya ke pot ini agar bacaannya sesuai.")
            PrimaryButton(
                if (from == null) "Pasang perangkat" else "Pindahkan perangkat",
                { model.placeDevice(device.id, target.id); placing = null },
                Modifier.padding(16.dp).fillMaxWidth(),
                enabled = !state.busy,
            )
        }
    }

    unplacing?.let { (device, target) ->
        AgroSheet("Lepas perangkat dari ${target.name}?", { unplacing = null }) {
            Footnote("Unit ${target.name} tetap aktif dan riwayatnya tersimpan. Perangkat ${device.id.take(8)} bisa dipasang ke unit mana saja nanti.")
            PrimaryButton(
                "Ya, lepas perangkat",
                { model.placeDevice(device.id, null); unplacing = null },
                Modifier.padding(16.dp).fillMaxWidth(),
                destructive = true,
                enabled = !state.busy,
            )
        }
    }

    archivingUnit?.let { target ->
        AgroSheet("Arsipkan ${target.name}?", { archivingUnit = null }) {
            Footnote("Data historis tetap tersimpan. Perangkat di unit ini dilepas, dan paket baru untuk unit ini ditolak sampai dipulihkan.")
            PrimaryButton(
                "Ya, arsipkan unit",
                { model.archiveUnit(target.id); archivingUnit = null },
                Modifier.padding(16.dp).fillMaxWidth(),
                destructive = true,
                enabled = !state.busy,
            )
        }
    }

    creatingForProduct?.let { prod ->
        CreateUnitSheet(prod, state, model) { creatingForProduct = null }
    }

    inspectingUnitProfile?.let { unit ->
        ProfileInspectAssignSheet(unit, state, model) { inspectingUnitProfile = null }
    }

    state.transferReauthProductId?.let { prodId ->
        val prod = state.products.find { it.id == prodId }
        TransferReauthSheet(
            productLabel = prod?.let { "${it.label} · ${it.serial}" } ?: "produk ini",
            state = state,
            google = google,
            onVerify = { pwd, code, captcha -> model.reverifyForTransfer(prodId, pwd, code, captcha) },
            onGoogle = { model.reverifyGoogleForTransfer(prodId, context) },
            onDismiss = model::dismissTransferReauth,
        )
    }
}

/** Creates a sensor unit under an owned product using published agronomy profiles (create_my_unit_once). */
@Composable
internal fun CreateUnitSheet(product: Product, state: AppState, model: AgroViewModel, onDismiss: () -> Unit) {
    val p = palette
    var label by rememberSaveable(product.id) { mutableStateOf("") }
    val haptics = rememberHaptics()
    var selectedProfileId by rememberSaveable(product.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(product.id, state.unitProfilesLoaded) {
        if (!state.demo && !state.unitProfilesLoaded) model.loadUnitProfiles()
    }
    LaunchedEffect(state.unitProfiles) {
        if (selectedProfileId == null) selectedProfileId = state.unitProfiles.firstOrNull()?.id
    }
    AgroSheet("Buat unit sensor", onDismiss) {
        Footnote("Produk: ${product.label} · ${product.serial}")
        Group {
            FieldRow("Nama pot", label, { label = it.take(120) }, "Mis. Cabai balkon", capitalize = true, ime = ImeAction.Done, enabled = !state.busy)
        }
        SectionTitle("Profil tanaman")
        when {
            state.unitProfiles.isEmpty() && state.busy -> Footnote("Memuat daftar profil terbit…")
            state.unitProfiles.isEmpty() -> EmptyState("Belum ada profil tanaman", "Periksa koneksi lalu coba lagi.",
                "Muat ulang profil", image = R.drawable.art_galat, onAction = model::loadUnitProfiles)
            else -> Group {
                state.unitProfiles.forEach { prof ->
                    val chosen = selectedProfileId == prof.id
                    Cell(
                        "${prof.species} · v${prof.version}",
                        subtitle = prof.evidence,
                        trailing = if (chosen) ({ Icon(icon(PhosphorPaths.CheckBold), "Dipilih", Modifier.size(18.dp), tint = p.tint) }) else null,
                        chevron = false,
                        enabled = !state.busy,
                        onClick = { if (!chosen) haptics.tick(); selectedProfileId = prof.id },
                    )
                }
            }
        }
        PrimaryButton(
            if (state.busy) "Membuat unit…" else "Buat unit sensor",
            {
                val profileId = selectedProfileId ?: return@PrimaryButton
                model.createSensorUnit(product.id, profileId, label) { onDismiss() }
            },
            Modifier.padding(16.dp).fillMaxWidth(),
            enabled = !state.busy && label.trim().isNotEmpty() && selectedProfileId != null,
            busy = state.busy,
        )
    }
}

/** Inspects a unit's published agronomy profile provenance/parameters and lets the owner switch profile versions. */
@Composable
internal fun ProfileInspectAssignSheet(unit: PlantUnit, state: AppState, model: AgroViewModel, onDismiss: () -> Unit) {
    val p = palette
    val haptics = rememberHaptics()
    var inspectedId by rememberSaveable(unit.id) { mutableStateOf(unit.profileVersionId) }
    LaunchedEffect(unit.id, state.unitProfilesLoaded) {
        if (!state.demo && !state.unitProfilesLoaded) model.loadUnitProfiles()
    }
    LaunchedEffect(inspectedId) {
        val targetId = inspectedId ?: return@LaunchedEffect
        if (!state.demo && state.profileDetails?.id != targetId) model.loadProfileDetails(targetId)
    }
    DisposableEffect(Unit) { onDispose { model.clearProfileDetails() } }

    val details = state.profileDetails?.takeIf { it.id == inspectedId }
    AgroSheet("Profil agronomi · ${unit.name}", onDismiss) {
        if (details != null) {
            Panel(Modifier.padding(bottom = 8.dp)) {
                Text("${details.species} · v${details.version}", style = T.title3, color = p.ink)
                Text("${details.evidenceLevel} · ${if (details.validated) "Tervalidasi" else "Referensi umum"}", style = T.subhead, color = p.tint)
                Text(details.contextScope, style = T.subhead, color = p.secondary, modifier = Modifier.padding(top = 6.dp))
                val thresholds = listOfNotNull(
                    if (details.moistureLow != null && details.moistureHigh != null) "Lembap ${details.moistureLow.toInt()}–${details.moistureHigh.toInt()}%" else null,
                    details.hotC?.let { "Batas panas ${String.format(java.util.Locale.forLanguageTag("id-ID"), "%.0f", it)} °C" },
                    if (details.phLow != null && details.phHigh != null) "pH ${String.format(java.util.Locale.forLanguageTag("id-ID"), "%.1f", details.phLow)}–${String.format(java.util.Locale.forLanguageTag("id-ID"), "%.1f", details.phHigh)}" else null,
                ).joinToString(" · ")
                if (thresholds.isNotEmpty()) {
                    Text(thresholds, style = T.footnote, color = p.ink, modifier = Modifier.padding(top = 6.dp))
                }
                Text("Sumber: ${details.sourceMethodLicense}", style = T.footnote, color = p.secondary, modifier = Modifier.padding(top = 6.dp))
                Text("Bukti: ${details.evidenceRef}", style = T.footnote, color = p.secondary, modifier = Modifier.padding(top = 2.dp))
                details.reviewReason?.let { Text("Catatan kurator: $it", style = T.footnote, color = p.secondary, modifier = Modifier.padding(top = 2.dp)) }
                Text("Terbit ${time(details.publishedAt)} (${details.provenanceStatus})", style = T.footnote, color = p.tertiary, modifier = Modifier.padding(top = 4.dp))
            }
            if (inspectedId != null && inspectedId != unit.profileVersionId) {
                PrimaryButton(
                    if (state.busy) "Menerapkan…" else "Terapkan profil ini ke ${unit.name}",
                    { model.assignUnitProfile(unit.id, inspectedId!!) { onDismiss() } },
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth(),
                    enabled = !state.busy,
                    busy = state.busy,
                )
            }
        } else if (state.busy) {
            Footnote("Memuat rincian profil…")
        }
        SectionTitle("Profil terbit yang tersedia")
        if (state.unitProfiles.isEmpty()) {
            if (!state.busy) EmptyState("Belum ada profil tanaman", "Periksa koneksi lalu coba lagi.",
                "Muat daftar profil", image = R.drawable.art_galat, onAction = model::loadUnitProfiles)
        } else {
            Group {
                state.unitProfiles.forEach { prof ->
                    val current = prof.id == unit.profileVersionId
                    val viewing = prof.id == inspectedId
                    Cell(
                        "${prof.species} · v${prof.version}",
                        subtitle = if (current) "${prof.evidence} · Sedang dipakai" else prof.evidence,
                        trailing = if (viewing) ({ Icon(icon(PhosphorPaths.CheckBold), "Sedang dilihat", Modifier.size(18.dp), tint = p.tint) }) else null,
                        chevron = false,
                        enabled = !state.busy,
                        onClick = { if (!viewing) haptics.tick(); inspectedId = prof.id },
                    )
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

/** Step-up re-authentication sheet when create_transfer_offer requires recently_verified() (<= 10 min or fresh TOTP). */
@Composable
private fun TransferReauthSheet(
    productLabel: String,
    state: AppState,
    google: Boolean,
    onVerify: (password: String?, code: String?, captcha: String?) -> Unit,
    onGoogle: () -> Unit,
    onDismiss: () -> Unit,
) {
    val mfa = state.security?.mfaEnabled == true
    var password by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    AgroSheet("Verifikasi ulang untuk transfer", onDismiss) {
        Footnote("Untuk membuat kode transfer $productLabel, pastikan ini Anda terlebih dahulu. Verifikasi berlaku 10 menit.")
        Group {
            if (mfa) {
                FieldRow("Kode autentikator", code, { code = it.filter(Char::isDigit).take(6) }, "6 angka",
                    keyboard = KeyboardType.NumberPassword, ime = ImeAction.Done, enabled = !state.busy)
            } else {
                FieldRow("Kata sandi", password, { password = it.take(256) }, "Kata sandi akun",
                    secure = true, ime = ImeAction.Done, enabled = !state.busy)
            }
        }
        ReverifyButton("Verifikasi & buat kode", mfa, state.busy, password, code) { captcha ->
            onVerify(password.takeUnless { mfa }, code.takeIf { mfa }, captcha)
            password = ""; code = ""
        }
        if (!mfa && google) {
            BrandButton(
                "Masuk ulang dengan Google",
                R.drawable.ic_google_g,
                onGoogle,
                Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp).fillMaxWidth(),
                enabled = !state.busy,
            )
        }
    }
}
