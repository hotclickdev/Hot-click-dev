# Respaldo de todo HotClick en Google Drive (cifrado, costo $0)

> **Estado:** preparado y probado en la PC con datos de prueba (`PRUEBA QA`) y un Drive simulado en una carpeta local.
> **No está instalado en el servidor ni se corrió contra producción.** Para activarlo, el dueño tiene que hacer los pasos de la sección 3; después se instala con su OK (sección 4).

## 1. La idea en dos minutos

- Todo se **cifra en el servidor antes de salir**. Google Drive solo guarda archivos que no se pueden leer sin las llaves del dueño.
- El servidor tiene solo las llaves **públicas** (sirven para cerrar, no para abrir). Si alguien entra al servidor, no puede abrir los respaldos viejos.
- rclone se conecta a Drive con el permiso **`drive.file`**: solo ve y toca los archivos que él mismo creó, en la carpeta `hotclick-respaldos`. No puede leer el resto del Drive del dueño.
- Usa los 5 TB que el dueño ya paga. No hay costo nuevo.
- Si un respaldo falla, avisa por **healthchecks.io** (gratis) y por Telegram (el mismo bot del monitor).

Scripts:

| Archivo | Dónde corre | Para qué |
|---|---|---|
| `scripts/backup/respaldo-drive.sh` | servidor (cron) | capas 1 a 5 |
| `scripts/backup/respaldo-drive.env.example` | servidor | plantilla de configuración (sin valores) |
| `scripts/backup/respaldo-drive.cron.example` | servidor | ejemplo de cron (no instalado) |
| `scripts/backup/prueba-restauracion-local.sh` | PC del dueño | prueba de restauración de la base |
| `scripts/backup/respaldo-pc-carpeta.ps1` | PC del dueño | capa 6 (opcional) |

## 2. Qué cubre cada capa

| Capa | Qué guarda | Cómo | Frecuencia | Se conserva | RPO (pérdida máxima) | Tamaño estimado |
|---|---|---|---|---|---|---|
| 1. Base de datos | Toda la base Postgres (pedidos, pagos, usuarios, productos, fiscal) | `pg_dump -Fc`, verificado con `pg_restore --list`, cifrado con age | diario 2:30 a. m. | 7 diarios + 4 semanales + 3 mensuales | 24 h | un dump suele pesar 10–30 % de la base. Base de 1 GB ≈ 150–300 MB por copia, ≈ 2–4 GB los 14 juegos (**medir en la primera corrida**) |
| 2. Archivos | Imágenes de productos, logos, fotos de solicitudes de servicio, certificados `.p12`, XML y comprobantes SINPE (buckets público y privado del almacenamiento S3/OCI) | `rclone sync` a un remoto **crypt** (cifra contenido y nombres). Incremental: solo sube lo nuevo. Lo borrado o reemplazado se mueve a `versiones/<fecha>` | diario | todo lo actual + versiones de 90 días | 24 h | igual al tamaño de los buckets (`rclone size` lo dice) |
| 3. Configuración | `docker-compose`, Nginx, cron, units de systemd, `/opt/hotclick/bin`, lista de contenedores e imágenes, versiones, y la **lista de NOMBRES** de variables del `.env` (nunca los valores) | tar + age. Excluye `.env`, `*.key`, `*.pem`, `*.p12`, `rclone.conf`, `*secret*`, `*token*` | diario | igual que la base | 24 h | menos de 1 MB |
| 4. Secretos | El `.env` de la app (y otras rutas que se agreguen) | tar + age con **otra llave** distinta, solo del dueño. Solo sube si cambió | semanal (domingo) | 8 versiones | hasta 7 días (o al instante si se corre a mano tras un cambio) | KB |
| 5. Código | `git bundle` de todo el clon del servidor (ramas y etiquetas). Opcional: la última imagen Docker `rollback-*` | age | semanal | 4 bundles, 2 imágenes | el código ya vive en GitHub; esto es un espejo | bundle: decenas de MB; imagen: cientos de MB (por eso va apagada) |
| 6. PC (opcional) | Carpeta de trabajo local de HotClick (documentos, informes, QA) | `rclone sync` a un remoto crypt, con versiones | cuando el dueño lo programe | actual + versiones de 60 días | según programación | según carpeta (excluye videos, `node_modules`, `venv`, `.git`, `.env`, llaves) |

Carpetas en Drive (solo la capa 2 y la 6 tienen nombres cifrados):

