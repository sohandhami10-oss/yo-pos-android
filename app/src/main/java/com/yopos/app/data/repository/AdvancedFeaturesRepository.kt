package com.yopos.app.data.repository

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.yopos.app.data.model.*
import com.yopos.app.data.remote.FirebasePaths
import com.yopos.app.domain.model.OrderChannel
import com.yopos.app.domain.model.UserRole
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

interface AdvancedFeaturesRepository {
    // Organization / Super Admin
    fun observeOrganization(orgId: String): Flow<Organization>
    suspend fun saveOrganization(org: Organization): Result<Unit>
    fun observeOutletDetails(orgId: String): Flow<List<OutletDetail>>
    suspend fun saveOutletDetail(detail: OutletDetail): Result<Unit>
    suspend fun archiveOutlet(orgId: String, outletId: String): Result<Unit>
    suspend fun assignStaffMember(
        orgId: String,
        uid: String,
        name: String,
        email: String,
        role: UserRole,
        outletIds: List<String>
    ): Result<Unit>
    suspend fun removeStaffMember(orgId: String, uid: String): Result<Unit>
    suspend fun copyMenuToTargets(
        orgId: String,
        sourceOutletId: String,
        targetOutletIds: List<String>,
        overwrite: Boolean,
        categoryFilter: String?,
        onProgress: (Float, String) -> Unit
    ): Result<Int>

    // Loyalty Campaigns
    fun observeCampaigns(orgId: String, outletId: String): Flow<List<LoyaltyCampaign>>
    suspend fun saveCampaign(orgId: String, outletId: String, campaign: LoyaltyCampaign): Result<Unit>
    suspend fun deleteCampaign(orgId: String, outletId: String, id: String): Result<Unit>

    // Memberships / Subscriptions
    fun observeMembershipPlans(orgId: String, outletId: String): Flow<List<MembershipPlan>>
    suspend fun saveMembershipPlan(orgId: String, outletId: String, plan: MembershipPlan): Result<Unit>
    suspend fun deleteMembershipPlan(orgId: String, outletId: String, planId: String): Result<Unit>
    fun observeSubscriptions(orgId: String, outletId: String): Flow<List<MemberSubscription>>
    suspend fun enrollMember(orgId: String, outletId: String, plan: MembershipPlan, customerName: String, customerPhone: String, customerId: String): Result<MemberSubscription>
    suspend fun updateSubscriptionStatus(orgId: String, outletId: String, subId: String, status: String, note: String): Result<Unit>
    suspend fun renewSubscription(orgId: String, outletId: String, sub: MemberSubscription, plan: MembershipPlan?): Result<Unit>
    suspend fun redeemMembershipCredit(orgId: String, outletId: String, sub: MemberSubscription, note: String): Result<Unit>
    fun observeMembershipUsage(orgId: String, outletId: String): Flow<List<MembershipUsageLog>>

    // QR Table Ordering 2.0: Service Alerts
    fun observeTableAlerts(orgId: String, outletId: String): Flow<List<TableServiceAlert>>
    suspend fun resolveTableAlert(orgId: String, outletId: String, alertId: String): Result<Unit>

    // Live Order Tracking
    fun observeLiveTracking(orgId: String, outletId: String): Flow<List<TrackedOrderSnapshot>>

    // Scorecard Targets
    suspend fun fetchOutletTarget(orgId: String, outletId: String): OutletTargetConfig
    suspend fun saveOutletTarget(orgId: String, target: OutletTargetConfig): Result<Unit>
}

