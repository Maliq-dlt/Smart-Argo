package id.smartagro.app

import android.Manifest
import android.app.Activity
import android.view.WindowManager
import kotlinx.coroutines.CancellationException
import android.content.Context
import android.content.pm.PackageManager
import android.net.*
import android.net.wifi.WifiNetworkSpecifier
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

internal fun wifiFormError(ssid: String, pass: String): String? = when {
    ssid.toByteArray(Charsets.UTF_8).size !in 1..32 -> "Nama Wi-Fi harus 1-32 byte UTF-8."
    pass.isNotEmpty() && pass.toByteArray(Charsets.UTF_8).size !in 8..63 -> "Sandi Wi-Fi harus kosong atau 8-63 byte UTF-8."
    else -> null
}

// Only this socket uses the setup network; cloud/auth traffic keeps the default validated network.
internal suspend fun setupPost(network: Network, path: String, values: Map<String, String>): JSONObject? = withContext(Dispatchers.IO) {
    require(path in setOf("/save", "/api/calibration"))
    val body = values.entries.joinToString("&") { (key, value) -> "${URLEncoder.encode(key, "UTF-8")}=${URLEncoder.encode(value, "UTF-8")}" }
    val connection = network.openConnection(URL("http://192.168.4.1$path")) as HttpURLConnection
    try {
        connection.requestMethod = "POST"
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 8_000
        connection.readTimeout = 8_000
        connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
        if (path == "/api/calibration") connection.setRequestProperty("X-Smart-Agro-Setup", "1")
        connection.doOutput = true
        connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        val status = connection.responseCode
        val stream = if (status in 200..299) connection.inputStream else connection.errorStream
        val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (status != 200) {
            val code = runCatching { JSONObject(response).optString("code") }.getOrNull()
            val reason = when (code) {
                "adc_out_of_range" -> "Tegangan sensor di luar rentang (100–2999 mV). Periksa sambungan probe."
                "invalid_span" -> "Selisih dua titik kalibrasi terlalu kecil atau terbalik. Ulangi dari titik pertama."
                else -> "Alat menolak permintaan ($status). Periksa sensor dan ulangi."
            }
            error(reason)
        }
        if (path == "/save") {
            check(response.contains("Tersimpan")) { "Wi-Fi belum dikonfirmasi tersimpan." }
            null
        } else JSONObject(response).also { check(it.optBoolean("ok")) { "Kalibrasi ditolak perangkat." } }
    } finally { connection.disconnect() }
}

internal data class CalibrationReading(
    val moistureSaved: Boolean,
    val moistureMv: Int?,
    val phMv: Int?,
    val moistureAt: String?,
    val phAt: String?,
)

internal fun parseCalibrationReading(json: JSONObject): CalibrationReading? {
    if (!json.optBoolean("ok")) return null
    fun mv(key: String): Int? = (json.opt(key) as? Number)?.toInt()?.takeIf { it in 0..5000 }
    fun stamp(key: String): String? = if (json.has(key) && !json.isNull(key)) json.optString(key).takeIf { it.isNotBlank() } else null
    return CalibrationReading(
        moistureSaved = json.optBoolean("moisture_saved"),
        moistureMv = mv("moisture_mv"),
        phMv = mv("ph_mv"),
        moistureAt = stamp("moisture_at"),
        phAt = stamp("ph_at"),
    )
}

internal fun calibrationWindow(samples: List<Int>, latest: Int?): List<Int> =
    if (latest == null) emptyList() else (samples + latest).takeLast(4)

/** True when at least three consecutive 1-second ADC samples settle within [maxSpreadMv] mV. */
internal fun isVoltageStable(samples: List<Int>, maxSpreadMv: Int = 15): Boolean =
    samples.size >= 3 && (samples.max() - samples.min()) <= maxSpreadMv

/** Reads live ADC millivolts and saved calibration state from GET /api/calibration. */
internal suspend fun setupReadCalibration(network: Network): CalibrationReading? = withContext(Dispatchers.IO) {
    val connection = network.openConnection(URL("http://192.168.4.1/api/calibration")) as HttpURLConnection
    try {
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 4_000
        connection.readTimeout = 4_000
        if (connection.responseCode != 200) return@withContext null
        parseCalibrationReading(JSONObject(connection.inputStream.bufferedReader().use { it.readText() }))
    } catch (_: Exception) { null } finally { connection.disconnect() }
}

/** Whether the probe already holds a dry/wet pair (GET /api/calibration). Unknown counts as not calibrated. */
internal suspend fun setupHasMoistureCalibration(network: Network): Boolean =
    setupReadCalibration(network)?.moistureSaved == true

