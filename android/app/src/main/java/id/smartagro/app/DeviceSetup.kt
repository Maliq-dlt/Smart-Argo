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
        check(connection.responseCode == 200) { "Alat menolak permintaan (${connection.responseCode}). Periksa sensor dan ulangi." }
        val response = connection.inputStream.bufferedReader().use { it.readText() }
        if (path == "/save") {
            check(response.contains("Tersimpan")) { "Wi-Fi belum dikonfirmasi tersimpan." }
            null
        } else JSONObject(response).also { check(it.optBoolean("ok")) { "Kalibrasi ditolak perangkat." } }
    } finally { connection.disconnect() }
}

/** Whether the probe already holds a dry/wet pair (GET /api/calibration). Unknown counts as not calibrated. */
internal suspend fun setupHasMoistureCalibration(network: Network): Boolean = withContext(Dispatchers.IO) {
    val connection = network.openConnection(URL("http://192.168.4.1/api/calibration")) as HttpURLConnection
    try {
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 8_000
        connection.readTimeout = 8_000
        connection.responseCode == 200 && JSONObject(connection.inputStream.bufferedReader().use { it.readText() }).optBoolean("moisture_saved")
    } catch (_: Exception) { false } finally { connection.disconnect() }
}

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
    LaunchedEffect(network) { calibrated = network?.let { setupHasMoistureCalibration(it) } ?: false }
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
                            PrimaryButton(if (busy) "Mengukur…" else if (now == 1) "Ukur kering" else "Ukur basah", {
                                submit("/api/calibration", mapOf("point" to if (now == 1) "dry" else "wet"), now + 1)
                            }, Modifier.padding(16.dp).fillMaxWidth(), enabled = !busy && network != null, indicator = false)
                            if (now == 1 && calibrated) {
                                Footnote("Alat ini sudah pernah diukur. Mengukur ulang membuat Tane mempelajari pola pot dari awal (7 hari).")
                                PlainButton("Pakai ukuran tersimpan", { step = 3 }, enabled = !busy && network != null)
                            }
                        }
                        3 -> {
                            Footnote("Wi-Fi rumah 2,4 GHz. Alat menyala ulang setelah menyimpan. pH diatur terpisah di halaman alat, sesuai panduan sensornya.")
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
