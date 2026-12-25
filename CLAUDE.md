# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

> **Manual de marca Figma obligatorio:** toda UI nueva o rediseñada DEBE seguir [`docs/figma-migration/MANUAL_MARCA_FIGMA`](docs/figma-migration/MANUAL_MARCA_FIGMA/README.md) (Figma `TmxYFj2nauu10WZnZ0t6yt` + imagen aprobada `ficha-video.png`). Skill: `.claude/skills/hot-click-diseno-figma/SKILL.md`.

## Comandos principales

El proyecto incluye una instalación local de Maven en `maven/bin/`. Usar `.\maven\bin\mvn` en lugar de `mvn` global.

```bash
# Compilar
.\maven\bin\mvn clean package

# Ejecutar la aplicación
.\maven\bin\mvn spring-boot:run

# Ejecutar pruebas
.\maven\bin\mvn test

# Compilar sin ejecutar pruebas
.\maven\bin\mvn clean package -DskipTests
```

La aplicación corre en `http://localhost:8080`.

## Frontend React (Hot_click_outlet/frontend/)

El frontend React vive dentro del mismo proyecto Spring Boot.

```bash
# Servidor de desarrollo (puerto 3000, proxy /api → 8080)
cd Hot_click_outlet/frontend && pnpm dev

# Build de producción → src/main/resources/static/
cd Hot_click_outlet/frontend && pnpm build

# Build con watch
cd Hot_click_outlet/frontend && pnpm build:watch

# Instalar dependencias
cd Hot_click_outlet/frontend && pnpm install
```

El frontend compilado se sirve desde Spring Boot en producción. `SpaController.java` redirige rutas SPA a `index.html`.

**IMPORTANTE:** Siempre correr `pnpm build` antes de hacer commit **y antes de `docker build` del app**. Los archivos en `src/main/resources/static/` son los que sirve Spring/Docker (la imagen **no** compila el frontend). Si omitís el build, producción queda con JS viejo aunque el backend sea nuevo.

## Regla obligatoria: cambios de esquema DB

**Nunca cambiar una entidad JPA sin crear la migración Flyway correspondiente.**

Cuando agregas o modificas `@Column`, `@Table`, `@JoinColumn` en cualquier entidad de `com.hotclick.model`:

1. Crea el archivo de migración en `Hot_click_outlet/src/main/resources/db/migration/`
2. El nombre sigue el patrón `V{N}__descripcion_breve.sql` (V2, V3, V4…)
3. Usa siempre `IF NOT EXISTS` / `ADD COLUMN IF NOT EXISTS` para que sea idempotente
4. Agrega el mismo SQL al final de `Hot_click_outlet/Actualizado.sql`

```text
Ejemplo: agregás campo en Java → creás V3__nuevo_campo.sql al mismo tiempo
```

Flyway ejecuta las migraciones automáticamente al arrancar. Sin migración → la columna no existe en RDS → 500 en producción.

Migraciones existentes:

- `V1__initial_schema.sql` — baseline en producción (no se re-ejecuta). En **dev** tampoco se rejuega en cadena: ver sección «Base de datos de desarrollo».
- `V2__marcas_y_fk_producto.sql` — tabla marcas, fk_id_marca en producto, testimonio+producto

## Base de datos de desarrollo (obligatoria para cambios de esquema)

**Nunca apuntar el arranque local a Supabase/RDS de producción.** Usá Postgres en Docker con el perfil `dev`.

```bash
# 1. Levantar Postgres local (credenciales fijas; sin env_file de prod)
cd Hot_click_outlet
docker compose -f docker-compose.dev.yml up -d

# 2. Arrancar Spring con perfil dev
.\maven\bin\mvn -pl Hot_click_outlet spring-boot:run "-Dspring-boot.run.profiles=dev"
```

| Pieza | Detalle |
|-------|---------|
| Compose | [`Hot_click_outlet/docker-compose.dev.yml`](Hot_click_outlet/docker-compose.dev.yml) — solo Postgres 18, puerto 5432, DB `hotclick_dev` |
| Perfil | [`application-dev.properties`](Hot_click_outlet/src/main/resources/application-dev.properties) — URL local, JWT de seed, Sentry vacío, `ddl-auto=update` |
| Guardrail | [`FlywayRepairConfig`](Hot_click_outlet/src/main/java/com/hotclick/config/FlywayRepairConfig.java) — con perfil `dev`, aborta si el host JDBC no es `localhost` / `127.0.0.1` / `postgres` |
| Bootstrap vacío | Tablas nativas en [`db/dev-bootstrap/nativas.sql`](Hot_click_outlet/src/main/resources/db/dev-bootstrap/nativas.sql) + Flyway **baseline en V136** (no rejuega V1..V136) |
| CI | [`.github/workflows/gate-flyway-fresh.yml`](.github/workflows/gate-flyway-fresh.yml) — arranca con perfil `dev` contra Postgres vacío |

