package com.yopos.app.util

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.yopos.app.domain.model.BillStatus
import com.yopos.app.domain.model.Invoice
import com.yopos.app.domain.model.OutletConfig
import java.net.URLEncoder
import java.util.Locale

data class UpiPayload(
    val uri: String,
    val vpa: String,
    val merchantName: String,
    val amountRupees: String,
    val transactionNote: String
)

enum class BillQrMode {
    PAYMENT,
    RATING
}

data class BillQrInfo(
    val mode: BillQrMode,
    val title: String,
    val subtitle: String,
    val content: String,
    val badgeText: String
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

    const val DEFAULT_WEB_BASE_URL = "https://dosapodipointinventory.free.nf"

    fun buildFeedbackUrl(
        invoiceId: String,
        config: OutletConfig,
        orgId: String = config.orgId,
        outletId: String = config.outletId
    ): String {
        val custom = config.ratingQrUrl.trim().ifBlank { config.feedbackUrl.trim() }
        if (custom.isNotBlank()) return custom
        val expiryHours = config.feedbackExpiryHours.coerceAtLeast(1)
        val expMs = System.currentTimeMillis() + (expiryHours * 3_600_000L)
        val encOrg = URLEncoder.encode(orgId.ifBlank { "default_org" }, "UTF-8")
        val encOutlet = URLEncoder.encode(outletId, "UTF-8")
        val encInv = URLEncoder.encode(invoiceId.ifBlank { "GUEST" }, "UTF-8")
        return "$DEFAULT_WEB_BASE_URL/?mode=feedback&org=$encOrg&outlet=$encOutlet&inv=$encInv&exp=$expMs"
    }

    fun buildMenuUrl(
        config: OutletConfig,
        orgId: String = config.orgId,
        outletId: String = config.outletId,
        tableName: String? = null
    ): String {
        val encOrg = URLEncoder.encode(orgId.ifBlank { "default_org" }, "UTF-8")
        val encOutlet = URLEncoder.encode(outletId, "UTF-8")
        val base = "$DEFAULT_WEB_BASE_URL/?mode=menu&org=$encOrg&outlet=$encOutlet"
        return if (!tableName.isNullOrBlank()) {
            "$base&table=${URLEncoder.encode(tableName.trim(), "UTF-8")}"
        } else {
            base
        }
    }

    fun buildTrackingUrl(
        orderRef: String,
        config: OutletConfig,
        orgId: String = config.orgId,
        outletId: String = config.outletId
    ): String {
        val encOrg = URLEncoder.encode(orgId.ifBlank { "default_org" }, "UTF-8")
        val encOutlet = URLEncoder.encode(outletId, "UTF-8")
        val encOrder = URLEncoder.encode(orderRef.ifBlank { "LIVE" }, "UTF-8")
        return "$DEFAULT_WEB_BASE_URL/?mode=track&org=$encOrg&outlet=$encOutlet&order=$encOrder"
    }

    fun buildRatingPayload(invoice: Invoice, config: OutletConfig): String {
        val invRef = invoice.id.ifBlank { invoice.invoiceNumber }
        val resolvedOutlet = invoice.outletId.ifBlank { config.outletId }
        return buildFeedbackUrl(
            invoiceId = invRef,
            config = config,
            orgId = config.orgId,
            outletId = resolvedOutlet
        )
    }

    fun resolveBillQr(invoice: Invoice, config: OutletConfig): BillQrInfo? {
        return when (invoice.status) {
            BillStatus.PAID -> {
                if (!config.showRatingQrOnPaidBill) return null
                BillQrInfo(
                    mode = BillQrMode.RATING,
                    title = "RATE YOUR EXPERIENCE",
                    subtitle = "Scan to share your 5-star feedback!",
                    content = buildRatingPayload(invoice, config),
                    badgeText = "PAID IN FULL"
                )
            }
            BillStatus.VOIDED_REOPENED -> null
            else -> {
                if (!config.showPaymentQrOnBill || !config.upiQrEnabled) return null
                val upi = buildUpiPayload(invoice, config) ?: return null
                BillQrInfo(
                    mode = BillQrMode.PAYMENT,
                    title = "SCAN & PAY (UPI)",
                    subtitle = "${upi.vpa} | Rs.${upi.amountRupees}",
                    content = upi.uri,
                    badgeText = "DUE Rs.${upi.amountRupees}"
                )
            }
        }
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
