package dev.droidventoy

import android.app.PendingIntent
import android.content.*
import android.hardware.usb.UsbManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

private const val ACTION_USB_PERM = "dev.droidventoy.USB_PERMISSION"
private const val GITHUB_API_LATEST = "https://api.github.com/repos/zuperdinzzz/DroidVentoy/releases/latest"
private const val GITHUB_REPO_URL = "https://github.com/zuperdinzzz/DroidVentoy"
private const val CREATOR_BIO_URL = "https://zuperdinzzz-blue.vercel.app"

data class AppReleaseInfo(
    val tag: String,
    val notes: String,
    val apkUrl: String
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val colors = darkColorScheme(
                primary = Color(0xFF00E5A3),
                onPrimary = Color(0xFF04221B),
                background = Color(0xFF0B1220),
                surface = Color(0xFF131D31),
                surfaceVariant = Color(0xFF1C2942)
            )
            MaterialTheme(colorScheme = colors) {
                DroidVentoyApp()
            }
        }
    }
}

private fun isNewerVersion(remoteTag: String, currentVer: String): Boolean {
    val r = remoteTag.removePrefix("v").split(".").map { it.toIntOrNull() ?: 0 }
    val c = currentVer.removePrefix("v").split(".").map { it.toIntOrNull() ?: 0 }
    val len = maxOf(r.size, c.size)
    for (i in 0 until len) {
        val rv = r.getOrElse(i) { 0 }
        val cv = c.getOrElse(i) { 0 }
        if (rv != cv) return rv > cv
    }
    return false
}

