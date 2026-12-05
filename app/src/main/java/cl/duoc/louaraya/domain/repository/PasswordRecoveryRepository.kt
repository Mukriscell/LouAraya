package cl.duoc.louaraya.domain.repository

internal interface PasswordRecoveryRepository {
    suspend fun createRecoveryCode(): String
    suspend fun resetPassword(alias: String, recoveryCode: String, newPassword: String)
}
