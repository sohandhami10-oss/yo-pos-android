package com.yopos.app.domain.usecase.cfd

import com.yopos.app.data.repository.CfdDisplayState
import com.yopos.app.data.repository.OperationsRepository
import com.yopos.app.domain.model.Invoice
import com.yopos.app.domain.model.Order
import com.yopos.app.domain.model.OutletConfig
import com.yopos.app.domain.usecase.OrderTotals
import com.yopos.app.util.UpiQrGenerator
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BroadcastCfdUseCase @Inject constructor(
    private val opsRepo: OperationsRepository
) {
    suspend operator fun invoke(orgId: String, outletId: String, state: CfdDisplayState): Result<Unit> =
        opsRepo.publishCfdState(orgId, outletId, state)
}

@Singleton
class ClearCfdUseCase @Inject constructor(
    private val opsRepo: OperationsRepository
) {
    suspend operator fun invoke(orgId: String, outletId: String): Result<Unit> =
        opsRepo.publishCfdState(orgId, outletId, CfdDisplayState(mode = "IDLE"))
}

@Singleton
class UpdateCfdLiveCartUseCase @Inject constructor(
    private val opsRepo: OperationsRepository
) {
    suspend operator fun invoke(
        orgId: String,
        outletId: String,
        order: Order,
        totals: OrderTotals
    ): Result<Unit> {
        val state = if (order.items.isEmpty()) {
            CfdDisplayState(mode = "IDLE")
        } else {
            CfdDisplayState(
                mode = "CART",
                table = order.table ?: order.channel.label,
                channel = order.channel.name,
                orderRef = order.id.ifBlank { "ORD-${order.table ?: "LIVE"}" },
                items = order.items,
                subtotalPaise = totals.subtotalPaise,
                discountPaise = totals.discountPaise,
                taxPaise = totals.totalTaxPaise,
                grandTotalPaise = totals.grandTotalPaise,
                customerName = order.customerName.orEmpty()
            )
        }
        return opsRepo.publishCfdState(orgId, outletId, state)
    }
}

@Singleton
class ShowCfdForPaymentUseCase @Inject constructor(
    private val opsRepo: OperationsRepository
) {
    suspend operator fun invoke(
        orgId: String,
        outletId: String,
        invoice: Invoice,
        config: OutletConfig
    ): Result<Unit> {
        val upi = UpiQrGenerator.buildUpiPayload(invoice, config)
        return opsRepo.publishCfdState(
            orgId,
            outletId,
            CfdDisplayState(
                mode = "PAYMENT",
                table = invoice.table ?: invoice.channel.label,
                channel = invoice.channel.name,
                orderRef = invoice.invoiceNumber.ifBlank { invoice.id },
                items = invoice.items,
                subtotalPaise = invoice.subtotalPaise,
                discountPaise = invoice.discountPaise,
                taxPaise = invoice.taxPaise,
                grandTotalPaise = invoice.grandTotalPaise,
                upiUri = upi?.uri.orEmpty(),
                upiPa = upi?.vpa.orEmpty(),
                upiMerchantName = upi?.merchantName.orEmpty(),
                customerName = invoice.customerName.orEmpty()
            )
        )
    }
}
