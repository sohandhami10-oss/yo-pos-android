package com.yopos.app.data.model

enum class ReportPreset(val label: String) {
    TODAY("Today"),
    YESTERDAY("Yesterday"),
    THIS_WEEK("This Week"),
    THIS_MONTH("This Month"),
    QUARTER("Quarter"),
    LAST_30D("Last 30 Days"),
    CUSTOM("Custom")
}

enum class ReportSectionTab(val label: String) {
    SUMMARY("Summary"),
    ITEMS("Item-Wise"),
    CATEGORIES("Categories"),
    STAFF("Staff"),
    PAYMENTS("Payments"),
    HOURLY("Hourly"),
    TAX("Tax"),
    OUTLETS("Outlets")
}

enum class ItemSortColumn(val label: String) {
    NET_SALES("Net Sales"),
    QTY("Qty"),
    GROSS("Gross"),
    NAME("Name")
}

data class SavedReportPreset(
    val id: String,
    val name: String,
    val preset: ReportPreset,
    val customStartMs: Long = 0L,
    val customEndMs: Long = 0L,
    val searchQuery: String = ""
)

data class ItemSalesRow(
    val itemCode: String,
    val name: String,
    val category: String,
    val qty: Int,
    val grossPaise: Long,
    val discountPaise: Long,
    val netPaise: Long,
    val taxPaise: Long
)

data class CategorySalesRow(
    val category: String,
    val qty: Int,
    val netPaise: Long,
    val sharePercent: Double
)

data class StaffSalesRow(
    val staffName: String,
    val orderCount: Int,
    val revenuePaise: Long
)

data class PaymentBreakdownRow(
    val method: String,
    val txnCount: Int,
    val amountPaise: Long,
    val sharePercent: Double
)

data class HourlySalesRow(
    val hourOfDay: Int,
    val label: String,
    val orderCount: Int,
    val revenuePaise: Long
)

data class TaxReportRow(
    val taxLabel: String,
    val taxablePaise: Long,
    val taxPaise: Long,
    val cgstPaise: Long,
    val sgstPaise: Long
)

data class OutletComparisonRow(
    val outletId: String,
    val outletName: String,
    val orderCount: Int,
    val revenuePaise: Long
)

data class AggregatedReport(
    val grossRevenuePaise: Long = 0L,
    val totalOrders: Int = 0,
    val avgTicketPaise: Long = 0L,
    val totalTaxPaise: Long = 0L,
    val totalDiscountPaise: Long = 0L,
    val netSalesPaise: Long = 0L,
    val itemWise: List<ItemSalesRow> = emptyList(),
    val categoryWise: List<CategorySalesRow> = emptyList(),
    val staffWise: List<StaffSalesRow> = emptyList(),
    val paymentWise: List<PaymentBreakdownRow> = emptyList(),
    val hourlyWise: List<HourlySalesRow> = emptyList(),
    val taxSummary: TaxReportRow = TaxReportRow("GST", 0L, 0L, 0L, 0L)
)
