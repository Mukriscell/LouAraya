# Servicios de LouAraya

El backend del Control 3 tiene cuatro microservicios de negocio en Spring Boot y dos aplicaciones de infraestructura, Eureka y API Gateway. Identidad gestiona cuentas, sesiones y perfiles. Taller conserva el catálogo, las fotos de piezas, las solicitudes y la bodega. Ferias administra la agenda de eventos y sus ubicaciones. Pronóstico consulta Open-Meteo por fecha y coordenadas. Cada servicio se ejecuta en su propio proceso. Los cuatro se registran en **Netflix Eureka**. Android usa Retrofit para llamar a **Spring Cloud Gateway** por `/identity/` y `/taller/`. Gateway resuelve los destinos en Eureka. Taller consulta a Identidad, Ferias y Pronóstico por sus nombres de servicio mediante Spring Cloud LoadBalancer. Pronóstico consulta Open-Meteo directamente.

Identidad, Taller y Ferias usan PostgreSQL 17 y Flyway con los esquemas `identity`, `taller` y `ferias`. Pronóstico obtiene los datos meteorológicos bajo demanda. La entrega de una solicitud confirma el estado, registra el movimiento y descuenta el stock en una transacción. Las escrituras de solicitudes y de bodega aceptan una clave de idempotencia por cuenta para resolver reintentos.

## Iniciar en Windows

Requisitos: JDK 17–25 en PATH, Docker Desktop iniciado y PowerShell 7. Maven Wrapper instala Maven automáticamente en la primera compilación.

Desde la raíz del repositorio, ejecuta:

```powershell
pwsh -File .\backend\start-local.ps1
```

El script crea una contraseña local de PostgreSQL en el archivo ignorado `backend/.env`, inicia el contenedor y compila los seis JAR. El script espera a que los servicios respondan. Usa `-SkipBuild` para reutilizar los JAR ya compilados del paquete.

| Servicio | Puerto local | Comprobación |
| --- | --- | --- |
| API Gateway | 8080 | `GET /identity/actuator/health` y `GET /taller/actuator/health` |
| Eureka | 8761 | Panel en `/` y registro en `GET /eureka/apps` |
| Identidad | 8081 | `GET /actuator/health` |
| Taller | 8082 | `GET /actuator/health` y `GET /products` |
| Ferias | 8083 | `GET /actuator/health` y `GET /fairs` |
| Pronóstico | 8084 | `GET /actuator/health` y `GET /v1/forecast` |
| PostgreSQL | 54329 | `docker compose --project-directory backend ps` |

Las cuentas ficticias del script son `cliente.demo`, `cliente2.demo` y `admin.demo`, con contraseña `LouDemo2026!`. Se crean en el primer inicio con `LOUARAYA_DEMO_PASSWORD` configurada. Puedes definir una contraseña diferente en el entorno antes de iniciar por primera vez. Para un despliegue real, la configuración base deja esta variable vacía. Mantén credenciales y Java KeyStores fuera del repositorio.

Para detener los servicios, identifica los seis procesos Java que imprime el script y ejecuta `Stop-Process -Id ID_IDENTIDAD,ID_TALLER,ID_FERIAS,ID_PRONOSTICO`. Para detener PostgreSQL conservando los datos ejecuta `docker compose --project-directory backend stop`.

## Compilar y arrancar por separado

```powershell
Set-Location backend
.\mvnw.cmd -B -ntp package
```

