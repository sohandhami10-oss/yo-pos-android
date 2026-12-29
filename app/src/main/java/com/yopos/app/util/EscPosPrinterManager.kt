package com.yopos.app.util

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import com.yopos.app.domain.model.Invoice
import com.yopos.app.domain.model.KotTicket
import com.yopos.app.domain.model.OutletConfig
import com.yopos.app.domain.usecase.BusinessRules
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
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
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
    }

    @SuppressLint("MissingPermission")
    fun getPairedPrinters(): List<PairedPrinterDevice> {
        val adapter = bluetoothAdapter ?: return emptyList()
        if (!adapter.isEnabled) return emptyList()
        return runCatching {
            adapter.bondedDevices?.map {
                PairedPrinterDevice(name = it.name ?: "Bluetooth Printer", address = it.address)
            }.orEmpty()
        }.getOrDefault(emptyList())
    }

    @SuppressLint("MissingPermission")
    suspend fun printInvoice(
        deviceAddress: String,
        invoice: Invoice,
        config: OutletConfig,
        openCashDrawer: Boolean = false
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = buildInvoiceEscPosBytes(invoice, config, openCashDrawer)
            sendBytes(deviceAddress, bytes)
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun printKot(
        deviceAddress: String,
        kot: KotTicket,
        config: OutletConfig
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = buildKotEscPosBytes(kot, config)
            sendBytes(deviceAddress, bytes)
        }
    }

    @SuppressLint("MissingPermission")
    private fun sendBytes(deviceAddress: String, data: ByteArray) {
        val adapter = bluetoothAdapter ?: error("Bluetooth unavailable")
        val device: BluetoothDevice = adapter.getRemoteDevice(deviceAddress)
        var socket: BluetoothSocket? = null
        try {
            socket = device.createRfcommSocketToServiceRecord(sppUuid)
            adapter.cancelDiscovery()
            socket.connect()
            socket.outputStream.write(data)
            socket.outputStream.flush()
        } finally {
            runCatching { socket?.close() }
        }
    }

    private fun buildInvoiceEscPosBytes(
        invoice: Invoice,
        config: OutletConfig,
        openDrawer: Boolean
    ): ByteArray {
        val out = ByteArrayOutputStream()
        val curr = "Rs." // ESC/POS ASCII-safe currency fallback
        fun cmd(vararg b: Int) = b.forEach { out.write(it) }
        fun text(s: String) = out.write((s + "\n").toByteArray(Charsets.US_ASCII))

        // Init
        cmd(0x1B, 0x40)
        // Center + Bold + Double Height
        cmd(0x1B, 0x61, 0x01, 0x1B, 0x45, 0x01, 0x1D, 0x21, 0x11)
        text(config.resName.ifBlank { "YO POS" })
        cmd(0x1D, 0x21, 0x00, 0x1B, 0x45, 0x00)
        if (config.address.isNotBlank()) text(config.address.take(32))
        if (config.gstin.isNotBlank()) text("GSTIN: ${config.gstin}")

        cmd(0x1B, 0x61, 0x00) // Left align
        text("--------------------------------")
        text("Bill : ${invoice.invoiceNumber}")
        text("Table: ${invoice.table ?: invoice.channel.label}")
        text("--------------------------------")
        invoice.items.forEach { item ->
            val left = "${item.qty}x ${item.name.take(16)}".padEnd(20)
            val right = BusinessRules.toRupeesString(item.pricePaise * item.qty).padStart(12)
            text("$left$right")
        }
        text("--------------------------------")
        text("Sub Total".padEnd(20) + BusinessRules.toRupeesString(invoice.subtotalPaise).padStart(12))
        if (invoice.discountPaise > 0) {
            text("Discount".padEnd(20) + ("-" + BusinessRules.toRupeesString(invoice.discountPaise)).padStart(12))
        }
        text(config.taxLabel.padEnd(20) + BusinessRules.toRupeesString(invoice.taxPaise).padStart(12))
        cmd(0x1B, 0x45, 0x01)
        text("TOTAL ($curr)".padEnd(20) + BusinessRules.toRupeesString(invoice.grandTotalPaise).padStart(12))
        cmd(0x1B, 0x45, 0x00)
        text("Paid (${invoice.paymentMethod.ifBlank { "UNPAID" }})".padEnd(20) + BusinessRules.toRupeesString(invoice.paidAmountPaise).padStart(12))
        text("--------------------------------")
        cmd(0x1B, 0x61, 0x01)
        text(config.billFooter.ifBlank { "Thank you! Visit Again." })
        text("\n\n\n")
        // Cut paper
        cmd(0x1D, 0x56, 0x00)
        if (openDrawer) {
            cmd(0x1B, 0x70, 0x00, 0x19, 0xFA)
        }
        return out.toByteArray()
    }

    private fun buildKotEscPosBytes(kot: KotTicket, config: OutletConfig): ByteArray {
        val out = ByteArrayOutputStream()
        fun cmd(vararg b: Int) = b.forEach { out.write(it) }
        fun text(s: String) = out.write((s + "\n").toByteArray(Charsets.US_ASCII))

        cmd(0x1B, 0x40)
        cmd(0x1B, 0x61, 0x01, 0x1B, 0x45, 0x01, 0x1D, 0x21, 0x11)
        text("KOT - ${kot.table}")
        cmd(0x1D, 0x21, 0x00, 0x1B, 0x45, 0x00)
        text("${config.resName} | ${kot.id}")
        cmd(0x1B, 0x61, 0x00)
        text("--------------------------------")
        kot.items.forEach { item ->
            cmd(0x1B, 0x45, 0x01)
            text("${item.qty} x ${item.name}")
            cmd(0x1B, 0x45, 0x00)
            if (item.notes.isNotBlank()) {
                text("  Note: ${item.notes}")
            }
        }
        text("--------------------------------")
        text("\n\n\n")
        cmd(0x1D, 0x56, 0x00)
        return out.toByteArray()
    }
}
