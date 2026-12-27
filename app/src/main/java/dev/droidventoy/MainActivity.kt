package dev.droidventoy

import android.app.PendingIntent
import android.content.*
import android.hardware.usb.UsbManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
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
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.security.MessageDigest
import java.util.Locale

private const val ACTION_USB_PERM = "dev.droidventoy.USB_PERMISSION"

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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DroidVentoyApp() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val usbMgr = remember { ctx.getSystemService(Context.USB_SERVICE) as UsbManager }

    var tab by remember { mutableStateOf(0) }
    var usbSummary by remember { mutableStateOf<UsbDeviceSummary?>(null) }
    var usbScheme by remember { mutableStateOf("-") }
    var usbVentoyStatus by remember { mutableStateOf("Tidak") }
    var part2Lba by remember { mutableStateOf(0L) }
    var statusBanner by remember { mutableStateOf("Colokkan USB Flashdisk via OTG") }
    var busyProgress by remember { mutableStateOf<Float?>(null) }

    var useGpt by remember { mutableStateOf(true) }
    var secureBoot by remember { mutableStateOf(true) }
    var align4k by remember { mutableStateOf(true) }
    var reservedMb by remember { mutableStateOf("0") }
    var volumeLabel by remember { mutableStateOf("Ventoy") }
    var confirmInstallDialog by remember { mutableStateOf(false) }

    var usbFiles by remember { mutableStateOf<List<Pair<String, Long>>>(emptyList()) }
    var win11Bypass by remember { mutableStateOf(true) }
    var treeView by remember { mutableStateOf(false) }
    var menuTimeout by remember { mutableStateOf("10") }
    var sha256Result by remember { mutableStateOf("") }

    val appVentoyVer = remember {
        runCatching { ctx.assets.open("ventoy/version").bufferedReader().readText().trim() }.getOrDefault("1.1.19")
    }

    fun refreshUsb() {
        val dev = usbMgr.deviceList.values.firstOrNull { d ->
            (0 until d.interfaceCount).any { d.getInterface(it).interfaceClass == 8 }
        }
        if (dev == null) {
            usbSummary = null
            statusBanner = "Belum ada USB Mass Storage terdeteksi"
            return
        }
        if (!usbMgr.hasPermission(dev)) {
            val pi = PendingIntent.getBroadcast(ctx, 0, Intent(ACTION_USB_PERM), PendingIntent.FLAG_IMMUTABLE)
            usbMgr.requestPermission(dev, pi)
            statusBanner = "Meminta izin akses USB OTG..."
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
                    statusBanner = "Terhubung: ${summary.vendorProduct}"
                }
            }
        }
    }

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
                statusBanner = "Menyalin $name ke USB..."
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
                statusBanner = if (code == 0) "Berhasil menyalin $name" else "Gagal menyalin (kode $code)"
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
                statusBanner = "SHA-256 selesai dihitung"
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Build, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text("DroidVentoy", fontWeight = FontWeight.Bold)
                            Text(statusBanner, style = MaterialTheme.typography.labelSmall, color = Color(0xFF94A3B8))
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { refreshUsb() }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh USB")
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(selected = tab == 0, onClick = { tab = 0 }, icon = { Icon(Icons.Rounded.Home, null) }, label = { Text("Ventoy") })
                NavigationBarItem(selected = tab == 1, onClick = { tab = 1 }, icon = { Icon(Icons.Rounded.List, null) }, label = { Text("ISO") })
                NavigationBarItem(selected = tab == 2, onClick = { tab = 2 }, icon = { Icon(Icons.Rounded.Settings, null) }, label = { Text("Plugson") })
                NavigationBarItem(selected = tab == 3, onClick = { tab = 3 }, icon = { Icon(Icons.Rounded.Build, null) }, label = { Text("Alat") })
            }
        }
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().padding(16.dp)) {
            busyProgress?.let { p ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xFF1C2942))
                ) {
                    Box(
                        Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(p.coerceIn(0f, 1f))
                            .background(MaterialTheme.colorScheme.primary)
                    )
                }
                Spacer(Modifier.height(12.dp))
            }

            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp)
            ) {
                Column(Modifier.padding(14.dp)) {
                    Text(
                        usbSummary?.let { "${it.vendorProduct} (${String.format(Locale.US, "%.1f", it.capacityGb)} GB)" }
                            ?: "USB Belum Terpasang",
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        AssistChip(onClick = {}, label = { Text("Aplikasi: v$appVentoyVer") })
                        AssistChip(onClick = {}, label = { Text("USB: $usbVentoyStatus ($usbScheme)") })
                    }
                }
            }

            when (tab) {
                0 -> {
                    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Opsi Instalasi", fontWeight = FontWeight.Bold)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(selected = useGpt, onClick = { useGpt = true }, label = { Text("GPT (UEFI+BIOS)") })
                                FilterChip(selected = !useGpt, onClick = { useGpt = false }, label = { Text("MBR (Legacy)") })
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("Secure Boot Support")
                                Switch(checked = secureBoot, onCheckedChange = { secureBoot = it })
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("4K Alignment")
                                Switch(checked = align4k, onCheckedChange = { align4k = it })
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(value = volumeLabel, onValueChange = { volumeLabel = it }, label = { Text("Label") }, modifier = Modifier.weight(1f))
                                OutlinedTextField(value = reservedMb, onValueChange = { reservedMb = it.filter(Char::isDigit) }, label = { Text("Preserve MB") }, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { confirmInstallDialog = true },
                            enabled = usbSummary != null && busyProgress == null,
                            modifier = Modifier.weight(1f).height(52.dp)
                        ) { Text("Install Ventoy") }

                        OutlinedButton(
                            onClick = {
                                val sum = usbSummary ?: return@OutlinedButton
                                if (part2Lba <= 2048L) { statusBanner = "USB belum terpasang Ventoy"; return@OutlinedButton }
                                scope.launch(Dispatchers.IO) {
                                    withContext(Dispatchers.Main) { busyProgress = 0.5f; statusBanner = "Updating Ventoy (ISO aman)..." }
                                    val boot = ctx.assets.open("ventoy/boot.img").readBytes()
                                    val core = ctx.assets.open("ventoy/core.img").readBytes()
                                    val efi = ctx.assets.open("ventoy/ventoy.disk.img").readBytes()
                                    val r = VentoyNative.nativeUpdateVentoy(sum.blockDevice, usbScheme == "GPT", part2Lba, boot, core, efi)
                                    withContext(Dispatchers.Main) {
                                        busyProgress = null
                                        statusBanner = if (r == 0) "Update sukses! Semua ISO tetap aman." else "Update gagal ($r)"
                                        refreshUsb()
                                    }
                                }
                            },
                            enabled = usbSummary != null && part2Lba > 2048L && busyProgress == null,
                            modifier = Modifier.weight(1f).height(52.dp)
                        ) { Text("Update (Aman)") }
                    }
                }

                1 -> {
                    Button(
                        onClick = { isoPicker.launch(arrayOf("*/*")) },
                        enabled = usbSummary != null && busyProgress == null,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Add, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Tambah ISO / WIM / IMG ke USB")
                    }
                    Spacer(Modifier.height(10.dp))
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

                2 -> {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("VentoyPlugson Mobile (ventoy.json)", fontWeight = FontWeight.Bold)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("Bypass Windows 11 (TPM/RAM/Akun)")
                                Switch(checked = win11Bypass, onCheckedChange = { win11Bypass = it })
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("Mode TreeView")
                                Switch(checked = treeView, onCheckedChange = { treeView = it })
                            }
                            OutlinedTextField(value = menuTimeout, onValueChange = { menuTimeout = it.filter(Char::isDigit) }, label = { Text("Timeout Menu (detik)") }, modifier = Modifier.fillMaxWidth())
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
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Simpan Konfigurasi Plugson") }
                        }
                    }
                }

                3 -> {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(
                            onClick = {
                                val sum = usbSummary ?: return@Button
                                scope.launch(Dispatchers.IO) {
                                    withContext(Dispatchers.Main) { busyProgress = 0.5f; statusBanner = "Membersihkan Ventoy..." }
                                    val r = VentoyNative.nativeClearVentoy(sum.blockDevice, sum.totalSectors, "USB_DRIVE")
                                    withContext(Dispatchers.Main) {
                                        busyProgress = null
                                        statusBanner = if (r == 0) "Clear Ventoy selesai (1 partisi exFAT)" else "Gagal Clear ($r)"
                                        refreshUsb()
                                    }
                                }
                            },
                            enabled = usbSummary != null && busyProgress == null,
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626)),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Clear Ventoy (Format ke USB Normal)") }

                        OutlinedButton(onClick = { shaPicker.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth()) {
                            Text("Cek SHA-256 File ISO")
                        }
                        if (sha256Result.isNotBlank()) {
                            Box(Modifier.fillMaxWidth().background(Color(0xFF131D31), RoundedCornerShape(10.dp)).padding(12.dp)) {
                                Text(sha256Result, style = MaterialTheme.typography.bodySmall, color = Color(0xFF00E5A3))
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmInstallDialog) {
        AlertDialog(
            onDismissRequest = { confirmInstallDialog = false },
            title = { Text("Format & Install Ventoy?") },
            text = { Text("PERINGATAN: Seluruh data di ${usbSummary?.vendorProduct} akan dihapus permanen untuk membuat partisi Ventoy + VTOYEFI.") },
            confirmButton = {
                Button(onClick = {
                    confirmInstallDialog = false
                    val sum = usbSummary ?: return@Button
                    scope.launch(Dispatchers.IO) {
                        withContext(Dispatchers.Main) { busyProgress = 0.4f; statusBanner = "Memformat & menginstal Ventoy..." }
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
                            statusBanner = if (r == 0) "Install Ventoy BERHASIL!" else "Install gagal (kode $r)"
                            refreshUsb()
                        }
                    }
                }) { Text("Ya, Format & Install") }
            },
            dismissButton = { TextButton(onClick = { confirmInstallDialog = false }) { Text("Batal") } }
        )
    }
}
