package com.yopos.app.domain.model

data class Organization(
    val id: String = "default_org",
    val name: String = "YO POS",
    val logoUrl: String = "",
    val gstin: String = "",
    val currency: String = "₹",
    val currencyCode: String = "INR"
)

data class OutletAssignment(
    val outletId: String = "",
    val role: String = "WAITER"
)

data class Outlet(
    val outletId: String = "",
    val orgId: String = "default_org",
    val name: String = "",
    val address: String = "",
    val phone: String = "",
    val gstin: String = "",
    val isActive: Boolean = true,
    val archived: Boolean = false,
    val assignedRole: UserRole = UserRole.WAITER
)

data class UserStaff(
    val uid: String = "",
    val orgId: String = "default_org",
    val email: String = "",
    val name: String = "",
    val phone: String = "",
    val pin: String = "",
    val role: UserRole = UserRole.WAITER,
    val isSuperAdmin: Boolean = false,
    val active: Boolean = true,
    val outlets: List<OutletAssignment> = emptyList(),
    val tutorialCompleted: Boolean = false
)

data class OperatorContext(
    val uid: String = "",
    val email: String = "",
    val name: String = "",
    val role: UserRole = UserRole.WAITER
) {
    val displayName: String
        get() = name.ifBlank { email.substringBefore("@").ifBlank { "Staff" } }

    val avatarInitial: String
        get() = displayName.firstOrNull()?.uppercase() ?: "Y"
}

data class LoyaltyTier(
    val id: String = "silver",
    val name: String = "Silver",
    val minThreshold: Long = 0,
    val earnMultiplier: Double = 1.0,
    val birthdayMultiplier: Double = 1.0,
    val discountPercent: Double = 0.0,
    val color: String = "#94a3b8"
)