@Singleton
class AdvancedFeaturesRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore
) : AdvancedFeaturesRepository {

    private fun outletCol(orgId: String, outletId: String, name: String) =
        firestore.collection(FirebasePaths.outletCollection(orgId, outletId, name))

    private fun orgCol(orgId: String, name: String) =
        firestore.collection(FirebasePaths.orgCollection(orgId, name))

    private fun orgDoc(orgId: String) =
        firestore.document(FirebasePaths.orgDoc(orgId))

    override fun observeOrganization(orgId: String): Flow<Organization> = callbackFlow {
        val reg = orgDoc(orgId).addSnapshotListener { snap, _ ->
            if (snap == null || !snap.exists()) {
                trySend(Organization(orgId = orgId))
                return@addSnapshotListener
            }
            trySend(
                Organization(
                    orgId = orgId,
                    name = snap.getString("name") ?: "YO POS Chain",
                    logoUrl = snap.getString("logoUrl") ?: "",
                    defaultGstin = snap.getString("gstin") ?: snap.getString("defaultGstin") ?: "",
                    primaryColor = snap.getString("primaryColor") ?: "#DC143C",
                    accentColor = snap.getString("accentColor") ?: "#10B981",
                    currencySymbol = snap.getString("currency") ?: snap.getString("currencySymbol") ?: "₹",
                    currencyCode = snap.getString("currencyCode") ?: "INR",
                    timeZone = snap.getString("timeZone") ?: "Asia/Kolkata",
                    timeFormat = snap.getString("timeFormat") ?: "12h",
                    taxInclusive = snap.getBoolean("taxInclusive") ?: false,
                    defaultGstPercent = snap.getDouble("defaultGstPercent") ?: 5.0,
                    invoicePrefix = snap.getString("invoicePrefix") ?: "YO/26-27",
                    updatedAtMs = snap.getTimestamp("updatedAt")?.toDate()?.time ?: 0L
                )
            )
        }
        awaitClose { reg.remove() }
    }

    override suspend fun saveOrganization(org: Organization): Result<Unit> = runCatching {
        orgDoc(org.orgId).set(
            mapOf(
                "name" to org.name.trim(),
                "logoUrl" to org.logoUrl.trim(),
                "gstin" to org.defaultGstin.trim(),
                "defaultGstin" to org.defaultGstin.trim(),
                "primaryColor" to org.primaryColor.trim(),
                "accentColor" to org.accentColor.trim(),
                "currency" to org.currencySymbol.trim(),
                "currencySymbol" to org.currencySymbol.trim(),
                "currencyCode" to org.currencyCode.trim().uppercase(),
                "timeZone" to org.timeZone,
                "timeFormat" to org.timeFormat,
                "taxInclusive" to org.taxInclusive,
                "defaultGstPercent" to org.defaultGstPercent,
                "invoicePrefix" to org.invoicePrefix.trim(),
                "updatedAt" to FieldValue.serverTimestamp()
            ),
            SetOptions.merge()
        ).await()
        Unit
    }

    override fun observeOutletDetails(orgId: String): Flow<List<OutletDetail>> = callbackFlow {
        val reg = orgCol(orgId, FirebasePaths.COL_OUTLETS).addSnapshotListener { snap, _ ->
            snap ?: return@addSnapshotListener
            val list = snap.documents.mapNotNull { d ->
                if (d.getBoolean("archived") == true) return@mapNotNull null
                OutletDetail(
                    outletId = d.id,
                    orgId = orgId,
                    name = d.getString("name") ?: d.id,
                    address = d.getString("address") ?: "",
                    phone = d.getString("phone") ?: "",
                    gstin = d.getString("gstin") ?: "",
                    logoUrl = d.getString("logoUrl") ?: "",
                    managerUid = d.getString("managerUid") ?: "",
                    managerName = d.getString("managerName") ?: "",
                    operatingHours = d.getString("operatingHours") ?: "09:00 - 23:00",
                    isActive = d.getBoolean("isActive") ?: true,
                    archived = false
                )
            }.sortedBy { it.name.lowercase() }
            trySend(list)
        }
        awaitClose { reg.remove() }
    }

    override suspend fun saveOutletDetail(detail: OutletDetail): Result<Unit> = runCatching {
        val col = orgCol(detail.orgId, FirebasePaths.COL_OUTLETS)
        val docRef = if (detail.outletId.isNotBlank()) col.document(detail.outletId) else col.document()
        docRef.set(
            mapOf(
                "name" to detail.name.trim(),
                "address" to detail.address.trim(),
                "phone" to detail.phone.trim(),
                "gstin" to detail.gstin.trim(),
                "logoUrl" to detail.logoUrl.trim(),
                "managerUid" to detail.managerUid.trim(),
                "managerName" to detail.managerName.trim(),
                "operatingHours" to detail.operatingHours.trim(),
                "isActive" to detail.isActive,
                "archived" to false,
                "updatedAt" to FieldValue.serverTimestamp()
            ),
            SetOptions.merge()
        ).await()
        Unit
    }

    override suspend fun archiveOutlet(orgId: String, outletId: String): Result<Unit> = runCatching {
        orgCol(orgId, FirebasePaths.COL_OUTLETS).document(outletId)
            .update(mapOf("archived" to true, "isActive" to false, "updatedAt" to FieldValue.serverTimestamp()))
            .await()
        Unit
    }

    override suspend fun assignStaffMember(
        orgId: String,
        uid: String,
        name: String,
        email: String,
        role: UserRole,
        outletIds: List<String>
    ): Result<Unit> = runCatching {
        val cleanUid = uid.trim()
        require(cleanUid.isNotBlank()) { "Staff UID is required" }
        val outletsList = outletIds.map { oid ->
            mapOf("outletId" to oid, "role" to role.key)
        }
        orgCol(orgId, FirebasePaths.COL_USERS).document(cleanUid).set(
            mapOf(
                "uid" to cleanUid,
                "name" to name.trim().ifBlank { email.substringBefore("@").ifBlank { "Staff" } },
                "email" to email.trim(),
                "role" to role.key,
                "isSuperAdmin" to (role == UserRole.SUPER_ADMIN),
                "outletIds" to outletIds,
                "outlets" to outletsList,
                "active" to true,
                "updatedAt" to FieldValue.serverTimestamp()
            ),
            SetOptions.merge()
        ).await()
        Unit
    }

    override suspend fun removeStaffMember(orgId: String, uid: String): Result<Unit> = runCatching {
        orgCol(orgId, FirebasePaths.COL_USERS).document(uid)
            .update(mapOf("active" to false, "updatedAt" to FieldValue.serverTimestamp()))
            .await()
        Unit
    }

    override suspend fun copyMenuToTargets(
        orgId: String,
        sourceOutletId: String,
        targetOutletIds: List<String>,
        overwrite: Boolean,
        categoryFilter: String?,
        onProgress: (Float, String) -> Unit
    ): Result<Int> = runCatching {
        require(sourceOutletId.isNotBlank()) { "Select a source outlet" }
        require(targetOutletIds.isNotEmpty()) { "Select at least one target outlet" }
        onProgress(0.05f, "Loading source menu...")

        val srcSnap = outletCol(orgId, sourceOutletId, FirebasePaths.COL_MENU_ITEMS).get().await()
        val srcDocs = srcSnap.documents.filter { d ->
            d.getBoolean("archived") != true &&
                (categoryFilter.isNullOrBlank() || categoryFilter == "All Categories" ||
                    (d.getString("category") ?: "").equals(categoryFilter, ignoreCase = true))
        }
        var totalCopied = 0
        val totalWork = (srcDocs.size * targetOutletIds.size).coerceAtLeast(1)
        var done = 0

        targetOutletIds.forEach { targetId ->
            if (targetId == sourceOutletId) return@forEach
            val targetCol = outletCol(orgId, targetId, FirebasePaths.COL_MENU_ITEMS)
            val existingNames = if (!overwrite) {
                targetCol.get().await().documents
                    .filter { it.getBoolean("archived") != true }
                    .mapNotNull { it.getString("name")?.lowercase()?.trim() }
                    .toSet()
            } else emptySet()

            srcDocs.forEach { doc ->
                val data = doc.data ?: return@forEach
                val itemName = (data["name"] as? String)?.lowercase()?.trim().orEmpty()
                if (overwrite || !existingNames.contains(itemName)) {
                    val destRef = if (overwrite) targetCol.document(doc.id) else targetCol.document()
                    destRef.set(data, SetOptions.merge()).await()
                    totalCopied++
                }
                done++
                onProgress((done.toFloat() / totalWork.toFloat()).coerceIn(0.05f, 0.99f), "Copying to $targetId ($done/$totalWork)...")
            }
        }
        onProgress(1f, "Completed!")
        totalCopied
    }

    // ==================== LOYALTY CAMPAIGNS ====================
    override fun observeCampaigns(orgId: String, outletId: String): Flow<List<LoyaltyCampaign>> = callbackFlow {
        val reg = outletCol(orgId, outletId, FirebasePaths.COL_LOYALTY_CAMPAIGNS)
            .addSnapshotListener { snap, _ ->
                snap ?: return@addSnapshotListener
                val list = snap.documents.map { d ->
                    val segName = d.getString("targetSegment") ?: CustomerSegment.REGULAR.name
                    LoyaltyCampaign(
                        id = d.id,
                        title = d.getString("title") ?: "",
                        code = d.getString("code") ?: "",
                        description = d.getString("description") ?: "",
                        targetSegment = runCatching { CustomerSegment.valueOf(segName) }.getOrDefault(CustomerSegment.REGULAR),
                        discountType = d.getString("discountType") ?: "PERCENT",
                        discountValue = d.getDouble("discountValue") ?: 10.0,
                        minOrderRupees = d.getDouble("minOrderRupees") ?: 0.0,
                        validUntilDate = d.getString("validUntilDate") ?: "",
                        active = d.getBoolean("active") ?: true,
                        redemptions = (d.getLong("redemptions") ?: 0L).toInt(),
                        revenueGeneratedPaise = d.getLong("revenueGeneratedPaise") ?: 0L
                    )
                }
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    override suspend fun saveCampaign(orgId: String, outletId: String, campaign: LoyaltyCampaign): Result<Unit> = runCatching {
        val col = outletCol(orgId, outletId, FirebasePaths.COL_LOYALTY_CAMPAIGNS)
        val ref = if (campaign.id.isNotBlank()) col.document(campaign.id) else col.document()
        ref.set(
            mapOf(
                "title" to campaign.title.trim(),
                "code" to campaign.code.trim().uppercase(),
                "description" to campaign.description.trim(),
                "targetSegment" to campaign.targetSegment.name,
                "discountType" to campaign.discountType,
                "discountValue" to campaign.discountValue,
                "minOrderRupees" to campaign.minOrderRupees,
                "validUntilDate" to campaign.validUntilDate,
                "active" to campaign.active,
                "redemptions" to campaign.redemptions,
                "revenueGeneratedPaise" to campaign.revenueGeneratedPaise,
                "updatedAt" to FieldValue.serverTimestamp()
            ),
            SetOptions.merge()
        ).await()
        Unit
    }

    override suspend fun deleteCampaign(orgId: String, outletId: String, id: String): Result<Unit> = runCatching {
        outletCol(orgId, outletId, FirebasePaths.COL_LOYALTY_CAMPAIGNS).document(id).delete().await()
        Unit
    }

    // ==================== MEMBERSHIPS ====================
    override fun observeMembershipPlans(orgId: String, outletId: String): Flow<List<MembershipPlan>> = callbackFlow {
        val reg = outletCol(orgId, outletId, FirebasePaths.COL_MEMBERSHIP_PLANS)
            .addSnapshotListener { snap, _ ->
                snap ?: return@addSnapshotListener
                val list = snap.documents.map { d ->
                    val tName = d.getString("type") ?: MembershipPlanType.FIXED_MEALS.name
                    MembershipPlan(
                        id = d.id,
                        name = d.getString("name") ?: "",
                        type = runCatching { MembershipPlanType.valueOf(tName) }.getOrDefault(MembershipPlanType.FIXED_MEALS),
                        pricePaise = d.getLong("pricePaise") ?: 0L,
                        validityDays = (d.getLong("validityDays") ?: 30L).toInt(),
                        totalMeals = (d.getLong("totalMeals") ?: 20L).toInt(),
                        discountPercent = d.getDouble("discountPercent") ?: 0.0,
                        freeItemName = d.getString("freeItemName") ?: "",
                        description = d.getString("description") ?: "",
                        active = d.getBoolean("active") ?: true,
                        memberCount = (d.getLong("memberCount") ?: 0L).toInt()
                    )
                }
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    override suspend fun saveMembershipPlan(orgId: String, outletId: String, plan: MembershipPlan): Result<Unit> = runCatching {
        val col = outletCol(orgId, outletId, FirebasePaths.COL_MEMBERSHIP_PLANS)
        val ref = if (plan.id.isNotBlank()) col.document(plan.id) else col.document()
        ref.set(
            mapOf(
                "name" to plan.name.trim(),
                "type" to plan.type.name,
                "pricePaise" to plan.pricePaise,
                "validityDays" to plan.validityDays.coerceAtLeast(1),
                "totalMeals" to plan.totalMeals.coerceAtLeast(0),
                "discountPercent" to plan.discountPercent,
                "freeItemName" to plan.freeItemName.trim(),
                "description" to plan.description.trim(),
                "active" to plan.active,
                "updatedAt" to FieldValue.serverTimestamp()
            ),
            SetOptions.merge()
        ).await()
        Unit
    }

    override suspend fun deleteMembershipPlan(orgId: String, outletId: String, planId: String): Result<Unit> = runCatching {
        outletCol(orgId, outletId, FirebasePaths.COL_MEMBERSHIP_PLANS).document(planId).delete().await()
        Unit
    }

    override fun observeSubscriptions(orgId: String, outletId: String): Flow<List<MemberSubscription>> = callbackFlow {
        val reg = outletCol(orgId, outletId, FirebasePaths.COL_MEMBER_SUBSCRIPTIONS)
            .orderBy("startAtMs", Query.Direction.DESCENDING)
            .limit(200)
            .addSnapshotListener { snap, _ ->
                snap ?: return@addSnapshotListener
                val list = snap.documents.map { d ->
                    val tName = d.getString("planType") ?: MembershipPlanType.FIXED_MEALS.name
                    MemberSubscription(
                        id = d.id,
                        planId = d.getString("planId") ?: "",
                        planName = d.getString("planName") ?: "",
                        planType = runCatching { MembershipPlanType.valueOf(tName) }.getOrDefault(MembershipPlanType.FIXED_MEALS),
                        customerId = d.getString("customerId") ?: "",
                        customerName = d.getString("customerName") ?: "",
                        customerPhone = d.getString("customerPhone") ?: "",
                        membershipCode = d.getString("membershipCode") ?: d.id,
                        remainingMeals = (d.getLong("remainingMeals") ?: 0L).toInt(),
                        totalMeals = (d.getLong("totalMeals") ?: 0L).toInt(),
                        discountPercent = d.getDouble("discountPercent") ?: 0.0,
                        freeItemName = d.getString("freeItemName") ?: "",
                        amountPaidPaise = d.getLong("amountPaidPaise") ?: 0L,
                        status = d.getString("status") ?: "ACTIVE",
                        startAtMs = d.getLong("startAtMs") ?: 0L,
                        expiresAtMs = d.getLong("expiresAtMs") ?: 0L
                    )
                }
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    override suspend fun enrollMember(
        orgId: String,
        outletId: String,
        plan: MembershipPlan,
        customerName: String,
        customerPhone: String,
        customerId: String
    ): Result<MemberSubscription> = runCatching {
        val now = System.currentTimeMillis()
        val exp = now + (plan.validityDays.coerceAtLeast(1) * 86_400_000L)
        val code = "MEM-${UUID.randomUUID().toString().take(6).uppercase()}"
        val col = outletCol(orgId, outletId, FirebasePaths.COL_MEMBER_SUBSCRIPTIONS)
        val ref = col.document()
        val sub = MemberSubscription(
            id = ref.id,
            planId = plan.id,
            planName = plan.name,
            planType = plan.type,
            customerId = customerId,
            customerName = customerName.trim(),
            customerPhone = customerPhone.trim(),
            membershipCode = code,
            remainingMeals = if (plan.type == MembershipPlanType.FIXED_MEALS) plan.totalMeals else 0,
            totalMeals = plan.totalMeals,
            discountPercent = plan.discountPercent,
            freeItemName = plan.freeItemName,
            amountPaidPaise = plan.pricePaise,
            status = "ACTIVE",
            startAtMs = now,
            expiresAtMs = exp
        )
        val batch = firestore.batch()
        batch.set(
            ref,
            mapOf(
                "planId" to sub.planId,
                "planName" to sub.planName,
                "planType" to sub.planType.name,
                "customerId" to sub.customerId,
                "customerName" to sub.customerName,
                "customerPhone" to sub.customerPhone,
                "membershipCode" to sub.membershipCode,
                "remainingMeals" to sub.remainingMeals,
                "totalMeals" to sub.totalMeals,
                "discountPercent" to sub.discountPercent,
                "freeItemName" to sub.freeItemName,
                "amountPaidPaise" to sub.amountPaidPaise,
                "status" to sub.status,
                "startAtMs" to sub.startAtMs,
                "expiresAtMs" to sub.expiresAtMs
            )
        )
        if (plan.id.isNotBlank()) {
            batch.update(
                outletCol(orgId, outletId, FirebasePaths.COL_MEMBERSHIP_PLANS).document(plan.id),
                "memberCount", FieldValue.increment(1L)
            )
        }
        batch.set(
            outletCol(orgId, outletId, FirebasePaths.COL_MEMBERSHIP_USAGE).document(),
            mapOf(
                "subscriptionId" to ref.id,
                "customerName" to sub.customerName,
                "planName" to sub.planName,
                "action" to "ENROLLED",
                "note" to "Code $code activated",
                "timestampMs" to now
            )
        )
        batch.commit().await()
        sub
    }

    override suspend fun updateSubscriptionStatus(
        orgId: String,
        outletId: String,
        subId: String,
        status: String,
        note: String
    ): Result<Unit> = runCatching {
        outletCol(orgId, outletId, FirebasePaths.COL_MEMBER_SUBSCRIPTIONS).document(subId)
            .update("status", status).await()
        outletCol(orgId, outletId, FirebasePaths.COL_MEMBERSHIP_USAGE).add(
            mapOf(
                "subscriptionId" to subId,
                "action" to status,
                "note" to note,
                "timestampMs" to System.currentTimeMillis()
            )
        ).await()
        Unit
    }

    override suspend fun renewSubscription(
        orgId: String,
        outletId: String,
        sub: MemberSubscription,
        plan: MembershipPlan?
    ): Result<Unit> = runCatching {
        val addDays = plan?.validityDays ?: 30
        val baseStart = maxOf(System.currentTimeMillis(), sub.expiresAtMs)
        val newExp = baseStart + (addDays * 86_400_000L)
        val newMeals = if (sub.planType == MembershipPlanType.FIXED_MEALS) {
            sub.remainingMeals + (plan?.totalMeals ?: sub.totalMeals)
        } else sub.remainingMeals
        outletCol(orgId, outletId, FirebasePaths.COL_MEMBER_SUBSCRIPTIONS).document(sub.id).update(
            mapOf(
                "status" to "ACTIVE",
                "expiresAtMs" to newExp,
                "remainingMeals" to newMeals
            )
        ).await()
        outletCol(orgId, outletId, FirebasePaths.COL_MEMBERSHIP_USAGE).add(
            mapOf(
                "subscriptionId" to sub.id,
                "customerName" to sub.customerName,
                "planName" to sub.planName,
                "action" to "RENEWED",
                "note" to "Extended +$addDays days",
                "timestampMs" to System.currentTimeMillis()
            )
        ).await()
        Unit
    }

    override suspend fun redeemMembershipCredit(
        orgId: String,
        outletId: String,
        sub: MemberSubscription,
        note: String
    ): Result<Unit> = runCatching {
        val ref = outletCol(orgId, outletId, FirebasePaths.COL_MEMBER_SUBSCRIPTIONS).document(sub.id)
        if (sub.planType == MembershipPlanType.FIXED_MEALS) {
            require(sub.remainingMeals > 0) { "No meal credits remaining" }
            ref.update("remainingMeals", FieldValue.increment(-1L)).await()
        }
        outletCol(orgId, outletId, FirebasePaths.COL_MEMBERSHIP_USAGE).add(
            mapOf(
                "subscriptionId" to sub.id,
                "customerName" to sub.customerName,
                "planName" to sub.planName,
                "action" to if (sub.planType == MembershipPlanType.FIXED_MEALS) "REDEEM_MEAL" else "DISCOUNT_APPLIED",
                "note" to note.ifBlank { "Applied at POS" },
                "timestampMs" to System.currentTimeMillis()
            )
        ).await()
        Unit
    }

    override fun observeMembershipUsage(orgId: String, outletId: String): Flow<List<MembershipUsageLog>> = callbackFlow {
        val reg = outletCol(orgId, outletId, FirebasePaths.COL_MEMBERSHIP_USAGE)
            .orderBy("timestampMs", Query.Direction.DESCENDING)
            .limit(80)
            .addSnapshotListener { snap, _ ->
                snap ?: return@addSnapshotListener
                val list = snap.documents.map { d ->
                    MembershipUsageLog(
                        id = d.id,
                        subscriptionId = d.getString("subscriptionId") ?: "",
                        customerName = d.getString("customerName") ?: "",
                        planName = d.getString("planName") ?: "",
                        action = d.getString("action") ?: "",
                        note = d.getString("note") ?: "",
                        timestampMs = d.getLong("timestampMs") ?: 0L
                    )
                }
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    // ==================== TABLE ALERTS (QR ORDERING 2.0) ====================
    override fun observeTableAlerts(orgId: String, outletId: String): Flow<List<TableServiceAlert>> = callbackFlow {
        val reg = outletCol(orgId, outletId, FirebasePaths.COL_TABLE_ALERTS)
            .whereEqualTo("status", "OPEN")
            .addSnapshotListener { snap, _ ->
                snap ?: return@addSnapshotListener
                val list = snap.documents.map { d ->
                    TableServiceAlert(
                        id = d.id,
                        table = d.getString("table") ?: "",
                        type = d.getString("type") ?: "CALL_WAITER",
                        guestName = d.getString("guestName") ?: "Guest",
                        note = d.getString("note") ?: "",
                        status = d.getString("status") ?: "OPEN",
                        createdAtMs = d.getLong("createdAtMs") ?: d.getTimestamp("createdAt")?.toDate()?.time ?: System.currentTimeMillis()
                    )
                }.sortedByDescending { it.createdAtMs }
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    override suspend fun resolveTableAlert(orgId: String, outletId: String, alertId: String): Result<Unit> = runCatching {
        outletCol(orgId, outletId, FirebasePaths.COL_TABLE_ALERTS).document(alertId)
            .update(mapOf("status" to "RESOLVED", "resolvedAt" to FieldValue.serverTimestamp()))
            .await()
        Unit
    }

    // ==================== LIVE ORDER TRACKING ====================
    override fun observeLiveTracking(orgId: String, outletId: String): Flow<List<TrackedOrderSnapshot>> = callbackFlow {
        val reg = outletCol(orgId, outletId, FirebasePaths.COL_KOT_TICKETS)
            .orderBy("timestamp", Query.Direction.DESCENDING)
            .limit(40)
            .addSnapshotListener { snap, _ ->
                snap ?: return@addSnapshotListener
                val list = snap.documents.map { d ->
                    val status = (d.getString("status") ?: "NEW").uppercase()
                    val orderState = (d.getString("orderState") ?: "").uppercase()
                    val stage = when {
                        orderState == "PAID" -> OrderTrackingStage.PAID
                        orderState == "BILLED" -> OrderTrackingStage.BILL_GENERATED
                        status == "COMPLETED" || status == "SERVED" -> OrderTrackingStage.SERVED
                        status == "READY" -> OrderTrackingStage.READY
                        status == "PREPARING" -> OrderTrackingStage.COOKING
                        status == "ACTIVE" -> OrderTrackingStage.PREPARING
                        else -> OrderTrackingStage.RECEIVED
                    }
                    val eta = when (stage) {
                        OrderTrackingStage.RECEIVED -> 18
                        OrderTrackingStage.PREPARING -> 14
                        OrderTrackingStage.COOKING -> 9
                        OrderTrackingStage.READY -> 1
                        else -> 0
                    }
                    @Suppress("UNCHECKED_CAST")
                    val rawItems = d.get("items") as? List<Map<String, Any?>> ?: emptyList()
                    val items = rawItems.map { m ->
                        val itemStatus = when {
                            stage.step >= OrderTrackingStage.SERVED.step -> "SERVED"
                            stage == OrderTrackingStage.READY -> "READY"
                            stage == OrderTrackingStage.COOKING || stage == OrderTrackingStage.PREPARING -> "PREPARING"
                            else -> "PENDING"
                        }
                        TrackedItemStatus(
                            name = m["name"] as? String ?: "",
                            qty = (m["qty"] as? Number)?.toInt() ?: 1,
                            status = itemStatus
                        )
                    }
                    val total = rawItems.sumOf { ((it["pricePaise"] as? Number)?.toLong() ?: 0L) * ((it["qty"] as? Number)?.toInt() ?: 1) }
                    TrackedOrderSnapshot(
                        id = d.id,
                        orderNumber = d.getString("orderId") ?: d.id,
                        table = d.getString("table") ?: "COUNTER",
                        channel = OrderChannel.fromKey(d.getString("channel")),
                        stage = stage,
                        etaMins = eta,
                        guestName = d.getString("servedBy") ?: "Guest",
                        totalPaise = total,
                        items = items,
                        updatedAtMs = d.getTimestamp("updatedAt")?.toDate()?.time
                            ?: d.getTimestamp("timestamp")?.toDate()?.time
                            ?: System.currentTimeMillis()
                    )
                }
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    // ==================== SCORECARD TARGETS ====================
    override suspend fun fetchOutletTarget(orgId: String, outletId: String): OutletTargetConfig = runCatching {
        val snap = orgCol(orgId, FirebasePaths.COL_OUTLET_TARGETS).document(outletId).get().await()
        if (!snap.exists()) return@runCatching OutletTargetConfig(outletId = outletId)
        OutletTargetConfig(
            outletId = outletId,
            dailySalesTargetPaise = snap.getLong("dailySalesTargetPaise") ?: 500_000L,
            foodCostPercent = snap.getDouble("foodCostPercent") ?: 30.0,
            laborCostPercent = snap.getDouble("laborCostPercent") ?: 18.0,
            stockVariancePercent = snap.getDouble("stockVariancePercent") ?: 1.8
        )
    }.getOrDefault(OutletTargetConfig(outletId = outletId))

    override suspend fun saveOutletTarget(orgId: String, target: OutletTargetConfig): Result<Unit> = runCatching {
        orgCol(orgId, FirebasePaths.COL_OUTLET_TARGETS).document(target.outletId).set(
            mapOf(
                "dailySalesTargetPaise" to target.dailySalesTargetPaise,
                "foodCostPercent" to target.foodCostPercent,
                "laborCostPercent" to target.laborCostPercent,
                "stockVariancePercent" to target.stockVariancePercent,
                "updatedAt" to FieldValue.serverTimestamp()
            ),
            SetOptions.merge()
        ).await()
        Unit
    }
}
