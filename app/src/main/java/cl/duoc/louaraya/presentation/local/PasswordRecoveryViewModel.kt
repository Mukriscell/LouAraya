package cl.duoc.louaraya.presentation.local

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import cl.duoc.louaraya.domain.usecase.FormValidationException
import cl.duoc.louaraya.domain.usecase.PasswordRecovery
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class PasswordRecoveryState(
    val busy: Boolean = false,
    val code: String? = null,
    val resetComplete: Boolean = false,
    val fieldErrors: Map<String, String> = emptyMap(),
    val error: String? = null
)

internal class PasswordRecoveryViewModel(private val recovery: PasswordRecovery) : ViewModel() {
    private val mutableState = MutableStateFlow(PasswordRecoveryState())
    val uiState = mutableState.asStateFlow()

    fun generate() = execute { PasswordRecoveryState(code = recovery.createCode()) }

    fun reset(alias: String, code: String, password: String, confirmation: String) = execute {
        recovery.reset(alias, code, password, confirmation)
        PasswordRecoveryState(resetComplete = true)
    }

    fun clearFieldError(field: String) = mutableState.update {
        it.copy(fieldErrors = it.fieldErrors - field, error = null)
    }

    private fun execute(operation: suspend () -> PasswordRecoveryState) {
        if (mutableState.value.busy) return
        mutableState.update { it.copy(busy = true, fieldErrors = emptyMap(), error = null) }
        viewModelScope.launch {
            try {
                mutableState.value = operation()
            } catch (error: CancellationException) {
                throw error
            } catch (error: FormValidationException) {
                mutableState.update { it.copy(busy = false, fieldErrors = error.fields) }
            } catch (error: Exception) {
                mutableState.update {
                    it.copy(busy = false, error = error.message ?: "No fue posible completar la recuperación.")
                }
            }
        }
    }

    companion object {
        fun factory(recovery: PasswordRecovery) = viewModelFactory { initializer { PasswordRecoveryViewModel(recovery) } }
    }
}
