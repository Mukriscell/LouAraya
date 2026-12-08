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
| Android · Retrofit | `data/remote/Control3Api.kt` define las llamadas a Identidad y Taller. `data/weather/OpenMeteoForecastSource.kt` consulta el clima a través de Taller y Pronóstico en la versión conectada, tanto para la fecha de la feria como para el pronóstico de hoy en el recinto. |
| Spring Cloud Gateway · `8080` | Recibe `/identity/**` y `/taller/**` y usa las instancias registradas por nombre en Eureka. |
| Netflix Eureka · `8761` | Descubrimiento de Identidad, Taller, Ferias y Pronóstico. |
| Identidad · `8081` | Registro, autenticación, perfil, recuperación y validación de sesiones. Guarda perfiles, credenciales protegidas y sesiones en PostgreSQL. |
| Taller · `8082` | Catálogo, colecciones, solicitudes, stock y fotos en el servidor. Consulta Identidad antes de operaciones protegidas y usa Ferias y Pronóstico para completar las vistas de la app. |
| Ferias · `8083` | Agenda persistida en PostgreSQL y coordenadas mostradas en el mapa. |
| Pronóstico · `8084` | Obtiene los datos externos de Open-Meteo para Taller. |

`PasswordRecovery` depende de la interfaz `PasswordRecoveryRepository`. `ConnectedLocalRepository` la implementa con Retrofit y las pruebas la sustituyen por un repositorio de prueba. Compose presenta el estado del `PasswordRecoveryViewModel`. El caso de uso valida el formulario y agrupa los errores por campo. Los servicios Spring Boot aplican sus permisos y devuelven errores HTTP que Android convierte en avisos de la interfaz.

Room mantiene los datos del modo local y la instalación conectada usa su propio ámbito de almacenamiento. PostgreSQL conserva los datos comerciales y los bytes de las fotos en `identity.profiles.avatar_image` y `taller.products.photo`.

La app sigue abierta si se detiene un solo microservicio. La agenda y la consulta del pronóstico presentan sus propios avisos. Si Taller deja de responder, la app puede consultar el perfil directamente a través de Identidad. Los datos de Taller ya cargados llevan un aviso de que pueden estar desactualizados. Si falla una lectura y no hay resultados visibles, Solicitudes y Avisos muestran un error de actualización. Las acciones que dependen del servicio detenido vuelven a estar disponibles cuando se recupera. Si ni Identidad ni Taller responden, la app muestra **Error en el servidor, intente más tarde** con el botón **Reintentar**.

### Mostrar Eureka y los microservicios desde GitHub

1. Abre [`backend/pom.xml`](../backend/pom.xml#L20). En `<modules>` señala Identidad, Taller, Ferias y Pronóstico. `discovery` y `gateway` son módulos de infraestructura. En [`scripts/phone-demo/compose.yaml`](../scripts/phone-demo/compose.yaml) puedes mostrar que Docker ejecuta cada componente en su propio contenedor.
2. Abre [`DiscoveryApplication.java`](../backend/discovery/src/main/java/cl/duoc/louaraya/discovery/DiscoveryApplication.java#L7) y señala `@EnableEurekaServer`. En [la configuración de Taller](../backend/taller/src/main/resources/application.yml#L25), muestra la dirección de registro en `eureka.client.service-url.defaultZone`.
3. En [la configuración de Gateway](../backend/gateway/src/main/resources/application.yml#L14), muestra cómo `/identity/**` y `/taller/**` apuntan a `lb://louaraya-identity` y `lb://louaraya-taller`. Con los servicios activos, abre `http://127.0.0.1:8761/` para mostrar los cuatro registros con estado `UP`.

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
