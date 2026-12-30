package com.yopos.app.util

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.yopos.app.data.local.SavedPrinterConfig
import com.yopos.app.domain.model.Invoice
import com.yopos.app.domain.model.KotTicket
import com.yopos.app.domain.model.OutletConfig
import com.yopos.app.domain.usecase.BusinessRules
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class PairedPrinterDevice(
    val name: String,
    val address: String
)

@Singleton
class EscPosPrinterManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val sppUuid = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    private val bluetoothAdapter: BluetoothAdapter? by lazy {
        runCatching {
            (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
        }.getOrNull()
    }

    private val usbManager: UsbManager? by lazy {
        runCatching {
            context.getSystemService(Context.USB_SERVICE) as? UsbManager
        }.getOrNull()
    }

    fun hasBluetoothConnectPermission(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

    fun hasBluetoothScanPermission(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        }

    fun isBluetoothEnabled(): Boolean = runCatching {
        bluetoothAdapter?.isEnabled == true
    }.getOrDefault(false)

    @SuppressLint("MissingPermission")
    fun getPairedPrinters(): List<PairedPrinterDevice> {
        if (!hasBluetoothConnectPermission()) return emptyList()
        val adapter = bluetoothAdapter ?: return emptyList()
        if (!isBluetoothEnabled()) return emptyList()
        return runCatching {
            adapter.bondedDevices?.mapNotNull { dev ->
                val addr = runCatching { dev.address }.getOrNull()?.takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null
                val name = runCatching { dev.name }.getOrNull()?.takeIf { it.isNotBlank() }
                    ?: "Bluetooth Printer"
                PairedPrinterDevice(name = name, address = addr)
            }.orEmpty()
        }.getOrDefault(emptyList())
    }

    @SuppressLint("MissingPermission")
    fun scanNearbyBluetoothPrinters(): Flow<List<PairedPrinterDevice>> = callbackFlow {
        val adapter = bluetoothAdapter
        if (adapter == null || !isBluetoothEnabled() || !hasBluetoothScanPermission() || !hasBluetoothConnectPermission()) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }

        val foundMap = linkedMapOf<String, PairedPrinterDevice>()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                runCatching {
                    when (intent?.action) {
                        BluetoothDevice.ACTION_FOUND -> {
                            val device: BluetoothDevice? =
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                                } else {
                                    @Suppress("DEPRECATION")
                                    intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                                }
                            if (device != null && hasBluetoothConnectPermission()) {
                                val addr = runCatching { device.address }.getOrNull()?.takeIf { it.isNotBlank() } ?: return
                                val name = runCatching { device.name }.getOrNull()?.takeIf { it.isNotBlank() }
                                    ?: "Bluetooth Printer"
                                foundMap[addr] = PairedPrinterDevice(name = name, address = addr)
                                trySend(foundMap.values.toList())
                            }
                        }
                        BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                            close()
                        }
                    }
                }
            }
        }

        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
        }
        val registered = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                context.registerReceiver(receiver, filter)
            }
            true
        }.getOrDefault(false)

        if (!registered) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }

        runCatching {
            if (hasBluetoothScanPermission()) {
                if (adapter.isDiscovering) adapter.cancelDiscovery()
                adapter.startDiscovery()
            }
        }

        awaitClose {
            runCatching {
                if (hasBluetoothScanPermission() && adapter.isDiscovering) {
                    adapter.cancelDiscovery()
                }
            }
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    /**
     * Safely opens a Bluetooth RFCOMM socket with 3-tier fallback for maximum
     * compatibility across budget & branded 58mm/80mm thermal printers.
     */
    @SuppressLint("MissingPermission")
    private fun openBluetoothSocket(adapter: BluetoothAdapter, device: BluetoothDevice): BluetoothSocket {
        if (hasBluetoothScanPermission()) {
            runCatching { if (adapter.isDiscovering) adapter.cancelDiscovery() }
        }

        val attempts = listOf<() -> BluetoothSocket>(
            { device.createRfcommSocketToServiceRecord(sppUuid) },
            { device.createInsecureRfcommSocketToServiceRecord(sppUuid) },
            {
                val m = device.javaClass.getMethod("createRfcommSocket", Int::class.javaPrimitiveType)
                m.invoke(device, 1) as BluetoothSocket
            }
        )

        var lastError: Throwable? = null
        for (factory in attempts) {
            var candidate: BluetoothSocket? = null
            try {
                candidate = factory()
                candidate.connect()
                return candidate
            } catch (t: Throwable) {
                lastError = t
                runCatching { candidate?.close() }
            }
        }
        throw (lastError ?: IllegalStateException("Could not open Bluetooth printer connection"))
    }

    @SuppressLint("MissingPermission")
    suspend fun pairAndTestBluetooth(address: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(hasBluetoothConnectPermission()) {
                "Bluetooth permission denied. Please allow Nearby Devices permission."
            }
            val adapter = bluetoothAdapter ?: error("Bluetooth unavailable on this device")
            require(isBluetoothEnabled()) { "Turn on Bluetooth first" }
            val cleanAddr = address.trim().uppercase()
            require(BluetoothAdapter.checkBluetoothAddress(cleanAddr)) {
                "Invalid Bluetooth address: $cleanAddr"
            }
            val device = adapter.getRemoteDevice(cleanAddr)
            if (device.bondState == BluetoothDevice.BOND_NONE) {
                runCatching { device.createBond() }
                error("Pairing prompt sent to phone — accept it, then tap Connect again.")
            }
            if (device.bondState == BluetoothDevice.BOND_BONDING) {
                error("Still pairing — please finish pairing and tap Connect again.")
            }
            var socket: BluetoothSocket? = null
            try {
                socket = openBluetoothSocket(adapter, device)
            } finally {
                runCatching { socket?.close() }
            }
        }
    }

    fun getUsbPrinters(): List<PairedPrinterDevice> = runCatching {
        val mgr = usbManager ?: return@runCatching emptyList()
        mgr.deviceList.values.mapNotNull { dev ->
            val hasPrinterIf = (0 until dev.interfaceCount).any { idx ->
                dev.getInterface(idx).interfaceClass == UsbConstants.USB_CLASS_PRINTER
            }
            if (hasPrinterIf || dev.deviceClass == UsbConstants.USB_CLASS_PRINTER) {
                PairedPrinterDevice(
                    name = dev.productName ?: "USB Thermal Printer",
                    address = dev.deviceName
                )
            } else null
        }
    }.getOrDefault(emptyList())

    suspend fun printInvoice(
        printer: SavedPrinterConfig,
        invoice: Invoice,
        config: OutletConfig,
        openCashDrawer: Boolean = false
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(printer.mode != "NONE") { "Printing is disabled (Mode: NONE)" }
            require(printer.address.isNotBlank()) { "No thermal printer configured" }
            val logoBmp = if (config.showLogoOnBill && config.logoUrl.isNotBlank()) {
                fetchBitmap(config.logoUrl)
            } else null
            val is58mm = printer.paperWidth == "58mm"
            val bytes = buildInvoiceEscPosBytes(invoice, config, logoBmp, is58mm, openCashDrawer)
            runCatching { logoBmp?.recycle() }
            sendToPrinter(printer, bytes)
        }
    }

    suspend fun printInvoiceToAddress(
        deviceAddress: String,
        invoice: Invoice,
        config: OutletConfig,
        paperWidth: String = config.defaultPaperWidth,
        openCashDrawer: Boolean = false
    ): Result<Unit> = printInvoice(
        printer = SavedPrinterConfig(mode = "BLUETOOTH", address = deviceAddress, paperWidth = paperWidth),
        invoice = invoice,
        config = config,
        openCashDrawer = openCashDrawer
    )

    suspend fun printKot(
        printer: SavedPrinterConfig,
        kot: KotTicket,
        config: OutletConfig
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(printer.mode != "NONE") { "Printing is disabled (Mode: NONE)" }
            require(printer.address.isNotBlank()) { "No thermal printer configured" }
            val is58mm = printer.paperWidth == "58mm"
            val bytes = buildKotEscPosBytes(kot, config, is58mm)
            sendToPrinter(printer, bytes)
        }
    }

    suspend fun testPrint(
        printer: SavedPrinterConfig,
        config: OutletConfig
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(printer.mode != "NONE") { "Select Bluetooth, USB or Network mode first" }
            require(printer.address.isNotBlank()) { "Select or enter a printer first" }
            val logoBmp = if (config.showLogoOnBill && config.logoUrl.isNotBlank()) {
                fetchBitmap(config.logoUrl)
            } else null
            val is58mm = printer.paperWidth == "58mm"
            val lineLen = if (is58mm) 32 else 48
            val out = ByteArrayOutputStream()
            fun cmd(vararg b: Int) = b.forEach { out.write(it) }
            fun text(s: String) = out.write((s + "\n").toByteArray(Charsets.US_ASCII))

            cmd(0x1B, 0x40) // Init
            cmd(0x1B, 0x61, 0x01) // Center
            if (logoBmp != null) {
                out.write(bitmapToEscPosRaster(logoBmp, if (is58mm) 168 else 224, 88))
                runCatching { logoBmp.recycle() }
                out.write(0x0A)
                cmd(0x1B, 0x40)
                cmd(0x1B, 0x61, 0x01)
            }
            cmd(0x1B, 0x45, 0x01, 0x1D, 0x21, 0x11)
            text(config.resName.ifBlank { "YO POS" })
            cmd(0x1D, 0x21, 0x00, 0x1B, 0x45, 0x00)
            text("-".repeat(lineLen))
            text("THERMAL PRINTER TEST OK")
            text("Mode: ${printer.mode} | Width: ${printer.paperWidth}")
            text(if (logoBmp != null) "Logo: PRINTED" else "Logo: NONE / NOT SET")
            text("-".repeat(lineLen))
            text("\n\n\n")
            cmd(0x1D, 0x56, 0x00)

            sendToPrinter(printer, out.toByteArray())
        }
    }

    /**
     * Prints a dedicated QR verification slip using native ESC/POS GS ( k commands
     * sized appropriately for 58mm (moduleSize=5) or 80mm (moduleSize=7) paper.
     */
    suspend fun testQrPrint(
        printer: SavedPrinterConfig,
        config: OutletConfig
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(printer.mode != "NONE") { "Select Bluetooth, USB or Network mode first" }
            require(printer.address.isNotBlank()) { "Select or enter a printer first" }
            val is58mm = printer.paperWidth == "58mm"
            val lineLen = if (is58mm) 32 else 48
            val moduleSize = if (is58mm) 5 else 7
            val vpa = config.upiVpa.trim().ifBlank { "test@upi" }
            val merchant = config.upiMerchantName.ifBlank { config.resName.ifBlank { "YO POS" } }.trim()
            val payload = "upi://pay?pa=$vpa&pn=${merchant.replace(" ", "%20")}&am=1.00&cu=INR&tn=QRTest"

            val out = ByteArrayOutputStream()
            fun cmd(vararg b: Int) = b.forEach { out.write(it) }
            fun text(s: String) = out.write((s + "\n").toByteArray(Charsets.US_ASCII))

            cmd(0x1B, 0x40) // Init
            cmd(0x1B, 0x61, 0x01) // Center
            cmd(0x1B, 0x45, 0x01, 0x1D, 0x21, 0x01)
            text(config.resName.ifBlank { "YO POS" })
            cmd(0x1D, 0x21, 0x00, 0x1B, 0x45, 0x00)
            text("-".repeat(lineLen))
            cmd(0x1B, 0x45, 0x01)
            text("SCAN & PAY")
            cmd(0x1B, 0x45, 0x00)
            out.write(0x0A)
            out.write(generateQRBytes(payload, moduleSize))
            out.write(0x0A)
            cmd(0x1B, 0x61, 0x01)
            text("Merchant: ${merchant.take(lineLen - 10)}")
            text("UPI: ${vpa.take(lineLen - 5)}")
            text("Test Amount: Rs.1.00 (${printer.paperWidth})")
            text("Module Size: $moduleSize")
            text("-".repeat(lineLen))
            text("QR TEST OK - Scan to verify")
            text("\n\n\n")
            cmd(0x1D, 0x56, 0x00)

            sendToPrinter(printer, out.toByteArray())
        }
    }

    /**
     * Builds standard ESC/POS GS ( k QR Code byte sequence:
     * 1. Select Model 2 (fn 165)
     * 2. Set module size (fn 167: 4-5 for 58mm, 6-8 for 80mm)
     * 3. Set error correction level M (fn 169: 49)
     * 4. Store QR payload bytes (fn 180)
     * 5. Print QR symbol (fn 181)
     */
    fun generateQRBytes(payload: String, moduleSize: Int): ByteArray {
        val dataBytes = payload.toByteArray(Charsets.UTF_8)
        val clampedSize = moduleSize.coerceIn(3, 8)
        val storeLen = dataBytes.size + 3
        val pL = storeLen and 0xFF
        val pH = (storeLen shr 8) and 0xFF

        val out = ByteArrayOutputStream()
        // Ensure centered alignment with quiet top margin
        out.write(byteArrayOf(0x1B, 0x61, 0x01)) // ESC a 1 (Center)
        // 1. Select QR Model 2: GS ( k 4 0 49 65 50 0
        out.write(byteArrayOf(0x1D, 0x28, 0x6B, 0x04, 0x00, 0x31, 0x41, 0x32, 0x00))
        // 2. Set module size: GS ( k 3 0 49 67 n
        out.write(byteArrayOf(0x1D, 0x28, 0x6B, 0x03, 0x00, 0x31, 0x43, clampedSize.toByte()))
        // 3. Set error correction level M (49): GS ( k 3 0 49 69 49
        out.write(byteArrayOf(0x1D, 0x28, 0x6B, 0x03, 0x00, 0x31, 0x45, 0x31))
        // 4. Store data in symbol storage area: GS ( k pL pH 49 80 48 <data>
        out.write(byteArrayOf(0x1D, 0x28, 0x6B, pL.toByte(), pH.toByte(), 0x31, 0x50, 0x30))
        out.write(dataBytes)
        // 5. Print QR code symbol: GS ( k 3 0 49 81 48
        out.write(byteArrayOf(0x1D, 0x28, 0x6B, 0x03, 0x00, 0x31, 0x51, 0x30))
        // Quiet bottom margin
        out.write(0x0A)
        return out.toByteArray()
    }

    private fun sendToPrinter(printer: SavedPrinterConfig, data: ByteArray) {
        when {
            printer.mode.equals("NETWORK", ignoreCase = true) -> {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(printer.address.trim(), printer.port), 5000)
                    socket.getOutputStream().use { out ->
                        out.write(data)
                        out.flush()
                    }
                }
            }
            printer.mode.equals("USB", ignoreCase = true) -> sendUsbBytes(printer.address.trim(), data)
            else -> sendBluetoothBytes(printer.address.trim(), data)
        }
    }

    private fun sendUsbBytes(deviceName: String, data: ByteArray) {
        val mgr = usbManager ?: error("USB host unavailable")
        val device: UsbDevice = mgr.deviceList[deviceName]
            ?: mgr.deviceList.values.firstOrNull()
            ?: error("USB printer not connected")
        if (!mgr.hasPermission(device)) {
            val pi = PendingIntent.getBroadcast(
                context, 0, Intent("com.yopos.app.USB_PERMISSION"), PendingIntent.FLAG_IMMUTABLE
            )
            mgr.requestPermission(device, pi)
            error("USB permission requested — tap Print again after allowing")
        }
        val intf = (0 until device.interfaceCount).map { device.getInterface(it) }
            .firstOrNull { it.interfaceClass == UsbConstants.USB_CLASS_PRINTER }
            ?: device.getInterface(0)
        val endpoint = (0 until intf.endpointCount).map { intf.getEndpoint(it) }
            .firstOrNull { it.direction == UsbConstants.USB_DIR_OUT }
            ?: error("USB bulk out endpoint not found")
        val conn = mgr.openDevice(device) ?: error("Unable to open USB printer")
        try {
            conn.claimInterface(intf, true)
            val chunkSize = 4096
            var offset = 0
            while (offset < data.size) {
                val len = minOf(chunkSize, data.size - offset)
                val slice = data.copyOfRange(offset, offset + len)
                conn.bulkTransfer(endpoint, slice, len, 5000)
                offset += len
            }
        } finally {
            runCatching {
                conn.releaseInterface(intf)
                conn.close()
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun sendBluetoothBytes(deviceAddress: String, data: ByteArray) {
        require(hasBluetoothConnectPermission()) {
            "Bluetooth permission denied. Allow Nearby Devices in App Info."
        }
        val adapter = bluetoothAdapter ?: error("Bluetooth unavailable")
        require(isBluetoothEnabled()) { "Turn on Bluetooth first" }
        val cleanAddr = deviceAddress.trim().uppercase()
        require(BluetoothAdapter.checkBluetoothAddress(cleanAddr)) {
            "Invalid Bluetooth printer address"
        }
        val device: BluetoothDevice = adapter.getRemoteDevice(cleanAddr)
        var socket: BluetoothSocket? = null
        try {
            socket = openBluetoothSocket(adapter, device)
            val out = socket.outputStream
            val chunkSize = 256
            var offset = 0
            while (offset < data.size) {
                val len = minOf(chunkSize, data.size - offset)
                out.write(data, offset, len)
                out.flush()
                offset += len
                if (offset < data.size) Thread.sleep(15)
            }
            Thread.sleep(150)
        } finally {
            runCatching { socket?.close() }
        }
    }

    /**
     * Fetches and downsamples logo safely to avoid OutOfMemoryError on large PNGs.
     */
    private fun fetchBitmap(urlStr: String): Bitmap? = runCatching {
        val raw = URL(urlStr).openConnection().apply {
            connectTimeout = 4000
            readTimeout = 4000
        }.getInputStream().use { it.readBytes() }

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(raw, 0, raw.size, bounds)
        var sample = 1
        while (bounds.outWidth / sample > 512 || bounds.outHeight / sample > 512) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        BitmapFactory.decodeByteArray(raw, 0, raw.size, opts)
    }.getOrNull()

    /**
     * Converts a Bitmap into ESC/POS GS v 0 monochrome raster command bytes.
     */
    private fun bitmapToEscPosRaster(src: Bitmap, maxWidthPx: Int, maxHeightPx: Int = 96): ByteArray {
        val scale = minOf(
            maxWidthPx.toFloat() / src.width.coerceAtLeast(1),
            maxHeightPx.toFloat() / src.height.coerceAtLeast(1),
            1f
        )
        val rawW = (src.width * scale).toInt().coerceAtLeast(8)
        val width = ((rawW / 8) * 8).coerceAtLeast(8) // multiple of 8
        val height = (src.height * (width.toFloat() / src.width.coerceAtLeast(1))).toInt().coerceAtLeast(8)

        val scaled = Bitmap.createScaledBitmap(src, width, height, true)
        val whiteBg = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            Canvas(whiteBg).apply {
                drawColor(Color.WHITE)
                drawBitmap(scaled, 0f, 0f, null)
            }

            val bytesPerRow = width / 8
            val out = ByteArrayOutputStream()
            // GS v 0 m xL xH yL yH
            out.write(0x1D)
            out.write(0x76)
            out.write(0x30)
            out.write(0x00)
            out.write(bytesPerRow and 0xFF)
            out.write((bytesPerRow shr 8) and 0xFF)
            out.write(height and 0xFF)
            out.write((height shr 8) and 0xFF)

            for (y in 0 until height) {
                for (xByte in 0 until bytesPerRow) {
                    var slice = 0
                    for (bit in 0 until 8) {
                        val pixel = whiteBg.getPixel(xByte * 8 + bit, y)
                        val lum = (Color.red(pixel) * 299 + Color.green(pixel) * 587 + Color.blue(pixel) * 114) / 1000
                        if (lum < 140) {
                            slice = slice or (1 shl (7 - bit))
                        }
                    }
                    out.write(slice)
                }
            }
            return out.toByteArray()
        } finally {
            if (scaled !== src) runCatching { scaled.recycle() }
            runCatching { whiteBg.recycle() }
        }
    }

    private fun buildInvoiceEscPosBytes(
        invoice: Invoice,
        config: OutletConfig,
        logoBmp: Bitmap?,
        is58mm: Boolean,
        openDrawer: Boolean
    ): ByteArray {
        val out = ByteArrayOutputStream()
        val curr = "Rs."
        val lineLen = if (is58mm) 32 else 48
        val nameCol = if (is58mm) 20 else 34
        val amtCol = lineLen - nameCol

        fun cmd(vararg b: Int) = b.forEach { out.write(it) }
        fun text(s: String) = out.write((s + "\n").toByteArray(Charsets.US_ASCII))

        cmd(0x1B, 0x40) // Init
        cmd(0x1B, 0x61, 0x01) // Center

        if (logoBmp != null) {
            out.write(bitmapToEscPosRaster(logoBmp, if (is58mm) 168 else 224, 88))
            out.write(0x0A)
            cmd(0x1B, 0x40) // Reset state cleanly after raster graphics
            cmd(0x1B, 0x61, 0x01) // Re-center
        }

        cmd(0x1B, 0x45, 0x01, 0x1D, 0x21, 0x11)
        text(config.resName.ifBlank { "YO POS" })
        cmd(0x1D, 0x21, 0x00, 0x1B, 0x45, 0x00)
        if (config.showAddressOnBill && config.address.isNotBlank()) text(config.address.take(lineLen))
        if (config.showGstinOnBill && config.gstin.isNotBlank()) text("GSTIN: ${config.gstin}")

        cmd(0x1B, 0x61, 0x00) // Left align
        text("-".repeat(lineLen))
        text("Bill : ${invoice.invoiceNumber}")
        text("Table: ${invoice.table ?: invoice.channel.label}")
        text("-".repeat(lineLen))
        invoice.items.forEach { item ->
            val left = "${item.qty}x ${item.name.take(nameCol - 4)}".padEnd(nameCol)
            val right = BusinessRules.toRupeesString(item.pricePaise * item.qty).padStart(amtCol)
            text("$left$right")
        }
        text("-".repeat(lineLen))
        text("Sub Total".padEnd(nameCol) + BusinessRules.toRupeesString(invoice.subtotalPaise).padStart(amtCol))
        if (invoice.discountPaise > 0) {
            text("Discount".padEnd(nameCol) + ("-" + BusinessRules.toRupeesString(invoice.discountPaise)).padStart(amtCol))
        }
        text(config.taxLabel.padEnd(nameCol) + BusinessRules.toRupeesString(invoice.taxPaise).padStart(amtCol))
        cmd(0x1B, 0x45, 0x01)
        text("TOTAL ($curr)".padEnd(nameCol) + BusinessRules.toRupeesString(invoice.grandTotalPaise).padStart(amtCol))
        cmd(0x1B, 0x45, 0x00)
        text("Paid (${invoice.paymentMethod.ifBlank { "UNPAID" }})".padEnd(nameCol) + BusinessRules.toRupeesString(invoice.paidAmountPaise).padStart(amtCol))
        if (invoice.remainingPaise > 0) {
            text("Balance Due".padEnd(nameCol) + BusinessRules.toRupeesString(invoice.remainingPaise).padStart(amtCol))
        }
        text("-".repeat(lineLen))

        // Print native ESC/POS QR code (crisp vector modules — never truncated on 58mm/80mm)
        val qrInfo = if (config.showQrOnPrintedBill) {
            UpiQrGenerator.resolveBillQr(invoice, config)
        } else null
        val isPaidCash = invoice.status == com.yopos.app.domain.model.BillStatus.PAID &&
            invoice.paymentMethod.equals("CASH", ignoreCase = true)
        val dueAmountPaise = invoice.remainingPaise.takeIf { it > 0 } ?: invoice.grandTotalPaise
        val shouldPrintQr = qrInfo != null && when (qrInfo.mode) {
            BillQrMode.PAYMENT -> config.upiQrEnabled && dueAmountPaise > 0L && !isPaidCash &&
                invoice.status != com.yopos.app.domain.model.BillStatus.PAID
            BillQrMode.RATING -> config.showRatingQrOnPaidBill
        }

        if (shouldPrintQr && qrInfo != null) {
            val moduleSize = if (is58mm) 5 else 7
            val headerLabel = if (qrInfo.mode == BillQrMode.PAYMENT) "SCAN & PAY" else "RATE YOUR EXPERIENCE"
            cmd(0x1B, 0x61, 0x01, 0x1B, 0x45, 0x01)
            text(headerLabel)
            cmd(0x1B, 0x45, 0x00)
            out.write(0x0A)
            out.write(generateQRBytes(qrInfo.content, moduleSize))
            cmd(0x1B, 0x61, 0x01)
            if (qrInfo.mode == BillQrMode.PAYMENT) {
                val merchant = config.upiMerchantName.ifBlank { config.resName.ifBlank { "YO POS" } }
                val amountStr = BusinessRules.toRupeesString(dueAmountPaise)
                text(merchant.take(lineLen))
                if (config.upiVpa.isNotBlank()) text("UPI: ${config.upiVpa.take(lineLen - 5)}")
                cmd(0x1B, 0x45, 0x01)
                text("Amount: $curr$amountStr")
                cmd(0x1B, 0x45, 0x00)
            } else {
                text("Scan to share your feedback!")
            }
            text("-".repeat(lineLen))
        }

        cmd(0x1B, 0x61, 0x01)
        val carePhone = config.customerCarePhone.trim()
        val careEmail = config.customerCareEmail.trim()
        if (carePhone.isNotBlank() || careEmail.isNotBlank()) {
            text("Customer Care / Complaints:")
            if (carePhone.isNotBlank()) text("Ph/WA: $carePhone")
            if (careEmail.isNotBlank()) text(careEmail.take(lineLen))
            text("-".repeat(lineLen))
        }
        text(config.billFooter.ifBlank { "Thank you! Visit Again." })
        text("\n\n\n")
        cmd(0x1D, 0x56, 0x00) // Cut
        if (openDrawer) {
            cmd(0x1B, 0x70, 0x00, 0x19, 0xFA)
        }
        return out.toByteArray()
    }

    private fun buildKotEscPosBytes(kot: KotTicket, config: OutletConfig, is58mm: Boolean): ByteArray {
        val out = ByteArrayOutputStream()
        val lineLen = if (is58mm) 32 else 48
        fun cmd(vararg b: Int) = b.forEach { out.write(it) }
        fun text(s: String) = out.write((s + "\n").toByteArray(Charsets.US_ASCII))

        cmd(0x1B, 0x40)
        cmd(0x1B, 0x61, 0x01, 0x1B, 0x45, 0x01, 0x1D, 0x21, 0x11)
        text("KOT - ${kot.table}")
        cmd(0x1D, 0x21, 0x00, 0x1B, 0x45, 0x00)
        text("${config.resName} | ${kot.id}")
        cmd(0x1B, 0x61, 0x00)
        text("-".repeat(lineLen))
        kot.items.forEach { item ->
            cmd(0x1B, 0x45, 0x01)
            text("${item.qty} x ${item.name}")
            cmd(0x1B, 0x45, 0x00)
            if (item.notes.isNotBlank()) {
                text("  Note: ${item.notes}")
            }
        }
        text("-".repeat(lineLen))
        text("\n\n\n")
        cmd(0x1D, 0x56, 0x00)
        return out.toByteArray()
    }
}
