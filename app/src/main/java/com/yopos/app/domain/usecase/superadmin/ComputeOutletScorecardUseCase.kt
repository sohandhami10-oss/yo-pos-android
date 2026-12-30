package com.yopos.app.domain.usecase.superadmin

import com.yopos.app.data.model.OutletHealthScorecard
import com.yopos.app.data.model.OutletTargetConfig
import com.yopos.app.data.model.ScoreStatus
import com.yopos.app.data.model.ScorecardMetric
import com.yopos.app.domain.model.Outlet
import com.yopos.app.domain.usecase.BusinessRules
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

data class RawOutletSignals(
    val outlet: Outlet,
    val revenuePaise: Long,
    val ticketCount: Int,
    val avgRating: Double, // 0..5
    val complaintCount: Int,
    val attendanceRate: Double, // 0..100
    val tableTurnover: Double, // turns/day
    val target: OutletTargetConfig
)

@Singleton
class ComputeOutletScorecardUseCase @Inject constructor() {

    operator fun invoke(signals: List<RawOutletSignals>, currency: String): List<OutletHealthScorecard> {
        if (signals.isEmpty()) return emptyList()

        val scored = signals.map { s ->
            val targetSales = s.target.dailySalesTargetPaise.coerceAtLeast(100_00L)
            val salesPct = ((s.revenuePaise.toDouble() / targetSales.toDouble()) * 100.0).coerceIn(0.0, 120.0)
            val salesScore = salesPct.coerceIn(0.0, 100.0).toInt()

            val foodScore = when {
                s.target.foodCostPercent <= 28.0 -> 96
                s.target.foodCostPercent <= 32.0 -> 82
                s.target.foodCostPercent <= 36.0 -> 64
                else -> 40
            }
            val laborScore = when {
                s.target.laborCostPercent <= 18.0 -> 95
                s.target.laborCostPercent <= 22.0 -> 80
                s.target.laborCostPercent <= 27.0 -> 60
                else -> 38
            }
            val ratingScore = if (s.avgRating <= 0.0) 80 else ((s.avgRating / 5.0) * 100.0).toInt().coerceIn(0, 100)
            val accuracyScore = (100 - (s.complaintCount * 8)).coerceIn(25, 100)
            val stockVarScore = when {
                s.target.stockVariancePercent <= 1.5 -> 95
                s.target.stockVariancePercent <= 3.0 -> 76
                else -> 48
            }
            val turnoverScore = ((s.tableTurnover / 4.0) * 100.0).toInt().coerceIn(30, 100)
            val attendanceScore = s.attendanceRate.toInt().coerceIn(0, 100)

            val metrics = listOf(
                ScorecardMetric(
                    "Sales vs Target", 25,
                    "${BusinessRules.formatCurrency(s.revenuePaise, currency)} / ${BusinessRules.formatCurrency(targetSales, currency)}",
                    salesScore, statusFor(salesScore)
                ),
                ScorecardMetric("Food Cost %", 15, "${String.format(Locale.US, "%.1f", s.target.foodCostPercent)}%", foodScore, statusFor(foodScore)),
                ScorecardMetric("Labor Cost %", 10, "${String.format(Locale.US, "%.1f", s.target.laborCostPercent)}%", laborScore, statusFor(laborScore)),
                ScorecardMetric("Customer Rating", 15, if (s.avgRating > 0) "★ ${String.format(Locale.US, "%.1f", s.avgRating)}" else "No data", ratingScore, statusFor(ratingScore)),
                ScorecardMetric("Order Accuracy", 10, "${s.complaintCount} complaints", accuracyScore, statusFor(accuracyScore)),
                ScorecardMetric("Stock Variance", 5, "${String.format(Locale.US, "%.1f", s.target.stockVariancePercent)}%", stockVarScore, statusFor(stockVarScore)),
                ScorecardMetric("Table Turnover", 10, "${String.format(Locale.US, "%.1f", s.tableTurnover)}x/day", turnoverScore, statusFor(turnoverScore)),
                ScorecardMetric("Staff Attendance", 10, "$attendanceScore%", attendanceScore, statusFor(attendanceScore))
            )

            val weighted = (
                salesScore * 0.25 +
                    foodScore * 0.15 +
                    laborScore * 0.10 +
                    ratingScore * 0.15 +
                    accuracyScore * 0.10 +
                    stockVarScore * 0.05 +
                    turnoverScore * 0.10 +
                    attendanceScore * 0.10
                ).toInt().coerceIn(0, 100)

            val status = statusFor(weighted)
            val trend = if (salesPct >= 80.0 && ratingScore >= 75) 4 else if (weighted < 60) -6 else 1
            val alert = if (status == ScoreStatus.CRITICAL) {
                "Health score dropped to $weighted/100 — review ${metrics.minByOrNull { it.scoreOutOf100 }?.name ?: "sales"}"
            } else null

            OutletHealthScorecard(
                outletId = s.outlet.outletId,
                outletName = s.outlet.name.ifBlank { s.outlet.outletId },
                healthScore = weighted,
                status = status,
                trendDelta = trend,
                rank = 0,
                revenuePaise = s.revenuePaise,
                ticketCount = s.ticketCount,
                metrics = metrics,
                alertMessage = alert
            )
        }

        return scored.sortedByDescending { it.healthScore }
            .mapIndexed { idx, card -> card.copy(rank = idx + 1) }
    }

    private fun statusFor(score: Int): ScoreStatus = when {
        score >= 78 -> ScoreStatus.HEALTHY
        score >= 58 -> ScoreStatus.WARNING
        else -> ScoreStatus.CRITICAL
    }
}