```
hotclick-respaldos/
  bd/diario  bd/semanal  bd/mensual      hotclick-bd-AAAAMMDDTHHMMSSZ.dump.age (+ .manifest.json.age + .sha256)
  config/diario  config/semanal  config/mensual
  secretos/   codigo/   imagenes/
  archivos-cifrados/   (actual/ y versiones/<fecha>/, nombres cifrados)
  pc-cifrado/          (capa 6, si se activa)
```

Verificaciones que hace solo cada noche:
- El dump se lee con `pg_restore --list` antes de cifrarlo; tiene que traer `flyway_schema_history`, pedidos y usuarios.
- Tamaño mínimo y cabecera de age (que de verdad quedó cifrado).
- Después de subir, compara el MD5 que dice Drive con el local.
- Guarda un **manifiesto cifrado** con los conteos de las tablas clave y la versión de Flyway. La prueba de restauración lo compara.
- El registro (`/var/log/hotclick-respaldo-drive.log`) solo dice fecha, capa, nombre de archivo, bytes y cantidad de entradas. Nada de datos de personas.

> Este respaldo **no reemplaza** al `respaldo.sh` local que ya corre en el servidor antes de cada despliegue (el que deja «fin OK»). Ese queda igual. Este es el que saca las copias fuera del servidor.

## 3. Lo que hace el dueño (una sola vez, unos 45 minutos)

Nadie más ve estas claves. No se mandan por chat, ni a Claude, ni a ningún agente.

### 3.1 Dos llaves de cifrado (en tu PC)

age ya está instalado en tu PC (winget). En PowerShell:

```powershell
age-keygen -o "$env:USERPROFILE\hotclick-respaldos.age.txt"
age-keygen -o "$env:USERPROFILE\hotclick-secretos.age.txt"
```

Cada comando muestra una línea `Public key: age1...`. Esa es la **pública**: se puede compartir y va al servidor.

Cada archivo tiene una línea `AGE-SECRET-KEY-1...`. Esa es la **privada**:
1. Copiala a tu **gestor de contraseñas** (Bitwarden gratis, 1Password, el de Google) como nota segura: una entrada «HotClick respaldos» y otra «HotClick secretos». Son una sola línea de texto cada una.
2. Hacé una segunda copia fuera de línea (una USB guardada en otro lugar, o impresa en papel en un sobre).
3. Borrá los dos archivos `.age.txt` de la PC cuando confirmes que están en el gestor.
4. **Nunca** la pongás en el servidor ni en Drive. Si perdés la privada, los respaldos no se pueden abrir: no hay forma de recuperarla.

Por qué dos llaves: si un día tenés que darle la de respaldos a alguien para una restauración, esa persona no puede abrir el `.env` con todas las claves de pagos.

### 3.2 Conexión de rclone a tu Google Drive (permiso solo `drive.file`)

Recomendado: crear tu propio «client ID» de Google (gratis), para no compartir la cuota del client ID público de rclone.

1. Entrá a https://console.cloud.google.com con la cuenta de Google del Drive (con **verificación en dos pasos** activa).
2. Creá un proyecto «hotclick-respaldos». Activá la **Google Drive API**.
3. «Pantalla de consentimiento OAuth»: tipo **Externo**, agregá el permiso `.../auth/drive.file`. Después tocá **Publicar app** (pasarla a «En producción»). `drive.file` no pide verificación de Google. **Si la dejás en «Prueba», el acceso vence cada 7 días y los respaldos dejan de subir.**
4. «Credenciales» → crear «ID de cliente de OAuth» tipo **App de escritorio**. Anotá el ID y el secreto en tu gestor de contraseñas.

El token se saca en el paso 3.5: el servidor no tiene navegador, así que `rclone config` en el servidor te va a mostrar un comando `rclone authorize "drive" "eyJ..."` (ya trae tu client ID y el alcance `drive.file`). Ese comando lo corrés en **tu PC** (rclone ya está instalado con winget); se abre el navegador, entrás con tu cuenta y aceptás. La PC imprime un bloque de texto: **ese bloque es la llave de tu Drive**. No lo pegués en ningún chat; solo en la terminal del servidor donde lo pide `rclone config`.

### 3.3 Clave del remoto cifrado de archivos (capa 2)

