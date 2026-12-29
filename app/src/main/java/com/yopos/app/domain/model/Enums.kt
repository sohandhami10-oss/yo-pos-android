package com.yopos.app.domain.model

enum class UserRole(val key: String, val displayName: String) {
    SUPER_ADMIN("SUPER_ADMIN", "Super Admin"),
    OUTLET_ADMIN("OUTLET_ADMIN", "Outlet Admin"),
    ADMIN("ADMIN", "Admin"),
    CASHIER("CASHIER", "Cashier"),
    WAITER("WAITER", "Waiter"),
    KITCHEN("KITCHEN", "Kitchen");

    val isAdmin: Boolean
        get() = this == SUPER_ADMIN || this == OUTLET_ADMIN || this == ADMIN

    companion object {
        fun fromKey(key: String?): UserRole =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: WAITER
    }
}

enum class OrderState(val key: String) {
    DRAFT("DRAFT"),
    SENT_TO_KITCHEN("SENT_TO_KITCHEN"),
    PARTIALLY_READY("PARTIALLY_READY"),
    READY("READY"),
    BILLED("BILLED"),
    PARTIALLY_PAID("PARTIALLY_PAID"),
    PAID("PAID"),
    CLOSED("CLOSED"),
    CANCELLED("CANCELLED"),
    VOID("VOID");

    companion object {
        fun fromKey(key: String?): OrderState =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: DRAFT
    }
}

enum class OrderChannel(val key: String, val label: String) {
    DINE_IN("DINE_IN", "Dine-In"),
    TAKEAWAY("TAKEAWAY", "Takeaway"),
    DELIVERY("DELIVERY", "Delivery");

    companion object {
        fun fromKey(key: String?): OrderChannel =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: DINE_IN
    }
}

enum class TableStatus(val key: String) {
    FREE("FREE"),
    OCCUPIED("OCCUPIED"),
    BILL_PRINTED("BILL_PRINTED"),
    RESERVED("RESERVED");

    companion object {
        fun fromKey(key: String?): TableStatus =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: FREE
    }
}

enum class KotStatus(val key: String) {
    NEW("NEW"),
    PREPARING("PREPARING"),
    READY("READY"),
    COMPLETED("COMPLETED"),
    VOID("VOID");

    companion object {
        fun fromKey(key: String?): KotStatus =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: NEW
    }
}

enum class BillStatus(val key: String) {
    UNPAID("UNPAID"),
    PARTIALLY_PAID("PARTIALLY_PAID"),
    PAID("PAID"),
    PENDING("PENDING"),
    FAILED("FAILED"),
    VOIDED_REOPENED("VOIDED_REOPENED");

    companion object {
        fun fromKey(key: String?): BillStatus =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: UNPAID
    }
}

enum class OutboxOpType(val key: String) {
    KOT("KOT"),
    INVOICE_SETTLE_BUNDLE("INVOICE_SETTLE_BUNDLE"),
    PAYMENT("PAYMENT"),
    CREDIT_NOTE("CREDIT_NOTE"),
    WASTAGE("WASTAGE"),
    VOID_ORDER("VOID_ORDER");

    companion object {
        fun fromKey(key: String?): OutboxOpType =
            entries.firstOrNull { it.key == key } ?: KOT
    }
}

enum class OutboxStatus(val key: String) {
    PENDING("PENDING"),
    SYNCED("SYNCED"),
    DEAD_LETTER("DEAD_LETTER");

    companion object {
        fun fromKey(key: String?): OutboxStatus =
            entries.firstOrNull { it.key == key } ?: PENDING
    }
}

enum class ThemeModeOption(val key: String) {
    DARK("dark"),
    LIGHT("light"),
    SYSTEM("system");

    companion object {
        fun fromKey(key: String?): ThemeModeOption =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: DARK
    }
}

object RolePermissions {
    val ROLE_VIEWS: Map<UserRole, List<String>> = mapOf(
        UserRole.SUPER_ADMIN to listOf(
            "view-dashboard", "view-pos", "view-kds", "view-waitlist",
            "view-reservations", "view-billing", "view-reports",
            "view-shifts", "view-attendance", "view-customers", "view-settings"
        ),
        UserRole.OUTLET_ADMIN to listOf(
            "view-dashboard", "view-pos", "view-kds", "view-waitlist",
            "view-reservations", "view-billing", "view-reports",
            "view-shifts", "view-attendance", "view-customers", "view-settings"
        ),
        UserRole.ADMIN to listOf(
            "view-dashboard", "view-pos", "view-kds", "view-waitlist",
            "view-reservations", "view-billing", "view-reports",
            "view-shifts", "view-attendance", "view-customers", "view-settings"
        ),
        UserRole.CASHIER to listOf(
            "view-pos", "view-kds", "view-waitlist", "view-reservations",
            "view-billing", "view-reports", "view-shifts", "view-attendance", "view-customers"
        ),
        UserRole.WAITER to listOf(
            "view-pos", "view-kds", "view-waitlist", "view-reservations",
            "view-attendance", "view-customers"
        ),
        UserRole.KITCHEN to listOf("view-kds", "view-attendance")
    )

    val DEFAULT_ROLE_PERMS: Map<String, List<String>> = mapOf(
        "OUTLET_ADMIN" to listOf(
            "kot.send", "bill.create", "bill.pay", "bill.void", "bill.refund",
            "discount.manual", "table.transfer", "kds.update", "menu.edit",
            "inventory.adjust", "shift.open", "shift.close", "reports.export", "settings.edit"
        ),
        "ADMIN" to listOf(
            "kot.send", "bill.create", "bill.pay", "bill.void", "bill.refund",
            "discount.manual", "table.transfer", "kds.update", "menu.edit",
            "inventory.adjust", "shift.open", "shift.close", "reports.export", "settings.edit"
        ),
        "CASHIER" to listOf(
            "kot.send", "bill.create", "bill.pay", "table.transfer",
            "kds.update", "shift.open", "shift.close", "reports.export"
        ),
        "WAITER" to listOf("kot.send", "table.transfer", "kds.update"),
        "KITCHEN" to listOf("kds.update")
    )

    fun canAccessView(role: UserRole, viewId: String): Boolean {
        if (viewId.startsWith("view-sa-")) return role == UserRole.SUPER_ADMIN
        return ROLE_VIEWS[role]?.contains(viewId) == true
    }

    fun canDo(role: UserRole, actionKey: String, customMatrix: Map<String, List<String>>? = null): Boolean {
        if (role == UserRole.SUPER_ADMIN) return true
        val matrix = customMatrix ?: DEFAULT_ROLE_PERMS
        return matrix[role.key]?.contains(actionKey) == true
    }
}
