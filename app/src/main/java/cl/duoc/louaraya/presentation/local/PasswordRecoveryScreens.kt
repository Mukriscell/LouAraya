package cl.duoc.louaraya.presentation.local

import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import cl.duoc.louaraya.domain.usecase.FormValidation

@Composable
internal fun PasswordResetScreen(viewModel: PasswordRecoveryViewModel, onBackToSignIn: () -> Unit) {
    val state by viewModel.uiState.collectAsState()
    Page(maxWidth = 600.dp) {
        Intro("Cuenta", "Recuperar contraseña")
        if (state.resetComplete) {
            Text("Contraseña actualizada. Ya puedes iniciar sesión con la nueva.", Modifier.semantics {
                liveRegion = LiveRegionMode.Polite
            })
            Action("Volver a iniciar sesión", onClick = onBackToSignIn)
        } else {
            var alias by remember { mutableStateOf("") }
            var code by remember { mutableStateOf("") }
            var password by remember { mutableStateOf("") }
            var confirmation by remember { mutableStateOf("") }
            Text("Ingresa el código de recuperación que guardaste desde tu perfil.")
            CompositionLocalProvider(LocalBusy provides state.busy) {
                Field("Nombre de usuario", alias, {
                    alias = it
                    viewModel.clearFieldError("alias")
                }, error = state.fieldErrors["alias"])
                Field("Código de recuperación", code, {
                    code = it
                    viewModel.clearFieldError("recoveryCode")
                }, password = true, error = state.fieldErrors["recoveryCode"])
                Field("Nueva contraseña", password, {
                    password = it
                    viewModel.clearFieldError("newPassword")
                }, password = true, error = state.fieldErrors["newPassword"], hint = FormValidation.REGISTRATION_PASSWORD_HINT)
                Field("Confirmar contraseña", confirmation, {
                    confirmation = it
                    viewModel.clearFieldError("confirmation")
                }, password = true, error = state.fieldErrors["confirmation"])
                RecoveryError(state.error)
                Action("Cambiar contraseña", loading = state.busy) { viewModel.reset(alias, code, password, confirmation) }
            }
        }
    }
}

@Composable
internal fun RecoveryCodeScreen(viewModel: PasswordRecoveryViewModel) {
    val state by viewModel.uiState.collectAsState()
    Page(maxWidth = 600.dp) {
        Intro("Cuenta", "Código de recuperación", "Guárdalo en un lugar privado. Te permitirá restablecer tu contraseña una vez.")
        state.code?.let { code ->
            SelectionContainer { Text(code, style = MaterialTheme.typography.titleMedium) }
        }
        Text("Generar otro código invalida el anterior.")
        RecoveryError(state.error)
        Action(if (state.code == null) "Generar código" else "Generar otro código", loading = state.busy, onClick = viewModel::generate)
    }
}

@Composable
private fun RecoveryError(message: String?) {
    if (message != null) Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error)
}
