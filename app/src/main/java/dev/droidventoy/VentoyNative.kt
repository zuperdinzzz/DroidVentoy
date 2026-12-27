package dev.droidventoy

fun interface StreamSource {
    fun readChunk(buffer: ByteArray): Int
}

object VentoyNative {
    init { System.loadLibrary("droidventoy_core") }

    external fun nativeInspectDevice(device: UsbBlockDevice): String
    external fun nativeInstallVentoy(
        device: UsbBlockDevice,
        totalSectors: Long,
        useGpt: Boolean,
        align4k: Boolean,
        reservedMb: Long,
        label: String,
        bootImg: ByteArray,
        coreImg: ByteArray,
        efiImg: ByteArray
    ): Int

    external fun nativeUpdateVentoy(
        device: UsbBlockDevice,
        useGpt: Boolean,
        part2StartLba: Long,
        bootImg: ByteArray,
        coreImg: ByteArray,
        efiImg: ByteArray
    ): Int

    external fun nativeClearVentoy(device: UsbBlockDevice, totalSectors: Long, label: String): Int
    external fun nativeListVentoyFiles(device: UsbBlockDevice): String
    external fun nativeWriteVentoyFile(device: UsbBlockDevice, filename: String, fileSize: Long, source: StreamSource): Int
    external fun nativeDeleteVentoyFile(device: UsbBlockDevice, filename: String): Int
}