Para arrancar manualmente, primero inicia `java -jar discovery/target/discovery-1.0.0.jar`. Configura `LOUARAYA_DB_PASSWORD` en las terminales de Identidad, Taller y Ferias. Ejecuta `java -jar identity/target/identity-1.0.0.jar`, `java -jar ferias/target/ferias-1.0.0.jar`, `java -jar pronostico/target/pronostico-1.0.0.jar` y `java -jar taller/target/taller-1.0.0.jar`. Los puertos se configuran con `LOUARAYA_IDENTITY_PORT`, `LOUARAYA_TALLER_PORT`, `LOUARAYA_FERIAS_PORT` y `LOUARAYA_PRONOSTICO_PORT`. Inicia también `java -jar gateway/target/gateway-1.0.0.jar`. Si cambias el puerto de Eureka con `LOUARAYA_EUREKA_PORT`, configura `LOUARAYA_EUREKA_URL` (por ejemplo, `http://127.0.0.1:8761/eureka/`) en Gateway y en los cuatro servicios. El Gateway admite `LOUARAYA_GATEWAY_PORT`. Para usar otra instancia PostgreSQL, configura `LOUARAYA_IDENTITY_DB_URL`, `LOUARAYA_TALLER_DB_URL`, `LOUARAYA_FERIAS_DB_URL` y `LOUARAYA_DB_USER`.

## Verificar Eureka y el API Gateway