private fun fetchLatestRelease(): AppReleaseInfo? = runCatching {
    val conn = (URL(GITHUB_API_LATEST).openConnection() as HttpURLConnection).apply {
        connectTimeout = 8000
        readTimeout = 8000
        setRequestProperty("Accept", "application/vnd.github+json")
        setRequestProperty("User-Agent", "DroidVentoy-Android")
    }
    if (conn.responseCode != 200) return null
    val body = conn.inputStream.bufferedReader().readText()
    val json = JSONObject(body)
    val tag = json.optString("tag_name", "")
    val notes = json.optString("body", "Pembaruan tersedia di GitHub Releases.")
    val assets = json.optJSONArray("assets") ?: return null
    var signedReleaseUrl = ""
    var debugApkUrl = ""
    for (i in 0 until assets.length()) {
        val a = assets.getJSONObject(i)
        val name = a.optString("name", "")
        val url = a.optString("browser_download_url", "")
        if (name.endsWith(".apk")) {
            if (name.contains("release", ignoreCase = true) && !name.contains("unsigned", ignoreCase = true)) {
                signedReleaseUrl = url
            } else if (name.contains("debug", ignoreCase = true)) {
                debugApkUrl = url
            }
        }
    }
    val apkUrl = signedReleaseUrl.ifBlank { debugApkUrl }
    if (tag.isBlank() || apkUrl.isBlank()) null else AppReleaseInfo(tag, notes, apkUrl)
}.getOrNull()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DroidVentoyApp() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val usbMgr = remember { ctx.getSystemService(Context.USB_SERVICE) as UsbManager }

    val appVersion = remember {
        runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "1.1.0" }
            .getOrDefault("1.1.0")
    }
    val payloadVentoyVer = remember {
        runCatching { ctx.assets.open("ventoy/version").bufferedReader().readText().trim() }.getOrDefault("1.1.19")
    }

    var tab by remember { mutableStateOf(0) }
    var usbSummary by remember { mutableStateOf<UsbDeviceSummary?>(null) }
    var usbScheme by remember { mutableStateOf("-") }
    var usbVentoyStatus by remember { mutableStateOf("Tidak") }
    var part2Lba by remember { mutableStateOf(0L) }
    var statusBanner by remember { mutableStateOf("Colokkan Flashdisk via USB OTG") }
    var busyProgress by remember { mutableStateOf<Float?>(null) }

    var useGpt by remember { mutableStateOf(true) }
    var secureBoot by remember { mutableStateOf(true) }
    var align4k by remember { mutableStateOf(true) }
    var reservedMb by remember { mutableStateOf("0") }
    var volumeLabel by remember { mutableStateOf("Ventoy") }
    var showAdvancedDialog by remember { mutableStateOf(false) }
    var confirmInstallDialog by remember { mutableStateOf(false) }
    var confirmClearDialog by remember { mutableStateOf(false) }

    var usbFiles by remember { mutableStateOf<List<Pair<String, Long>>>(emptyList()) }
    var win11Bypass by remember { mutableStateOf(true) }
    var treeView by remember { mutableStateOf(false) }
    var menuTimeout by remember { mutableStateOf("10") }
    var sha256Result by remember { mutableStateOf("") }

    var showAboutDialog by remember { mutableStateOf(false) }
    var availableUpdate by remember { mutableStateOf<AppReleaseInfo?>(null) }
    var updateCheckMsg by remember { mutableStateOf("") }

    fun openUrl(url: String) {
        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }

    fun checkUpdates(manual: Boolean = false) {
        scope.launch(Dispatchers.IO) {
            if (manual) withContext(Dispatchers.Main) { updateCheckMsg = "Memeriksa pembaruan..." }
            val latest = fetchLatestRelease()
            withContext(Dispatchers.Main) {
                if (latest != null && isNewerVersion(latest.tag, appVersion)) {
                    availableUpdate = latest
                    updateCheckMsg = "Versi baru ${latest.tag} tersedia!"
                } else {
                    availableUpdate = null
                    if (manual) updateCheckMsg = "Aplikasi sudah versi terbaru (v$appVersion)"
                }
            }
        }
    }

    fun downloadAndInstallUpdate(info: AppReleaseInfo) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !ctx.packageManager.canRequestPackageInstalls()) {
            val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
            ctx.startActivity(intent)
            statusBanner = "Izinkan instalasi dari sumber ini, lalu klik Update lagi"
            return
        }
        scope.launch(Dispatchers.IO) {
            withContext(Dispatchers.Main) {
                busyProgress = 0f
                statusBanner = "Mengunduh ${info.tag}..."
            }
            val outFile = File(ctx.cacheDir, "DroidVentoy-update.apk")
            val ok = runCatching {
                val conn = (URL(info.apkUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = 15000
                    readTimeout = 30000
                }
                val total = conn.contentLengthLong.coerceAtLeast(1L)
                conn.inputStream.use { ins ->
                    outFile.outputStream().use { outs ->
                        val buf = ByteArray(16384)
                        var readTotal = 0L
                        while (true) {
                            val n = ins.read(buf)
                            if (n <= 0) break
                            outs.write(buf, 0, n)
                            readTotal += n
                            busyProgress = (readTotal.toFloat() / total).coerceIn(0f, 1f)
                        }
                    }
                }
                true
            }.getOrDefault(false)

            withContext(Dispatchers.Main) {
                busyProgress = null
                if (ok && outFile.exists()) {
                    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", outFile)
                    val installIntent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, "application/vnd.android.package-archive")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    ctx.startActivity(installIntent)
                    statusBanner = "Membuka installer ${info.tag}..."
                } else {
                    statusBanner = "Gagal mengunduh update"
                }
            }
        }
    }

    fun refreshUsb() {
        val dev = usbMgr.deviceList.values.firstOrNull { d ->
            (0 until d.interfaceCount).any { d.getInterface(it).interfaceClass == 8 }
        }
        if (dev == null) {
            usbSummary = null
            usbScheme = "-"
            usbVentoyStatus = "Tidak"
            part2Lba = 0L
            usbFiles = emptyList()
            statusBanner = "Colokkan Flashdisk via USB OTG"
            return
        }
        if (!usbMgr.hasPermission(dev)) {
            val pi = PendingIntent.getBroadcast(ctx, 0, Intent(ACTION_USB_PERM), PendingIntent.FLAG_IMMUTABLE)
            usbMgr.requestPermission(dev, pi)
            statusBanner = "Meminta izin USB OTG..."
            return
        }
        scope.launch(Dispatchers.IO) {
            val summary = UsbBlockDevice.open(usbMgr, dev)
            if (summary != null) {
                val inspect = VentoyNative.nativeInspectDevice(summary.blockDevice).split("|")
                val filesRaw = VentoyNative.nativeListVentoyFiles(summary.blockDevice)
                val parsedFiles = if (filesRaw.startsWith("ERR:") || filesRaw.isBlank()) emptyList()
                else filesRaw.lines().mapNotNull {
                    val p = it.split("\t")
                    if (p.size == 2) p[0] to (p[1].toLongOrNull() ?: 0L) else null
                }
                withContext(Dispatchers.Main) {
                    usbSummary = summary
                    usbScheme = inspect.getOrElse(0) { "-" }
                    usbVentoyStatus = inspect.getOrElse(1) { "Tidak" }
                    part2Lba = inspect.getOrElse(2) { "0" }.toLongOrNull() ?: 0L
                    usbFiles = parsedFiles
                    statusBanner = "Siap: ${summary.vendorProduct}"
                }
            }
        }
    }

    LaunchedEffect(Unit) { checkUpdates(manual = false) }

    DisposableEffect(Unit) {
        val rx = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) = refreshUsb()
        }
        val filter = IntentFilter().apply {
            addAction(ACTION_USB_PERM)
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ctx.registerReceiver(rx, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            ctx.registerReceiver(rx, filter)
        }
        refreshUsb()
        onDispose { ctx.unregisterReceiver(rx) }
    }

    val isoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        val sum = usbSummary ?: return@rememberLauncherForActivityResult
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch(Dispatchers.IO) {
            var name = "image.iso"
            var size = 0L
            ctx.contentResolver.query(uri, null, null, null, null)?.use { cur ->
                val ni = cur.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val si = cur.getColumnIndex(OpenableColumns.SIZE)
                if (cur.moveToFirst()) {
                    if (ni >= 0) name = cur.getString(ni)
                    if (si >= 0) size = cur.getLong(si)
                }
            }
            withContext(Dispatchers.Main) {
                busyProgress = 0f
                statusBanner = "Menyalin $name..."
            }
            var copied = 0L
            val code = ctx.contentResolver.openInputStream(uri)?.use { ins ->
                VentoyNative.nativeWriteVentoyFile(sum.blockDevice, name, size) { buf ->
                    val n = ins.read(buf)
                    if (n > 0) {
                        copied += n
                        busyProgress = (copied.toFloat() / size.coerceAtLeast(1L)).coerceIn(0f, 1f)
                    }
                    n
                }
            } ?: -1
            withContext(Dispatchers.Main) {
                busyProgress = null
                statusBanner = if (code == 0) "Selesai: $name" else "Gagal menyalin ($code)"
                refreshUsb()
            }
        }
    }

    val shaPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch(Dispatchers.IO) {
            withContext(Dispatchers.Main) { statusBanner = "Menghitung SHA-256..." }
            val md = MessageDigest.getInstance("SHA-256")
            ctx.contentResolver.openInputStream(uri)?.use { ins ->
                val buf = ByteArray(65536)
                while (true) {
                    val n = ins.read(buf); if (n <= 0) break
                    md.update(buf, 0, n)
                }
            }
            val hex = md.digest().joinToString("") { "%02x".format(it) }
            withContext(Dispatchers.Main) {
                sha256Result = hex
                statusBanner = "SHA-256 selesai"
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("DroidVentoy", fontWeight = FontWeight.Bold)
                        Text(
                            statusBanner,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF94A3B8),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { refreshUsb() }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh USB")
                    }
                    IconButton(onClick = { showAboutDialog = true }) {
                        Icon(Icons.Rounded.Info, contentDescription = "Tentang Aplikasi")
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(selected = tab == 0, onClick = { tab = 0 }, icon = { Icon(Icons.Rounded.Home, null) }, label = { Text("Ventoy") })
                NavigationBarItem(selected = tab == 1, onClick = { tab = 1 }, icon = { Icon(Icons.Rounded.List, null) }, label = { Text("ISO") })
                NavigationBarItem(selected = tab == 2, onClick = { tab = 2 }, icon = { Icon(Icons.Rounded.Settings, null) }, label = { Text("Plugson") })
            }
        }
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().padding(16.dp)) {

            availableUpdate?.let { upd ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF0E3A33)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Pembaruan ${upd.tag} Tersedia", fontWeight = FontWeight.Bold, color = Color(0xFF00F5A0))
                            Text("Versi terpasang: v$appVersion", style = MaterialTheme.typography.bodySmall, color = Color(0xFFCBD5E1))
                        }
                        Button(onClick = { downloadAndInstallUpdate(upd) }, enabled = busyProgress == null) {
                            Text("Update")
                        }
                    }
                }
            }

            busyProgress?.let { p ->
                Box(
                    Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFF1C2942))
                ) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(p.coerceIn(0f, 1f)).background(MaterialTheme.colorScheme.primary))
                }
                Spacer(Modifier.height(12.dp))
            }

            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Build, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            usbSummary?.let { "${it.vendorProduct}  •  ${String.format(Locale.US, "%.1f", it.capacityGb)} GB" }
                                ?: "Belum ada USB OTG terhubung",
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            if (usbSummary != null) "Format: exFAT + VTOYEFI" else "Hubungkan flashdisk lewat kabel/adapter OTG",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF94A3B8)
                        )
                    }
                }
            }

            when (tab) {
                0 -> {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Card(Modifier.weight(1f), shape = RoundedCornerShape(14.dp)) {
                            Column(Modifier.padding(14.dp)) {
                                Text("Ventoy di Paket", style = MaterialTheme.typography.labelMedium, color = Color(0xFF94A3B8))
                                Spacer(Modifier.height(4.dp))
                                Text("v$payloadVentoyVer", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                Text(if (useGpt) "GPT • Secure Boot" else "MBR • Legacy", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        Card(Modifier.weight(1f), shape = RoundedCornerShape(14.dp)) {
                            Column(Modifier.padding(14.dp)) {
                                Text("Ventoy di USB", style = MaterialTheme.typography.labelMedium, color = Color(0xFF94A3B8))
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    if (usbVentoyStatus == "Terpasang") "Terpasang" else "Kosong",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = if (usbVentoyStatus == "Terpasang") Color(0xFF38BDF8) else Color(0xFFCBD5E1)
                                )
                                Text("Partisi: $usbScheme", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("Skema Partisi", fontWeight = FontWeight.Medium)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(selected = useGpt, onClick = { useGpt = true }, label = { Text("GPT") })
                                    FilterChip(selected = !useGpt, onClick = { useGpt = false }, label = { Text("MBR") })
                                }
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("Secure Boot Support", fontWeight = FontWeight.Medium)
                                Switch(checked = secureBoot, onCheckedChange = { secureBoot = it })
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                TextButton(onClick = { showAdvancedDialog = true }) {
                                    Text("Opsi Lanjut (4K / Preserve / Label)")
                                }
                                TextButton(
                                    onClick = { confirmClearDialog = true },
                                    enabled = usbSummary != null && busyProgress == null
                                ) {
                                    Text("Clear Ventoy", color = Color(0xFFF87171))
                                }
                            }
                        }
                    }

                    Spacer(Modifier.weight(1f))

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { confirmInstallDialog = true },
                            enabled = usbSummary != null && busyProgress == null,
                            modifier = Modifier.weight(1f).height(54.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text("Install", fontWeight = FontWeight.Bold)
                        }

                        OutlinedButton(
                            onClick = {
                                val sum = usbSummary ?: return@OutlinedButton
                                if (part2Lba <= 2048L) { statusBanner = "USB belum terpasang Ventoy"; return@OutlinedButton }
                                scope.launch(Dispatchers.IO) {
                                    withContext(Dispatchers.Main) { busyProgress = 0.5f; statusBanner = "Memperbarui Ventoy (ISO aman)..." }
                                    val boot = ctx.assets.open("ventoy/boot.img").readBytes()
                                    val core = ctx.assets.open("ventoy/core.img").readBytes()
                                    val efi = ctx.assets.open("ventoy/ventoy.disk.img").readBytes()
                                    val r = VentoyNative.nativeUpdateVentoy(sum.blockDevice, usbScheme == "GPT", part2Lba, boot, core, efi)
                                    withContext(Dispatchers.Main) {
                                        busyProgress = null
                                        statusBanner = if (r == 0) "Update selesai! Semua ISO aman." else "Update gagal ($r)"
                                        refreshUsb()
                                    }
                                }
                            },
                            enabled = usbSummary != null && part2Lba > 2048L && busyProgress == null,
                            modifier = Modifier.weight(1f).height(54.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text("Update", fontWeight = FontWeight.Bold)
                        }
                    }
                }

                1 -> {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { isoPicker.launch(arrayOf("*/*")) },
                            enabled = usbSummary != null && busyProgress == null,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Add, null)
                            Spacer(Modifier.width(6.dp))
                            Text("Tambah ISO")
                        }
                        OutlinedButton(onClick = { shaPicker.launch(arrayOf("*/*")) }) {
                            Text("Cek SHA-256")
                        }
                    }
                    if (sha256Result.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Box(Modifier.fillMaxWidth().background(Color(0xFF131D31), RoundedCornerShape(10.dp)).padding(10.dp)) {
                            Text("SHA-256: $sha256Result", style = MaterialTheme.typography.bodySmall, color = Color(0xFF00E5A3))
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    if (usbFiles.isEmpty()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("Belum ada file ISO di partisi Ventoy", color = Color(0xFF94A3B8))
                        }
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(usbFiles) { (name, sz) ->
                                Card(Modifier.fillMaxWidth()) {
                                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text(name, fontWeight = FontWeight.Medium)
                                            Text("${sz / (1024 * 1024)} MB", style = MaterialTheme.typography.bodySmall, color = Color(0xFF94A3B8))
                                        }
                                        IconButton(onClick = {
                                            val sum = usbSummary ?: return@IconButton
                                            scope.launch(Dispatchers.IO) {
                                                VentoyNative.nativeDeleteVentoyFile(sum.blockDevice, name)
                                                withContext(Dispatchers.Main) { refreshUsb() }
                                            }
                                        }) { Icon(Icons.Rounded.Delete, null, tint = Color(0xFFF87171)) }
                                    }
                                }
                            }
                        }
                    }
                }

                2 -> {
                    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("VentoyPlugson (ventoy.json)", fontWeight = FontWeight.Bold)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("Bypass Windows 11 (TPM/RAM/Akun)")
                                Switch(checked = win11Bypass, onCheckedChange = { win11Bypass = it })
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("Mode TreeView")
                                Switch(checked = treeView, onCheckedChange = { treeView = it })
                            }
                            OutlinedTextField(
                                value = menuTimeout,
                                onValueChange = { menuTimeout = it.filter(Char::isDigit) },
                                label = { Text("Timeout Menu (detik)") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                onClick = {
                                    val sum = usbSummary ?: return@Button
                                    val bypassVal = if (win11Bypass) "1" else "0"
                                    val modeVal = if (treeView) "1" else "0"
                                    val json = """
                                        {
                                          "control": [
                                            { "VTOY_DEFAULT_MENU_MODE": "$modeVal" },
                                            { "VTOY_WIN11_BYPASS_CHECK": "$bypassVal" },
                                            { "VTOY_WIN11_BYPASS_NRO": "$bypassVal" },
                                            { "VTOY_MENU_TIMEOUT": "${menuTimeout.ifBlank { "10" }}" }
                                          ]
                                        }
                                    """.trimIndent().toByteArray()
                                    scope.launch(Dispatchers.IO) {
                                        val bais = ByteArrayInputStream(json)
                                        val r = VentoyNative.nativeWriteVentoyFile(sum.blockDevice, "ventoy.json", json.size.toLong()) { b -> bais.read(b) }
                                        withContext(Dispatchers.Main) {
                                            statusBanner = if (r == 0) "ventoy.json tersimpan di USB" else "Gagal simpan ($r)"
                                            refreshUsb()
                                        }
                                    }
                                },
                                enabled = usbSummary != null,
                                modifier = Modifier.fillMaxWidth().height(48.dp)
                            ) { Text("Simpan ke USB") }
                        }
                    }
                }
            }
        }
    }

    if (showAdvancedDialog) {
        AlertDialog(
            onDismissRequest = { showAdvancedDialog = false },
            title = { Text("Opsi Lanjut Partisi") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("4K Alignment")
                        Switch(checked = align4k, onCheckedChange = { align4k = it })
                    }
                    OutlinedTextField(value = volumeLabel, onValueChange = { volumeLabel = it }, label = { Text("Label Partisi") })
                    OutlinedTextField(value = reservedMb, onValueChange = { reservedMb = it.filter(Char::isDigit) }, label = { Text("Preserve Space (MB)") })
                }
            },
            confirmButton = { Button(onClick = { showAdvancedDialog = false }) { Text("Selesai") } }
        )
    }

    if (confirmInstallDialog) {
        AlertDialog(
            onDismissRequest = { confirmInstallDialog = false },
            title = { Text("Install Ventoy?") },
            text = { Text("PERINGATAN: Semua data di ${usbSummary?.vendorProduct} akan diformat ulang menjadi partisi Ventoy (exFAT) + VTOYEFI.") },
            confirmButton = {
                Button(onClick = {
                    confirmInstallDialog = false
                    val sum = usbSummary ?: return@Button
                    scope.launch(Dispatchers.IO) {
                        withContext(Dispatchers.Main) { busyProgress = 0.4f; statusBanner = "Menginstal Ventoy..." }
                        val boot = ctx.assets.open("ventoy/boot.img").readBytes()
                        val core = ctx.assets.open("ventoy/core.img").readBytes()
                        val efi = ctx.assets.open("ventoy/ventoy.disk.img").readBytes()
                        val r = VentoyNative.nativeInstallVentoy(
                            sum.blockDevice, sum.totalSectors, useGpt, align4k,
                            reservedMb.toLongOrNull() ?: 0L, volumeLabel.ifBlank { "Ventoy" },
                            boot, core, efi
                        )
                        withContext(Dispatchers.Main) {
                            busyProgress = null
                            statusBanner = if (r == 0) "Install Ventoy BERHASIL!" else "Install gagal ($r)"
                            refreshUsb()
                        }
                    }
                }) { Text("Format & Install") }
            },
            dismissButton = { TextButton(onClick = { confirmInstallDialog = false }) { Text("Batal") } }
        )
    }

    if (confirmClearDialog) {
        AlertDialog(
            onDismissRequest = { confirmClearDialog = false },
            title = { Text("Clear Ventoy?") },
            text = { Text("Flashdisk ${usbSummary?.vendorProduct} akan diformat ulang menjadi 1 partisi exFAT normal.") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626)),
                    onClick = {
                        confirmClearDialog = false
                        val sum = usbSummary ?: return@Button
                        scope.launch(Dispatchers.IO) {
                            withContext(Dispatchers.Main) { busyProgress = 0.5f; statusBanner = "Membersihkan Ventoy..." }
                            val r = VentoyNative.nativeClearVentoy(sum.blockDevice, sum.totalSectors, "USB_DRIVE")
                            withContext(Dispatchers.Main) {
                                busyProgress = null
                                statusBanner = if (r == 0) "Clear Ventoy selesai" else "Gagal Clear ($r)"
                                refreshUsb()
                            }
                        }
                    }
                ) { Text("Ya, Clear") }
            },
            dismissButton = { TextButton(onClick = { confirmClearDialog = false }) { Text("Batal") } }
        )
    }

    if (showAboutDialog) {
        AlertDialog(
            onDismissRequest = { showAboutDialog = false },
            title = { Text("Tentang DroidVentoy") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("DroidVentoy v$appVersion", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    Text(
                        "Pembuat USB Multiboot Ventoy untuk Android tanpa root via USB OTG. Mendukung GPT/MBR, Update non-destruktif, format exFAT, ISO >4 GB, dan VentoyPlugson.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text("Developer: zuperdinzzz", fontWeight = FontWeight.Medium)
                    if (updateCheckMsg.isNotBlank()) {
                        Text(updateCheckMsg, style = MaterialTheme.typography.bodySmall, color = Color(0xFF38BDF8))
                    }
                    Spacer(Modifier.height(4.dp))
                    Button(onClick = { openUrl(CREATOR_BIO_URL) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Buka Link Bio (Vercel)")
                    }
                    OutlinedButton(onClick = { openUrl(GITHUB_REPO_URL) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Repositori GitHub")
                    }
                    TextButton(onClick = { checkUpdates(manual = true) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Cek Pembaruan Sekarang")
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showAboutDialog = false }) { Text("Tutup") } }
        )
    }
}