La capa de archivos usa el cifrado propio de rclone («crypt»). Necesita una contraseña y una «sal». Generá dos frases largas en tu gestor de contraseñas (por ejemplo 32 caracteres al azar) y guardalas como «HotClick crypt contraseña» y «HotClick crypt sal». Sin ellas no se pueden leer las imágenes respaldadas.

> Diferencia con la base: rclone guarda esta contraseña (ofuscada) en el servidor, porque necesita cifrar archivo por archivo. Es aceptable porque esos archivos ya están en el almacenamiento del servidor; lo importante es que Google no los pueda leer.

### 3.4 Llave de solo lectura para los buckets (capa 2)

En la consola del almacenamiento (OCI Object Storage o AWS S3, el que use hoy la app):
- Creá un usuario o grupo «respaldo-lectura» con permiso **solo de leer y listar** los dos buckets (público y privado). Sin permiso de escribir ni borrar.
- Creá su llave S3 («Customer Secret Key» en OCI, «Access key» en AWS). Va solo al `rclone.conf` del servidor.

### 3.5 Poner todo en el servidor (lo hacés vos, por SSH)

```bash
sudo apt-get install -y age rclone      # si la versión de apt es vieja: curl https://rclone.org/install.sh | sudo bash
sudo install -d -m 700 /etc/hotclick
sudo rclone config --config /etc/hotclick/rclone.conf
```

En el asistente de `rclone config` creá tres remotos:

| Nombre | Tipo | Datos |
|---|---|---|
| `hcdrive` | `drive` | client_id y client_secret de 3.2; `scope` = `drive.file` (opción «Access to files created by rclone only»); «Use web browser to automatically authenticate?» → **n**; copiá el comando `rclone authorize ...` que muestra, corrélo en tu PC y pegá aquí el bloque que te devuelve |
| `hccifrado` | `crypt` | remote = `hcdrive:hotclick-respaldos/archivos-cifrados`; nombres de archivo `standard`; contraseña y sal de 3.3 |
| `hcs3` | `s3` | proveedor (OCI/AWS), endpoint, región, la llave de solo lectura de 3.4 |

Después:

```bash
sudo chmod 600 /etc/hotclick/rclone.conf
sudo install -m 600 /opt/hotclick/app/scripts/backup/respaldo-drive.env.example /etc/hotclick/respaldo-drive.env
sudo nano /etc/hotclick/respaldo-drive.env
```

Completá: las dos llaves **públicas** `age1...` (3.1), `RESPALDO_ARCHIVOS_ORIGENES="hcs3:<bucket-publico> hcs3:<bucket-privado>"`, y las URL de healthchecks.io (3.6). Telegram es opcional.

Probá la conexión sin subir nada: `sudo rclone --config /etc/hotclick/rclone.conf lsd hcdrive:` (no tiene que dar error).

### 3.6 Aviso si el respaldo no corre (healthchecks.io, gratis)

1. Creá una cuenta en https://healthchecks.io (plan gratis).
2. Creá dos chequeos: «hotclick-nocturno» (cada 1 día, gracia 2 horas) y «hotclick-semanal» (cada 7 días, gracia 6 horas).
3. En «Integraciones» conectá tu correo y Telegram.
4. Copiá la URL de ping de cada uno a `RESPALDO_HEARTBEAT_URL` y `RESPALDO_HEARTBEAT_URL_SEMANAL` del `.env` de respaldos. Esas URL son secretas.

Si una noche el respaldo falla o no corre, healthchecks avisa. Así se cumple la alerta «respaldo no corrió en 26 h».

## 4. Instalación (con OK del dueño)

Cuando el dueño termine la sección 3:

```bash
sudo install -m 750 /opt/hotclick/app/scripts/backup/respaldo-drive.sh /opt/hotclick/bin/respaldo-drive.sh
sudo /opt/hotclick/bin/respaldo-drive.sh nocturno     # primera corrida a mano, mirar el registro
sudo tail -20 /var/log/hotclick-respaldo-drive.log     # debe terminar en "fin OK nocturno"
sudo /opt/hotclick/bin/respaldo-drive.sh semanal
sudo install -m 644 /opt/hotclick/app/scripts/backup/respaldo-drive.cron.example /etc/cron.d/hotclick-respaldo-drive
```

Requisitos: `age`, `rclone` (1.60 o más nuevo), `curl`, `git`, `docker`. Espacio libre local: al menos 1 GB más dos dumps.
El script se niega a cargar `/etc/hotclick/respaldo-drive.env` si no es de root con permisos `600` (o `400`). El token de Telegram y la URL de healthchecks se le pasan a `curl` por la entrada estándar, no como argumentos, para que no se vean con `ps`.

