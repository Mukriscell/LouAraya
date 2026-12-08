# LouAraya · Evaluación Final Transversal

Lucas Vasquez desarrolló LouAraya para un taller de macramé. La app permite explorar piezas y colecciones, hacer seguimiento de solicitudes, consultar ferias y administrar el catálogo y el inventario. El equipo y la inscripción individual se informan por AVA.

## Roles de demostración

Las cuentas iniciales del entorno local de demostración usan `LouDemo2026!`. Registra una cuenta nueva para probar la recuperación sin cambiar una cuenta compartida de la demo.

| Alias | Rol | Flujo para mostrar |
| --- | --- | --- |
| `cliente.demo` | Cliente | Explorar catálogo, guardar favoritos y crear o cancelar solicitudes propias |
| `admin.demo` | Administración | Revisar todas las solicitudes, gestionar campañas, catálogo e inventario |
| `catalogo.demo` | Encargado de catálogo | Crear, editar o archivar productos y colecciones, y actualizar sus fotos |
| `bodega.demo` | Encargado de bodega | Ingresar o descontar stock y revisar el historial de movimientos |

El rol se ve en **Mi perfil**. La navegación muestra las acciones del perfil y Taller verifica el permiso con Identidad antes de ejecutarlas. Las cuentas nuevas se crean con el rol Cliente.

### Recuperación de contraseña

1. Con una cuenta conectada, abre **Mi perfil → Código de recuperación → Generar código**. Guarda el código en privado.
2. Cierra sesión y abre **Olvidé mi contraseña** desde el inicio de sesión. Ingresa el alias, el código y la nueva contraseña dos veces.
3. Vuelve a iniciar sesión con la nueva contraseña. Identidad invalida el código utilizado y las sesiones anteriores. Generar otro código revoca el que estaba vigente. La cuenta necesita generar un código mientras tiene acceso.

## Arquitectura y persistencia

| Componente | Responsabilidad y entrada |
| --- | --- |
| Android · Compose y ViewModels | Navegación, estados de carga y error, animaciones y retroalimentación por campo. La cámara sirve para el avatar y el lector QR. El selector del sistema permite escanear un QR desde una imagen. |
| Android · Retrofit | `data/remote/Control3Api.kt` define las llamadas a Identidad y Taller. `data/weather/OpenMeteoForecastSource.kt` define el contrato de Open-Meteo. Para el clima de hoy en el recinto, Android consulta la API pública. Para una fecha de feria dentro del rango, usa el backend conectado. |
| Spring Cloud Gateway · `8080` | Recibe `/identity/**` y `/taller/**` y usa las instancias registradas por nombre en Eureka. |
| Netflix Eureka · `8761` | Descubrimiento de Identidad, Taller, Ferias y Pronóstico. |
| Identidad · `8081` | Registro, autenticación, perfil, recuperación y validación de sesiones. Guarda perfiles, credenciales protegidas y sesiones en PostgreSQL. |
| Taller · `8082` | Catálogo, colecciones, solicitudes, stock y fotos en el servidor. Consulta Identidad antes de operaciones protegidas y usa Ferias y Pronóstico para completar las vistas de la app. |
| Ferias · `8083` | Agenda persistida en PostgreSQL y coordenadas mostradas en el mapa. |
| Pronóstico · `8084` | Obtiene los datos externos de Open-Meteo para Taller. |

`PasswordRecovery` depende de la interfaz `PasswordRecoveryRepository`. `ConnectedLocalRepository` la implementa con Retrofit y las pruebas la sustituyen por un repositorio de prueba. Compose presenta el estado del `PasswordRecoveryViewModel`. El caso de uso valida el formulario y agrupa los errores por campo. Los servicios Spring Boot aplican sus permisos y devuelven errores HTTP que Android convierte en avisos de la interfaz.

Room mantiene los datos del modo local y la instalación conectada usa su propio ámbito de almacenamiento. PostgreSQL conserva los datos comerciales y los bytes de las fotos en `identity.profiles.avatar_image` y `taller.products.photo`.

La app sigue abierta si se detiene un solo microservicio. La agenda y la consulta del pronóstico presentan sus propios avisos. Si Identidad o Taller deja de responder, el usuario con una sesión abierta puede consultar los datos que ya había cargado. Las acciones que dependen del servicio detenido vuelven a estar disponibles cuando se recupera. Si ni Identidad ni Taller responden, la app muestra **Error en el servidor, intente más tarde** con el botón **Reintentar**.

## Preparación técnica

- [Arranque, puertos y configuración de firma](CONTROL_3_DESARROLLO.md)
- [Evidencia del tablero Trello](evidencias/CONTROL_3_TRELLO.md)
- [Práctica para la defensa individual](EFT_PRACTICA.md)

Desde la raíz, ejecuta las pruebas unitarias Android con JUnit y genera el informe JaCoCo de la lógica del proyecto.

```powershell
.\gradlew.bat :app:verifyControl3LogicCoverage '-PlouArayaCoverage=true'
```

La medición original de la EFT registró 251 pruebas Android aprobadas y un 81,03 % de cobertura sobre 2.103 líneas de lógica, con 1.704 líneas cubiertas. El backend pasó 19 pruebas en esa entrega. [Resumen de cobertura EFT](evidencias/cobertura-android-eft.png).

JUnit genera el informe en `app/build/reports/tests/testDebugUnitTest/index.html`. JaCoCo genera el informe de líneas en `app/build/reports/jacoco/reportControl3LogicCoverage/html/index.html`. Para ejecutar las pruebas de integración del backend, abre PowerShell en `backend` y ejecuta `.\mvnw.cmd -B -ntp verify`.

El APK de evaluación se firma con el almacén privado `output/control3/private/louaraya-control3.jks`. `scripts/Build-Control3Release.ps1` lee el almacén y su configuración local, compila el release conectado y ejecuta `apksigner verify`. Conserva el almacén y sus credenciales en privado.
