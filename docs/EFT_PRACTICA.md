# Práctica para la defensa técnica

Practica este recorrido antes de la evaluación. Ten abierto Android Studio con el proyecto y el emulador o teléfono. Comprueba que Docker esté operativo y los cuatro servicios estén registrados en Eureka.

| Tiempo de ensayo | Qué mostrar |
| --- | --- |
| 0–2 min | Inicia sesión con un alias vacío para mostrar la retroalimentación. Entra como Cliente y navega desde el catálogo a una pieza. Identifica el estado de carga y la transición entre pantallas. |
| 2–4 min | Toma una foto de avatar y escanea un QR o elige una imagen con un QR. En Ferias, selecciona un recinto y muestra su pronóstico. Ubica `OpenMeteoForecastSource.kt`. |
| 4–7 min | Crea una solicitud. Con Administración, localízala y actualiza su estado. Muestra la tabla correspondiente desde pgAdmin y el recorrido Android → Gateway → Taller → PostgreSQL. Abre el registro de Eureka. |
| 7–9 min | Muestra la separación entre `LocalAppViewModel`, `LocalUseCases` y `ConnectedLocalRepository`. Entra como Encargado de catálogo y Encargado de bodega y explica el permiso que aplica cada capa. |
| 9–12 min | Practica agregar un campo obligatorio, exponer su validez desde el estado y renderizar el mensaje junto al campo. Practica una modificación que obligue a cambiar el contrato Retrofit, el endpoint y una migración nueva de Flyway. Reinicia y comprueba la persistencia. |
| 12–15 min | Ejecuta un test específico y explica preparación, acción y resultado. Señala el reporte de líneas, la variante release, la configuración de firma y la verificación del APK. |

Una prueba corta para ensayar es `invalidFormShowsAllFourFieldErrorsWithoutCallingTheServer`, en `PasswordRecoveryTest.kt`. Construye un repositorio de prueba, envía un formulario inválido y comprueba los cuatro errores y la ausencia de llamadas de escritura.

```powershell
.\gradlew.bat :app:testDebugUnitTest --tests '*PasswordRecoveryTest'
```

Para practicar una falla de conexión con el paquete de demostración, entra en `01_Backend` y ejecuta `docker compose stop https identity taller ferias pronostico`. Abre o vuelve a mostrar la app y comprueba el mensaje. Ejecuta `docker compose up -d --wait --wait-timeout 300` y pulsa **Reintentar** si sigue visible.
