# LouAraya

Aplicación Android para explorar un catálogo de macramé y registrar solicitudes de compra, reserva y cotización. Incluye funciones para clientes y para la administración del taller Lou Araya.

## Datos de la entrega

- Estudiante: **Lucas Vasquez**.
- Modalidad: desarrollo individual.
- Asignatura: **DSY1105 · Desarrollo de Aplicaciones Móviles**.
- Evaluación: **Control 3 · Encargo**.
- Plataforma: Android, desde Android 7.0 (API 24).

La revisión para la [Evaluación Final Transversal](docs/EFT_LOUARAYA.md) incorpora permisos para cuatro roles y recuperación de contraseña por código. La guía explica cómo demostrar los flujos y revisar la arquitectura.

El tablero privado reúne las tareas de implementación, las pruebas y los pasos de entrega. [LouAraya en Trello](https://trello.com/b/McmaNL8q/louaraya-control-3) · [Registro de tareas y evidencias](docs/evidencias/CONTROL_3_TRELLO.md).

## Funcionalidades

- Registro e inicio de sesión con nombre de usuario y contraseña, icono o fotografía de perfil.
- Recuperación de contraseña con código de un solo uso generado desde el perfil conectado.
- Catálogo con búsqueda, filtros por categoría, detalle de piezas y colecciones.
- Favoritos de productos y colecciones asociados a cada cliente.
- Solicitudes de compra, reserva y cotización personalizada con seguimiento de estado.
- Administración de productos, fotografías, colecciones, campañas y solicitudes.
- Bodega por producto con entradas, ventas directas, retiros e historial; descuento al entregar compras o reservas.
- Registro del importe acordado y consulta de resultados de campañas.
- Lectura de etiquetas QR desde cámara, imagen o código ingresado manualmente.
- Mapa de ferias con OpenStreetMap, pronóstico de Open-Meteo e indicaciones externas.
- Bandeja de avisos por usuario y entrega opcional de campañas en segundo plano mediante ntfy.
- Transiciones de navegación, entradas escalonadas del catálogo, respuesta al pulsar botones, favoritos animados y cambios de saldo en bodega.

La configuración local guarda los datos en el dispositivo. En el modo conectado del Control 3, el servidor comparte el catálogo, el stock y las solicitudes entre las cuentas autorizadas. Si el backend deja de responder, la app muestra «Error en el servidor, intente más tarde» y permite volver a comprobar la conexión con «Reintentar».

## APK firmado en funcionamiento

Pantalla de inicio de LouAraya 1.2, capturada en un emulador Android con el APK release firmado y el backend activo.

<img src="docs/evidencias/louaraya-apk-inicio.png" width="320" alt="LouAraya abierta en Android, con el Tapiz Aurora y accesos al catálogo, al lector QR y al mapa de ferias">

## Tecnologías y estructura

Kotlin, Jetpack Compose, Material 3, Navigation Compose, ViewModel, StateFlow, Room/SQLite, CameraX, ML Kit y osmdroid.

La aplicación utiliza MVVM con repositorios y casos de uso:

- app/src/main/java/cl/duoc/louaraya/data: base de datos, DAO, repositorios, imágenes y seguridad.
- app/src/main/java/cl/duoc/louaraya/domain: modelos, contratos, casos de uso y validaciones.
- app/src/main/java/cl/duoc/louaraya/presentation: pantallas, navegación y ViewModels.
- app/src/main/java/cl/duoc/louaraya/ui/theme: colores, tipografía y tema.
- app/src/test: pruebas JVM y recorridos con Robolectric.
- app/src/androidTest: pruebas en dispositivo o emulador.

En el modo local, Room conserva perfiles, sesión, catálogo, favoritos, solicitudes, campañas, avisos, recorridos y movimientos de bodega. Las fotografías de ese modo se guardan en archivos privados. En el modo conectado, Identidad guarda las fotos de perfil y Taller las fotos de producto en PostgreSQL. La base Room está en la versión 10 e incluye las migraciones desde la versión 1.

## Abrir y ejecutar

1. Extraer la carpeta completa LouAraya.
2. Abrir esa carpeta desde **Open** en Android Studio.
3. Instalar Android SDK Platform 37 y aceptar las licencias solicitadas por el IDE.
4. Configurar JDK 25 para Gradle y sincronizar. El proyecto declara esa versión en gradle/gradle-daemon-jvm.properties; Gradle puede descargarla automáticamente.
5. Conectar un dispositivo con depuración USB o iniciar un emulador con API 24 o superior.
6. Ejecutar la configuración app.

Android Studio genera local.properties con la ruta del SDK de cada equipo. No se incluye una ruta de SDK personal en la entrega. La primera sincronización requiere Internet para descargar Gradle y dependencias.

Desde PowerShell, con Java y el SDK configurados:

    .\gradlew.bat assembleDebug
    .\gradlew.bat testDebugUnitTest lintDebug

APK generado: app/build/outputs/apk/debug/app-debug.apk.

Configuración Android: minSdk 24, compileSdk 37, targetSdk 37.

## Cuentas de demostración

| Perfil | Nombre de Usuario | Contraseña |
|---|---|---|
| Cliente | cliente.demo | LouDemo2026! |
| Administrador | admin.demo | LouDemo2026! |

Son cuentas ficticias precargadas en el primer inicio. Desde Perfil se puede cerrar sesión y cambiar de usuario. El registro crea nuevas cuentas de cliente.

El acceso público tiene tres pantallas independientes: bienvenida, inicio de sesión y registro. Comenzar abre el acceso; Crear cuenta abre el registro. Las sesiones activas entran directamente al panel del rol correspondiente. Los [mockups editables de Figma](https://www.figma.com/design/f5c62e52GgJRSzDqlfzMXG) documentan el recorrido y su identidad visual.

## Formularios y estado

Las reglas se ejecutan en la capa de dominio y los errores llegan a la interfaz mediante el ViewModel. Los campos muestran borde, mensaje e ícono de error. Al corregir un campo se retira su aviso; al guardar se valida nuevamente.

- Registro: nombre de 2–80 caracteres, alias único de 3–40 caracteres, contraseña de 8–20 caracteres con al menos una mayúscula, un número y un carácter especial, y confirmación coincidente.
- Contacto: opcional, hasta 100 caracteres.
- Productos: nombre, material, dimensiones positivas y finitas, descripción de hasta 2.000 caracteres y precio entero no negativo.
- Colecciones y campañas: nombre, referencias existentes y fechas válidas con fin igual o posterior al inicio.
- Cotizaciones: medidas positivas, material, colores, evento y fecha desde el día actual; observaciones de hasta 500 caracteres.
- Importe acordado: entero entre 0 y 9.999.999.999 CLP.

Los formularios conservan sus valores al recrear la pantalla. Los cambios persistidos actualizan las vistas mediante Flow/StateFlow y las operaciones muestran estados de carga, error o confirmación.

## Recursos nativos

- **Cámara:** fotografía de perfil y de producto, y lectura de QR. El permiso se solicita cuando se usa la función. Se puede cancelar sin reemplazar la foto guardada.
- **Selector de fotos:** selección de imagen para productos o lectura de QR sin acceso general al almacenamiento.
- **Notificaciones Android:** avisos de solicitudes, cambios de estado y campañas para el perfil activo. En Android 13 o superior se solicita autorización; si se deniega, permanece disponible la bandeja interna.

Las fotos se confirman antes de guardarse. Se comparten con la cámara mediante FileProvider y permisos temporales.

## QR y mapa

Etiquetas de ejemplo para los productos precargados:

    louaraya://product/1
    louaraya://product/2

Para colecciones se usa louaraya://collection/ID, con el identificador de una colección existente. El lector acepta imágenes de hasta 20 MB y permite reintentar o escribir el código manualmente.

El mapa no requiere clave de API ni facturación. Los mosaicos nuevos necesitan Internet. En el modo local se muestran ferias de ejemplo y, en el modo conectado, la agenda proviene del microservicio Ferias. La app no solicita ubicación para consultar eventos. “Cómo llegar” abre una aplicación o página externa de mapas.

## Desarrollo del Control 3

La versión conectada usa cuatro microservicios Spring Boot: Identidad, Taller, Ferias y Pronóstico. Android usa Retrofit para entrar por **Spring Cloud Gateway**. Gateway localiza Identidad y Taller en **Netflix Eureka**. Taller consulta a Identidad, Ferias y Pronóstico por sus nombres registrados en Eureka. Los datos comerciales compartidos se guardan en PostgreSQL. La instalación conectada usa una base Room y una caché separadas de la instalación local. Consulta [cómo arrancar los servicios, compilar para el emulador y generar el APK firmado](docs/CONTROL_3_DESARROLLO.md).

Con Docker Desktop iniciado, estos comandos levantan el backend con avisos de campaña y compilan la app conectada. Ejecútalos desde la raíz.

```powershell
pwsh -File backend/start-local.ps1 -WithPush
.\gradlew.bat :app:assembleDebug `
  '-PlouArayaIdentityUrl=http://10.0.2.2:8080/identity/' `
  '-PlouArayaTallerUrl=http://10.0.2.2:8080/taller/'
```

Para mostrar el registro abre [el panel de Eureka](http://127.0.0.1:8761/) con el backend encendido. Deben aparecer Identidad, Taller, Ferias y Pronóstico. El Gateway escucha en el puerto `8080`. La [guía del backend](backend/README.md#verificar-eureka-y-el-api-gateway) incluye una comprobación que inicia sesión y consulta la agenda y el pronóstico a través del Gateway.

| Servicio | Endpoints utilizados |
| --- | --- |
| Identidad (`8081`) | `POST /auth/register`, `POST /auth/login`, `POST /auth/logout`, `GET/PATCH /profiles/me` |
| Taller (`8082`) | `GET /snapshot`, CRUD `/products`, alta y edición de `/collections` y `/campaigns`, `/requests`, `/products/{id}/stock-movements`, `/favorites`, `/notices` y `/push/devices/{installationId}` |
| Ferias (`8083`) | `GET /fairs`, consultado por Taller para incluir la agenda en `/snapshot` |
| Pronóstico (`8084`) | `GET /v1/forecast`, consultado por Taller con la fecha y las coordenadas de la feria |
| Open-Meteo (API externa) | `GET /v1/forecast` para obtener temperaturas y probabilidad de lluvia. Android consulta directamente la referencia de hoy. En la versión conectada, las fechas de feria dentro del rango pasan por Pronóstico. |

El [contrato completo del backend](backend/README.md#api) documenta los métodos, los campos y la autenticación de cada servicio. La prueba del APK firmado requiere el backend local y el puente HTTPS del emulador descritos en la guía.

![Huella del APK firmado y del JKS académico](docs/evidencias/control3-firma.png)

## Pruebas

    .\gradlew.bat testDebugUnitTest
    .\gradlew.bat assembleDebugAndroidTest
    .\gradlew.bat connectedDebugAndroidTest

La última orden requiere un teléfono o emulador de prueba y puede crear cuentas, fotografías y solicitudes ficticias en esa instalación. Los reportes se generan en `app/build/reports/`. Consulta los [resultados del Control 3](docs/CONTROL_3_DESARROLLO.md#evidencia-para-la-pauta-del-encargo).

### Resultados de las pruebas unitarias Android

La suite completa ejecutada con **JUnit Platform** registró **255 pruebas aprobadas, 0 fallos y 0 omitidas**.

![Captura del informe de Gradle abierto en el navegador con 255 pruebas, 0 fallos, 0 omitidas y un 100 % de éxito](docs/evidencias/junit-android-captura.png)

El informe incluye el detalle por clase y por prueba. Para navegar por él con sus estilos, descarga el repositorio como ZIP y abre `docs/evidencias/junit-android/index.html` en el navegador. [Informe HTML de Gradle](docs/evidencias/junit-android/index.html)

El repositorio incluye pruebas de fechas, coordenadas y recuperación ante errores del servidor. [Ejemplo en JUnit 4](app/src/test/java/cl/duoc/louaraya/data/weather/OpenMeteoForecastSourceTest.kt)

### Cobertura de líneas en Android

En la misma ejecución, JaCoCo midió **81,40 % de cobertura de líneas** en la lógica evaluada. Se cubrieron **1.737 de 2.134 líneas**.

### Ejecutar las pruebas y abrir los informes

Con el SDK de Android configurado, ejecuta este comando en PowerShell desde la raíz del proyecto. Abre el informe de las pruebas unitarias y una página con el porcentaje exacto de líneas cubiertas, calculado a partir del XML de JaCoCo.

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\scripts\Abrir-PruebasAndroid.ps1
```

Para verificar también el umbral de cobertura del 80 % desde la terminal, ejecuta el siguiente comando.

```powershell
.\gradlew.bat :app:verifyControl3LogicCoverage '-PlouArayaCoverage=true'
```

Gradle guarda el informe de pruebas en `app/build/reports/tests/testDebugUnitTest/index.html` y el informe de cobertura en `app/build/reports/jacoco/reportControl3LogicCoverage/html/index.html`. El comando guarda el porcentaje de líneas en `app/build/reports/cobertura-lineas-android.html`.

## Documentación

- [Caso del proyecto](<documentacion/037 SEC005D_Formato_de_Caso_Lou_Araya.pdf>).
- [Guía de desarrollo y pruebas](docs/CONTROL_3_DESARROLLO.md).
- [Registro de tareas y evidencias de Trello](docs/evidencias/CONTROL_3_TRELLO.md).

Las licencias de las fuentes y los íconos están en `app/src/main/res/raw/`. Los avisos del Gradle Wrapper están en `licenses/`.