Con el backend activo, abre [http://127.0.0.1:8761/](http://127.0.0.1:8761/) para ver las instancias registradas. Luego ejecuta desde la raíz:

```powershell
pwsh -File .\backend\verify-discovery.ps1
```

La comprobación consulta el registro, inicia sesión a través del Gateway y obtiene el catálogo, la agenda y el pronóstico. El último paso requiere acceso a Open-Meteo. Si cambiaste los puertos, indica las direcciones con `-EurekaUrl` y `-GatewayUrl`.

Para el paquete de demostración en Docker, usa `scripts/phone-demo/compose.yaml` y su `proxy.conf`. Coloca en `jars/` los JAR recién compilados de discovery, gateway, identity, taller, ferias y pronostico y conserva los certificados de demostración en `tls/`. El puente HTTPS mantiene los puertos esperados por el APK firmado y pasa las llamadas al Gateway. Docker publica PostgreSQL en `127.0.0.1:54329` para pgAdmin.

## API

Las operaciones autenticadas usan `Authorization: Bearer <token>`. El login y registro devuelven `{token, profile}`. El token expira en 12 horas y el cierre de sesión revoca ese token. Los errores de aplicación devuelven `{message, fieldErrors}` con su código HTTP.

| Servicio | Operaciones |
| --- | --- |
| Identidad | `POST /auth/register`, `POST /auth/login`, `POST /auth/logout`, `GET /profiles/me`, `PATCH /profiles/me` |
| Ferias | `GET /fairs` devuelve la agenda con fechas y coordenadas. |
| Pronóstico | `GET /v1/forecast` consulta temperatura y probabilidad de lluvia para la fecha y las coordenadas solicitadas. |
| Catálogo | `GET /products`, `GET /products/{id}`, `POST /products`, `PATCH /products/{id}`, `DELETE /products/{id}` |
| Solicitudes | `GET /requests`, `GET /requests/{id}`, `POST /requests`, `PATCH /requests/{id}/status`, `PATCH /requests/{id}/agreement`, `POST /requests/{id}/cancel`, `POST /requests/dismiss` |
| Bodega | `GET /stock-movements`, `POST /products/{id}/stock-movements` |
| Colecciones y campañas | `GET/POST /collections`, `PATCH /collections/{id}`, `GET/POST /campaigns`, `PATCH /campaigns/{id}` |
| Datos del perfil | `GET /snapshot`, `PUT /favorites/products/{id}`, `PUT /favorites/collections/{id}`, `PATCH /notices/{id}/read`, `PATCH /notices/{id}/delivered`, `POST /notices/dismiss` |
| Avisos push optativos | `PUT /push/devices/{installationId}` y `DELETE /push/devices/{installationId}` |

El catálogo público muestra piezas activas. La baja desde el taller archiva la pieza para conservar solicitudes e historial. El cuerpo de creación de solicitud incluye `productId`, `intention`, `displayedPrice`, `quantity` e `idempotencyKey`. La cotización acepta `details` con medidas, material, colores, tipo de evento y fecha. El servidor confirma el precio vigente antes de calcular el total. Una entrada o salida de stock manual incluye `quantity`, `type`, `note` e `idempotencyKey`. El servidor comprueba saldo y permisos. Los avisos compartidos se consultan en `/snapshot`.

El estado de salud de Taller comprueba sus propios componentes, incluida su conexión a PostgreSQL. Si Ferias deja de responder, `/snapshot` sigue entregando catálogo y solicitudes, devuelve `events: []` e indica `fairAgendaUnavailable: true`. Si Pronóstico deja de responder, la consulta de clima devuelve HTTP 502 y la agenda sigue disponible. La versión conectada comprueba el servicio por `/taller/v1/forecast/health` mientras la ficha está abierta y vuelve a consultar el clima al recuperarse. [API oficial de Open-Meteo](https://open-meteo.com/en/docs).

Android mantiene la navegación mientras Identidad o Taller responda. Una sesión abierta puede consultar los datos ya cargados durante una interrupción. Las operaciones protegidas de Taller siguen requiriendo validación por Identidad. Si fallan ambos servicios principales, Android muestra «Error en el servidor, intente más tarde» y permite reintentar.

## Activar avisos de campaña en el emulador

Usa `pwsh -File .\backend\start-local.ps1 -WithPush` y configura el distribuidor ntfy del emulador con `http://10.0.2.2:8090`. El inicio con `-WithPush` habilita el perfil de Compose y configura Taller para enviar al broker local. Para un arranque manual, define `LOUARAYA_PUSH_ORIGIN` como el origen que conoce el distribuidor y `LOUARAYA_PUSH_TRANSPORT` como el origen fijo al que se conecta Taller.

La cuenta de cliente registra una instalación con `{endpoint, publicKey, authSecret}`. Taller limita los receptores al origen configurado y al formato de tópico de UnifiedPush. Al publicar una campaña, guarda el aviso y, cuando se confirma la transacción, envía a las instalaciones que coinciden con la categoría. El envío asíncrono cifra únicamente el identificador del aviso con RFC 8291. Si el broker falla, la publicación y el aviso en la bandeja se conservan. [UnifiedPush en ntfy](https://docs.ntfy.sh/publish/#unifiedpush)

La comprobación del 18 de noviembre publicó una campaña en una instancia temporal de Taller con PostgreSQL. Un receptor de prueba se suscribió a ntfy local, descifró el identificador del aviso y confirmó que correspondía a la campaña guardada. Las pruebas de Taller también verifican que un error del distribuidor conserva el aviso, que se respetan los destinatarios y que el transporte no sigue redirecciones.

## Verificación

Ejecuta `.\mvnw.cmd -B -ntp test` en `backend`. Las pruebas MockMvc usan H2 aislada en modo PostgreSQL y cubren registro y roles, revocación de sesiones, CRUD, acceso por dueño, stock, reintentos y avisos.

Con los servicios locales arriba, `pwsh -File .\backend\verify-postgres.ps1` crea una base temporal en PostgreSQL, ejecuta un recorrido HTTP con los tres roles y reinicia su propio proceso Taller para verificar persistencia. Usa una instancia temporal para dejar disponibles los puertos de la aplicación.

Usa `-TallerJar <ruta>` para verificar una compilación de Taller distinta de la que está en ejecución.

La verificación del 18 de noviembre de 2026 pasó con PostgreSQL 17.12. Después de reiniciar Taller, la pieza de prueba conservó el precio de $27.000, dos unidades de stock y su baja lógica. La solicitud siguió entregada por $54.000 con una sola salida de dos unidades. Se comprobaron los rechazos por rol, acceso desde otra cuenta y stock insuficiente, así como la repetición de las operaciones con la misma clave. También pasaron las tres pruebas de Identidad y las seis de Taller.
