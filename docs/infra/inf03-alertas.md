# INF-03 — Alertas (Sentry + Telegram): cómo activarlas

Todo viene **apagado por defecto**. El código ya está en master; solo falta cargar variables de entorno
en el servidor (nunca en el repo ni en chats). Sin ellas, la app arranca igual y no envía nada.

## Variables a cargar

| Variable | Para qué | Default en repo | Efecto si queda vacía |
|---|---|---|---|
| `SENTRY_DSN` | Errores y `log.error` a Sentry (PII redactada por `SentryRedaccionPii`) | vacío | Sentry deshabilitado |
| `SENTRY_ENVIRONMENT` | Etiqueta del entorno (opcional) | `production` | — |
| `TELEGRAM_BOT_TOKEN` | Token del bot de alertas internas que **ya existe** | vacío | Telegram no envía; log `warn` sin datos |
| `TELEGRAM_CHAT_ID` | Chat/canal donde llegan las alertas | vacío | Telegram no envía; log `warn` sin datos |
| `SENTRY_WEBHOOK_SECRET` | Client Secret de la integración de Sentry que avisa a `/api/webhooks/sentry` (opcional) | vacío | los avisos de Sentry no llegan a Telegram |
| `ONVO_WEBHOOK_401_UMBRAL` | Alerta si hay más de N 401 del webhook ONVO en la ventana | `0` (apagado) | sin alerta de secret inválido |
| `ONVO_WEBHOOK_401_VENTANA_MIN` | Ventana en minutos del conteo anterior (opcional) | `10` | — |
| `ONVO_PENDIENTE_MINUTOS` | Minutos para avisar pedidos ONVO pendientes (opcional) | `30` | — |

Para no agotar el cupo gratuito, `SentryTopeEventos` descarta repetidos (por instancia, se reinicia con la app):
el mismo texto sale una vez por hora; un mismo punto del código hasta 10 veces por hora y 30 por día; y hay un
total de 150 al día que no frena el primer evento de un punto nuevo ni las plantillas que empiezan por `[ALERTA-`.
Lo descartado sigue en los logs del servidor. De cada texto se revisan y envían los primeros 8 KB.

Referencias: `application.properties` (bloques SENTRY y TELEGRAM — Alertas operacionales, y `onvo.alertas.*`),
`TelegramService.enviar` (falla en silencio), `monitoreo/OnvoWebhookSecretInvalidoAlerta`, `monitoreo/OnvoPedidosPendientesJob`.

## Activar
1. Cargar `SENTRY_DSN`, `TELEGRAM_BOT_TOKEN` y `TELEGRAM_CHAT_ID` en el entorno del servicio.
2. Cargar `ONVO_WEBHOOK_401_UMBRAL=5` y `ONVO_WEBHOOK_401_VENTANA_MIN=10` (ver abajo).
3. Reiniciar el servicio. Para apagar, vaciar la variable y reiniciar.

## Alertas dentro de Sentry
Se crean a mano en el proyecto de Sentry, filtradas por `environment:production`. Antes de darlas por hechas,
confirmar que el plan de la cuenta ofrezca cada opción.

| Alerta | Condición | Canal |
|---|---|---|
| Error nuevo | se crea un issue | correo, al momento |
| Regresión | un issue resuelto vuelve | correo |
| Pagos | issue nuevo o repetido con texto `[ALERTA-` | correo, al momento |
| Pico | un issue con más de 10 eventos en 1 h | correo |
| Cupo | avisos de consumo de la cuenta | correo |

Telegram (opcional): integración interna en Sentry con webhook a `/api/webhooks/sentry` del dominio del sitio,
evento "issue created"; su Client Secret va en `SENTRY_WEBHOOK_SECRET`.

Rutina diaria: revisar los issues sin resolver de las últimas 24 h; cada uno se arregla, se ignora con motivo
o se anota.

## Valor aprobado para la alerta de 401 del webhook ONVO
Cargar en staging y producción: `ONVO_WEBHOOK_401_UMBRAL=5` y `ONVO_WEBHOOK_401_VENTANA_MIN=10`.
El default en código sigue en `0` (apagado); este valor se aplica solo vía variable de entorno.

Razón: con el secret bien configurado hay 0 de estos 401. Más de 5 en 10 minutos indica un secret mal
cargado (por ejemplo tras un deploy) o alguien probando el endpoint. La alerta salta con 6 o más dentro de
la ventana deslizante y no se repite hasta que pase una ventana completa.

## Pendientes
- **BAJO** — `security.alert.email` en `application.properties` tiene por defecto un correo real del proyecto.
  No es un secreto y se acepta por ahora, pero es el único destino de alertas que no queda vacío por defecto
  (se sobreescribe con `SECURITY_ALERT_EMAIL`).
