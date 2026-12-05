package cl.duoc.louaraya.presentation.local

import cl.duoc.louaraya.domain.repository.PasswordRecoveryRepository
import cl.duoc.louaraya.domain.usecase.FormValidationException
import cl.duoc.louaraya.domain.usecase.PasswordRecovery
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PasswordRecoveryTest {
    private val validCode = "a".repeat(32)

    @Test
    fun invalidFormShowsAllFourFieldErrorsWithoutCallingTheServer() = runTest {
        val repository = RecoveryRepository()
        val errors = runCatching { PasswordRecovery(repository).reset("?", "short", "weak", "") }
            .exceptionOrNull() as FormValidationException

        assertEquals(setOf("alias", "recoveryCode", "newPassword", "confirmation"), errors.fields.keys)
        assertNull(repository.reset)
    }

    @Test
    fun successfulResetSendsNormalizedAliasAndCodeAndShowsConfirmation() = runTest {
        val repository = RecoveryRepository()
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val viewModel = PasswordRecoveryViewModel(PasswordRecovery(repository))
            viewModel.reset(" Demo.User ", " $validCode ", "Updated26!", "Updated26!")
            assertTrue(viewModel.uiState.value.busy)
            viewModel.reset("ignored", validCode, "Updated26!", "Updated26!")
            advanceUntilIdle()

            assertEquals(Triple("demo.user", validCode, "Updated26!"), repository.reset)
            assertTrue(viewModel.uiState.value.resetComplete)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun recoveryCanRetryAfterAnErrorAndPreservesServerFieldFeedback() = runTest {
        val repository = RecoveryRepository()
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val viewModel = PasswordRecoveryViewModel(PasswordRecovery(repository))
            repository.failure = IllegalStateException("Servidor ocupado")
            viewModel.generate()
            advanceUntilIdle()
            assertFalse(viewModel.uiState.value.busy)
            assertEquals("Servidor ocupado", viewModel.uiState.value.error)

            repository.failure = null
            viewModel.generate()
            advanceUntilIdle()
            assertEquals(validCode, viewModel.uiState.value.code)
            assertNull(viewModel.uiState.value.error)

            repository.failure = FormValidationException(mapOf("newPassword" to "Revisa la contraseña"))
            viewModel.reset("demo.user", validCode, "Updated26!", "Updated26!")
            advanceUntilIdle()
            assertEquals("Revisa la contraseña", viewModel.uiState.value.fieldErrors["newPassword"])
            viewModel.clearFieldError("newPassword")
            assertTrue(viewModel.uiState.value.fieldErrors.isEmpty())
        } finally {
            Dispatchers.resetMain()
        }
    }

    private inner class RecoveryRepository : PasswordRecoveryRepository {
        var reset: Triple<String, String, String>? = null
        var failure: Exception? = null

        override suspend fun createRecoveryCode(): String {
            failure?.let { throw it }
            return validCode
        }

        override suspend fun resetPassword(alias: String, recoveryCode: String, newPassword: String) {
            failure?.let { throw it }
            reset = Triple(alias, recoveryCode, newPassword)
        }
    }
}
