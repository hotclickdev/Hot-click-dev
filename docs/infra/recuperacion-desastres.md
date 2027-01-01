# Recuperación ante desastres (runbook vigente)

Reemplaza a `docs/archivo/DISASTER_RECOVERY_PLAN.md` (2026-06), que describe Supabase, Render y Stripe: **ya no aplica**.
Infraestructura actual: un servidor Linux con Docker Compose (contenedores `hotclick` y `hotclick-postgres`, volumen `hotclick_pgdata`, Nginx con TLS), archivos en almacenamiento S3/OCI, pagos con ONVO, código en GitHub. Respaldos fuera del servidor en Google Drive del dueño (`docs/infra/respaldo-drive.md`).

## Objetivos

| Métrica | Objetivo hoy | Cómo se logra | Meta siguiente |
|---|---|---|---|
| **RPO** base de datos | 24 h | dump nocturno cifrado a Drive | 15 min con WAL archivado (`wal-g`/`pgBackRest`) |
| **RPO** archivos | 24 h | sync nocturno a Drive (cifrado), versiones 90 días | igual |
| **RTO** caída de la app | 15 min | reinicio o volver a la imagen `rollback-*` | despliegue sin caída |
| **RTO** base dañada (servidor vivo) | 1 h | restaurar el último dump | 30 min |
| **RTO** servidor perdido | 4 h | VM nueva + Docker + restaurar base, archivos y config | 1 h con infraestructura como código |
| Detección | menos de 5 min | monitor externo (`docs/infra/monitoreo-externo.md`) | — |

El RTO real se mide en cada simulacro: el script de prueba imprime la duración. Anotala abajo, en «Registro de simulacros».

## Antes de empezar cualquier recuperación

1. **Avisá** al dueño. Nada de restaurar en producción sin su «sí» explícito.
2. **No borres nada** del servidor dañado (puede servir para investigar).
3. Juntá: las dos llaves privadas age (gestor de contraseñas del dueño), la contraseña y sal de rclone crypt, acceso a Drive, acceso a la consola de la nube, y el `.env` (de la capa de secretos o del gestor).
4. Anotá la hora de inicio para medir el RTO.

## Escenario A: la app no responde pero el servidor está vivo

1. `docker ps` y `docker logs --tail 200 hotclick` (sin copiar datos personales a ningún lado).
2. Si fue un despliegue: volver a la imagen anterior con `scripts/lightsail/rollback.sh`, o a mano: `docker tag hot_click_outlet-app:rollback-<fecha> hot_click_outlet-app:latest` y `docker compose -f docker-compose.lightsail.yml -f /opt/hotclick/docker-compose.pgvector.yml up -d --no-deps app` (sin el segundo `-f` si ese archivo no existe). Esto cambia solo la imagen: **no deshace migraciones** de la base.
3. Verificar `/api/health` = 200, `/api/health/db` = 200 (una imagen anterior puede no tener esta segunda ruta) y el humo de siempre.

## Primer despliegue con los scripts nuevos

El primer despliegue que traiga la versión de `deploy.sh` con `--no-deps` **todavía corre el script viejo**: el `git pull` lo hace el propio script y bash sigue ejecutando la versión anterior, que puede recrear la base sin pgvector. Esa vez **no usar `deploy.sh`**. Con respaldo verificado, desde `Hot_click_outlet`:

```bash
docker tag hot_click_outlet-app:latest hot_click_outlet-app:rollback-$(date -u +%Y-%m-%d-%H%M%S)-$(git rev-parse --short=12 HEAD)
git pull --ff-only origin master
docker compose -f docker-compose.lightsail.yml -f /opt/hotclick/docker-compose.pgvector.yml build --pull app
docker compose -f docker-compose.lightsail.yml -f /opt/hotclick/docker-compose.pgvector.yml up -d --no-deps app
curl -fsS http://localhost:8080/api/health
curl -fsS http://localhost:8080/api/health/db
```

Si `/opt/hotclick/docker-compose.pgvector.yml` no existe en el servidor, quitar el segundo `-f`. Para volver atrás, usar la etiqueta `rollback-*` creada en el primer comando (escenario A, paso 2). Desde el despliegue siguiente, `deploy.sh` ya sirve.

`deploy.sh` deja la marca `.deploy/pendiente` mientras un despliegue no quede sano, para no reemplazar el punto de retorno por la imagen fallida. Si se arregló a mano, borrar la marca.

## Escenario B: datos borrados o base dañada (servidor vivo)

1. Poner la app en mantenimiento: `docker stop hotclick` (la base sigue arriba).
2. Respaldo inmediato de lo que hay, aunque esté mal: `respaldo.sh` local o `respaldo-drive.sh bd`.
3. Elegir el juego a restaurar en Drive (`bd/diario`, `bd/semanal` o `bd/mensual`). **Probarlo primero en la PC** con `scripts/backup/prueba-restauracion-local.sh` (5–20 min).
4. Restaurar en una base **nueva** dentro del contenedor, no encima de la actual. La llave privada nunca va al servidor: se descifra en la PC y el dump viaja por la tubería SSH, sin quedar en disco:
   ```bash
   # en la PC
   ssh <servidor> "docker exec hotclick-postgres sh -c 'createdb -U \"\$POSTGRES_USER\" hotclick_restore'"
   age -d -i <archivo-llave> hotclick-bd-....dump.age \
     | ssh <servidor> "docker exec -i hotclick-postgres sh -c 'pg_restore -U \"\$POSTGRES_USER\" -d hotclick_restore --no-owner --no-acl'"
   ```
