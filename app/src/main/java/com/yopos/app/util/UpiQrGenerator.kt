package com.yopos.app.util

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.yopos.app.domain.model.Invoice
import com.yopos.app.domain.model.OutletConfig
import java.util.Locale

data class UpiPayload(
    val uri: String,
    val vpa: String,
    val merchantName: String,
    val amountRupees: String,
    val transactionNote: String
)

object UpiQrGenerator {

    fun buildUpiPayload(invoice: Invoice, config: OutletConfig, customAmountPaise: Long? = null): UpiPayload? {
        val vpa = config.upiVpa.trim()
        if (vpa.isBlank() || !vpa.contains("@")) return null
        val amountPaise = customAmountPaise ?: invoice.remainingPaise.takeIf { it > 0 } ?: invoice.grandTotalPaise
        if (amountPaise <= 0L) return null

        val amountStr = String.format(Locale.US, "%.2f", amountPaise / 100.0)
        val pn = config.upiMerchantName.ifBlank { config.resName }.trim()
        val tn = "Bill ${invoice.invoiceNumber.ifBlank { invoice.id }}"

        val uri = Uri.Builder()
            .scheme("upi")
            .authority("pay")
            .appendQueryParameter("pa", vpa)
            .appendQueryParameter("pn", pn)
            .appendQueryParameter("am", amountStr)
            .appendQueryParameter("cu", "INR")
            .appendQueryParameter("tn", tn)
            .build()
            .toString()

        return UpiPayload(
            uri = uri,
            vpa = vpa,
            merchantName = pn,
            amountRupees = amountStr,
            transactionNote = tn
        )
    }

    fun generateQrBitmap(content: String, sizePx: Int = 512): Bitmap? = runCatching {
        val hints = mapOf(EncodeHintType.MARGIN to 1)
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        for (x in 0 until sizePx) {
            for (y in 0 until sizePx) {
                bmp.setPixel(x, y, if (matrix[x, y]) Color.BLACK else Color.WHITE)
            }
        }
        bmp
    }.getOrNull()
}
