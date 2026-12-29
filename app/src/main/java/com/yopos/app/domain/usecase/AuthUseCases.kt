package com.yopos.app.domain.usecase

import com.yopos.app.data.repository.AuthRepository
import com.yopos.app.data.repository.LoadedUserContext
import com.yopos.app.data.repository.PinVerifyResult
import com.yopos.app.domain.model.OutletConfig
import javax.inject.Inject

class SignInUseCase @Inject constructor(
    private val authRepository: AuthRepository
) {
    suspend operator fun invoke(email: String, password: String): Result<Unit> =
        authRepository.signIn(email, password)
}

class SignOutUseCase @Inject constructor(
    private val authRepository: AuthRepository
) {
    suspend operator fun invoke() = authRepository.signOut()
}

class LoadUserAndOutletsUseCase @Inject constructor(
    private val authRepository: AuthRepository
) {
    suspend operator fun invoke(uid: String, email: String): Result<LoadedUserContext> =
        authRepository.loadUserAndOutlets(uid, email)
}

class VerifyPinUseCase @Inject constructor(
    private val authRepository: AuthRepository
) {
    suspend operator fun invoke(
        pin: String,
        orgId: String,
        outletId: String,
        config: OutletConfig
    ): PinVerifyResult = authRepository.verifyPin(pin, orgId, outletId, config)
}
