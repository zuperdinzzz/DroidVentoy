package dev.droidventoy

import android.hardware.usb.*
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class UsbDeviceSummary(
    val usbDevice: UsbDevice,
    val vendorProduct: String,
    val totalSectors: Long,
    val sectorSize: Int,
    val capacityGb: Double,
    val blockDevice: UsbBlockDevice
)

class UsbBlockDevice(
    private val connection: UsbDeviceConnection,
    private val epIn: UsbEndpoint,
    private val epOut: UsbEndpoint,
    val sectorSize: Int,
    val totalSectors: Long
) {
    private var tag = 1

    @Synchronized
    fun readSectors(lba: Long, sectorCount: Int): ByteArray {
        val len = sectorCount * sectorSize
        val cdb = ByteArray(16).apply {
            this[0] = 0x28
            putU32(this, 2, lba); putU16(this, 7, sectorCount)
        }
        sendCbw(cdb, 10, len, true)
        val out = ByteArray(len)
        var off = 0
        while (off < len) {
            val chunk = minOf(16384, len - off)
            val tmp = ByteArray(chunk)
            val r = connection.bulkTransfer(epIn, tmp, chunk, 10_000)
            if (r <= 0) error("USB READ(10) gagal LBA $lba")
            System.arraycopy(tmp, 0, out, off, r)
            off += r
        }
        readCsw()
        return out
    }

    @Synchronized
    fun writeSectors(lba: Long, data: ByteArray) {
        var curLba = lba
        var off = 0
        val maxSec = 128
        while (off < data.size) {
            val cnt = minOf(maxSec, (data.size - off) / sectorSize)
            val chunkLen = cnt * sectorSize
            val cdb = ByteArray(16).apply {
                this[0] = 0x2A
                putU32(this, 2, curLba); putU16(this, 7, cnt)
            }
            sendCbw(cdb, 10, chunkLen, false)
            var sent = 0
            while (sent < chunkLen) {
                val slice = minOf(16384, chunkLen - sent)
                val tmp = data.copyOfRange(off + sent, off + sent + slice)
                val w = connection.bulkTransfer(epOut, tmp, slice, 15_000)
                if (w <= 0) error("USB WRITE(10) gagal LBA $curLba")
                sent += w
            }
            readCsw()
            curLba += cnt
            off += chunkLen
        }
    }

    @Synchronized
    fun syncCache() {
        sendCbw(ByteArray(16).apply { this[0] = 0x35 }, 10, 0, false)
        readCsw()
    }

    private fun sendCbw(cdb: ByteArray, cdbLen: Int, dataLen: Int, dirIn: Boolean) {
        val cbw = ByteBuffer.allocate(31).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(0x43425355); putInt(tag++); putInt(dataLen)
            put(if (dirIn) 0x80.toByte() else 0x00.toByte()); put(0); put(cdbLen.toByte())
            put(cdb, 0, 16)
        }.array()
        if (connection.bulkTransfer(epOut, cbw, 31, 5_000) != 31) error("CBW gagal")
    }

    private fun readCsw() {
        val csw = ByteArray(13)
        if (connection.bulkTransfer(epIn, csw, 13, 10_000) != 13) error("CSW gagal")
        if (csw[12].toInt() != 0) error("SCSI error status=${csw[12]}")
    }

    companion object {
        fun open(manager: UsbManager, device: UsbDevice): UsbDeviceSummary? {
            val intf = (0 until device.interfaceCount).map { device.getInterface(it) }
                .firstOrNull { it.interfaceClass == UsbConstants.USB_CLASS_MASS_STORAGE } ?: return null
            var epIn: UsbEndpoint? = null
            var epOut: UsbEndpoint? = null
            for (i in 0 until intf.endpointCount) {
                val ep = intf.getEndpoint(i)
                if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK) {
                    if (ep.direction == UsbConstants.USB_DIR_IN) epIn = ep else epOut = ep
                }
            }
            if (epIn == null || epOut == null) return null
            val conn = manager.openDevice(device) ?: return null
            if (!conn.claimInterface(intf, true)) return null

            val tmpDev = UsbBlockDevice(conn, epIn, epOut, 512, 0)
            val cap = ByteArray(8)
            val cdb = ByteArray(16).apply { this[0] = 0x25 }
            tmpDev.sendCbw(cdb, 10, 8, true)
            conn.bulkTransfer(epIn, cap, 8, 5_000)
            tmpDev.readCsw()

            val bb = ByteBuffer.wrap(cap).order(ByteOrder.BIG_ENDIAN)
            val lastLba = bb.getInt(0).toLong() and 0xFFFFFFFFL
            val secSz = bb.getInt(4)
            val totalSec = lastLba + 1
            val gb = (totalSec * secSz) / (1024.0 * 1024.0 * 1024.0)
            val dev = UsbBlockDevice(conn, epIn, epOut, secSz, totalSec)
            val name = device.productName ?: "USB Storage"
            return UsbDeviceSummary(device, name, totalSec, secSz, gb, dev)
        }

        private fun putU32(b: ByteArray, o: Int, v: Long) {
            b[o] = (v ushr 24).toByte(); b[o+1] = (v ushr 16).toByte()
            b[o+2] = (v ushr 8).toByte(); b[o+3] = v.toByte()
        }
        private fun putU16(b: ByteArray, o: Int, v: Int) {
            b[o] = (v ushr 8).toByte(); b[o+1] = v.toByte()
        }
    }
}