Admin sembrado: `admin@hotclick.com`, contraseña desde `HOTCLICK_ADMIN_INITIAL_PASSWORD` (se acepta el nombre anterior `ADMIN_DEFAULT_PASSWORD`). Sin variable: en dev, contraseña aleatoria; en producción no se crea. No escribas contraseñas en el repo.

**Por qué no se rejugan V1..V136 en base vacía:** `V1__initial_schema.sql` es un dump legacy que en producción se marcó como baseline (nunca se ejecutó). Si se ejecuta, choca con V2+ (tablas/columnas distintas). En `dev`, Flyway hace baseline en 136 y Hibernate arma el esquema; **las migraciones nuevas (V137+) sí se aplican** al reiniciar.

**Flujo al tocar esquema:** entidad + migración `V{N}__...sql` (N > 136) → arrancar con perfil `dev` y verificar que Flyway aplica la nueva → recién entonces commit.

**Advertencias:**

- Si el puerto 5432 ya está ocupado, mapeá `5433:5432` en el compose y ajustá la URL en `application-dev.properties`.
- Postgres 18 monta el volumen en `/var/lib/postgresql` (no `.../data`).
- `ResetPlataformaKeepQaRunner` (`@Profile("dev & !prod & !production & !staging")` + `hotclick.reset-plataforma.enabled=true`, apagada por defecto en `application-dev.properties`; opt-in con `HOTCLICK_RESETPLATAFORMA_ENABLED=true`) si se activa, puede vaciar tiendas/productos al reiniciar (conserva admin + cuentas QA). Los seeders vuelven a cargar datos demo después. **Nunca cambiar este `@Profile` a algo más amplio** (p. ej. `!test`) — si el servidor de producción arranca sin perfil explícito (`default`), correría ahí también y vaciaría datos reales.
- **No copiar datos de producción a dev** (Ley 8968 — datos personales de clientes).
- No exportar `SPRING_DATASOURCE_URL` apuntando a prod con el perfil `dev`: el guardrail aborta el arranque antes de migrar.
- Base a medio migrar: `docker compose -f docker-compose.dev.yml down -v` y volvé a subir.

## Infraestructura AWS (producción)

Desde el **24 sep 2026** el sitio lo atiende Lightsail. La EC2 está apagada y RDS no es la base viva. El registro de lo hecho y lo pendiente está en [`Hot_click_outlet/MIGRACION_LIGHTSAIL.md`](Hot_click_outlet/MIGRACION_LIGHTSAIL.md).

> **Datos de acceso fuera del repo.** El repositorio es público: `<IP_SERVIDOR>`, `<IP_EC2_RESPALDO>`, `<USUARIO_SSH>` y `<LLAVE_SSH>` son marcadores. Los valores reales viven en el gestor de contraseñas del dueño, nunca en git. El gate `seguridad-merge` falla si una línea nueva de docs o config trae una IP pública o el nombre de una llave.

| Servicio | Recurso | Detalle |
|----------|---------|---------|
| **Lightsail** | `hotclick-lightsail`, IP `<IP_SERVIDOR>` | us-east-2, 4 GB. App + Postgres en Docker. Nginx y Certbot en el host. SSH: `<USUARIO_SSH>`, la misma key del EC2. |
| **Base viva** | contenedor `hotclick-postgres` | Imagen `postgres:18-alpine`, volumen `hotclick_pgdata`. `DB_URL` con host `postgres`. No apuntar esta app a RDS. |
| **S3** | `hotclick-media` | us-east-2, imágenes y archivos públicos |
| **IAM** | Política `HotclickS3Access` | Solo S3. Lightsail no tiene Instance Profile: las credenciales S3 van en `.env` (`AWS_ACCESS_KEY_ID`/`AWS_SECRET_ACCESS_KEY`). El rol de Lightsail tampoco puede parar RDS. |
| **Dominio** | `hotclick.lat` y `www` | DNS en Spaceship → `<IP_SERVIDOR>`, HTTPS con Let's Encrypt |
| **EC2** | `hotclick-app` t3.small | **Stopped** el 24 sep 2026. Elastic IP `<IP_EC2_RESPALDO>` (se cobra con la instancia apagada). No está terminada. |
| **RDS** | `hotclick-db` db.t4g.micro | **Pendiente de snapshot y Stop.** No borrala el mismo día. Un Stop dura como máximo 7 días; después AWS la enciende sola. |

