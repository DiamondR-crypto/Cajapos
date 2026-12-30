package com.example.utils

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothSocket
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.data.local.PreferencesManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

enum class PrinterConnectionType(val id: String, val title: String, val description: String) {
    BLE_FUNPRINT("BLE_FUNPRINT", "Bluetooth BLE (Fun Print / MX06 / C9)", "Mini impresoras portátiles 384px"),
    BLUETOOTH_CLASSIC("BLUETOOTH_CLASSIC", "Bluetooth Clásico (ESC/POS 58/80mm)", "Impresoras térmicas estándar emparejadas"),
    USB("USB", "Impresora USB (Cable OTG)", "Impresoras térmicas de mostrador 58mm / 80mm")
}

enum class PaperWidthOption(val id: String, val label: String, val widthPx: Int, val charsPerLine: Int) {
    WIDTH_58MM("58mm", "58 mm (Estándar / Portátil)", 384, 32),
    WIDTH_80MM("80mm", "80 mm (Mostrador / Ancho)", 576, 48)
}

data class DiscoveredPrinterDevice(
    val connectionType: PrinterConnectionType,
    val name: String,
    val addressOrId: String,
    val details: String,
    val isLikelyPrinter: Boolean,
    val rssi: Int = 0,
    val usbVendorId: Int = -1,
    val usbProductId: Int = -1,
    val usbDevice: UsbDevice? = null,
    val bluetoothDevice: BluetoothDevice? = null
)

/**
 * Gestor Universal de Impresión Térmica para POS:
 * 1. Bluetooth Low Energy (BLE - Fun Print protocol MX06, GB01, C9)
 * 2. Bluetooth Clásico (ESC/POS SPP - RFCOMM 58mm / 80mm)
 * 3. USB OTG (ESC/POS Bulk Transfer 58mm / 80mm)
 */
class ThermalPrinterManager(private val context: Context) {

    companion object {
        // --- Protocolo MXW01 (jeremy46231/MXW01-catprinter) ---
        /** Servicio principal de la impresora; en algunos equipos aparece como AF30. */
        val SERVICE_UUID_MXW01: UUID = UUID.fromString("0000ae30-0000-1000-8000-00805f9b34fb")
        val SERVICE_UUID_MXW01_ALT: UUID = UUID.fromString("0000af30-0000-1000-8000-00805f9b34fb")
        /** AE01: comandos de control. */
        val CHAR_CONTROL_MXW01: UUID = UUID.fromString("0000ae01-0000-1000-8000-00805f9b34fb")
        /** AE02: avisos y acuses de la impresora. */
        val CHAR_NOTIFY_MXW01: UUID = UUID.fromString("0000ae02-0000-1000-8000-00805f9b34fb")
        /** AE03: datos de imagen. */
        val CHAR_DATA_MXW01: UUID = UUID.fromString("0000ae03-0000-1000-8000-00805f9b34fb")

        /** Ancho del cabezal y bytes por linea. */
        const val ANCHO_MXW01_PX = 384
        const val BYTES_POR_LINEA = ANCHO_MXW01_PX / 8
        /** El protocolo pide rellenar el buffer hasta 90 lineas como minimo. */
        const val MIN_BYTES_DATOS_MXW01 = 90 * BYTES_POR_LINEA
        /** Intensidad recomendada por el protocolo. */
        const val INTENSIDAD_MXW01 = 0x5D.toByte()
        /** Los datos van de a una linea (48 bytes) por escritura. */
        const val TROZO_DATOS_MXW01 = BYTES_POR_LINEA
        const val PAUSA_ENTRE_TROZOS_MS = 15L
        const val ESPERA_NOTIFICACION_MS = 7000L
        /** Espera del acuse del sistema por cada escritura GATT. */
        const val ACUSE_ESCRITURA_MS = 2000L
        /** MTU que se pide: tiene que entrar una linea de 48 bytes en un solo paquete. */
        const val MTU_PEDIDO = 247
        const val ESPERA_FIN_BASE_MS = 15000L
        const val ESPERA_FIN_MAXIMA_MS = 120000L
        const val LINEAS_POR_SEGUNDO = 15.0

        const val CMD_ESTADO_MXW01 = 0xA1
        const val CMD_INTENSIDAD_MXW01 = 0xA2
        const val CMD_IMPRIMIR_MXW01 = 0xA9
        const val CMD_FIN_MXW01 = 0xAA
        const val CMD_VACIAR_MXW01 = 0xAD
        const val MODO_MONOCROMO_MXW01 = 0x00.toByte()
        const val UMBRAL_NEGRO_MXW01 = 160

        /**
         * Trama de comando: [0x22 0x21 cmd 0x00 len_lo len_hi carga... crc8 carga 0xFF].
         * El CRC va solo sobre la carga.
         */
        fun buildMxw01Command(comando: Int, carga: ByteArray): ByteArray {
            val trama = ByteArray(6 + carga.size + 2)
            trama[0] = 0x22
            trama[1] = 0x21
            trama[2] = (comando and 0xFF).toByte()
            trama[3] = 0x00
            trama[4] = (carga.size and 0xFF).toByte()
            trama[5] = ((carga.size shr 8) and 0xFF).toByte()
            System.arraycopy(carga, 0, trama, 6, carga.size)
            trama[6 + carga.size] = calculateCrc8(carga)
            trama[6 + carga.size + 1] = 0xFF.toByte()
            return trama
        }

        /**
         * Convierte el ticket a los datos que espera la impresora: 384 px de ancho, un bit por
         * pixel con el bit menos significativo a la izquierda, y relleno hasta 4320 bytes.
         */
        fun encodeImageMxw01(bitmap: Bitmap): ByteArray {
            val escalado = if (bitmap.width != ANCHO_MXW01_PX) {
                val alto = (bitmap.height * (ANCHO_MXW01_PX.toFloat() / bitmap.width))
                    .toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(bitmap, ANCHO_MXW01_PX, alto, true)
            } else {
                bitmap
            }

            val ancho = escalado.width
            val alto = escalado.height
            val pixeles = IntArray(ancho * alto)
            escalado.getPixels(pixeles, 0, ancho, 0, 0, ancho, alto)

            val datos = ByteArray(alto * BYTES_POR_LINEA)
            for (y in 0 until alto) {
                for (x in 0 until ancho) {
                    val pixel = pixeles[y * ancho + x]
                    val luminancia = (
                        0.299 * ((pixel shr 16) and 0xFF) +
                            0.587 * ((pixel shr 8) and 0xFF) +
                            0.114 * (pixel and 0xFF)
                        ).toInt()
                    if (luminancia < UMBRAL_NEGRO_MXW01) {
                        val indice = y * BYTES_POR_LINEA + (x / 8)
                        val bit = x % 8 // el bit 0 es el pixel de la izquierda
                        datos[indice] = (datos[indice].toInt() or (1 shl bit)).toByte()
                    }
                }
            }

            return if (datos.size < MIN_BYTES_DATOS_MXW01) {
                datos + ByteArray(MIN_BYTES_DATOS_MXW01 - datos.size)
            } else {
                datos
            }
        }
        private const val TAG = "ThermalPrinterManager"
        const val ACTION_USB_PERMISSION = "com.example.pos.USB_PERMISSION"

        // UUID estándar SPP (Serial Port Profile) para Bluetooth Clásico ESC/POS
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

        // UUIDs para BLE Fun Print
        private val CRC8_TABLE = intArrayOf(
            0x00, 0x07, 0x0e, 0x09, 0x1c, 0x1b, 0x12, 0x15, 0x38, 0x3f, 0x36, 0x31, 0x24, 0x23, 0x2a, 0x2d,
            0x70, 0x77, 0x7e, 0x79, 0x6c, 0x6b, 0x62, 0x65, 0x48, 0x4f, 0x46, 0x41, 0x54, 0x53, 0x5a, 0x5d,
            0xe0, 0xe7, 0xee, 0xe9, 0xfc, 0xfb, 0xf2, 0xf5, 0xd8, 0xdf, 0xd6, 0xd1, 0xc4, 0xc3, 0xca, 0xcd,
            0x90, 0x97, 0x9e, 0x99, 0x8c, 0x8b, 0x82, 0x85, 0xa8, 0xaf, 0xa6, 0xa1, 0xb4, 0xb3, 0xba, 0xbd,
            0xc7, 0xc0, 0xc9, 0xce, 0xdb, 0xdc, 0xd5, 0xd2, 0xff, 0xf8, 0xf1, 0xf6, 0xe3, 0xe4, 0xed, 0xea,
            0xb7, 0xb0, 0xb9, 0xbe, 0xab, 0xac, 0xa5, 0xa2, 0x8f, 0x88, 0x81, 0x86, 0x93, 0x94, 0x9d, 0x9a,
            0x27, 0x20, 0x29, 0x2e, 0x3b, 0x3c, 0x35, 0x32, 0x1f, 0x18, 0x11, 0x16, 0x03, 0x04, 0x0d, 0x0a,
            0x57, 0x50, 0x59, 0x5e, 0x4b, 0x4c, 0x45, 0x42, 0x6f, 0x68, 0x61, 0x66, 0x73, 0x74, 0x7d, 0x7a,
            0x89, 0x8e, 0x87, 0x80, 0x95, 0x92, 0x9b, 0x9c, 0xb1, 0xb6, 0xbf, 0xb8, 0xad, 0xaa, 0xa3, 0xa4,
            0xf9, 0xfe, 0xf7, 0xf0, 0xe5, 0xe2, 0xeb, 0xec, 0xc1, 0xc6, 0xcf, 0xc8, 0xdd, 0xda, 0xd3, 0xd4,
            0x69, 0x6e, 0x67, 0x60, 0x75, 0x72, 0x7b, 0x7c, 0x51, 0x56, 0x5f, 0x58, 0x4d, 0x4a, 0x43, 0x44,
            0x19, 0x1e, 0x17, 0x10, 0x05, 0x02, 0x0b, 0x0c, 0x21, 0x26, 0x2f, 0x28, 0x3d, 0x3a, 0x33, 0x34,
            0x4e, 0x49, 0x40, 0x47, 0x52, 0x55, 0x5c, 0x5b, 0x76, 0x71, 0x78, 0x7f, 0x6a, 0x6d, 0x64, 0x63,
            0x3e, 0x39, 0x30, 0x37, 0x22, 0x25, 0x2c, 0x2b, 0x06, 0x01, 0x08, 0x0f, 0x1a, 0x1d, 0x14, 0x13,
            0xae, 0xa9, 0xa0, 0xa7, 0xb2, 0xb5, 0xbc, 0xbb, 0x96, 0x91, 0x98, 0x9f, 0x8a, 0x8d, 0x84, 0x83,
            0xde, 0xd9, 0xd0, 0xd7, 0xc2, 0xc5, 0xcc, 0xcb, 0xe6, 0xe1, 0xe8, 0xef, 0xfa, 0xfd, 0xf4, 0xf3
        )

        fun calculateCrc8(data: ByteArray): Byte {
            var crc = 0
            for (b in data) {
                crc = CRC8_TABLE[(crc xor (b.toInt() and 0xFF)) and 0xFF]
            }
            return (crc and 0xFF).toByte()
        }

    }

