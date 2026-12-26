package us.areaz.elliptical.transport

import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.util.Log
import us.areaz.elliptical.TAG

/** The cable inside the console. */
class UsbTransport private constructor(
    private val conn: UsbDeviceConnection,
    private val intf: UsbInterface,
    private val input: UsbEndpoint,
    private val output: UsbEndpoint,
) : Transport {
    override fun send(frame: ByteArray) = conn.bulkTransfer(output, frame, frame.size, 300) == frame.size

    override fun receive(): ByteArray? {
        val buf = ByteArray(64)
        val n = conn.bulkTransfer(input, buf, buf.size, 1000)
        return if (n <= 0) null else buf.copyOf(n)
    }

    override fun close() {
        conn.releaseInterface(intf)
        conn.close()
    }

    companion object {
        /** The FitPro 1 controller. */
        fun find(m: UsbManager): UsbDevice? =
            m.deviceList.values.firstOrNull { it.vendorId == 0x213c && it.productId == 2 }

        fun open(m: UsbManager, d: UsbDevice): UsbTransport? {
            val intf = d.getInterface(0)
            val eps = (0 until intf.endpointCount).map(intf::getEndpoint)
            val i = eps.firstOrNull { it.direction == UsbConstants.USB_DIR_IN } ?: return null
            val o = eps.firstOrNull { it.direction == UsbConstants.USB_DIR_OUT } ?: return null
            val c = m.openDevice(d)
            if (c == null) { Log.w(TAG, "openDevice failed"); return null }
            if (!c.claimInterface(intf, true)) { Log.w(TAG, "claimInterface failed"); c.close(); return null }
            return UsbTransport(c, intf, i, o)
        }
    }
}