### Deploy en producción

En el host hay `/usr/local/bin/docker-compose` y también `docker compose` v2.29.7. El compose de la app viva es `docker-compose.lightsail.yml` (app + Postgres). **No uses** `docker-compose.prod.yml` aquí: ese archivo es el stack EC2 + RDS + guardrails.

No desplegar en `<IP_EC2_RESPALDO>`. Esa EC2 está apagada y su `.env` apunta a RDS.

**Importante:** el frontend se sirve compilado desde
`src/main/resources/static/` (commiteado a git, no se builda en el
Dockerfile) — asegurate de que el último `pnpm build` local ya esté
pusheado antes de desplegar.

```bash
# 1. Conectarse a Lightsail
ssh -i <LLAVE_SSH> <USUARIO_SSH>@<IP_SERVIDOR>

# 2. Actualizar código (el build del frontend ya viene commiteado)
cd /home/<USUARIO_SSH>/app && git pull origin master

# 3. Build de la imagen y reemplazo del contenedor
cd Hot_click_outlet
docker build -t hot_click_outlet-app .
docker compose -f docker-compose.lightsail.yml up -d

# 4. Verificar
docker logs -f hotclick
curl -s https://hotclick.lat/api/health
```

### Variables de entorno en Lightsail

El archivo `/home/<USUARIO_SSH>/app/Hot_click_outlet/.env` contiene todas las
variables (compartido por `app` y `postgres` vía `env_file`). Para modificar
una variable:
```bash
nano /home/<USUARIO_SSH>/app/Hot_click_outlet/.env
docker compose -f docker-compose.lightsail.yml restart app
```

`DB_URL` tiene que seguir en el host `postgres`.

El 24 sep 2026 también corría `hotclick-guardrails` en esta máquina, fuera de ese compose. El copilot ya no lo necesita. Para apagarlo: `docker stop hotclick-guardrails`.

### Volver a la EC2

Solo si Lightsail falla. Orden: encender `hotclick-app`, confirmar que RDS `hotclick-db` está available, y pasar el DNS a `<IP_EC2_RESPALDO>`. En esa instancia el binario es `docker-compose` (con guion); buildx 0.12.1 no alcanza para `docker-compose --build`, así que las imágenes se buildean con `docker build` y después `docker-compose -f docker-compose.prod.yml up -d`.

## Arquitectura

Proyecto Spring Boot 3.4.4 con Java 21 (`pom.xml` fija `java.version=21`; el JDK instalado puede ser más nuevo, p. ej. 25, y compila igual). El código vive bajo `Hot_click_outlet/`.

- **Punto de entrada**: `Hot_click_outlet/src/main/java/com/hotclick/HotclickApplication.java`
- **Paquete base**: `com.hotclick`
- **Controladores REST**: `com.hotclick.controller`
- **Modelos JPA**: `com.hotclick.model`
- **Servicios**: `com.hotclick.service`
- **Repositorios**: `com.hotclick.repository`
- **Seguridad**: `com.hotclick.security` (JWT)
- **Configuración**: `Hot_click_outlet/src/main/resources/application.properties`
- **Base de datos**: PostgreSQL en contenedor Docker dentro de Lightsail (`ddl-auto=none`, esquema en `Hot_click_outlet/Actualizado.sql`) — ver "Infraestructura AWS" más abajo

### Principales endpoints

| Método | Ruta | Descripción |
|--------|------|-------------|
| GET | `/api/health` | Estado del servicio |
| POST | `/api/auth/login` | Login → JWT |
| POST | `/api/auth/register` | Registro de usuario |
| GET | `/api/productos` | Catálogo paginado |
| GET | `/api/marcas/publicas` | Marcas activas (público, sin auth) |
| GET | `/api/marcas` | Marcas (admin) |
| POST | `/api/marcas` | Crear marca (admin) |
| PUT | `/api/marcas/{id}` | Actualizar marca (admin) |
| DELETE | `/api/marcas/{id}` | Eliminar marca — soft delete (admin) |
| POST | `/api/marcas/logo` | Subir logo a AWS S3 |
| POST | `/api/pedidos` | Crear pedido |
| GET | `/api/pedidos` | Listar todos los pedidos (admin) |
| GET | `/api/pedidos/{id}` | Obtener pedido |
| PUT | `/api/pedidos/{id}/estado` | Cambiar estado del pedido |
| PUT | `/api/pedidos/{id}/guia` | Asignar guía de envío → notifica por email |
| PUT | `/api/pedidos/{id}/envio` | Procesar envío con guía y costo |
| POST | `/api/pedidos/{id}/notificar` | Enviar email de seguimiento al cliente |
| POST | `/api/payment/checkout` | Iniciar pago (ONVO) |
| POST | `/api/webhooks/onvo` | Webhook de pagos ONVO |
| GET | `/api/admin/dashboard/**` | KPIs para panel admin |