Correr una capa suelta: `sudo /opt/hotclick/bin/respaldo-drive.sh bd|config|archivos|secretos|codigo`.
Después de cambiar el `.env` de la app: `sudo /opt/hotclick/bin/respaldo-drive.sh secretos`.

## 5. Cómo restaurar cada capa

Todo se hace en una PC con las llaves privadas (del gestor de contraseñas). Para no dejar la llave en disco, pegala en un archivo temporal, usala y borralo al terminar.

**Base de datos (prueba o real).** Bajá el juego de Drive (`.dump.age`, `.manifest.json.age`, `.sha256`) desde drive.google.com o con `rclone copy`. Prueba en un Postgres desechable:

```bash
bash scripts/backup/prueba-restauracion-local.sh \
  --archivo hotclick-bd-AAAAMMDDTHHMMSSZ.dump.age \
  --manifiesto hotclick-bd-AAAAMMDDTHHMMSSZ.manifest.json.age \
  --identidad <archivo-con-la-llave-de-respaldos>
```

Crea un clúster nuevo solo en `127.0.0.1`, restaura, compara conteos y versión de Flyway con el manifiesto, mide el tiempo y lo borra. Deja un informe sin datos personales en la carpeta temporal del usuario (o en `--informe-dir`; se niega a escribirlo dentro de un repo git). Necesita `initdb`, `pg_ctl`, `pg_restore` y `psql`: en el PATH o en la carpeta indicada por `PG_BIN`. El Postgres de la PC tiene que ser **de la misma versión mayor que producción (18) o más nuevo** y tener la extensión `vector`; si no, el script lo avisa. Para restaurar en un servidor nuevo, ver `docs/infra/recuperacion-desastres.md`.

**Archivos.** Con el `rclone.conf` del dueño (remoto `hccifrado` con la misma contraseña y sal):
```bash
rclone copy hccifrado:actual/<bucket> ./restaurados --max-transfer 200M   # prueba con una muestra
rclone copy hccifrado:actual/<bucket> hcs3-escritura:<bucket-nuevo>        # restauración completa
rclone copy hccifrado:versiones/AAAA-MM-DD/<bucket> ./versiones            # algo que se borró ese día
```
Prueba mensual: bajar una muestra, abrir 5 imágenes y un `.p12` (con su contraseña), y correr `rclone cryptcheck hcs3:<bucket> hccifrado:actual/<bucket>` en el servidor (compara sin bajar todo).

**Configuración.** `age -d -i <llave-respaldos> hotclick-config-...tar.gz.age | tar -xzf -`. La lista `config/variables-env-NOMBRES.txt` dice qué variables hay que volver a cargar.

**Secretos.** `age -d -i <llave-secretos> hotclick-secretos-...tar.gz.age | tar -xzf -`. Solo el dueño. Si hubo una filtración, **rotá las claves** en vez de restaurar las viejas.

**Código.** `age -d -i <llave-respaldos> hotclick-codigo-....bundle.age > hc.bundle && git clone hc.bundle hotclick`. Imagen: `age -d ... | gunzip | docker load`.

## 6. Capa 6: carpeta de trabajo de la PC (opcional)

En tu PC creá un remoto crypt propio (otra contraseña, en tu gestor): `rclone config` → `hcdrivepc` (drive, `drive.file`, se autoriza en el navegador) y `hcpc` (crypt sobre `hcdrivepc:hotclick-respaldos/pc-cifrado`). Después:

```powershell
powershell -ExecutionPolicy Bypass -File scripts\backup\respaldo-pc-carpeta.ps1 -Origen "<carpeta Hotclick>" -Simulacro   # ver qué subiría
powershell -ExecutionPolicy Bypass -File scripts\backup\respaldo-pc-carpeta.ps1 -Origen "<carpeta Hotclick>"
```

El script se niega a subir si el remoto no es de tipo crypt. Para programarlo: Programador de tareas de Windows, diario. Ojo: esa carpeta tiene informes internos y contexto del servidor; por eso va cifrada.

## 7. Riesgos que quedan y cómo se cubren

