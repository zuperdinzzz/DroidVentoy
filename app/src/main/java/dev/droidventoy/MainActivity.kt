
package dev.droidventoy


import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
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
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val ACTION_USB_PERMISSION =
    "dev.droidventoy.USB_PERMISSION"

data class UsbInfo(
    val device: UsbDevice,
    val name: String,
    val manufacturer: String,
    val vendorId: Int,
    val productId: Int,
    val interfaces: List<String>,
    val isMassStorage: Boolean,
    val hasPermission: Boolean
)

class MainActivity : ComponentActivity() {

    private lateinit var usbManager: UsbManager

    private var usbDevices by mutableStateOf(listOf<UsbInfo>())
    private var usbStatus by mutableStateOf("Memeriksa perangkat USB...")
    private var permissionStatus by mutableStateOf("Belum ada permintaan izin")

    private var chosenIso by mutableStateOf<Uri?>(null)
    private var isoLabel by mutableStateOf("Belum ada ISO dipilih")
    private var hashResult by mutableStateOf("")

    private var diskReadResult by mutableStateOf(
        "Informasi kapasitas disk belum dibaca."
    )





    private val isoPicker =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            uri?.let {
                try {
                    contentResolver.takePersistableUriPermission(
                        it,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: SecurityException) {
                    // Provider mungkin tidak mendukung persistable permission.
                }

                chosenIso = it
                isoLabel = it.lastPathSegment ?: it.toString()
                hashResult = ""
            }
        }

    private val usbReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                ACTION_USB_PERMISSION -> {
                    val granted = intent.getBooleanExtra(
                        UsbManager.EXTRA_PERMISSION_GRANTED,
                        false
                    )

                    permissionStatus = if (granted) {
                        "Izin USB diberikan"
                    } else {
                        "Izin USB ditolak"
                    }

                    refreshUsb()
                }

                UsbManager.ACTION_USB_DEVICE_ATTACHED -> {
                    usbStatus = "Perangkat USB tersambung"
                    refreshUsb()
                }

                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    usbStatus = "Perangkat USB dilepas"
                    permissionStatus = "Perangkat USB berubah"
                    refreshUsb()
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        usbManager = getSystemService(Context.USB_SERVICE) as UsbManager

        registerUsbReceiver()
        refreshUsb()

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(Modifier.fillMaxSize()) {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            "DroidVentoy",
                            style = MaterialTheme.typography.headlineLarge
                        )

                        Text("Android Multiboot Creator • No Root")

                        HorizontalDivider()

                        Text(
                            "USB OTG Detection Engine",
                            style = MaterialTheme.typography.titleLarge
                        )

                        Text("Status: $usbStatus")
                        Text("Izin: $permissionStatus")

                        Button(onClick = { refreshUsb() }) {
                            Text("Pindai perangkat USB")
                        }

                        if (usbDevices.isEmpty()) {
                            Text("Belum ada perangkat USB terdeteksi.")
                        }

                        LazyColumn(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(max = 300.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(
                                usbDevices,
                                key = { it.device.deviceId }
                            ) { usb ->
                                Card(Modifier.fillMaxWidth()) {
                                    Column(
                                        Modifier.padding(14.dp),
                                        verticalArrangement =
                                            Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            usb.name,
                                            style = MaterialTheme.typography.titleMedium
                                        )

                                        Text("Manufacturer: ${usb.manufacturer}")
                                        Text(
                                            "VID: ${usb.vendorId.toString(16).uppercase().padStart(4, '0')}"
                                        )
                                        Text(
                                            "PID: ${usb.productId.toString(16).uppercase().padStart(4, '0')}"
                                        )
                                        Text("Device: ${usb.device.deviceName}")
                                        Text("Interface: ${usb.interfaces.joinToString()}")

                                        Text(
                                            if (usb.isMassStorage) {
                                                "USB Mass Storage: Ya"
                                            } else {
                                                "USB Mass Storage: Tidak"
                                            }
                                        )

                                        Text(
                                            if (usb.hasPermission) {
                                                "Izin akses: Diberikan"
                                            } else {
                                                "Izin akses: Belum diberikan"
                                            }
                                        )

                                        Button(
                                            enabled = !usb.hasPermission,
                                            onClick = {
                                                requestUsbPermission(usb.device)
                                            }
                                        ) {
                                            Text(
                                                if (usb.hasPermission) {
                                                    "Izin sudah diberikan"
                                                } else {
                                                    "Minta izin USB"
                                                }
                                            )
                                        }

                                        Button(
                                            enabled = usb.hasPermission && usb.isMassStorage,
                                            onClick = {
                                                inspectUsbDisk(usb.device)
                                            }
                                        ) {
                                            Text("Baca informasi disk (SCSI)")
                                        }

                                        Text(diskReadResult)

                                    }
                                }
                            }
                        }