## Frontend — páginas y rutas

| Ruta | Componente | Descripción |
|------|------------|-------------|
| `/` | `HomePage` | Página principal |
| `/productos` | `ProductsPage` | Catálogo con filtros |
| `/productos/:id` | `ProductDetailPage` | Detalle de producto |
| `/carrito` | `CartPage` | Carrito de compras |
| `/checkout` | `CheckoutPage` | Proceso de pago (requiere auth) |
| `/mis-pedidos` | `MisPedidosPage` | Historial de pedidos del cliente |
| `/login` | `LoginPage` | Inicio de sesión |
| `/registro` | `RegisterPage` | Registro de usuario |
| `/admin` | `AdminDashboard` | Panel admin — KPIs |
| `/admin/productos` | `AdminProducts` | Gestión de productos |
| `/admin/productos/nuevo` | `AdminNuevoProducto` | Crear/editar producto |
| `/admin/pedidos` | `AdminOrders` | Gestión de pedidos con tracker |
| `/admin/marcas` | `AdminMarcas` | CRUD de marcas con logo |
| `/admin/finanzas` | `AdminFinanzas` | Finanzas — pedidos entregados con desglose |
| `/admin/usuarios` | `AdminUsers` | Gestión de usuarios |
| `/admin/reportes` | `AdminReportes` | Reportes |
| `/admin/publicaciones` | `AdminPublicaciones` | Blog / publicaciones |

## Stores Zustand

- `authStore` — usuario autenticado, JWT, refresh token
- `cartStore` — carrito persistido en localStorage (`hotclick-cart`); método `toWhatsAppMessage()` genera mensaje para wa.me
- `uiStore` — estado transiente de UI: `authPromptOpen` (modal de login para usuarios anónimos)
- `wishlistStore` — lista de deseos

## Servicios frontend (src/services/)

- `api.js` — Axios con interceptor JWT; en 401 refresca token; solo redirige a `/login` si el usuario tenía sesión previa
- `authService.js` — login, registro, refresh
- `orderService.js` — pedidos; incluye `notificar(id)` para email de seguimiento
- `marcaService.js` — marcas; `getPublicas()` no requiere auth
- `productService.js` — productos y catálogo
- `ventaService` (en orderService.js) — ventas

## Notificaciones al cliente

`NotificacionEmailService.java` envía emails HTML via SendGrid (ResendEmailService):
- `enviarConfirmacionPedido(pedido)` — al crear pedido pagado
- `enviarNotificacionGuia(pedido)` — al asignar guía de Correos CR
- `enviarSeguimientoEstado(pedido)` — desde admin, botón "Email cliente" en AdminOrders
- `enviarPagoFallido(pedido, motivo)` — cuando falla el pago

El email de seguimiento distingue automáticamente:
- **Correos de Costa Rica** — si `urlTracking` es null o contiene "correos.go.cr"
- **Entrega directa HOTCLICK** — si `urlTracking` es un link externo

El botón "WhatsApp cliente" en AdminOrders genera un link `wa.me` con los productos, estado, guía y courier sin llamar al backend.

## Finanzas

`AdminFinanzas.jsx` lee de `/api/pedidos` filtrando por `estado === 'ENTREGADO'`. Muestra:
- KPI: ingresos por productos, costos de envío (moto), total cobrado
- Tabla con desglose por pedido: subtotal productos + costoEnvio + total
- Filtros por período (hoy / 7 días / 30 días / todo / rango manual)

Un pedido aparece en finanzas automáticamente al marcarlo como ENTREGADO.

## Gestión de secretos — regla obligatoria

**Nunca hardcodear una API key, contraseña o secreto en el código fuente.**

### Arquitectura de secretos

