package dev.droidventoy

import android.app.Activity
import android.hardware.usb.UsbManager
import android.net.Uri
import android.os.Bundle
import android.content.Context
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.security.MessageDigest

data class UsbInfo(val name: String, val vendorId: Int, val productId: Int)

class MainActivity : ComponentActivity() {
    private var chosenIso by mutableStateOf<Uri?>(null)
    private var isoLabel by mutableStateOf("Belum ada ISO dipilih")
    private var usbDevices by mutableStateOf(listOf<UsbInfo>())
    private var hashResult by mutableStateOf("")

    private val isoPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let {
            contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            chosenIso = it
            isoLabel = it.lastPathSegment ?: it.toString()
            hashResult = ""
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        refreshUsb()
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text("DroidVentoy", style = MaterialTheme.typography.headlineLarge)
                        Text("Android Multiboot Creator • No Root")
                        HorizontalDivider()
                        Text("USB OTG", style = MaterialTheme.typography.titleLarge)
                        Button(onClick = { refreshUsb() }) { Text("Pindai perangkat USB") }
                        if (usbDevices.isEmpty()) Text("Belum ada perangkat USB terdeteksi. Sambungkan OTG lalu pindai.")
                        LazyColumn(Modifier.heightIn(max = 150.dp)) {
                            items(usbDevices) { d ->
                                Text("• ${d.name}  (VID ${d.vendorId}, PID ${d.productId})")
                            }
                        }
                        HorizontalDivider()
                        Text("ISO Manager", style = MaterialTheme.typography.titleLarge)
                        Button(onClick = { isoPicker.launch(arrayOf("application/octet-stream", "application/x-iso9660-image", "*/*")) }) {
                            Text("Pilih file ISO")
                        }
                        Text(isoLabel)
                        Button(enabled = chosenIso != null, onClick = { chosenIso?.let { hashResult = hashUri(it) } }) {
                            Text("Verifikasi SHA-256")
                        }
                        if (hashResult.isNotBlank()) Text("SHA-256: $hashResult")
                        HorizontalDivider()
                        Text("Status: Prototype aman", style = MaterialTheme.typography.titleMedium)
                        Text("Penulisan bootloader/partisi belum diaktifkan. Aplikasi ini belum membuat USB bootable. Integrasi installer Ventoy akan menjadi tahap berikutnya.")
                    }
                }
            }
        }
    }

    private fun refreshUsb() {
        val manager = getSystemService(Context.USB_SERVICE) as UsbManager
        usbDevices = manager.deviceList.values.map {
            UsbInfo(it.deviceName, it.vendorId, it.productId)
        }
    }

    private fun hashUri(uri: Uri): String {
        val digest = MessageDigest.getInstance("SHA-256")
        contentResolver.openInputStream(uri)?.use { input ->
            val buffer = ByteArray(1024 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        } ?: return "Gagal membaca file"
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