@Composable internal fun DeviceSetupSheet(onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val manager = remember { context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager }
    var callback by remember { mutableStateOf<ConnectivityManager.NetworkCallback?>(null) }
    var network by remember { mutableStateOf<Network?>(null) }
    var ap by remember { mutableStateOf("SmartAgro-") }
    var labelPassword by remember { mutableStateOf("") }
    var ssid by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var step by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    // A new calibration changes the moisture scale, so the server restarts the pot's own pattern (7 days) from it.
    // Changing Wi-Fi on a calibrated probe must not force that.
    var calibrated by remember { mutableStateOf(false) }
    var liveCal by remember { mutableStateOf<CalibrationReading?>(null) }
    var moistureWindow by remember { mutableStateOf<List<Int>>(emptyList()) }
    var phWindow by remember { mutableStateOf<List<Int>>(emptyList()) }
    var phOpen by remember { mutableStateOf(false) }
    var ph4Done by remember { mutableStateOf(false) }
    var phSaved by remember { mutableStateOf(false) }
    LaunchedEffect(network) {
        val snap = network?.let { setupReadCalibration(it) }
        calibrated = snap?.moistureSaved == true
        phSaved = snap?.phAt != null
        moistureWindow = emptyList()
        phWindow = emptyList()
        ph4Done = false
    }
    LaunchedEffect(network, step, phOpen) {
        val pinned = network ?: return@LaunchedEffect
        val pollMoisture = step == 1 || step == 2
        val pollPh = step == 3 && phOpen
        if (!pollMoisture && !pollPh) return@LaunchedEffect
        liveCal = null
        moistureWindow = emptyList()
        phWindow = emptyList()
        while (true) {
            val reading = setupReadCalibration(pinned)
            liveCal = reading
            moistureWindow = calibrationWindow(moistureWindow, reading?.moistureMv)
            phWindow = calibrationWindow(phWindow, reading?.phMv)
            delay(1_000)
        }
    }
    val browser = rememberSafeUriHandler()
    fun release() {
        callback?.let { runCatching { manager.unregisterNetworkCallback(it) } }
        callback = null
        network = null
    }
    DisposableEffect(Unit) {
        val window = (context as? Activity)?.window
        val wasSecure = window?.attributes?.flags?.and(WindowManager.LayoutParams.FLAG_SECURE) != 0
        window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { if (!wasSecure) window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
    DisposableEffect(Unit) { onDispose { callback?.let { runCatching { manager.unregisterNetworkCallback(it) } } } }
    fun connect() {
        if (Build.VERSION.SDK_INT < 29) return
        if (!ap.startsWith("SmartAgro-") || ap.toByteArray().size !in 11..32 || labelPassword.length !in 8..63 || labelPassword.any { it.code !in 32..126 }) {
            message = "Isi nama jaringan SmartAgro lengkap dan sandi 8-63 karakter dari label."
            return
        }
        release()
        busy = true
        message = "Setujui sambungan ke alat di dialog Android."
        val listener = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(value: Network) { if (callback !== this) return; network = value; busy = false; step = 1; labelPassword = ""; message = null }
            override fun onUnavailable() { if (callback !== this) return; busy = false; message = "Alat tidak ditemukan atau sambungan dibatalkan. Siapkan alat lagi, lalu coba sekali lagi." }
            override fun onLost(value: Network) { if (callback !== this) return; if (network == value) { network = null; busy = false; if (step != 4) { step = 0; message = "Sambungan ke alat terputus. Sambungkan lagi dan ulangi pengukuran." } } }
        }
        callback = listener
        try {
            val specifier = WifiNetworkSpecifier.Builder().setSsid(ap).setWpa2Passphrase(labelPassword).build()
            manager.requestNetwork(NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).setNetworkSpecifier(specifier).build(),
                listener, Handler(Looper.getMainLooper()), 45_000)
        } catch (_: Exception) { release(); busy = false; message = "HP tidak bisa mencari alat. Nyalakan Wi-Fi dan izinkan Perangkat sekitar atau lokasi." }
    }
    val permission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.NEARBY_WIFI_DEVICES else Manifest.permission.ACCESS_FINE_LOCATION
    val requestPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted[permission] == true) connect() else message = "Tanpa izin itu HP tidak bisa tersambung ke alat. Halaman alat di browser tetap bisa dipakai."
    }
    fun submit(path: String, values: Map<String, String>, next: Int) {
        val pinned = network ?: return
        busy = true
        message = null
        scope.launch {
            try {
                val result = setupPost(pinned, path, values)
                if (network != pinned) return@launch
                if (next == 3) check(result?.optBoolean("saved") == true) { "Ukuran kering dan basah belum tersimpan. Ulangi ukur basah." }
                step = next
                if (next == 4) { pass = ""; release() }
            } catch (_: java.io.IOException) { message = "Alat tidak menjawab. Bila Wi-Fi rumah sudah terkirim, tunggu bacaan pertama sebelum mengulang." }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (error: IllegalStateException) { message = error.message }
            catch (_: Exception) { message = "Jawaban alat tidak terbaca. Ulangi langkah ini." }
            finally { busy = false }
        }
    }
    fun submitPh(point: String) {
        val pinned = network ?: return
        busy = true
        message = null
        scope.launch {
            try {
                val result = setupPost(pinned, "/api/calibration", mapOf("point" to point))
                if (network != pinned) return@launch
                if (point == "ph4") {
                    ph4Done = true
                    message = "Titik buffer pH 4,01 tercatat. Bilas elektroda, lalu celupkan ke buffer pH 6,86."
                } else {
                    check(result?.optBoolean("saved") == true) { "Kalibrasi pH belum tersimpan. Ukur buffer pH 4,01 terlebih dahulu." }
                    phSaved = true
                    ph4Done = false
                    message = "Kalibrasi pH (4,01 & 6,86) tersimpan di alat."
                }
            } catch (_: java.io.IOException) { message = "Alat tidak menjawab. Pastikan HP masih tersambung ke jaringan alat." }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (error: IllegalStateException) { message = error.message }
            catch (_: Exception) { message = "Jawaban alat tidak terbaca. Ulangi langkah ini." }
            finally { busy = false }
        }
    }
    AgroSheet("Siapkan alat", onClose) {
        if (Build.VERSION.SDK_INT < 29) {
            Footnote("Android 8-9: buka pengaturan Wi-Fi, sambung ke jaringan SmartAgro di label alat, lalu buka halaman alat. Ukur tanah kering dan basah dahulu, baru simpan Wi-Fi rumah.")
            PrimaryButton("Buka halaman alat", { browser.openUri("http://192.168.4.1/") }, Modifier.padding(16.dp).fillMaxWidth())
        } else {
            // One step at a time: a short bar per step over one title; the step's few words and its one action below.
            val p = palette
            Row(Modifier.padding(horizontal = 20.dp, vertical = 6.dp).fillMaxWidth()
                .semantics(mergeDescendants = true) { contentDescription = "Langkah ${step.coerceAtMost(3) + 1} dari 4" },
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(4) { i ->
                    val fill by animateColorAsState(if (i <= step) p.tint else p.fill, tween(300), label = "langkah")
                    Box(Modifier.weight(1f).height(4.dp).clip(CircleShape).background(fill))
                }
            }
            AnimatedContent(step, transitionSpec = { fadeIn(tween(240, 80)) togetherWith fadeOut(tween(140)) }, label = "langkah setup") { now ->
                Column {
                    Text(listOf("Sambungkan alat", "Ukur tanah kering", "Ukur tanah basah", "Wi-Fi rumah", "Alat siap")[now],
                        Modifier.padding(horizontal = 20.dp, vertical = 8.dp).semantics { heading() }, style = T.title2, color = p.ink)
                    when (now) {
                        0 -> {
                            Footnote("Tekan EN, lalu tahan BOOT 2 detik. " + if (Build.VERSION.SDK_INT >= 33)
                                "Android akan meminta izin Perangkat sekitar agar HP tersambung langsung ke alat."
                                else "Android akan meminta izin lokasi untuk menemukan alat. Lokasi HP tidak dipakai.")
                            Group {
                                FieldRow("Nama jaringan", ap, { ap = it }, "SmartAgro-...")
                                FieldRow("Sandi di label", labelPassword, { labelPassword = it }, secure = true)
                            }
                            PrimaryButton(if (busy) "Menyambungkan…" else "Sambungkan", {
                                if (ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED) connect() else requestPermission.launch(if (Build.VERSION.SDK_INT >= 33) arrayOf(permission) else arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, permission))
                            }, Modifier.padding(16.dp).fillMaxWidth(), enabled = !busy, indicator = false)
                        }
                        1, 2 -> {
                            Footnote(if (now == 1) "Tancapkan sensor ke tanah kering, lalu tunggu sampai angkanya tenang."
                                else "Pindahkan sensor ke tanah basah sesuai panduan alat, lalu tunggu sampai tenang. Jangan rendam bagian elektroniknya.")
                            val mv = liveCal?.moistureMv
                            val outOfRange = mv != null && (mv < 100 || mv >= 3000)
                            val stable = isVoltageStable(moistureWindow)
                            Panel(Modifier.padding(bottom = 8.dp)) {
                                Text("Bacaan sensor langsung", style = T.subhead, color = p.secondary)
                                Text(mv?.let { "$it mV" } ?: "Membaca sensor…", style = T.title2, color = if (outOfRange) p.warn else p.ink)
                                Text(
                                    when {
                                        outOfRange -> "Di luar rentang (100–2999 mV). Periksa kabel sensor kelembapan."
                                        stable -> "Angka sudah stabil — siap diukur."
                                        mv != null -> "Menunggu angka tenang…"
                                        else -> "Meminta tegangan dari alat…"
                                    },
                                    style = T.footnote,
                                    color = when {
                                        outOfRange -> p.warn
                                        stable -> p.tint
                                        else -> p.secondary
                                    },
                                )
                            }
                            PrimaryButton(if (busy) "Mengukur…" else if (now == 1) "Ukur kering" else "Ukur basah", {
                                submit("/api/calibration", mapOf("point" to if (now == 1) "dry" else "wet"), now + 1)
                            }, Modifier.padding(16.dp).fillMaxWidth(), enabled = !busy && network != null && !outOfRange, indicator = false)
                            if (now == 1 && calibrated) {
                                Footnote("Alat ini sudah pernah diukur. Mengukur ulang membuat Tane mempelajari pola pot dari awal (7 hari).")
                                PlainButton("Pakai ukuran tersimpan", { step = 3 }, enabled = !busy && network != null)
                            }
                        }
                        3 -> {
                            Footnote("Wi-Fi rumah 2,4 GHz. Alat menyala ulang setelah menyimpan. Bila memakai sensor pH, kalibrasi dulu sebelum menyimpan Wi-Fi.")
                            Group {
                                Cell(
                                    "Kalibrasi sensor pH (opsional)",
                                    value = if (phSaved) "Tersimpan" else if (phOpen) "Tutup" else "Atur",
                                    subtitle = "Buffer 4,01 lalu 6,86 langsung dari aplikasi",
                                    glyph = PhosphorPaths.Flask,
                                    glyphColor = p.tint,
                                    enabled = !busy && network != null,
                                    onClick = { phOpen = !phOpen },
                                )
                            }
                            if (phOpen) {
                                val phMv = liveCal?.phMv
                                val phOutOfRange = phMv != null && (phMv < 100 || phMv >= 3000)
                                val phStable = isVoltageStable(phWindow)
                                Panel(Modifier.padding(top = 8.dp)) {
                                    Text("Tegangan pH langsung", style = T.subhead, color = p.secondary)
                                    Text(phMv?.let { "$it mV" } ?: "Membaca sensor pH…", style = T.title3, color = if (phOutOfRange) p.warn else p.ink)
                                    Text(
                                        when {
                                            phOutOfRange -> "Di luar rentang (100–2999 mV). Periksa sambungan modul pH."
                                            phStable -> "Angka pH stabil — siap disimpan."
                                            phMv != null -> "Tunggu angka pH tenang di larutan buffer…"
                                            else -> "Meminta tegangan pH dari alat…"
                                        },
                                        style = T.footnote,
                                        color = if (phOutOfRange) p.warn else if (phStable) p.tint else p.secondary,
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        TintedButton(
                                            if (ph4Done) "pH 4,01 ✓" else "Ukur pH 4,01",
                                            { submitPh("ph4") },
                                            Modifier.weight(1f),
                                            enabled = !busy && network != null && !phOutOfRange,
                                        )
                                        TintedButton(
                                            "Ukur pH 6,86",
                                            { submitPh("ph686") },
                                            Modifier.weight(1f),
                                            enabled = !busy && network != null && ph4Done && !phOutOfRange,
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Group {
                                FieldRow("Nama Wi-Fi", ssid, { ssid = it })
                                FieldRow("Sandi Wi-Fi", pass, { pass = it }, secure = true)
                            }
                            PrimaryButton(if (busy) "Menyimpan…" else "Simpan dan nyalakan ulang", {
                                val error = wifiFormError(ssid, pass)
                                if (error != null) message = error else submit("/save", mapOf("ssid" to ssid, "pass" to pass), 4)
                            }, Modifier.padding(16.dp).fillMaxWidth(), enabled = !busy && network != null, indicator = false)
                        }
                        else -> {
                            Footnote("Alat menyimpan Wi-Fi dan menyala ulang. Sambungkan HP kembali ke internet. Bacaan pertama menandakan alat sudah tersambung.")
                            PrimaryButton("Selesai", onClose, Modifier.padding(16.dp).fillMaxWidth())
                        }
                    }
                }
            }
        }
        message?.let { Footnote(it) }
    }
}
