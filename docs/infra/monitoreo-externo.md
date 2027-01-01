# Monitoreo externo (costo $0)

## Hallazgo: el monitor de GitHub Actions no corre cada 10 minutos

Los workflows «E9 — Health down pager» (`*/10`) y «D12 — Real health pager» (cada 15 min) **funcionan** (el secreto `HEALTH_URL` está puesto y las corridas salen bien), pero GitHub ejecuta los `schedule` cuando tiene capacidad: entre el 16 y el 25 de diciembre de 2026 E9 corrió **4 o 5 veces por día**, con huecos de 4 a 7 horas, en vez de 144. Con eso una caída se puede descubrir horas después.

Conclusión: los workflows quedan como **segunda línea**. La primera línea tiene que ser un servicio externo que sí revise cada pocos minutos.

## Primera línea: monitor externo gratis (lo crea el dueño)

Cualquiera de estos sirve; revisar sus condiciones del plan gratis antes de elegir (cambian):

| Servicio | Plan gratis (aprox.) | Avisos |
|---|---|---|
| UptimeRobot | 50 monitores, cada 5 min | correo; otros canales según plan |
| Better Stack (Uptime) | 10 monitores, cada 3 min, página de estado | correo, app, Slack |
| healthchecks.io | 20 chequeos (para cron, no para web) | correo, Telegram |

Configuración recomendada:
1. Monitor HTTP a `https://<dominio>/api/health`, cada 5 min, alerta tras 2 fallos seguidos, palabra esperada en la respuesta si la página de health la tiene.
2. Monitor HTTP a `https://<dominio>/api/health/db`, mismo intervalo: responde 503 si la base no contesta (`/api/health` solo dice que la app vive).
3. Monitor HTTP a la portada `https://<dominio>/` (detecta Nginx o el front caídos aunque el health responda).
4. Alerta por correo y, si el plan lo permite, Telegram o app del teléfono.
5. Página de estado pública (opcional) para avisar a los negocios.

## Respaldos: healthchecks.io

El script de respaldo manda un «latido» al empezar, al terminar bien y al fallar. Si no llega el latido de éxito a tiempo, healthchecks avisa. Pasos en `docs/infra/respaldo-drive.md`, sección 3.6.

## Certificado y dominio

Workflow `.github/workflows/cert-dominio.yml` (diario; un día de atraso no importa porque avisa con semanas de margen). Script: `scripts/eng-gates/cert-dominio.mjs`.
- Certificado TLS: avisa si faltan menos de 21 días, si la cadena no es válida o si no se puede conectar.
- Registro del dominio: lo consulta por RDAP (servidor oficial del TLD según IANA). Avisa si faltan menos de 45 días.
- Aviso: Issue «[monitor] vencimiento de certificado o dominio» (se actualiza, no se duplica) y Telegram si es urgente.

Qué hacer si avisa:
- Certificado: en el servidor, `sudo certbot renew && sudo systemctl reload nginx`, y revisar el temporizador de certbot.
- Dominio: renovar en el registrador; activar renovación automática y revisar que la tarjeta no esté vencida.

## Nombres de secretos y variables (en GitHub → Settings → Secrets and variables → Actions)

Ningún valor va en el repo.

| Nombre | Tipo | Lo usa | Para qué |
|---|---|---|---|
| `HEALTH_URL` | secreto | E9, D12 | URL de health (ya configurado) |
| `HEALTH_SECONDARY_URL` | secreto | D12 | segunda URL (opcional) |
| `TELEGRAM_BOT_TOKEN` | secreto | E9, D12, cert-dominio | bot de avisos (ya configurado) |
| `TELEGRAM_CHAT_ID` | secreto | E9, D12, cert-dominio | chat de avisos (ya configurado) |
| `MONITOR_DOMINIO` | **variable** | cert-dominio | el dominio público, sin `https://`. Sin esta variable el workflow no hace nada |
| `DOMINIO_VENCE_MANUAL` | variable (opcional) | cert-dominio | fecha `AAAA-MM-DD` de vencimiento del dominio si RDAP no responde |

Los secretos del respaldo (token de Drive, URL de healthchecks) viven **solo en el servidor**, no en GitHub.
