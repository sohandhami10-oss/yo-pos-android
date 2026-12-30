package com.yopos.app.data.remote

/**
 * Exact Firestore collection & document paths reverse-engineered from index.html.
 */
object FirebasePaths {
    fun orgDoc(orgId: String): String = "organizations/$orgId"
    fun orgCollection(orgId: String, collection: String): String = "organizations/$orgId/$collection"
    fun outletDoc(orgId: String, outletId: String): String = "organizations/$orgId/outlets/$outletId"
    fun outletCollection(orgId: String, outletId: String, collection: String): String =
        "organizations/$orgId/outlets/$outletId/$collection"

    // Well-known collections
    const val COL_USERS = "users"
    const val COL_OUTLETS = "outlets"
    const val COL_SETTINGS = "settings"
    const val DOC_CONFIG = "config"
    const val DOC_ACTIVE_TERMINAL_STATE = "activeTerminalState"
    const val DOC_WAITLIST_COUNTER = "waitlistCounter"
    const val COL_MENU_ITEMS = "menuItems"
    const val COL_DIGITAL_MENUS = "digitalMenus"
    const val COL_TABLES = "tables"
    const val COL_ORDERS = "orders"
    const val COL_KOT_TICKETS = "kotTickets"
    const val COL_INVOICES = "invoices"
    const val COL_INVOICE_SEQUENCES = "invoiceSequences"
    const val COL_CREDIT_NOTES = "creditNotes"
    const val COL_CUSTOMERS = "customers"
    const val COL_COUPONS = "coupons"
    const val COL_WAITLIST = "waitlist"
    const val COL_RESERVATIONS = "reservations"
    const val COL_INGREDIENTS = "ingredients"
    const val COL_PURCHASE_LOGS = "purchaseLogs"
    const val COL_WASTAGE_LOGS = "wastageLogs"
    const val COL_SHIFTS = "shifts"
    const val COL_ATTENDANCE = "attendance"
    const val COL_ROSTER = "roster"
    const val COL_SHIFT_TEMPLATES = "shiftTemplates"
    const val COL_LEAVE_REQUESTS = "leaveRequests"
    const val COL_FEEDBACK = "feedback"
    const val COL_AUDIT_LOGS = "auditLogs"
    const val COL_DAILY_SUMMARIES = "dailySummaries"
    const val COL_STAFF_FAVORITES = "staffFavorites"
    const val COL_SELF_ORDERS = "selfOrders"
    const val COL_PROCESSED_OPS = "processedOps"
    const val COL_LOYALTY_CAMPAIGNS = "loyaltyCampaigns"
    const val COL_MEMBERSHIP_PLANS = "membershipPlans"
    const val COL_MEMBER_SUBSCRIPTIONS = "memberSubscriptions"
    const val COL_MEMBERSHIP_USAGE = "membershipUsage"
    const val COL_TABLE_ALERTS = "tableAlerts"
    const val COL_OUTLET_TARGETS = "outletTargets"
    const val COL_ORDER_TRACKING = "orderTracking"
    const val COL_DEVICES = "devices"
    const val COL_AUDIT_TRAIL = "auditTrail"

    // Legacy fallback path from index.html line 6383
    fun legacyUserDoc(uid: String): String = "restaurants/default_restaurant/users/$uid"
}
