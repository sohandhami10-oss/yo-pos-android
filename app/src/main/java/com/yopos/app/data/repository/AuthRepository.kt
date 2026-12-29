package com.yopos.app.data.repository

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.yopos.app.data.local.SessionPreferences
import com.yopos.app.data.local.dao.CoreDao
import com.yopos.app.data.local.entities.OrganizationEntity
import com.yopos.app.data.local.entities.OutletEntity
import com.yopos.app.data.local.entities.UserStaffEntity
import com.yopos.app.data.remote.FirebasePaths
import com.yopos.app.domain.model.OperatorContext
import com.yopos.app.domain.model.Outlet
import com.yopos.app.domain.model.OutletAssignment
import com.yopos.app.domain.model.OutletConfig
import com.yopos.app.domain.model.UserRole
import com.yopos.app.domain.model.UserStaff
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

data class LoadedUserContext(
    val user: UserStaff,
    val accessibleOutlets: List<Outlet>,
    val orgCurrency: String,
    val orgName: String
)

interface AuthRepository {
    fun observeFirebaseUserUid(): Flow<String?>
    suspend fun signIn(email: String, password: String): Result<Unit>
    suspend fun signOut()
    suspend fun loadUserAndOutlets(uid: String, email: String): Result<LoadedUserContext>
    suspend fun getCachedStaffForOutlet(orgId: String, outletId: String): List<UserStaff>
    suspend fun refreshStaffList(orgId: String): List<UserStaff>
    suspend fun verifyPin(
        pin: String,
        orgId: String,
        outletId: String,
        config: OutletConfig
    ): PinVerifyResult
}

sealed interface PinVerifyResult {
    data class Success(val switchedOperator: OperatorContext? = null) : PinVerifyResult
    data class Invalid(val remainingAttempts: Int) : PinVerifyResult
    data class LockedOut(val remainingSeconds: Long) : PinVerifyResult
}

