package com.yopos.app.presentation.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.ui.graphics.vector.ImageVector
import com.yopos.app.domain.model.RolePermissions
import com.yopos.app.domain.model.UserRole

enum class AppDestination(
    val route: String,
    val viewId: String,
    val label: String,
    val icon: ImageVector,
    val featureFlagKey: String? = null,
    val isSuperAdminOnly: Boolean = false
) {
    // Primary Bottom Nav Tabs (matching reference UI: Home, POS, Orders, Reports, More)
    DASHBOARD("dashboard", "view-dashboard", "Home", Icons.Rounded.Home),
    POS("pos", "view-pos", "POS", Icons.Rounded.ShoppingCart),
    BILLING("billing", "view-billing", "Orders", Icons.Rounded.ReceiptLong),
    REPORTS("reports", "view-reports", "Reports", Icons.Rounded.BarChart),

    // Additional Modules (via Quick Actions & More Bottom Sheet)
    TABLES("tables", "view-pos", "Tables", Icons.Rounded.TableRestaurant),
    KDS("kds", "view-kds", "Kitchen", Icons.Rounded.DeveloperBoard),
    WAITLIST("waitlist", "view-waitlist", "Waitlist", Icons.Rounded.Queue, "waitlist"),
    RESERVATIONS("reservations", "view-reservations", "Reservations", Icons.Rounded.CalendarMonth, "tableReservations"),
    CUSTOMERS("customers", "view-customers", "Customers", Icons.Rounded.Group),
    MEMBERSHIPS("memberships", "view-customers", "Memberships", Icons.Rounded.CardMembership),
    ORDER_TRACKING("order_tracking", "view-pos", "Live Track", Icons.Rounded.Timeline),
    SHIFTS("shifts", "view-shifts", "Shifts & Cash", Icons.Rounded.Payments),
    ATTENDANCE("attendance", "view-attendance", "Attendance", Icons.Rounded.EventAvailable, "staffAttendance"),
    SETTINGS("settings", "view-settings", "Settings", Icons.Rounded.Settings),
    CFD("cfd", "view-cfd", "Customer Display", Icons.Rounded.Tv),
    DIGITAL_MENU("digital_menu", "view-digital-menu", "Menu Board", Icons.Rounded.MenuBook, "digitalMenuBoard"),
    SUPPORT("support", "view-support", "Help & Support", Icons.Rounded.SupportAgent),

    // Super Admin Modules
    SA_DASHBOARD("sa_dashboard", "view-sa-dashboard", "All Outlets", Icons.Rounded.Hub, isSuperAdminOnly = true),
    SA_OUTLETS("sa_outlets", "view-sa-outlets", "Outlet Manager", Icons.Rounded.Store, isSuperAdminOnly = true),
    SA_STAFF("sa_staff", "view-sa-staff", "Org Staff", Icons.Rounded.AdminPanelSettings, isSuperAdminOnly = true),
    SA_MENU_COPY("sa_menu_copy", "view-sa-menu-copy", "Menu Merge", Icons.Rounded.ContentCopy, isSuperAdminOnly = true),
    SA_REPORTS("sa_reports", "view-sa-reports", "Chain Reports", Icons.Rounded.Assessment, isSuperAdminOnly = true),
    SA_ORG_SETTINGS("sa_org_settings", "view-sa-org-settings", "Org Settings", Icons.Rounded.Domain, isSuperAdminOnly = true),
    SA_AUDIT("sa_audit", "view-sa-audit", "Audit Logs", Icons.Rounded.Policy, isSuperAdminOnly = true);

    companion object {
        val primaryBottomTabs = listOf(DASHBOARD, POS, BILLING, REPORTS)

        fun accessiblePrimaryTabs(role: UserRole): List<AppDestination> =
            primaryBottomTabs.filter { RolePermissions.canAccessView(role, it.viewId) }

        fun accessibleMoreModules(
            role: UserRole,
            featureFlags: Map<String, Boolean>
        ): List<AppDestination> = entries.filter { dest ->
            dest !in primaryBottomTabs &&
                (!dest.isSuperAdminOnly || role == UserRole.SUPER_ADMIN) &&
                (dest.isSuperAdminOnly || dest == CFD || dest == DIGITAL_MENU || dest == SUPPORT || RolePermissions.canAccessView(role, dest.viewId)) &&
                (dest.featureFlagKey == null || featureFlags[dest.featureFlagKey] != false)
        }
    }
}