5. Verificar conteos y `flyway_schema_history`. Con OK del dueño, cambiar la app a `hotclick_restore` (variable de base en el `.env`) o renombrar bases, y levantar la app.
6. Lo que pasó entre el dump y el incidente se pierde (RPO). Revisar ONVO (pagos de ese período) y reconciliar a mano.

## Escenario C: se perdió el servidor completo

1. Crear una VM nueva (Ubuntu LTS, 4 GB o más) en la nube que corresponda. Abrir solo 22, 80 y 443.
2. Instalar Docker, Nginx, certbot, age, rclone y git.
3. Bajar de Drive el último `config` y `secretos`; descifrarlos en la PC y copiar al servidor: compose, Nginx, cron, units y el `.env` (permisos 600).
4. `git clone` del repo (o del `bundle` de la capa 5 si GitHub no está disponible) en `/opt/hotclick/app`.
5. Levantar la base **con pgvector**. `docker-compose.lightsail.yml` solo usa `postgres:18-alpine`, que no trae la extensión `vector`; el servidor la agrega con un compose adicional (`/opt/hotclick/docker-compose.pgvector.yml`, incluido en la capa `config`). Restaurarlo en esa ruta. Si no está en el respaldo, crearlo con este contenido:
   ```yaml
   services:
     postgres:
       image: pgvector/pgvector:pg18
   ```
   Desde `Hot_click_outlet`, levantar solo la base, crear la extensión y confirmar que aparece en la lista:
   ```bash
   docker compose -f docker-compose.lightsail.yml -f /opt/hotclick/docker-compose.pgvector.yml up -d --wait postgres
   docker exec hotclick-postgres sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c "CREATE EXTENSION IF NOT EXISTS vector" -c "\dx vector"'
   ```
   Si `psql` dice que la base todavía no acepta conexiones, esperar unos segundos y repetirlo.
   Después, restaurar la base como en B.4, pero directo a `hotclick` (la base no tiene tablas). Ver [`prerrequisitos-bd.md`](prerrequisitos-bd.md).
6. Archivos: si el almacenamiento S3/OCI sigue vivo, no hay que hacer nada. Si también se perdió: crear buckets nuevos y `rclone copy hccifrado:actual/<bucket> <nuevo>:<bucket>`; actualizar las variables `AWS_S3_*`.
7. Construir y levantar la app, con los mismos `-f` del paso 5 (`up -d --no-deps app`); `certbot` para el certificado; apuntar el DNS a la IP nueva (TTL bajo ayuda).
8. Verificar `/api/health` y `/api/health/db`, humo, un pedido de prueba con ONVO en modo prueba, webhooks de ONVO apuntando bien.
9. Reinstalar el respaldo (`respaldo-drive.md`, sección 4) y el monitor.

## Escenario D: disco lleno

`df -h`, `docker system df`. Limpiar imágenes viejas que no sean `rollback-*` recientes (`docker image prune` con cuidado), logs (`journalctl --vacuum-time=7d`), y respaldos locales viejos en `/var/backups`. Nunca borrar el volumen `hotclick_pgdata`.

## Escenario E: certificado TLS vencido

`sudo certbot renew` y `sudo systemctl reload nginx`. Ver por qué no renovó solo (`systemctl list-timers | grep certbot`). El workflow «vencimiento de certificado y dominio» avisa con 21 días.

## Escenario F: secreto filtrado (clave de ONVO, SendGrid, base, token de Drive)

1. **Rotar** la clave en el proveedor primero; después actualizar el `.env` y reiniciar la app.
2. Token de Drive: revocar el acceso en https://myaccount.google.com/permissions y volver a autorizar rclone.
3. Llave age privada filtrada: generar par nuevo, cambiar la pública en el servidor y, si hace falta, borrar los respaldos viejos de Drive.
4. Correr `respaldo-drive.sh secretos` para guardar el `.env` nuevo.

## Escenario G: ONVO caído

No es un desastre de datos. Avisar a los negocios, dejar activos los métodos que no dependen de ONVO (efectivo), y reconciliar cuando vuelva (los barridos de ONVO lo hacen solos).

## Simulacros

- **Mensual:** prueba de restauración de la base en la PC con el último dump de Drive (`prueba-restauracion-local.sh`) + muestra de archivos. 20 minutos. Ese mismo día, copiar el último juego `bd/mensual` (y `config`) a un disco externo que después se desconecta: es la única copia que un intruso con el token de Drive no puede borrar.
- **Trimestral:** escenario C completo en una VM temporal (gratis en la capa Always Free o borrada el mismo día), con cronómetro. Nada de datos de producción fuera de esa VM temporal; se borra al terminar.

### Registro de simulacros

| Fecha | Tipo | Respaldo usado | Resultado | Duración | Quién |
|---|---|---|---|---|---|
| 2026-12-24 | prueba del script con datos `PRUEBA QA` (no producción) | base local de prueba | OK | 17 s | agente sec-infra |