                        HorizontalDivider()

                        Text(
                            "ISO Manager",
                            style = MaterialTheme.typography.titleLarge
                        )

                        Button(
                            onClick = {
                                isoPicker.launch(arrayOf("*/*"))
                            }
                        ) {
                            Text("Pilih file ISO")
                        }

                        Text(isoLabel)

                        Button(
                            enabled = chosenIso != null,
                            onClick = {
                                chosenIso?.let {
                                    hashResult = hashUri(it)
                                }
                            }
                        ) {
                            Text("Verifikasi SHA-256")
                        }

                        if (hashResult.isNotBlank()) {
                            Text("SHA-256: $hashResult")
                        }

                        HorizontalDivider()

                        Text("Status: USB Detection Engine v0.2")
                        Text(
                            "Deteksi dan permintaan izin USB tersedia. " +
                            "Penulisan partisi dan bootloader belum diaktifkan."
                        )
                    }
                }
            }
        }
    }

    private fun registerUsbReceiver() {
        val filter = IntentFilter().apply {
            addAction(ACTION_USB_PERMISSION)
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }

        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(
                usbReceiver,
                filter,
                Context.RECEIVER_NOT_EXPORTED
            )
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(usbReceiver, filter)
        }
    }

    private fun refreshUsb() {
        val devices = usbManager.deviceList.values.map { device ->

            val interfaces = (0 until device.interfaceCount).map { index ->
                val usbInterface = device.getInterface(index)

                "Class=${usbInterface.interfaceClass}, " +
                    "Subclass=${usbInterface.interfaceSubclass}, " +
                    "Protocol=${usbInterface.interfaceProtocol}"
            }

            val isMassStorage = (0 until device.interfaceCount).any {
                device.getInterface(it).interfaceClass ==
                    UsbConstants.USB_CLASS_MASS_STORAGE
            }

            UsbInfo(
                device = device,
                name = device.productName
                    ?: device.deviceName.substringAfterLast("/"),
                manufacturer = device.manufacturerName ?: "Unknown",
                vendorId = device.vendorId,
                productId = device.productId,
                interfaces = interfaces,
                isMassStorage = isMassStorage,
                hasPermission = usbManager.hasPermission(device)
            )
        }

        usbDevices = devices

        usbStatus = when {
            devices.isEmpty() -> "Tidak ada perangkat USB"
            devices.any { it.isMassStorage } ->
                "USB Mass Storage terdeteksi"
            else -> "Perangkat USB terdeteksi"
        }
    }

    private fun requestUsbPermission(device: UsbDevice) {
        val intent = Intent(ACTION_USB_PERMISSION).apply {
            setPackage(packageName)
        }

        val pendingIntent = PendingIntent.getBroadcast(
            this,
            device.deviceId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )

        permissionStatus = "Menunggu persetujuan USB..."

        usbManager.requestPermission(device, pendingIntent)
    }

    private fun hashUri(uri: Uri): String {
        val digest = MessageDigest.getInstance("SHA-256")

        contentResolver.openInputStream(uri)?.use { input ->
            val buffer = ByteArray(1024 * 1024)

            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        } ?: return "Gagal membaca file"

        return digest.digest().joinToString("") {
            "%02x".format(it)
        }
    }

    override fun onResume() {
        super.onResume()
        if (::usbManager.isInitialized) {
            refreshUsb()
        }
    }

    private fun inspectUsbDisk(device: UsbDevice) {
        diskReadResult = "Menghubungkan ke USB Mass Storage..."

        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    UsbMassStorageReader.inspect(usbManager, device)
                }
            }

            diskReadResult = result.fold(
                onSuccess = { disk ->
                    val capacity = disk.capacityBytes.toDouble() /
                        (1024.0 * 1024.0 * 1024.0)

                    """
                    SCSI berhasil dibaca
                    Vendor: ${disk.vendor}
                    Product: ${disk.product}
                    Revision: ${disk.revision}
                    Last LBA: ${disk.lastLba}
                    Logical Block: ${disk.blockSize} bytes
                    Kapasitas: %.2f GiB
                    """.trimIndent().format(capacity)
                },
                onFailure = {
                    "Gagal membaca disk: ${it.message}"
                }
            )
        }
    }

    override fun onDestroy() {
        unregisterReceiver(usbReceiver)
        super.onDestroy()
    }
}

