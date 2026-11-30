package cl.duoc.louaraya.presentation.local

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import cl.duoc.louaraya.AppContainer
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

@Composable
internal fun BackendGate(container: AppContainer, content: @Composable () -> Unit) {
    if (!container.requiresBackend) {
        content()
        return
    }
    var available by remember(container) { mutableStateOf<Boolean?>(null) }
    var attempts by remember { mutableIntStateOf(0) }
    LaunchedEffect(container, attempts) {
        while (true) {
            available = withTimeoutOrNull(3_000) { container.backendAvailable() } == true
            delay(2_000)
        }
    }
    if (available == true) {
        content()
    } else {
        Surface(Modifier.fillMaxSize()) {
            Column(
                Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (available == null) {
                    CircularProgressIndicator()
                    Text("Conectando con LouAraya…")
                } else {
                    Text("Error en el servidor, intente más tarde", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                    Button(onClick = { available = null; attempts++ }) { Text("Reintentar") }
                }
            }
        }
    }
}