@Singleton
class AuthRepositoryImpl @Inject constructor(
    private val auth: FirebaseAuth,
    private val firestore: FirebaseFirestore,
    private val coreDao: CoreDao,
    private val prefs: SessionPreferences
) : AuthRepository {

    private var failedPinAttempts = 0

    override fun observeFirebaseUserUid(): Flow<String?> = callbackFlow {
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            trySend(firebaseAuth.currentUser?.uid)
        }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }

    override suspend fun signIn(email: String, password: String): Result<Unit> = runCatching {
        auth.signInWithEmailAndPassword(email.trim(), password).await()
        Unit
    }

    override suspend fun signOut() {
        failedPinAttempts = 0
        auth.signOut()
    }

    override suspend fun loadUserAndOutlets(uid: String, email: String): Result<LoadedUserContext> =
        runCatching {
            val orgId = prefs.getOrgId()
            val userDocRef = firestore.collection(FirebasePaths.orgCollection(orgId, FirebasePaths.COL_USERS))
                .document(uid)

            var userSnap = userDocRef.get().await()
            if (!userSnap.exists()) {
                // Legacy migration fallback matching index.html lines 6383-6388
                val legSnap = runCatching {
                    firestore.document(FirebasePaths.legacyUserDoc(uid)).get().await()
                }.getOrNull()
                if (legSnap != null && legSnap.exists() && legSnap.getString("role") == "SUPER_ADMIN") {
                    val legData = mapOf(
                        "email" to (legSnap.getString("email") ?: email),
                        "name" to (legSnap.getString("name") ?: email.substringBefore("@")),
                        "pin" to (legSnap.getString("pin") ?: "1234"),
                        "active" to true,
                        "role" to "SUPER_ADMIN",
                        "isSuperAdmin" to true,
                        "outlets" to emptyList<Map<String, Any>>(),
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                    userDocRef.set(legData).await()
                    userSnap = userDocRef.get().await()
                }
            }

            if (!userSnap.exists()) {
                auth.signOut()
                error("Access Denied: User is not mapped to organization $orgId")
            }

            val active = userSnap.getBoolean("active") ?: true
            if (!active) {
                auth.signOut()
                error("Account disabled by administrator")
            }

            val rawRole = userSnap.getString("role") ?: "WAITER"
            val isSuperAdmin = rawRole == "SUPER_ADMIN" || (userSnap.getBoolean("isSuperAdmin") == true)

            @Suppress("UNCHECKED_CAST")
            val rawOutlets = userSnap.get("outlets") as? List<Map<String, Any?>> ?: emptyList()
            val assignments = rawOutlets.mapNotNull { m ->
                val oid = m["outletId"] as? String ?: return@mapNotNull null
                val r = m["role"] as? String ?: "WAITER"
                OutletAssignment(outletId = oid, role = r)
            }

            val userStaff = UserStaff(
                uid = uid,
                orgId = orgId,
                email = userSnap.getString("email") ?: email,
                name = userSnap.getString("name") ?: email.substringBefore("@"),
                phone = userSnap.getString("phone") ?: "",
                pin = userSnap.getString("pin") ?: "",
                role = if (isSuperAdmin) UserRole.SUPER_ADMIN else UserRole.fromKey(rawRole),
                isSuperAdmin = isSuperAdmin,
                active = true,
                outlets = assignments,
                tutorialCompleted = userSnap.getBoolean("tutorialCompleted") ?: false
            )
            coreDao.upsertUser(userStaff.toEntity())

            // Load org config
            val orgSnap = runCatching {
                firestore.document(FirebasePaths.orgDoc(orgId)).get().await()
            }.getOrNull()
            val orgName = orgSnap?.getString("name") ?: "YO POS"
            val orgCurrency = orgSnap?.getString("currency") ?: "₹"
            coreDao.upsertOrganization(
                OrganizationEntity(
                    id = orgId,
                    name = orgName,
                    logoUrl = orgSnap?.getString("logoUrl") ?: "",
                    gstin = orgSnap?.getString("gstin") ?: "",
                    currency = orgCurrency,
                    currencyCode = orgSnap?.getString("currencyCode") ?: "INR"
                )
            )

            // Load outlets
            val outletsSnap = firestore.collection(FirebasePaths.orgCollection(orgId, FirebasePaths.COL_OUTLETS))
                .get().await()
            val allOutlets = outletsSnap.documents.mapNotNull { d ->
                if (d.getBoolean("archived") == true) return@mapNotNull null
                val isOutletActive = d.getBoolean("isActive") ?: true
                if (!isOutletActive) return@mapNotNull null
                Outlet(
                    outletId = d.id,
                    orgId = orgId,
                    name = d.getString("name") ?: d.id,
                    address = d.getString("address") ?: "",
                    phone = d.getString("phone") ?: "",
                    gstin = d.getString("gstin") ?: "",
                    isActive = true,
                    archived = false,
                    assignedRole = if (isSuperAdmin) {
                        UserRole.SUPER_ADMIN
                    } else {
                        val entry = assignments.firstOrNull { it.outletId == d.id }
                            ?: return@mapNotNull null
                        UserRole.fromKey(entry.role)
                    }
                )
            }.sortedBy { it.name.lowercase() }

            coreDao.upsertOutlets(allOutlets.map { it.toEntity() })

            // Also cache staff list for PIN unlock/switching
            runCatching { refreshStaffList(orgId) }

            LoadedUserContext(
                user = userStaff,
                accessibleOutlets = allOutlets,
                orgCurrency = orgCurrency,
                orgName = orgName
            )
        }

    override suspend fun refreshStaffList(orgId: String): List<UserStaff> {
        val snap = firestore.collection(FirebasePaths.orgCollection(orgId, FirebasePaths.COL_USERS))
            .get().await()
        val list = snap.documents.mapNotNull { d ->
            val rawRole = d.getString("role") ?: "WAITER"
            val isSuper = rawRole == "SUPER_ADMIN" || (d.getBoolean("isSuperAdmin") == true)
            @Suppress("UNCHECKED_CAST")
            val rawOutlets = d.get("outlets") as? List<Map<String, Any?>> ?: emptyList()
            val assignments = rawOutlets.mapNotNull { m ->
                val oid = m["outletId"] as? String ?: return@mapNotNull null
                OutletAssignment(oid, m["role"] as? String ?: "WAITER")
            }
            UserStaff(
                uid = d.id,
                orgId = orgId,
                email = d.getString("email") ?: "",
                name = d.getString("name") ?: (d.getString("email")?.substringBefore("@") ?: "Staff"),
                phone = d.getString("phone") ?: "",
                pin = d.getString("pin") ?: "",
                role = if (isSuper) UserRole.SUPER_ADMIN else UserRole.fromKey(rawRole),
                isSuperAdmin = isSuper,
                active = d.getBoolean("active") ?: true,
                outlets = assignments,
                tutorialCompleted = d.getBoolean("tutorialCompleted") ?: false
            )
        }
        coreDao.upsertStaff(list.map { it.toEntity() })
        return list
    }

    override suspend fun getCachedStaffForOutlet(orgId: String, outletId: String): List<UserStaff> {
        return coreDao.getActiveStaff(orgId)
            .map { it.toDomain() }
            .filter { u ->
                u.active && (u.isSuperAdmin || u.role == UserRole.SUPER_ADMIN ||
                    u.outlets.any { it.outletId == outletId })
            }
    }

    override suspend fun verifyPin(
        pin: String,
        orgId: String,
        outletId: String,
        config: OutletConfig
    ): PinVerifyResult {
        val now = System.currentTimeMillis()
        val actualLockout = prefs.pinLockoutUntilFlow.first()
        if (actualLockout > now) {
            return PinVerifyResult.LockedOut(((actualLockout - now) / 1000L).coerceAtLeast(1L))
        }

        val cleanPin = pin.trim()
        val quickPin = prefs.quickLockPinFlow.first()
            .ifBlank { config.quickLockPinCloud.ifBlank { "0000" } }.trim()

        val staff = getCachedStaffForOutlet(orgId, outletId)
        val staffMatch = staff.firstOrNull { it.pin.trim() == cleanPin && cleanPin.isNotEmpty() }
        val isManager = config.managerPin.isNotBlank() && cleanPin == config.managerPin.trim()
        val isQuick = config.allowQuickPinUnlock && cleanPin == quickPin

        if (staffMatch == null && !isManager && !isQuick) {
            failedPinAttempts++
            val maxAttempts = config.maxFailedPinAttempts.coerceAtLeast(1)
            if (failedPinAttempts >= maxAttempts) {
                val until = now + config.lockoutMinutes.coerceAtLeast(1) * 60_000L
                prefs.setPinLockoutUntil(until)
                failedPinAttempts = 0
                return PinVerifyResult.LockedOut(config.lockoutMinutes.coerceAtLeast(1) * 60L)
            }
            return PinVerifyResult.Invalid(maxAttempts - failedPinAttempts)
        }

        failedPinAttempts = 0
        prefs.setPinLockoutUntil(0L)

        val switchedOp = if (staffMatch != null && config.allowStaffPinSwitch) {
            val outletRole = if (staffMatch.isSuperAdmin || staffMatch.role == UserRole.SUPER_ADMIN) {
                UserRole.SUPER_ADMIN
            } else {
                val entry = staffMatch.outlets.firstOrNull { it.outletId == outletId }
                UserRole.fromKey(entry?.role ?: staffMatch.role.key)
            }
            OperatorContext(
                uid = staffMatch.uid,
                email = staffMatch.email,
                name = staffMatch.name,
                role = outletRole
            )
        } else null

        return PinVerifyResult.Success(switchedOperator = switchedOp)
    }

    private fun UserStaff.toEntity() = UserStaffEntity(
        uid = uid,
        orgId = orgId,
        email = email,
        name = name,
        phone = phone,
        pin = pin,
        role = role.key,
        isSuperAdmin = isSuperAdmin,
        active = active,
        outlets = outlets,
        tutorialCompleted = tutorialCompleted
    )

    private fun UserStaffEntity.toDomain() = UserStaff(
        uid = uid,
        orgId = orgId,
        email = email,
        name = name,
        phone = phone,
        pin = pin,
        role = UserRole.fromKey(role),
        isSuperAdmin = isSuperAdmin,
        active = active,
        outlets = outlets,
        tutorialCompleted = tutorialCompleted
    )

    private fun Outlet.toEntity() = OutletEntity(
        outletId = outletId,
        orgId = orgId,
        name = name,
        address = address,
        phone = phone,
        gstin = gstin,
        isActive = isActive,
        archived = archived,
        assignedRole = assignedRole.key
    )
}