| Capa | Mecanismo |
|------|-----------|
| **Local (backend)** | `Hot_click_outlet/.env` — en `.gitignore`, NUNCA a git |
| **Local (frontend)** | `Hot_click_outlet/frontend/.env.local` — excluido por `*.local` |
| **Templates** | `.env.example` y `frontend/.env.example` — SÍ van a git, sin valores reales |
| **Producción (Lightsail)** | `/home/<USUARIO_SSH>/app/Hot_click_outlet/.env` en el servidor, fuera del repo |
| **`application.properties`** | Solo referencias `${ENV_VAR:default}`, nunca valores reales |
| **Pre-commit hook local** | `scripts/hooks/pre-commit` (versionado) — instalar una vez por clon con `sh scripts/install-git-hooks.sh` |
| **CI (gate real)** | `.github/workflows/security.yml` — job `gitleaks`, bloquea el PR si detecta un secreto |
| **CI (deps vulnerables)** | `.github/workflows/deps-vuln.yml` — osv-scanner sobre `pom.xml` + `pnpm-lock.yaml`; falla en HIGH/CRITICAL |

### Reglas concretas

1. **Agregar nueva variable** → agregarla en `.env` (local) + `.env.example` (template sin valor) + documentarla en esta sección si es crítica.
2. **Nunca poner secrets en el frontend** — las variables `VITE_*` quedan expuestas en el bundle del navegador. Solo van ahí claves *publishable* (Clerk, GA4, Sentry DSN, PostHog token). Claves secretas solo en el backend.
3. **Rotación de API key comprometida** → cambiar en el servicio origen primero, luego actualizar `.env` en Lightsail (`nano /home/<USUARIO_SSH>/app/Hot_click_outlet/.env && docker compose -f docker-compose.lightsail.yml restart app`).
4. **Escaneo de secretos** corre en 2 capas: el hook local (`scripts/hooks/pre-commit`, patrones fijos + `gitleaks protect` si está instalado — feedback rápido, no es el gate real) y el job `gitleaks` en CI (`.github/workflows/security.yml`, ~150 reglas + detección de entropía — este sí bloquea el merge). Si un PR falla por esto, mover la credencial a `.env`. Falsos positivos conocidos van al allowlist de `.gitleaks.toml`, no se desactiva el job.
5. **Escaneo de dependencias vulnerables** — `deps-vuln.yml` corre [osv-scanner](https://google.github.io/osv-scanner/) (sin API key de pago, sin `mvn`/`pnpm install`). Lee el **lockfile real** (`Hot_click_outlet/frontend/pnpm-lock.yaml`) y `Hot_click_outlet/pom.xml`. **HIGH/CRITICAL fallan el PR**; medium/low solo se reportan. Cómo leer un fallo y cómo suprimir: [`docs/security/dependency-scanning.md`](docs/security/dependency-scanning.md). Allowlist versionada: `scripts/eng-gates/osv-deps-allowlist.json` (exige `id`, `reason`, `acceptedAt`; preferí `expiresOn`). Dependabot no sustituye este gate.

### Servicios y dónde rotar sus keys

| Servicio | Dónde rotar |
|----------|-------------|
| Anthropic (Claude) | console.anthropic.com → API Keys |
| Supabase | supabase.com → Project → Settings → API |
| SendGrid | app.sendgrid.com → Settings → API Keys |
| ONVO | panel de ONVO → Desarrolladores → API Keys |
| Clerk | dashboard.clerk.com → API Keys |
| PostHog | us.posthog.com → Project Settings |
| GitHub Token | github.com → Settings → Developer settings → PAT |
| Gmail App Password | myaccount.google.com → Security → App passwords |

## Seguridad del AI Copilot

El copilot de admin/PYME (`AiCopilotService.chatStream`) y el bot de Telegram
(`chatSync`) hablan con **Claude / Anthropic** (`ANTHROPIC_API_KEY`,
`anthropic.model`). El chat de tienda público ya usaba Claude.

NVIDIA NIM queda fuera del tráfico real del copilot (el tier gratis falló
en uso). `NVIDIA_API_KEY` / `NVIDIA_BASE_URL` siguen existiendo para:

- **`security-tools/guardrails/`** — sidecar de NeMo Guardrails, pensado para
  interponerse delante de NVIDIA NIM. Ya no está en el camino del copilot
  de admin. Se puede apagar el contenedor `guardrails` si no se usa.
- **`security-tools/deepteam/`** — red-teaming en dev/CI contra un system
  prompt, nunca contra tráfico real.

`TextModerationService.java` (blocklist de contenido prohibido) sigue corriendo
en el backend, en el controller del copilot, antes de llamar a Claude.

## Convenciones

- Los controladores REST se ubican en `com.hotclick.controller` y usan `@RestController` con `@RequestMapping("/api")` como prefijo de ruta.
- Naming strategy: `PhysicalNamingStrategyStandardImpl` — los nombres de entidad deben coincidir exactamente con los nombres de columna/tabla en BD (minúsculas).
- Todos los montos monetarios son enteros en colones costarricenses (₡), sin decimales. Usar `Intl.NumberFormat('es-CR')` en frontend y `NumberFormat.getInstance(Locale.forLanguageTag("es-CR"))` en backend.
- **Nunca cambiar `ddl-auto=none`**; todo cambio de esquema se aplica manualmente con `Actualizado.sql`.
- El número de WhatsApp/SINPE Móvil de HOTCLICK no se publica en el repo: se configura por variable de entorno y en la UI se remite al chat de soporte.
- Soft delete en Marcas: `estado = 0` (INACTIVO) en vez de borrar el registro.

## Constraints de infraestructura — PgBouncer transaction mode (CRÍTICO)

Supabase usa PgBouncer en **transaction mode**. Esto significa que la conexión se devuelve al pool al finalizar cada transacción. Las siguientes funcionalidades de PostgreSQL **NO FUNCIONAN** y nunca deben usarse:

| ❌ NO usar | Motivo |
|-----------|--------|
| `pg_advisory_lock()` / `pg_advisory_xact_lock()` | El lock se libera al devolver la conexión al pool |
| `SET app.variable = ?` / `set_config(...)` | Las session variables se resetean entre transacciones |
| `LISTEN` / `NOTIFY` | Requiere conexión persistente de sesión |
| Row Level Security vía `set_config('app.tenant_id', ...)` | Mismo problema que SET |
| Prepared statements persistentes entre requests | Se pierden al devolver la conexión |

**Para locking distribuido → usar ShedLock** (ya instalado, tabla `shedlock` en V30).

**Para consecutivos únicos** (ej: Hacienda CR) → usar `UPDATE tabla SET n = n + 1 RETURNING n` en transacción corta y separada, sin I/O externo dentro de ella.

**Para tenant isolation → usar `CompanyScope.assertCanAccess()`** en cada endpoint que recibe un ID de recurso.

## ShedLock — schedulers distribuidos

Todos los `@Scheduled` **deben** tener `@SchedulerLock`. Sin esto, en multi-pod (Render con 2+ instancias) el job se ejecuta N veces simultáneamente.

```java
@Scheduled(cron = "0 0 3 * * *")
@SchedulerLock(name = "nombre_unico_del_job", lockAtMostFor = "PT30M", lockAtLeastFor = "PT5M")
public void miJob() { ... }
```

- `lockAtMostFor`: tiempo máximo que el lock se mantiene aunque el pod muera (evita lock eterno).
- `lockAtLeastFor`: tiempo mínimo que el lock se mantiene (evita que otro pod tome el lock inmediatamente si el job termina rápido).
- El `name` debe ser único en toda la aplicación.

## Retención de datos

`DataRetentionScheduler` corre a las 2:30 AM con ShedLock. Política actual:

| Tabla | Retención |
|-------|-----------|
| `hot_click_auditoria_admin_tb` | 90 días |
| `hot_click_carrito_abandonado_tb` (VENCIDO/EMAIL_ENVIADO) | 30 días |

Al agregar nuevas tablas de alto volumen (webhook logs, AI messages, etc.) agregar la limpieza en `DataRetentionScheduler`.

## Optimistic locking en Producto

`Producto` tiene campo `@Version Integer version`. Hibernate lanza `OptimisticLockException` si dos threads modifican el mismo producto simultáneamente. `StockService` debe capturar esta excepción y reintentar (máx 3 veces) antes de lanzar `StockInsuficienteException`.

## Flujo de trabajo obligatorio (todos los agentes)
Antes de cambiar código, crear ramas, commitear, subir, abrir o mergear un PR, o desplegar, cargá la skill `flujo-ci-cd` y seguila al pie de la letra. Resumen: nunca en `master`; una rama por tarea (`fix/*` o `feat/*`, nunca `hotfix/*`); verificación local; commit-gate; PR en borrador; checks de GitHub en verde; máximo 3 ciclos de corrección por tarea y después se frena y se reporta; merge solo con OK del dueño; deploy solo con la DoD del traspaso.
