package com.example.fiscal

import android.content.Context
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * El cable: host USB de Android hablando con una impresora fiscal.
 *
 * La impresora saca su puerto USB tipo B como si fuera serial, a 9600 baudios. Aca se abre el
 * dispositivo, se configura la linea y se leen y escriben los bytes de la trama del protocolo.
 *
 * OJO, esto es lo que hay que confirmar con el equipo en la mano: la configuracion de linea se manda
 * como CDC (la clase estandar de USB para puertos seriales). Los equipos que llevan un chip puente
 * FTDI, CH340 o PL2303 no entienden ese comando y necesitan su propia secuencia de configuracion; si
 * el modelo del usuario trae uno de esos, se agrega aca y el resto del camino no cambia.
 */
class TransporteUsbFiscal(
    private val context: Context,
    private val vendorId: Int = -1,
    private val productId: Int = -1,
    private val baudios: Int = 9600
) : TransporteFiscal {

    private var conexion: UsbDeviceConnection? = null
    private var entrada: UsbEndpoint? = null
    private var salida: UsbEndpoint? = null
    private var interfaz: UsbInterface? = null

    override fun abrir(): Boolean {
        val manager = context.getSystemService(Context.USB_SERVICE) as? UsbManager ?: return false
        val dispositivo = elegir(manager) ?: return false
        if (!manager.hasPermission(dispositivo)) return false

        val (intf, epIn, epOut) = buscarExtremos(dispositivo) ?: return false
        val conn = manager.openDevice(dispositivo) ?: return false
        if (!conn.claimInterface(intf, true)) {
            conn.close()
            return false
        }
        configurarLinea(conn, intf)
        conexion = conn
        interfaz = intf
        entrada = epIn
        salida = epOut
        return true
    }

    private fun elegir(manager: UsbManager): UsbDevice? {
        val dispositivos = manager.deviceList.values
        if (dispositivos.isEmpty()) return null
        if (vendorId != -1 && productId != -1) {
            dispositivos.firstOrNull { it.vendorId == vendorId && it.productId == productId }?.let { return it }
        }
        return dispositivos.firstOrNull { buscarExtremos(it) != null }
    }

    /** Busca una interfaz con un extremo de entrada y otro de salida por bulk. */
    private fun buscarExtremos(dispositivo: UsbDevice): Triple<UsbInterface, UsbEndpoint, UsbEndpoint>? {
        for (i in 0 until dispositivo.interfaceCount) {
            val intf = dispositivo.getInterface(i)
            var epIn: UsbEndpoint? = null
            var epOut: UsbEndpoint? = null
            for (j in 0 until intf.endpointCount) {
                val ep = intf.getEndpoint(j)
                if (ep.type != UsbConstants.USB_ENDPOINT_XFER_BULK) continue
                if (ep.direction == UsbConstants.USB_DIR_IN) epIn = ep
                if (ep.direction == UsbConstants.USB_DIR_OUT) epOut = ep
            }
            if (epIn != null && epOut != null) return Triple(intf, epIn, epOut)
        }
        return null
    }

    /**
     * Configura la linea como pide el protocolo: 9600 baudios, 8 bits de datos, 1 de parada y
     * paridad par (el SDK del fabricante abre el puerto con PARITY_EVEN).
     */
    private fun configurarLinea(conn: UsbDeviceConnection, intf: UsbInterface) {
        val datos = ByteBuffer.allocate(7).order(ByteOrder.LITTLE_ENDIAN)
        datos.putInt(baudios)
        datos.put(0) // 1 bit de parada
        datos.put(2) // paridad par
        datos.put(8) // 8 bits de datos
        conn.controlTransfer(0x21, 0x20, 0, intf.id, datos.array(), datos.array().size, 1000)
        // DTR y RTS en alto: sin esto la mayoria de los equipos no manda nada.
        conn.controlTransfer(0x21, 0x22, 0x03, intf.id, null, 0, 1000)
    }

    override fun escribir(bytes: ByteArray): Boolean {
        val conn = conexion ?: return false
        val ep = salida ?: return false
        var enviado = 0
        while (enviado < bytes.size) {
            val trozo = bytes.copyOfRange(enviado, bytes.size)
            val escritos = conn.bulkTransfer(ep, trozo, trozo.size, 5000)
            if (escritos <= 0) return false
            enviado += escritos
        }
        return true
    }

    override fun leer(cantidad: Int, esperaMs: Long): ByteArray {
        val conn = conexion ?: return ByteArray(0)
        val ep = entrada ?: return ByteArray(0)
        val buffer = ByteArray(cantidad)
        val limite = System.currentTimeMillis() + esperaMs
        val acumulado = java.io.ByteArrayOutputStream()
        while (acumulado.size() < cantidad && System.currentTimeMillis() < limite) {
            val leidos = conn.bulkTransfer(ep, buffer, cantidad, 200)
            if (leidos > 0) {
                acumulado.write(buffer, 0, leidos)
            } else {
                Thread.sleep(20)
            }
        }
        return acumulado.toByteArray()
    }

    override fun cerrar() {
        try {
            interfaz?.let { conexion?.releaseInterface(it) }
        } catch (_: Exception) {
        }
        conexion?.close()
        conexion = null
        entrada = null
        salida = null
        interfaz = null
    }
}