data class OutletConfig(
    val resName: String = "YO POS",
    val logoUrl: String = "",
    val showLogoOnBill: Boolean = true,
    val showAddressOnBill: Boolean = true,
    val showGstinOnBill: Boolean = true,
    val showUpiOnBill: Boolean = true,
    val showQrOnInvoicePreview: Boolean = true,
    val showQrOnPrintedBill: Boolean = true,
    val faviconUrl: String = "",
    val invoiceTemplate: String = "{PREFIX}/{YYYY}/{SEQ6}",
    val defaultPaperWidth: String = "80mm",
    val billCopies: Int = 1,
    val kotCopies: Int = 1,
    val primaryColor: String = "#dc143c",
    val accentColor: String = "#10b981",
    val themeMode: String = "dark",
    val gstin: String = "27XXXXX0000X1Z5",
    val address: String = "",
    val phone: String = "",
    val fyPrefix: String = "YO/26-27",
    val businessType: String = "QSR",
    val currency: String = "₹",
    val currencyCode: String = "INR",
    val timeZone: String = "Asia/Kolkata",
    val billFooter: String = "Thank you! Visit Again.",
    val cfdTagline: String = "Freshly prepared to order — Thank you for visiting!",
    val cfdIdleTimeoutSec: Int = 60,
    val cfdPaidClearSec: Int = 8,
    val cfdDefaultDensity: String = "MEDIUM",
    val cfdShowWelcomeAnimation: Boolean = true,
    val cfdShowQrOnWelcome: Boolean = true,
    val cfdAutoShowOnOrderStart: Boolean = true,
    val posPinLock: Boolean = true,
    val lockOnLogin: Boolean = true,
    val autoLockMins: Int = 3,
    val sessionTimeoutMins: Int = 60,
    val tutorialEnabled: Boolean = true,
    val lockOnTabHidden: Boolean = true,
    val syncQuickPinToCloud: Boolean = false,
    val quickLockPinCloud: String = "",
    val managerPin: String = "",
    val requireManagerPinFor: List<String> = listOf("VOID_ORDER", "HIGH_DISCOUNT", "REFUND", "SHIFT_CLOSE"),
    val highDiscountThresholdPercent: Double = 15.0,
    val maxFailedPinAttempts: Int = 5,
    val lockoutMinutes: Int = 5,
    val allowQuickPinUnlock: Boolean = true,
    val allowStaffPinSwitch: Boolean = true,
    val forceLockAllDevices: Boolean = false,
    val forceLockTriggeredAt: Long = 0L,
    val taxInclusive: Boolean = false,
    val taxLabel: String = "GST",
    val splitTaxHalf: Boolean = true,
    val defaultGstPercent: Double = 5.0,
    val serviceChargePercent: Double = 0.0,
    val defaultPkgFeePaise: Long = 0L,
    val defaultDelFeePaise: Long = 0L,
    val tipSuggestionsCsv: String = "5,10,15",
    val autoApplyPkgOnTakeawayDelivery: Boolean = true,
    val upiVpa: String = "Mswipe.1400111825002735@indianbk",
    val upiMerchantName: String = "MSWIPE",
    val upiQrEnabled: Boolean = true,
    val ratingQrUrl: String = "",
    val feedbackUrl: String = "",
    val feedbackExpiryHours: Int = 24,
    val orgId: String = "default_org",
    val outletId: String = "",
    val showPaymentQrOnBill: Boolean = true,
    val showRatingQrOnPaidBill: Boolean = true,
    val showTaxBreakdownOnBill: Boolean = true,
    val selfOrderGuestFields: String = "OPTIONAL",
    val selfOrderAutoAccept: Boolean = false,
    val waCountryCode: String = "91",
    val customerCareEmail: String = "kulbdrbudha817@gmail.com",
    val customerCarePhone: String = "+919913536550",
    val customerCareWhatsapp: String = "+919913536550",
    val acceptedPaymentMethods: List<String> = listOf("CASH", "UPI", "CARD", "OTHER"),
    val allowPartialPayments: Boolean = true,
    val autoSettleExactCash: Boolean = false,
    val openDrawerOnCash: Boolean = false,
    val autoReconnectPrinter: Boolean = true,
    val maxSplitParties: Int = 8,
    val loyaltyEarnRate: Double = 5.0,
    val loyaltyPointValue: Double = 1.0,
    val minPointsToRedeem: Int = 10,
    val maxRedeemPercentOfBill: Double = 50.0,
    val birthdayBonusPoints: Int = 50,
    val firstOrderBonusEnabled: Boolean = true,
    val autoApplyPromo: Boolean = true,
    val allowFirstOrderPromos: Boolean = true,
    val deductStockOn: String = "INVOICE",
    val allowNegativeStock: Boolean = false,
    val globalLowStockThreshold: Int = 5,
    val lowStockNotify: Boolean = true,
    val digitalMenuEnabled: Boolean = true,
    val digitalMenuLayout: String = "GRID",
    val digitalMenuShowDietaryTags: Boolean = true,
    val waitlistEnabled: Boolean = true,
    val tokenPrefix: String = "T",
    val waitlistRequirePhone: Boolean = true,
    val waitlistMaxPartySize: Int = 12,
    val waitlistAutoExpireMins: Int = 90,
    val waitlistNotifyTemplate: String = "Hi {NAME}, your table at {RES} is ready! Token: {TOKEN}. Please approach the host stand.",
    val kdsWarnMins: Int = 10,
    val kdsCritMins: Int = 15,
    val voiceEnabled: Boolean = true,
    val voiceLanguage: String = "en-US",
    val kdsVolumePercent: Int = 80,
    val kdsRingtoneUrl: String = "",
    val kdsRingtoneLoop: Boolean = true,
    val kdsPopupAlertEnabled: Boolean = true,
    val kdsBackgroundAlertEnabled: Boolean = true,
    val kdsRingOnlyKitchenRole: Boolean = true,
    val notifyNewKot: Boolean = true,
    val notifySelfOrder: Boolean = true,
    val notifyLowStockToast: Boolean = true,
    val shiftReminderHours: Int = 8,
    val offlineModeEnabled: Boolean = true,
    val maxOutboxSize: Int = 500,
    val autoSyncIntervalSec: Int = 30,
    val syncConflictStrategy: String = "LAST_WRITE_WINS",
    val featureFlags: Map<String, Boolean> = mapOf(
        "selfOrdering" to true,
        "digitalMenuBoard" to true,
        "loyalty" to true,
        "splitBill" to true,
        "waitlist" to true,
        "tableReservations" to true,
        "smartUpsell" to true,
        "voiceAnnouncements" to true,
        "feedback" to true,
        "staffAttendance" to true
    ),
    val rolePermissions: Map<String, List<String>> = RolePermissions.DEFAULT_ROLE_PERMS
)

sealed interface AuthSessionState {
    data object Loading : AuthSessionState
    data object Unauthenticated : AuthSessionState
    data class Authenticated(
        val user: UserStaff,
        val operator: OperatorContext,
        val accessibleOutlets: List<Outlet>,
        val activeOutlet: Outlet?,
        val isSuperAdmin: Boolean,
        val isPinLocked: Boolean
    ) : AuthSessionState
}