| Riesgo | Cómo se cubre |
|---|---|
| Alguien entra al servidor y usa el token de Drive para **borrar** los respaldos | **Hoy no está cubierto del todo.** La papelera de Drive (30 días) sirve para errores propios, pero no frena a un intruso: con el mismo token puede vaciarla o borrar para siempre. Control principal: **una vez al mes bajá el último mensual a un disco externo** que quede desconectado (copia fuera de línea). Mejora recomendada: un **segundo destino con bloqueo de objetos** (Backblaze B2 con «Object Lock» o R2 con regla de retención), donde ni el propio servidor pueda borrar antes de N días. |
| Se pierde la llave privada age | Dos copias: gestor de contraseñas + USB/papel en otro lugar. Probar la restauración cada mes confirma que la llave sirve. |
| Se roba la cuenta de Google | Verificación en dos pasos obligatoria. Aun así, los archivos están cifrados. |
| Google cambia el acceso o vence el token | healthchecks avisa la primera noche que falle. App OAuth publicada «En producción» (paso 3.2). |
| Datos personales fuera del servidor (Ley 8968) | Salen cifrados y Google no tiene la llave. Igual es una transferencia a un proveedor: **decisión del dueño** y conviene mencionarla en la política de privacidad (consultar con el abogado). |
| RPO de 24 h | Suficiente hoy. Bajarlo a minutos requiere archivar WAL (`wal-g`/`pgBackRest`) a un almacenamiento S3; queda para la etapa siguiente. |
| Un valor secreto escrito dentro de un archivo de configuración (por ejemplo `Environment=CLAVE=...` en un unit de systemd, o en el crontab) | **Deuda.** La capa de configuración excluye por nombre de archivo, no por contenido; ese valor quedaría cifrado con la llave de respaldos (la que se puede prestar). Regla: los secretos viven solo en el `.env`; los units y el cron usan `EnvironmentFile=` o leen el `.env`. Pendiente: un chequeo que avise si encuentra `PASSWORD=`, `SECRET=` o `TOKEN=` con valor en lo empaquetado. |
| La prueba de restauración con un dump real deja datos en la PC | El clúster es solo de `127.0.0.1`, pero con `--auth=trust` mientras dura la prueba. Con un dump real: no usar `--conservar` salvo para diagnosticar (y borrar la carpeta al terminar), no correrlo en una PC compartida ni dentro de un clon del repo. **Deuda:** clave de un solo uso (`scram-sha-256`) en el clúster de prueba. |
| Un origen de archivos mal configurado aparece vacío y la copia mueve todo a `versiones` | `--max-delete` (500 por corrida y bucket, `RESPALDO_ARCHIVOS_MAX_BORRADOS`): si se pasa, la corrida falla y avisa en vez de seguir. |

## 8. Alternativas a Drive (si algún día se cambia)

El mismo script sirve con otro destino: solo cambia el remoto en `rclone.conf` y `RESPALDO_REMOTO`.
- **Cloudflare R2**: 10 GB gratis, sin cobro de salida. Llave de API con permiso a un solo bucket.
- **Backblaze B2**: 10 GB gratis. Llave de aplicación limitada a un bucket, con «bloqueo de objetos» para que nadie pueda borrar antes de N días.
- **Oracle Object Storage** (Always Free, 20 GB): bucket aparte con política de retención.
Si se usa uno de estos **además** de Drive, se tienen dos destinos distintos (lo ideal).

## 9. Pruebas hechas (2026-12-24, en la PC, sin producción)

- Base local desechable con datos `PRUEBA QA` (500 usuarios, 22 negocios, 3 000 productos, 1 200 pedidos, Flyway 305). Drive simulado con una carpeta local; buckets simulados con carpetas.
- `nocturno` y `semanal`: OK. Rotación con 2 diarios: borra los viejos; promoción a semanal y mensual: OK. Archivo borrado en el bucket → quedó en `versiones/<fecha>`. Nombres cifrados en el destino.
- Configuración: excluyó `*.key`; el inventario trae solo nombres de variables. Los secretos no se abren con la llave de respaldos.
- Restauración: OK en 11–17 s, conteos y Flyway iguales al manifiesto. Llave equivocada, archivo alterado y manifiesto que no cuadra: falla, como debe.
- Falla forzada de `pg_dump`: no deja archivos a medias y manda el latido `/fail`.
- `bash -n` y `shellcheck` sin observaciones.
- Tras la revisión de seguridad (UNIR CON ARREGLOS): permisos del `.env` de respaldos, secretos por stdin en `curl`, `--max-delete`, retenciones mínimas de 1, informe de la prueba fuera del repo e ignorado por git, sin rutas de usuario por defecto.
