package cl.duoc.louaraya.domain.usecase

import cl.duoc.louaraya.domain.repository.PasswordRecoveryRepository

internal class PasswordRecovery(private val repository: PasswordRecoveryRepository) {
    suspend fun createCode(): String = repository.createRecoveryCode()

    suspend fun reset(alias: String, code: String, password: String, confirmation: String) {
        val errors = mutableMapOf<String, String>()
        val normalizedAlias = try {
            FormValidation.accountAlias(alias)
        } catch (error: FormValidationException) {
            errors.putAll(error.fields)
            ""
        }
        val normalizedCode = code.trim()
        if (!normalizedCode.matches(codePattern)) {
            errors["recoveryCode"] = "Ingresa los 32 caracteres del código que guardaste."
        }
        try {
            FormValidation.registrationPassword(password)
        } catch (error: FormValidationException) {
            errors["newPassword"] = error.fields.getValue("password")
        }
        if (confirmation.isEmpty() || confirmation != password) {
            errors["confirmation"] = "Confirma la nueva contraseña. Ambas deben coincidir."
        }
        if (errors.isNotEmpty()) throw FormValidationException(errors)
        repository.resetPassword(normalizedAlias, normalizedCode, password)
    }

    private companion object {
        val codePattern = Regex("[A-Za-z0-9_-]{32}")
    }
}
