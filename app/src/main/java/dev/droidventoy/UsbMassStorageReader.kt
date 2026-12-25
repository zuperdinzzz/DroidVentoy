package dev.droidventoy

import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicInteger

/**
 * Read-only USB Mass Storage inspection using
 * USB Bulk-Only Transport (BOT) and SCSI commands.
 *
 * No disk write, format, partition, or erase command is implemented.
 */
object UsbMassStorageReader {

    private const val TIMEOUT_MS = 5000
    private const val CBW_SIGNATURE = 0x43425355
    private const val CSW_SIGNATURE = 0x53425355

    private val nextTag = AtomicInteger(1)

    data class Result(
        val vendor: String,
        val product: String,
        val revision: String,
        val lastLba: Long,
        val blockSize: Long
    ) {
        val capacityBytes: Long
            get() = Math.multiplyExact(
                Math.addExact(lastLba, 1L),
                blockSize
            )
    }

    private data class BotResponse(
        val data: ByteArray,
        val residue: Long,
        val commandStatus: Int
    )

    private data class SenseInfo(
        val key: Int,
        val asc: Int,
        val ascq: Int
    ) {
        fun describe(): String {
            return "Sense Key=0x%02X, ASC=0x%02X, ASCQ=0x%02X".format(
                key, asc, ascq
            )
        }
    }

    fun inspect(
        manager: UsbManager,
        device: UsbDevice
    ): Result {
        check(manager.hasPermission(device)) {
            "Izin USB belum diberikan."
        }

        val candidates = (0 until device.interfaceCount)
            .map { device.getInterface(it) }
            .filter {
                it.interfaceClass == UsbConstants.USB_CLASS_MASS_STORAGE &&
                it.interfaceSubclass == 0x06 &&
                it.interfaceProtocol == 0x50
            }

        check(candidates.isNotEmpty()) {
            "Interface USB Mass Storage SCSI/BOT tidak ditemukan."
        }

        val connection = manager.openDevice(device)
            ?: error("Gagal membuka koneksi USB.")

        try {
            var lastError: Exception? = null

            for (usbInterface in candidates) {
                val bulkIn = (0 until usbInterface.endpointCount)
                    .map { usbInterface.getEndpoint(it) }
                    .firstOrNull {
                        it.type == UsbConstants.USB_ENDPOINT_XFER_BULK &&
                        it.direction == UsbConstants.USB_DIR_IN
                    }

                val bulkOut = (0 until usbInterface.endpointCount)
                    .map { usbInterface.getEndpoint(it) }
                    .firstOrNull {
                        it.type == UsbConstants.USB_ENDPOINT_XFER_BULK &&
                        it.direction == UsbConstants.USB_DIR_OUT
                    }

                if (bulkIn == null || bulkOut == null) continue

                if (!connection.claimInterface(usbInterface, true)) {
                    lastError = IllegalStateException(
                        "Gagal mengklaim interface USB."
                    )
                    continue
                }

                try {
                    val inquiry = executeCommand(
                        connection, bulkIn, bulkOut,
                        cdb = byteArrayOf(
                            0x12, 0x00, 0x00, 0x00, 0x24, 0x00
                        ),
                        transferLength = 36,
                        dataIn = true
                    )

                    val ready = executeCommand(
                        connection, bulkIn, bulkOut,
                        cdb = byteArrayOf(
                            0x00, 0x00, 0x00, 0x00, 0x00, 0x00
                        ),
                        transferLength = 0,
                        dataIn = false
                    )

                    check(ready.isEmpty()) {
                        "Respons TEST UNIT READY tidak sesuai."
                    }

                    val capacity = executeCommand(
                        connection, bulkIn, bulkOut,
                        cdb = byteArrayOf(
                            0x25, 0x00, 0x00, 0x00,
                            0x00, 0x00, 0x00, 0x00,
                            0x00, 0x00
                        ),
                        transferLength = 8,
                        dataIn = true
                    )

                    check(inquiry.size >= 36) {
                        "Respons SCSI INQUIRY tidak lengkap: ${inquiry.size}/36 byte."
                    }

                    check(capacity.size >= 8) {
                        "Respons READ CAPACITY tidak lengkap: ${capacity.size}/8 byte."
                    }

                    val vendor = ascii(inquiry, 8, 8)
                    val product = ascii(inquiry, 16, 16)
                    val revision = ascii(inquiry, 32, 4)

                    val lastLba = unsignedInt(capacity, 0)
                    val blockSize = unsignedInt(capacity, 4)

                    check(blockSize > 0L) {
                        "Ukuran logical block tidak valid."
                    }

                    check(lastLba != 0xFFFFFFFFL) {
                        "Disk memerlukan READ CAPACITY (16), belum didukung."
                    }

                    // Validasi overflow sebelum hasil dikembalikan.
                    val totalBlocks = Math.addExact(lastLba, 1L)
                    Math.multiplyExact(totalBlocks, blockSize)

                    return Result(
                        vendor = vendor,
                        product = product,
                        revision = revision,
                        lastLba = lastLba,
                        blockSize = blockSize
                    )
                } catch (e: Exception) {
                    lastError = e
                } finally {
                    connection.releaseInterface(usbInterface)
                }
            }

            throw lastError
                ?: IllegalStateException(
                    "Endpoint Bulk IN/OUT tidak ditemukan."
                )
        } finally {
            connection.close()
        }
    }

