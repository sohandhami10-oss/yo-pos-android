package com.yopos.app.domain.usecase.reports

import com.yopos.app.data.model.*
import com.yopos.app.domain.model.BillStatus
import com.yopos.app.domain.model.Invoice
import com.yopos.app.domain.model.OutletConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Calendar
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AggregateReportsUseCase @Inject constructor() {

    suspend operator fun invoke(
        invoices: List<Invoice>,
        config: OutletConfig
    ): AggregatedReport = withContext(Dispatchers.Default) {
        val paid = invoices.filter {
            it.status == BillStatus.PAID || it.status == BillStatus.PARTIALLY_PAID
        }
        if (paid.isEmpty()) {
            return@withContext AggregatedReport(
                taxSummary = TaxReportRow(config.taxLabel.ifBlank { "GST" }, 0L, 0L, 0L, 0L)
            )
        }

        val grossTotal = paid.sumOf { it.subtotalPaise }
        val discountTotal = paid.sumOf { it.discountPaise }
        val taxTotal = paid.sumOf { it.taxPaise }
        val netTotal = paid.sumOf { it.grandTotalPaise }
        val avgTicket = if (paid.isNotEmpty()) netTotal / paid.size else 0L

        // Mutable accumulators
        class ItemAcc(
            val code: String,
            val name: String,
            val category: String,
            var qty: Int = 0,
            var gross: Long = 0L,
            var discount: Long = 0L,
            var tax: Long = 0L
        )

        val itemMap = linkedMapOf<String, ItemAcc>()
        val catMap = linkedMapOf<String, Pair<Int, Long>>()
        val staffMap = linkedMapOf<String, Pair<Int, Long>>()
        val payMap = linkedMapOf<String, Pair<Int, Long>>()
        val hourMap = linkedMapOf<Int, Pair<Int, Long>>()
        val cal = Calendar.getInstance()

        paid.forEach { inv ->
            val invSub = inv.subtotalPaise.coerceAtLeast(1L)
            inv.items.forEach { item ->
                val lineGross = item.pricePaise * item.qty
                val ratio = lineGross.toDouble() / invSub.toDouble()
                val lineDisc = (inv.discountPaise * ratio).toLong()
                val lineTax = (inv.taxPaise * ratio).toLong()
                val cat = item.category.ifBlank { "General" }
                val key = "${item.itemId.ifBlank { item.name }}|$cat"
                val acc = itemMap.getOrPut(key) {
                    val shortCode = item.itemId.takeLast(6).uppercase().ifBlank {
                        item.name.filter { it.isLetterOrDigit() }.take(6).uppercase().ifBlank { "SKU" }
                    }
                    ItemAcc(shortCode, item.name, cat)
                }
                acc.qty += item.qty
                acc.gross += lineGross
                acc.discount += lineDisc
                acc.tax += lineTax

                val prevCat = catMap[cat] ?: (0 to 0L)
                val lineNet = (lineGross - lineDisc + lineTax).coerceAtLeast(0L)
                catMap[cat] = (prevCat.first + item.qty) to (prevCat.second + lineNet)
            }

            // Staff / Cashier aggregation
            val staff = inv.createdBy.ifBlank { "Counter Staff" }
            val prevStaff = staffMap[staff] ?: (0 to 0L)
            staffMap[staff] = (prevStaff.first + 1) to (prevStaff.second + inv.grandTotalPaise)

            // Payment breakdown
            if (inv.payments.isNotEmpty()) {
                inv.payments.forEach { p ->
                    val method = p.method.uppercase().ifBlank { "OTHER" }
                    val prevP = payMap[method] ?: (0 to 0L)
                    payMap[method] = (prevP.first + 1) to (prevP.second + p.amountPaise)
                }
            } else {
                val method = inv.paymentMethod.uppercase().ifBlank { "OTHER" }
                val prevP = payMap[method] ?: (0 to 0L)
                payMap[method] = (prevP.first + 1) to (prevP.second + inv.grandTotalPaise)
            }

            // Hourly breakdown
            cal.timeInMillis = inv.timestampMs
            val hr = cal.get(Calendar.HOUR_OF_DAY)
            val prevH = hourMap[hr] ?: (0 to 0L)
            hourMap[hr] = (prevH.first + 1) to (prevH.second + inv.grandTotalPaise)
        }

        val itemRows = itemMap.values.map { acc ->
            ItemSalesRow(
                itemCode = acc.code,
                name = acc.name,
                category = acc.category,
                qty = acc.qty,
                grossPaise = acc.gross,
                discountPaise = acc.discount,
                netPaise = (acc.gross - acc.discount + acc.tax).coerceAtLeast(0L),
                taxPaise = acc.tax
            )
        }.sortedByDescending { it.netPaise }

        val catTotalNet = catMap.values.sumOf { it.second }.coerceAtLeast(1L)
        val catRows = catMap.entries.map { (cat, pair) ->
            CategorySalesRow(
                category = cat,
                qty = pair.first,
                netPaise = pair.second,
                sharePercent = (pair.second.toDouble() / catTotalNet.toDouble()) * 100.0
            )
        }.sortedByDescending { it.netPaise }

        val staffRows = staffMap.entries.map { (name, pair) ->
            StaffSalesRow(staffName = name, orderCount = pair.first, revenuePaise = pair.second)
        }.sortedByDescending { it.revenuePaise }

        val payTotal = payMap.values.sumOf { it.second }.coerceAtLeast(1L)
        val payRows = payMap.entries.map { (method, pair) ->
            PaymentBreakdownRow(
                method = method,
                txnCount = pair.first,
                amountPaise = pair.second,
                sharePercent = (pair.second.toDouble() / payTotal.toDouble()) * 100.0
            )
        }.sortedByDescending { it.amountPaise }

        val hourRows = hourMap.entries.sortedBy { it.key }.map { (hr, pair) ->
            val label = when {
                hr == 0 -> "12a"
                hr < 12 -> "${hr}a"
                hr == 12 -> "12p"
                else -> "${hr - 12}p"
            }
            HourlySalesRow(hr, label, pair.first, pair.second)
        }

        val taxablePaise = (grossTotal - discountTotal).coerceAtLeast(0L)
        val cgst = if (config.splitTaxHalf) taxTotal / 2L else 0L
        val sgst = if (config.splitTaxHalf) taxTotal - cgst else 0L

        AggregatedReport(
            grossRevenuePaise = grossTotal,
            totalOrders = paid.size,
            avgTicketPaise = avgTicket,
            totalTaxPaise = taxTotal,
            totalDiscountPaise = discountTotal,
            netSalesPaise = netTotal,
            itemWise = itemRows,
            categoryWise = catRows,
            staffWise = staffRows,
            paymentWise = payRows,
            hourlyWise = hourRows,
            taxSummary = TaxReportRow(
                taxLabel = config.taxLabel.ifBlank { "GST" },
                taxablePaise = taxablePaise,
                taxPaise = taxTotal,
                cgstPaise = cgst,
                sgstPaise = sgst
            )
        )
    }
}