    private val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter? get() = bluetoothManager?.adapter
    private val usbManager = context.getSystemService(Context.USB_SERVICE) as? UsbManager

    private val _isScanning = MutableStateFlow(false)
    val isScanning = _isScanning.asStateFlow()

    private val _discoveredDevices = MutableStateFlow<List<DiscoveredPrinterDevice>>(emptyList())
    val discoveredDevices = _discoveredDevices.asStateFlow()

    private val knownPrintersMap = mutableMapOf<String, DiscoveredPrinterDevice>()

    // BLE Scan Callback
    private val bleScanCallback = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device ?: return
            val name = (device.name ?: result.scanRecord?.deviceName ?: "").trim()
            val address = device.address

            val isLikely = isPrinterDeviceName(name)
            val displayName = name.ifBlank { "Dispositivo BLE ($address)" }

            val item = DiscoveredPrinterDevice(
                connectionType = PrinterConnectionType.BLE_FUNPRINT,
                name = displayName,
                addressOrId = address,
                details = "BLE • Señal: ${result.rssi} dBm",
                isLikelyPrinter = isLikely,
                rssi = result.rssi,
                bluetoothDevice = device
            )

            knownPrintersMap["BLE_$address"] = item
            _discoveredDevices.value = knownPrintersMap.values.sortedWith(
                compareByDescending<DiscoveredPrinterDevice> { it.isLikelyPrinter }
                    .thenByDescending { it.rssi }
            )
        }

        override fun onScanFailed(errorCode: Int) {
            Log.e(TAG, "BLE Scan falló con código: $errorCode")
            _isScanning.value = false
        }
    }

    fun hasBluetoothPermissions(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED &&
                    ContextCompat.checkSelfPermission(context, android.Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                    ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        }
    }

    /**
     * Escanea e identifica impresoras en todas las vías disponibles:
     * 1. USB conectados físicamente
     * 2. Bluetooth Clásico emparejados (Bonded)
     * 3. Bluetooth BLE activos en el entorno
     */
    @SuppressLint("MissingPermission")
    fun startScan(targetType: PrinterConnectionType? = null) {
        knownPrintersMap.clear()
        _discoveredDevices.value = emptyList()

        // 1. Detección USB OTG
        scanUsbDevices()

        // 2. Detección Bluetooth Clásico (Emparejados en el sistema)
        if (hasBluetoothPermissions() && bluetoothAdapter?.isEnabled == true) {
            try {
                bluetoothAdapter?.bondedDevices?.forEach { dev ->
                    val name = dev.name ?: "Dispositivo Bluetooth"
                    val isLikely = isPrinterDeviceName(name)
                    val item = DiscoveredPrinterDevice(
                        connectionType = PrinterConnectionType.BLUETOOTH_CLASSIC,
                        name = name,
                        addressOrId = dev.address,
                        details = "Bluetooth Clásico (Emparejado)",
                        isLikelyPrinter = isLikely,
                        rssi = -50,
                        bluetoothDevice = dev
                    )
                    knownPrintersMap["BT_${dev.address}"] = item
                }
            } catch (e: Exception) {
                Log.w(TAG, "Error listando dispositivos emparejados: ${e.message}")
            }
        }

        // 3. Detección BLE activa
        if (hasBluetoothPermissions() && bluetoothAdapter?.isEnabled == true) {
            val scanner = bluetoothAdapter?.bluetoothLeScanner
            if (scanner != null) {
                _isScanning.value = true
                val settings = ScanSettings.Builder()
                    .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                    .build()
                try {
                    scanner.startScan(null, settings, bleScanCallback)
                } catch (e: Exception) {
                    Log.e(TAG, "Error al iniciar BLE Scan: ${e.message}")
                    _isScanning.value = false
                }
            }
        }

        _discoveredDevices.value = knownPrintersMap.values.sortedWith(
            compareByDescending<DiscoveredPrinterDevice> { it.isLikelyPrinter }
                .thenBy { it.connectionType.ordinal }
        )
    }

    /**
     * Escanea dispositivos USB conectados directamente por cable OTG
     */
    fun scanUsbDevices() {
        val mgr = usbManager ?: return
        try {
            val deviceList = mgr.deviceList
            for ((_, device) in deviceList) {
                val isPrinter = isUsbPrinter(device)
                val vendorName = device.manufacturerName ?: "Dispositivo USB"
                val prodName = device.productName ?: "Impresora Térmica USB"
                val displayName = "$prodName ($vendorName)"

                val item = DiscoveredPrinterDevice(
                    connectionType = PrinterConnectionType.USB,
                    name = displayName,
                    addressOrId = "USB_${device.vendorId}_${device.productId}",
                    details = "USB OTG • VID: ${device.vendorId} PID: ${device.productId}",
                    isLikelyPrinter = isPrinter,
                    usbVendorId = device.vendorId,
                    usbProductId = device.productId,
                    usbDevice = device
                )
                knownPrintersMap["USB_${device.deviceId}"] = item
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error escaneando USB: ${e.message}")
        }
    }

    @SuppressLint("MissingPermission")
    fun stopScan() {
        if (_isScanning.value) {
            try {
                bluetoothAdapter?.bluetoothLeScanner?.stopScan(bleScanCallback)
            } catch (e: Exception) {
                Log.e(TAG, "Error deteniendo scan: ${e.message}")
            }
            _isScanning.value = false
        }
    }

    private fun isUsbPrinter(device: UsbDevice): Boolean {
        // USB Class 7 = Printer
        for (i in 0 until device.interfaceCount) {
            val intf = device.getInterface(i)
            if (intf.interfaceClass == UsbConstants.USB_CLASS_PRINTER ||
                intf.interfaceClass == UsbConstants.USB_CLASS_COMM ||
                intf.interfaceClass == UsbConstants.USB_CLASS_CDC_DATA ||
                intf.interfaceClass == UsbConstants.USB_CLASS_PER_INTERFACE ||
                intf.interfaceClass == UsbConstants.USB_CLASS_VENDOR_SPEC) {
                return true
            }
        }
        val name = ((device.productName ?: "") + " " + (device.manufacturerName ?: "")).lowercase()
        return isPrinterDeviceName(name)
    }

    private fun isPrinterDeviceName(name: String): Boolean {
        val lower = name.lowercase(Locale.ROOT)
        return lower.contains("print") ||
                lower.contains("mx0") ||
                lower.contains("gb0") ||
                lower.contains("pos") ||
                lower.contains("c9") ||
                lower.contains("c15") ||
                lower.contains("c19") ||
                lower.contains("mpt") ||
                lower.contains("mtp") ||
                lower.contains("rp") ||
                lower.contains("xp") ||
                lower.contains("epson") ||
                lower.contains("zebra") ||
                lower.contains("bixolon") ||
                lower.contains("cat") ||
                lower.contains("thermal") ||
                lower.contains("bluetooth printer") ||
                lower.contains("58") ||
                lower.contains("80")
    }

    // =========================================================================
    // CONVERSIÓN DE BITMAP A PROTOCOLOS TÉRMICOS (FUN PRINT Y ESC/POS)
    // =========================================================================

    /**
     * Convierte un bitmap en bytes monocromáticos de 1 bit por pixel.
     * Si invert = true, 1 = negro (imprimir) y 0 = blanco.
     */
    fun convertBitmapTo1BitMono(bitmap: Bitmap, targetWidth: Int): Pair<ByteArray, Int> {
        val height = bitmap.height
        val bytesPerRow = targetWidth / 8
        val monoBytes = ByteArray(bytesPerRow * height)

        val threshold = 180 // Umbral de binarización térmica

        for (y in 0 until height) {
            for (x in 0 until targetWidth) {
                val pixel = if (x < bitmap.width) bitmap.getPixel(x, y) else Color.WHITE
                val r = Color.red(pixel)
                val g = Color.green(pixel)
                val b = Color.blue(pixel)
                val luminance = (0.299 * r + 0.587 * g + 0.114 * b).toInt()

                val isBlack = luminance < threshold
                if (isBlack) {
                    val byteIndex = y * bytesPerRow + (x / 8)
                    val bitPos = 7 - (x % 8)
                    monoBytes[byteIndex] = (monoBytes[byteIndex].toInt() or (1 shl bitPos)).toByte()
                }
            }
        }

        return Pair(monoBytes, height)
    }

    /**
     * Convierte Bitmap a comando estándar ESC/POS Raster (GS v 0) compatible con 58mm y 80mm.
     */
    fun convertBitmapToEscPosRaster(bitmap: Bitmap, widthPx: Int): ByteArray {
        val (monoData, height) = convertBitmapTo1BitMono(bitmap, widthPx)
        val bytesPerRow = widthPx / 8

        val xL = (bytesPerRow and 0xFF).toByte()
        val xH = ((bytesPerRow shr 8) and 0xFF).toByte()
        val yL = (height and 0xFF).toByte()
        val yH = ((height shr 8) and 0xFF).toByte()

        // Encabezado GS v 0 (Raster bit image normal mode: 0)
        val header = byteArrayOf(
            0x1B, 0x40, // ESC @ (Initialize printer)
            0x1B, 0x61, 0x01, // ESC a 1 (Align Center)
            0x1D, 0x76, 0x30, 0x00, xL, xH, yL, yH
        )

        // Pie de impresión: avance de papel y corte automático si la impresora lo soporta
        val footer = byteArrayOf(
            0x1B, 0x64, 0x04, // ESC d 4 (Feed 4 lines)
            0x1D, 0x56, 0x42, 0x00 // GS V 66 0 (Cut paper feed)
        )

        return header + monoData + footer
    }

    // =========================================================================
    // IMPRESIÓN UNIVERSAL (DISPATCHER)
    // =========================================================================

    suspend fun printUniversal(
        prefs: PreferencesManager,
        bitmap: Bitmap,
        onStatus: ((String) -> Unit)? = null
    ): Result<Unit> {
        val connTypeStr = prefs.printerConnectionType
        val paperWidthStr = prefs.printerPaperWidth
        val paperWidth = if (paperWidthStr.contains("80")) PaperWidthOption.WIDTH_80MM else PaperWidthOption.WIDTH_58MM

        val connType = try {
            PrinterConnectionType.valueOf(connTypeStr)
        } catch (e: Exception) {
            if (prefs.printerUsbVendorId != -1) PrinterConnectionType.USB
            else PrinterConnectionType.BLE_FUNPRINT
        }

        return when (connType) {
            PrinterConnectionType.BLE_FUNPRINT -> {
                val mac = prefs.printerMacAddress.trim()
                if (mac.isBlank()) {
                    Result.failure(Exception("No se ha configurado la dirección MAC de la impresora BLE"))
                } else {
                    printBleImage(mac, bitmap, onStatus)
                }
            }
            PrinterConnectionType.BLUETOOTH_CLASSIC -> {
                val mac = prefs.printerMacAddress.trim()
                if (mac.isBlank()) {
                    Result.failure(Exception("No se ha configurado la impresora Bluetooth Clásico"))
                } else {
                    val payload = convertBitmapToEscPosRaster(bitmap, paperWidth.widthPx)
                    printBluetoothClassicPayload(mac, payload, onStatus)
                }
            }
            PrinterConnectionType.USB -> {
                val payload = convertBitmapToEscPosRaster(bitmap, paperWidth.widthPx)
                printUsbPayload(prefs.printerUsbVendorId, prefs.printerUsbProductId, payload, onStatus)
            }
        }
    }

    suspend fun printFiscalCommands(
        prefs: PreferencesManager,
        fiscalPayload: ByteArray,
        onStatus: ((String) -> Unit)? = null
    ): Result<Unit> {
        val connTypeStr = prefs.printerConnectionType
        val connType = try {
            PrinterConnectionType.valueOf(connTypeStr)
        } catch (e: Exception) {
            if (prefs.printerUsbVendorId != -1) PrinterConnectionType.USB
            else PrinterConnectionType.BLUETOOTH_CLASSIC
        }

        return when (connType) {
            PrinterConnectionType.BLUETOOTH_CLASSIC -> {
                val mac = prefs.printerMacAddress.trim()
                if (mac.isBlank()) {
                    Result.failure(Exception("No se configuró la dirección MAC de la impresora fiscal Bluetooth"))
                } else {
                    printBluetoothClassicPayload(mac, fiscalPayload, onStatus)
                }
            }
            PrinterConnectionType.USB -> {
                printUsbPayload(prefs.printerUsbVendorId, prefs.printerUsbProductId, fiscalPayload, onStatus)
            }
            else -> {
                val mac = prefs.printerMacAddress.trim()
                if (mac.isNotBlank()) printBluetoothClassicPayload(mac, fiscalPayload, onStatus)
                else printUsbPayload(prefs.printerUsbVendorId, prefs.printerUsbProductId, fiscalPayload, onStatus)
            }
        }
    }

    // =========================================================================
    // IMPRESIÓN BLUETOOTH CLÁSICO (SPP / ESC/POS)
    // =========================================================================

    @SuppressLint("MissingPermission")
    suspend fun printBluetoothClassicPayload(
        macAddress: String,
        payload: ByteArray,
        onStatus: ((String) -> Unit)? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!hasBluetoothPermissions()) {
            return@withContext Result.failure(Exception("Permisos de Bluetooth no concedidos"))
        }

        val adapter = bluetoothAdapter ?: return@withContext Result.failure(Exception("Adaptador Bluetooth no disponible"))
        if (!adapter.isEnabled) {
            return@withContext Result.failure(Exception("El Bluetooth está apagado"))
        }

        var socket: BluetoothSocket? = null
        try {
            onStatus?.invoke("Buscando dispositivo Bluetooth...")
            val device = adapter.getRemoteDevice(macAddress)
                ?: return@withContext Result.failure(Exception("Dispositivo con MAC $macAddress no encontrado"))

            onStatus?.invoke("Conectando con ${device.name ?: "Impresora"}...")
            // Intento con SPP UUID estándar
            socket = try {
                device.createRfcommSocketToServiceRecord(SPP_UUID)
            } catch (e: Exception) {
                // Fallback de reflexión si el método estándar falla en ciertos chipsets Android
                val m = device.javaClass.getMethod("createRfcommSocket", Int::class.javaPrimitiveType)
                m.invoke(device, 1) as BluetoothSocket
            }

            // Cancelar discovery para acelerar la conexión y reducir latencia
            try {
                adapter.cancelDiscovery()
            } catch (_: Exception) {}

            socket.connect()

            onStatus?.invoke("Enviando factura (${payload.size} bytes)...")
            val outputStream: OutputStream = socket.outputStream

            // Transmisión en bloques de 512 bytes para evitar saturar el buffer serial
            val chunkSize = 512
            var offset = 0
            while (offset < payload.size) {
                val len = minOf(chunkSize, payload.size - offset)
                outputStream.write(payload, offset, len)
                outputStream.flush()
                offset += len
                delay(15)
            }

            // Pausa breve para que el cabezal térmico complete la tracción
            delay(150)
            onStatus?.invoke("¡Impresión finalizada!")
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "Error en Bluetooth Clásico: ${e.message}", e)
            Result.failure(Exception("Error al conectar e imprimir por Bluetooth: ${e.message}"))
        } finally {
            try {
                socket?.close()
            } catch (_: Exception) {}
        }
    }

    // =========================================================================
    // IMPRESIÓN USB OTG (ESC/POS)
    // =========================================================================

    suspend fun printUsbPayload(
        targetVendorId: Int,
        targetProductId: Int,
        payload: ByteArray,
        onStatus: ((String) -> Unit)? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val mgr = usbManager ?: return@withContext Result.failure(Exception("USB Manager no disponible en este dispositivo"))
        val deviceList = mgr.deviceList

        if (deviceList.isEmpty()) {
            return@withContext Result.failure(Exception("No hay ningún dispositivo USB conectado al teléfono"))
        }

        // Buscar dispositivo por VID/PID o tomar la primera impresora detectada
        val targetDevice: UsbDevice = if (targetVendorId != -1 && targetProductId != -1) {
            deviceList.values.firstOrNull { it.vendorId == targetVendorId && it.productId == targetProductId }
                ?: deviceList.values.firstOrNull { isUsbPrinter(it) }
                ?: deviceList.values.first()
        } else {
            deviceList.values.firstOrNull { isUsbPrinter(it) } ?: deviceList.values.first()
        }

        if (!mgr.hasPermission(targetDevice)) {
            return@withContext Result.failure(Exception("Permiso USB no otorgado para ${targetDevice.productName ?: "Impresora USB"}. Desconecte y vuelva a conectar el cable OTG."))
        }

        onStatus?.invoke("Conectando con impresora USB...")

        var connection: UsbDeviceConnection? = null
        var usbInterface: UsbInterface? = null
        var endpointOut: UsbEndpoint? = null

        try {
            // Localizar interfaz y Endpoint OUT (Bulk)
            for (i in 0 until targetDevice.interfaceCount) {
                val intf = targetDevice.getInterface(i)
                for (j in 0 until intf.endpointCount) {
                    val ep = intf.getEndpoint(j)
                    if (ep.direction == UsbConstants.USB_DIR_OUT && ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK) {
                        usbInterface = intf
                        endpointOut = ep
                        break
                    }
                }
                if (endpointOut != null) break
            }

            if (usbInterface == null || endpointOut == null) {
                // Fallback: intentar primer endpoint out disponible
                val intf = targetDevice.getInterface(0)
                usbInterface = intf
                endpointOut = (0 until intf.endpointCount).map { intf.getEndpoint(it) }
                    .firstOrNull { it.direction == UsbConstants.USB_DIR_OUT }
            }

            if (usbInterface == null || endpointOut == null) {
                return@withContext Result.failure(Exception("No se encontró canal de salida (Bulk OUT) en la impresora USB"))
            }

            connection = mgr.openDevice(targetDevice)
                ?: return@withContext Result.failure(Exception("No se pudo abrir la conexión con la impresora USB"))

            if (!connection.claimInterface(usbInterface, true)) {
                return@withContext Result.failure(Exception("No se pudo reclamar la interfaz de la impresora USB"))
            }

            onStatus?.invoke("Transmitiendo ticket a USB (${payload.size} bytes)...")

            // Transmisión en bloques de 1024 bytes
            val chunkSize = 1024
            var offset = 0
            while (offset < payload.size) {
                val len = minOf(chunkSize, payload.size - offset)
                val chunk = ByteArray(len)
                System.arraycopy(payload, offset, chunk, 0, len)
                val sent = connection.bulkTransfer(endpointOut, chunk, len, 5000)
                if (sent < 0) {
                    return@withContext Result.failure(Exception("Error durante la transferencia USB (código: $sent)"))
                }
                offset += len
            }

            delay(150)
            onStatus?.invoke("¡Impresión finalizada!")
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "Error imprimiendo por USB: ${e.message}", e)
            Result.failure(Exception("Error al imprimir por USB: ${e.message}"))
        } finally {
            try {
                if (usbInterface != null) connection?.releaseInterface(usbInterface)
                connection?.close()
            } catch (_: Exception) {}
        }
    }

    // =========================================================================
    // IMPRESIÓN BLE FUN PRINT (MX06 / GB01 / C9 / POS)
    // =========================================================================

    /**
     * Imprime un ticket en la MXW01 siguiendo el protocolo del repositorio de referencia
     * (jeremy46231/MXW01-catprinter, PROTOCOL.md y catprinter/ble.py).
     *
     * Secuencia: notificaciones -> intensidad (A2) -> estado (A1) -> pedido de impresion (A9)
     * -> datos de imagen por AE03 en trozos de 48 bytes -> vaciado (AD) -> espera del fin (AA).
     */
    @SuppressLint("MissingPermission")
    suspend fun printBleImage(
        macAddress: String,
        bitmap: Bitmap,
        onStatus: ((String) -> Unit)? = null
    ): Result<Unit> {
        val datos = encodeImageMxw01(bitmap)
        return imprimirMxw01(macAddress, datos, onStatus)
    }

    /**
     * Manda a imprimir un buffer de imagen ya codificado (48 bytes por linea, 384 px de ancho).
     * Se conserva para no romper llamadas existentes.
     */
    @SuppressLint("MissingPermission")
    suspend fun printBlePayload(
        macAddress: String,
        payload: ByteArray,
        onStatus: ((String) -> Unit)? = null
    ): Result<Unit> = imprimirMxw01(macAddress, payload, onStatus)

    private class NotificacionMxw01(val comando: Int, val carga: ByteArray)

    @SuppressLint("MissingPermission")
    private suspend fun imprimirMxw01(
        macAddress: String,
        datosImagen: ByteArray,
        onStatus: ((String) -> Unit)? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!hasBluetoothPermissions()) {
            return@withContext Result.failure(Exception("Permisos de Bluetooth no concedidos"))
        }

        val adapter = bluetoothAdapter ?: return@withContext Result.failure(Exception("Bluetooth no disponible"))
        if (!adapter.isEnabled) {
            return@withContext Result.failure(Exception("El Bluetooth está apagado"))
        }
        if (datosImagen.isEmpty() || datosImagen.size % BYTES_POR_LINEA != 0) {
            return@withContext Result.failure(
                Exception("Los datos de la imagen no están en el formato de la impresora (48 bytes por línea).")
            )
        }

        onStatus?.invoke("Conectando con impresora BLE...")

        val notificaciones = Channel<NotificacionMxw01>(Channel.UNLIMITED)
        // Resultado de cada escritura (onCharacteristicWrite): Android no deja otra operacion
        // pendiente hasta que la anterior termina.
        val acuses = Channel<Int>(Channel.UNLIMITED)
        // Los avisos se activan escribiendo el descriptor; hasta que eso termina, cualquier
        // otra escritura la rechaza el sistema. Antes se mandaba el A2 ahi mismo y por eso
        // el telefono contestaba "rechazo" sin que la impresora hubiera visto nada.
        val avisosListos = CompletableDeferred<Boolean>()
        // La impresora trata cada paquete recibido como una linea de 48 bytes: si el telefono
        // parte esa escritura en dos (MTU chico), la imagen se corre y el ticket sale encimado.
        // Por eso hay que negociar un MTU que entre en un solo paquete.
        val mtuListo = CompletableDeferred<Int>()
        var gattRef: BluetoothGatt? = null

        val resultado = suspendCoroutine<Result<Unit>> { continuacion ->
            var terminado = false

            fun terminar(res: Result<Unit>) {
                if (terminado) return
                terminado = true
                try {
                    gattRef?.disconnect()
                } catch (_: Exception) {
                }
                try {
                    gattRef?.close()
                } catch (_: Exception) {
                }
                continuacion.resume(res)
            }

            val gattCallback = object : BluetoothGattCallback() {

                override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                    if (newState == BluetoothProfile.STATE_CONNECTED) {
                        onStatus?.invoke("Conectado. Descubriendo servicios...")
                        gatt.discoverServices()
                    } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                        terminar(
                            Result.failure(
                                Exception(
                                    if (status == BluetoothGatt.GATT_SUCCESS) {
                                        "La impresora cortó la conexión antes de terminar."
                                    } else {
                                        "La impresora cortó la conexión (código $status). Apágala y préndela de nuevo."
                                    }
                                )
                            )
                        )
                    }
                }

                override fun onCharacteristicWrite(
                    gatt: BluetoothGatt,
                    characteristic: BluetoothGattCharacteristic,
                    status: Int
                ) {
                    acuses.trySend(status)
                }

                override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
                    if (!mtuListo.isCompleted) {
                        mtuListo.complete(if (status == BluetoothGatt.GATT_SUCCESS) mtu else 0)
                    }
                }

                override fun onDescriptorWrite(
                    gatt: BluetoothGatt,
                    descriptor: BluetoothGattDescriptor,
                    status: Int
                ) {
                    if (!avisosListos.isCompleted) {
                        avisosListos.complete(status == BluetoothGatt.GATT_SUCCESS)
                    }
                }

                override fun onCharacteristicChanged(
                    gatt: BluetoothGatt,
                    characteristic: BluetoothGattCharacteristic
                ) {
                    @Suppress("DEPRECATION")
                    val crudo = characteristic.value ?: return
                    val leido = leerNotificacionMxw01(crudo) ?: return
                    notificaciones.trySend(leido)
                }

                override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                    if (status != BluetoothGatt.GATT_SUCCESS) {
                        terminar(Result.failure(Exception("Error al descubrir los servicios de la impresora (código $status).")))
                        return
                    }

                    val servicio = gatt.getService(SERVICE_UUID_MXW01) ?: gatt.getService(SERVICE_UUID_MXW01_ALT)
                    val control = servicio?.getCharacteristic(CHAR_CONTROL_MXW01)
                    val avisos = servicio?.getCharacteristic(CHAR_NOTIFY_MXW01)
                    val datos = servicio?.getCharacteristic(CHAR_DATA_MXW01)

                    if (control == null || avisos == null || datos == null) {
                        terminar(
                            Result.failure(
                                Exception(
                                    "Esta impresora no responde al protocolo MXW01: falta el servicio AE30 o sus " +
                                        "características AE01, AE02 o AE03. Revisa que sea la impresora correcta."
                                )
                            )
                        )
                        return
                    }

                    if (!activarAvisos(gatt, avisos)) {
                        avisosListos.complete(true) // la impresora no usa descriptor: seguimos
                    }
                    try {
                        gatt.requestMtu(MTU_PEDIDO)
                    } catch (_: Exception) {
                        mtuListo.complete(0)
                    }

                    CoroutineScope(Dispatchers.IO + SupervisorJob()).launch {
                        try {
                            val avisosOk = withTimeoutOrNull(3000) { avisosListos.await() }
                            if (avisosOk != true) {
                                throw Exception("No se pudieron activar los avisos de la impresora. Apágala y préndela de nuevo.")
                            }
                            val mtu = withTimeoutOrNull(2000) { mtuListo.await() } ?: 0
                            if (mtu in 1..(TROZO_DATOS_MXW01 + 2)) {
                                onStatus?.invoke(
                                    "Aviso: el teléfono no pudo negociar un paquete grande (MTU $mtu). " +
                                        "Si el ticket sale encimado, alejá el teléfono y reintentá."
                                )
                            }
                            imprimirSecuenciaMxw01(
                                gatt = gatt,
                                control = control,
                                datos = datos,
                                datosImagen = datosImagen,
                                notificaciones = notificaciones,
                                acuses = acuses,
                                onStatus = onStatus
                            )
                            terminar(Result.success(Unit))
                        } catch (e: Exception) {
                            terminar(Result.failure(Exception(e.message ?: "Falló la impresión.")))
                        }
                    }
                }
            }

            try {
                val device = adapter.getRemoteDevice(macAddress)
                gattRef = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
                if (gattRef == null) {
                    terminar(Result.failure(Exception("No se pudo iniciar la conexión con la impresora.")))
                }
            } catch (e: Exception) {
                terminar(Result.failure(Exception("No se pudo conectar con $macAddress: ${e.message}")))
            }
        }

        return@withContext resultado
    }

    @SuppressLint("MissingPermission")
    private suspend fun imprimirSecuenciaMxw01(
        gatt: BluetoothGatt,
        control: BluetoothGattCharacteristic,
        datos: BluetoothGattCharacteristic,
        datosImagen: ByteArray,
        notificaciones: Channel<NotificacionMxw01>,
        acuses: Channel<Int>,
        onStatus: ((String) -> Unit)?
    ) {
        val lineas = datosImagen.size / BYTES_POR_LINEA

        // El protocolo marca la intensidad (A2) como opcional: si la impresora no la acepta,
        // se sigue con el valor de fabrica en vez de cortar la impresion.
        onStatus?.invoke("Configurando la impresora...")
        try {
            escribirControl(gatt, control, CMD_INTENSIDAD_MXW01, byteArrayOf(INTENSIDAD_MXW01), acuses)
            delay(100)
        } catch (e: Exception) {
            onStatus?.invoke("La impresora no aceptó el ajuste de intensidad (${e.message}). Se imprime con el valor de fábrica.")
        }

        // Estado (A1): si la impresora avisa un problema, no se manda nada.
        escribirControl(gatt, control, CMD_ESTADO_MXW01, byteArrayOf(0x00), acuses)
        val estado = esperarNotificacion(notificaciones, CMD_ESTADO_MXW01, ESPERA_NOTIFICACION_MS)
            ?: throw Exception("La impresora no respondió al pedido de estado. Apágala y préndela de nuevo.")
        verificarEstadoMxw01(estado)

        // 3. Pedido de impresion (A9): cantidad de lineas, 0x30 fijo y modo 0 = 1 bit por pixel.
        onStatus?.invoke("Enviando pedido de impresión ($lineas líneas)...")
        val pedido = byteArrayOf(
            (lineas and 0xFF).toByte(),
            ((lineas shr 8) and 0xFF).toByte(),
            0x30,
            MODO_MONOCROMO_MXW01
        )
        escribirControl(gatt, control, CMD_IMPRIMIR_MXW01, pedido, acuses)
        val respuestaPedido = esperarNotificacion(notificaciones, CMD_IMPRIMIR_MXW01, ESPERA_NOTIFICACION_MS)
            ?: throw Exception("La impresora no contestó el pedido de impresión.")
        if (respuestaPedido.isEmpty() || respuestaPedido[0] != 0x00.toByte()) {
            val codigo = if (respuestaPedido.isEmpty()) "sin datos" else "0x%02X".format(respuestaPedido[0])
            val detalle = respuestaPedido.joinToString(" ") { b -> "%02X".format(b) }
            throw Exception("La impresora rechazó el trabajo: código $codigo (respuesta $detalle).")
        }

        // 4. Datos de imagen por AE03, una linea de 48 bytes por escritura.
        // Se usa escritura CON respuesta cuando la impresora la soporta: sin respuesta, el
        // controlador del telefono puede descartar paquetes cuando su cola se llena, y una
        // linea perdida corre toda la imagen (el ticket sale aplastado y encimado).
        val conRespuesta =
            (datos.properties and BluetoothGattCharacteristic.PROPERTY_WRITE) != 0 &&
                (datos.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) == 0
        datos.writeType = if (conRespuesta) {
            BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        } else {
            BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        }

        val totalTrozos = (datosImagen.size + TROZO_DATOS_MXW01 - 1) / TROZO_DATOS_MXW01
        onStatus?.invoke(
            "Pedido de $lineas líneas (${datosImagen.size} bytes). Enviando $totalTrozos trozos" +
                if (conRespuesta) " con confirmación..." else " sin confirmación..."
        )

        var offset = 0
        var enviados = 0
        while (offset < datosImagen.size) {
            val len = minOf(TROZO_DATOS_MXW01, datosImagen.size - offset)
            val trozo = ByteArray(len)
            System.arraycopy(datosImagen, offset, trozo, 0, len)

            var intentos = 0
            var aceptado = false
            while (intentos < 5 && !aceptado) {
                @Suppress("DEPRECATION")
                datos.value = trozo
                @Suppress("DEPRECATION")
                aceptado = gatt.writeCharacteristic(datos)
                if (!aceptado) {
                    intentos++
                    delay(50)
                }
            }
            if (!aceptado) {
                throw Exception(
                    "El teléfono no pudo enviar los datos en el byte $offset de ${datosImagen.size} " +
                        "($intentos intentos). La impresora puede haber quedado a medias."
                )
            }

            if (conRespuesta) {
                val estado = withTimeoutOrNull(ACUSE_ESCRITURA_MS) { acuses.receive() }
                if (estado == null) {
                    throw Exception("La impresora no confirmó la línea ${offset / BYTES_POR_LINEA} de $lineas.")
                }
                if (estado != BluetoothGatt.GATT_SUCCESS) {
                    throw Exception(
                        "El envío falló en la línea ${offset / BYTES_POR_LINEA} de $lineas (código GATT $estado)."
                    )
                }
            } else {
                delay(PAUSA_ENTRE_TROZOS_MS)
            }

            offset += len
            enviados++
            if (enviados % 50 == 0) {
                onStatus?.invoke("Enviando imagen... $enviados de $totalTrozos trozos")
            }
        }
        onStatus?.invoke("Imagen enviada: $enviados trozos, $lineas líneas declaradas.")

        // 5. Vaciado (AD): avisa que no hay mas datos.
        escribirControl(gatt, control, CMD_VACIAR_MXW01, byteArrayOf(0x00), acuses)
        delay(100)

        // 6. Fin de impresion (AA). El protocolo espera 15 s mas el tiempo de impresion.
        onStatus?.invoke("Imprimiendo...")
        val esperaFin = (ESPERA_FIN_BASE_MS + (lineas / LINEAS_POR_SEGUNDO * 1000).toLong())
            .coerceAtMost(ESPERA_FIN_MAXIMA_MS)
        val fin = esperarNotificacion(notificaciones, CMD_FIN_MXW01, esperaFin)
        if (fin == null) {
            throw Exception(
                "La impresora no confirmó el final del ticket. Revisa si salió completo antes de volver a imprimir."
            )
        }
        delay(500)
    }

    /**
     * Manda un comando de control por AE01. La caracteristica es de escritura sin respuesta
     * (asi la declara el protocolo), y hay que esperar el acuse del sistema antes de la
     * siguiente operacion: Android no admite dos escrituras GATT a la vez.
     */
    @SuppressLint("MissingPermission")
    private suspend fun escribirControl(
        gatt: BluetoothGatt,
        caracteristica: BluetoothGattCharacteristic,
        comando: Int,
        carga: ByteArray,
        acuses: Channel<Int>
    ) {
        val soportaSinRespuesta =
            (caracteristica.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0
        caracteristica.writeType = if (soportaSinRespuesta) {
            BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        } else {
            BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        }

        val trama = buildMxw01Command(comando, carga)
        var intento = 0
        var ultimoEstado = -1
        while (intento < 3) {
            while (acuses.tryReceive().isSuccess) {
            }
            @Suppress("DEPRECATION")
            caracteristica.value = trama
            @Suppress("DEPRECATION")
            val aceptado = gatt.writeCharacteristic(caracteristica)
            if (aceptado) {
                val estado = withTimeoutOrNull(ACUSE_ESCRITURA_MS) { acuses.receive() }
                if (estado == null || estado == BluetoothGatt.GATT_SUCCESS) {
                    return
                }
                ultimoEstado = estado
            } else {
                ultimoEstado = -1
            }
            intento++
            delay(150)
        }

        val detalle = if (ultimoEstado >= 0) "código GATT $ultimoEstado" else "el teléfono tenía otra operación pendiente"
        throw Exception("No se pudo enviar el comando 0x%02X a la impresora (%s).".format(comando, detalle))
    }

    private suspend fun esperarNotificacion(
        notificaciones: Channel<NotificacionMxw01>,
        comando: Int,
        esperaMs: Long
    ): ByteArray? = withTimeoutOrNull(esperaMs) {
        var encontrada: ByteArray? = null
        while (encontrada == null) {
            val notificacion = notificaciones.receive()
            if (notificacion.comando == comando) {
                encontrada = notificacion.carga
            }
        }
        encontrada
    }

    /** Lee una notificacion de la impresora: [0x22 0x21 cmd 0x00 len_lo len_hi carga... crc 0xFF]. */
    private fun leerNotificacionMxw01(crudo: ByteArray): NotificacionMxw01? {
        if (crudo.size < 6) return null
        if (crudo[0] != 0x22.toByte() || crudo[1] != 0x21.toByte()) return null
        val comando = crudo[2].toInt() and 0xFF
        val largo = (crudo[4].toInt() and 0xFF) or ((crudo[5].toInt() and 0xFF) shl 8)
        if (crudo.size < 6 + largo) return null
        val carga = crudo.copyOfRange(6, 6 + largo)
        return NotificacionMxw01(comando, carga)
    }

    /** Traduce el estado de la impresora (A1) a un mensaje claro para el usuario. */
    private fun verificarEstadoMxw01(carga: ByteArray) {
        if (carga.size < 13) return
        val bandera = carga[12].toInt() and 0xFF
        if (bandera == 0) return
        val codigo = if (carga.size >= 14) carga[13].toInt() and 0xFF else 0
        val motivo = when (codigo) {
            1, 9 -> "no tiene papel"
            4 -> "está sobrecalentada, déjala enfriar"
            8 -> "tiene la batería baja, ponla a cargar"
            else -> "reportó un problema"
        }
        throw Exception("La impresora $motivo (código $codigo, bandera $bandera).")
    }

    /**
     * Activa las notificaciones de la impresora (AE02): por ahi llegan los acuses.
     * Devuelve true si quedo una escritura de descriptor pendiente que hay que esperar.
     */
    @SuppressLint("MissingPermission")
    private fun activarAvisos(gatt: BluetoothGatt, aviso: BluetoothGattCharacteristic): Boolean {
        return try {
            gatt.setCharacteristicNotification(aviso, true)
            val cccd = aviso.getDescriptor(UUID.fromString("00002902-0000-1000-8000-00805f9b34fb"))
                ?: return false
            cccd.value =
                if ((aviso.properties and BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0) {
                    BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
                } else {
                    BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                }
            gatt.writeDescriptor(cccd)
        } catch (_: Exception) {
            false
        }
    }

    // =========================================================================
    // TICKET DE PRUEBA DE DIAGNÓSTICO ADAPTABLE
    // =========================================================================

    fun generateTestTicketBitmap(prefs: PreferencesManager): Bitmap {
        val paperWidthStr = prefs.printerPaperWidth
        val is80mm = paperWidthStr.contains("80")
        val width = if (is80mm) 576 else 384
        val height = if (is80mm) 580 else 500

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)

        val paint = Paint().apply {
            color = Color.BLACK
            textSize = if (is80mm) 18f else 14f
            textAlign = Paint.Align.CENTER
            isAntiAlias = true
            typeface = Typeface.MONOSPACE
        }

        var y = if (is80mm) 48f else 36f
        val xCenter = width / 2f
        val xLeft = if (is80mm) 30f else 20f
        val xRight = width - (if (is80mm) 30f else 20f)

        // Store Header
        paint.textSize = if (is80mm) 24f else 18f
        paint.isFakeBoldText = true
        canvas.drawText(prefs.storeName.ifBlank { "MI COMERCIO POS" }, xCenter, y, paint)
        y += if (is80mm) 30f else 24f

        paint.textSize = if (is80mm) 16f else 13f
        paint.isFakeBoldText = false
        canvas.drawText("RIF: ${prefs.storeRif.ifBlank { "J-00000000-0" }}", xCenter, y, paint)
        y += if (is80mm) 24f else 18f
        canvas.drawText("SISTEMA DE FACTURACIÓN POS", xCenter, y, paint)
        y += if (is80mm) 28f else 22f

        // Separator
        canvas.drawLine(xLeft, y, xRight, y, paint)
        y += if (is80mm) 28f else 22f

        paint.textSize = if (is80mm) 20f else 15f
        paint.isFakeBoldText = true
        canvas.drawText("¡PRUEBA DE IMPRESIÓN EXITOSA!", xCenter, y, paint)
        y += if (is80mm) 26f else 20f

        paint.textSize = if (is80mm) 15f else 12f
        paint.isFakeBoldText = false
        val connTitle = when (prefs.printerConnectionType) {
            "USB" -> "Conexión: USB OTG Directo"
            "BLUETOOTH_CLASSIC" -> "Conexión: Bluetooth Clásico ESC/POS"
            else -> "Conexión: Bluetooth BLE (Fun Print)"
        }
        canvas.drawText(connTitle, xCenter, y, paint)
        y += if (is80mm) 22f else 18f
        canvas.drawText("Formato de Papel: ${if (is80mm) "80 mm (576 px)" else "58 mm (384 px)"}", xCenter, y, paint)
        y += if (is80mm) 22f else 18f

        val sdf = SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.getDefault())
        canvas.drawText("Fecha y Hora: ${sdf.format(Date())}", xCenter, y, paint)
        y += if (is80mm) 24f else 18f

        canvas.drawLine(xLeft, y, xRight, y, paint)
        y += if (is80mm) 26f else 20f

        paint.textAlign = Paint.Align.LEFT
        paint.textSize = if (is80mm) 15f else 12f
        canvas.drawText("1x Café Espresso Doble", xLeft, y, paint)
        paint.textAlign = Paint.Align.RIGHT
        canvas.drawText("$2.50", xRight, y, paint)
        y += if (is80mm) 22f else 18f

        canvas.drawText("1x Torta de Chocolate (Porción)", xLeft, y, paint)
        canvas.drawText("$3.00", xRight, y, paint)
        y += if (is80mm) 22f else 18f

        paint.textAlign = Paint.Align.RIGHT
        paint.isFakeBoldText = true
        canvas.drawText("TOTAL: $5.50 USD", xRight, y, paint)
        y += if (is80mm) 30f else 24f

        paint.textAlign = Paint.Align.CENTER
        paint.isFakeBoldText = false
        canvas.drawText("*** IMPRESORA LISTA PARA VENTAS ***", xCenter, y, paint)

        return Bitmap.createBitmap(bitmap, 0, 0, width, (y + 30).toInt())
    }
}