    private fun executeCommand(
        connection: android.hardware.usb.UsbDeviceConnection,
        bulkIn: android.hardware.usb.UsbEndpoint,
        bulkOut: android.hardware.usb.UsbEndpoint,
        cdb: ByteArray,
        transferLength: Int,
        dataIn: Boolean
    ): ByteArray {
        val response = executeRawCommand(
            connection,
            bulkIn,
            bulkOut,
            cdb,
            transferLength,
            dataIn
        )

        when (response.commandStatus) {
            0 -> {
                check(response.residue <= transferLength.toLong()) {
                    "Nilai SCSI residue tidak valid."
                }
                return response.data
            }

            1 -> {
                val sense = try {
                    readRequestSense(connection, bulkIn, bulkOut)
                } catch (e: Exception) {
                    throw IllegalStateException(
                        "Perintah SCSI gagal. REQUEST SENSE juga gagal: ${e.message}",
                        e
                    )
                }

                throw IllegalStateException(
                    "Perangkat menolak perintah SCSI. ${sense.describe()}"
                )
            }

            2 -> throw IllegalStateException(
                "SCSI BOT mengalami Phase Error. " +
                "Koneksi dihentikan; diperlukan BOT Reset Recovery."
            )

            else -> throw IllegalStateException(
                "Status SCSI tidak dikenal: ${response.commandStatus}."
            )
        }
    }

    private fun readRequestSense(
        connection: android.hardware.usb.UsbDeviceConnection,
        bulkIn: android.hardware.usb.UsbEndpoint,
        bulkOut: android.hardware.usb.UsbEndpoint
    ): SenseInfo {
        val response = executeRawCommand(
            connection,
            bulkIn,
            bulkOut,
            cdb = byteArrayOf(
                0x03, 0x00, 0x00, 0x00, 0x12, 0x00
            ),
            transferLength = 18,
            dataIn = true
        )

        check(response.commandStatus == 0) {
            "Perangkat gagal menjalankan REQUEST SENSE."
        }

        val data = response.data
        check(data.size >= 14) {
            "Data REQUEST SENSE tidak lengkap: ${data.size}/14 byte."
        }

        val responseCode = data[0].toInt() and 0x7F

        return when (responseCode) {
            0x70, 0x71 -> SenseInfo(
                key = data[2].toInt() and 0x0F,
                asc = data[12].toInt() and 0xFF,
                ascq = data[13].toInt() and 0xFF
            )

            0x72, 0x73 -> SenseInfo(
                key = data[1].toInt() and 0x0F,
                asc = data[2].toInt() and 0xFF,
                ascq = data[3].toInt() and 0xFF
            )

            else -> throw IllegalStateException(
                "Format REQUEST SENSE tidak dikenal: 0x%02X".format(responseCode)
            )
        }
    }

    private fun executeRawCommand(
        connection: android.hardware.usb.UsbDeviceConnection,
        bulkIn: android.hardware.usb.UsbEndpoint,
        bulkOut: android.hardware.usb.UsbEndpoint,
        cdb: ByteArray,
        transferLength: Int,
        dataIn: Boolean
    ): BotResponse {
        require(cdb.size in 1..16) {
            "Panjang CDB harus 1 sampai 16 byte."
        }
        require(transferLength >= 0) {
            "Panjang transfer tidak boleh negatif."
        }

        val tag = nextTag.getAndIncrement()

        val cbw = ByteBuffer.allocate(31)
            .order(ByteOrder.LITTLE_ENDIAN)
            .apply {
                putInt(CBW_SIGNATURE)
                putInt(tag)
                putInt(transferLength)
                put(if (dataIn) 0x80.toByte() else 0x00.toByte())
                put(0x00)
                put(cdb.size.toByte())
                put(cdb)
                repeat(16 - cdb.size) { put(0x00) }
            }
            .array()

        val sent = connection.bulkTransfer(
            bulkOut, cbw, cbw.size, TIMEOUT_MS
        )

        check(sent == cbw.size) {
            "Gagal mengirim CBW: $sent/${cbw.size} byte."
        }

        val data = if (transferLength > 0) {
            val buffer = ByteArray(transferLength)
            val received = connection.bulkTransfer(
                bulkIn, buffer, buffer.size, TIMEOUT_MS
            )

            check(received >= 0) {
                "Transfer data USB gagal atau timeout."
            }

            buffer.copyOf(received)
        } else {
            ByteArray(0)
        }

        val csw = ByteArray(13)
        val receivedCsw = connection.bulkTransfer(
            bulkIn, csw, csw.size, TIMEOUT_MS
        )

        check(receivedCsw == csw.size) {
            "CSW tidak lengkap: $receivedCsw/${csw.size} byte."
        }

        val status = ByteBuffer.wrap(csw)
            .order(ByteOrder.LITTLE_ENDIAN)

        val signature = status.int
        val returnedTag = status.int
        val residue = Integer.toUnsignedLong(status.int)
        val commandStatus = csw[12].toInt() and 0xFF

        check(signature == CSW_SIGNATURE) {
            "Signature CSW tidak valid."
        }

        check(returnedTag == tag) {
            "Tag CSW tidak cocok."
        }

        check(commandStatus in 0..2) {
            "Status CSW tidak dikenal: $commandStatus."
        }

        check(residue <= transferLength.toLong()) {
            "CSW residue melebihi panjang transfer."
        }

        check(data.size.toLong() + residue == transferLength.toLong()) {
            "Jumlah data dan residue tidak konsisten: " +
            "${data.size} + $residue dari $transferLength byte."
        }

        return BotResponse(
            data = data,
            residue = residue,
            commandStatus = commandStatus
        )
    }

    private fun ascii(
        data: ByteArray,
        offset: Int,
        length: Int
    ): String {
        return String(
            data,
            offset,
            length,
            Charsets.US_ASCII
        ).trim()
    }

    private fun unsignedInt(
        data: ByteArray,
        offset: Int
    ): Long {
        return ByteBuffer.wrap(data, offset, 4)
            .order(ByteOrder.BIG_ENDIAN)
            .int
            .toLong() and 0xFFFFFFFFL
    }
}
