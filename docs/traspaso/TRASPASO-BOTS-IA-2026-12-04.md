# Traspaso: bots de IA de HotClick (estado al 04-dic-2026)

Reemplaza al traspaso del 28-nov (`TRASPASO-BOTS-IA-2026-11-28.md`), que sigue valiendo para la descripción general
del módulo (secciones 1, 3, 4 y 9). Este documento es para otro agente o modelo que retome el trabajo sin contexto.
El repo es público: acá no van IPs, llaves, tokens, teléfonos ni datos de clientes.

## 1. Estado en una línea

La rama `feat/agente-ia-al-dia` (cortada de `feat/agente-ia-integracion`, último commit de esa rama `723ebd5ee`) ya
tiene `origin/master` unido y las protecciones de #720/#722 aplicadas a los bots. Se revisa en un PR en BORRADOR
contra master titulado «NO MERGEAR · bots IA al día con master + protecciones de #720/#722». **No se mergea**: falta
lo del dueño (sección 6).

| Qué | Dónde |
| --- | --- |
| Rama | `feat/agente-ia-al-dia` |
| Commits de esta sesión | `6f26fa013` merge de master · `8b6fa5b8f` `build(static)` · `609c21c2a` seguridad de los bots · y el commit de este traspaso |
| Rama de origen | `feat/agente-ia-integracion` en `723ebd5ee` (el traspaso del 28-nov decía `0fc7b9628`: estaba viejo) |
| PR de CI anterior | #645 (de la integración, sin master nuevo) |
| Informe base | `ESTADO_BOTS_2026-12-04.md` (privado, fuera del repo; pedírselo al dueño) |

## 2. Unión con master (paso 1 del informe)

`git merge --no-ff origin/master`. 13 archivos de código o docs en conflicto, más `static/index.html`, `static/sw.js`
y 182 compilados. Criterio: **master manda en seguridad**.

| Archivo | Cómo quedó |
| --- | --- |
| `WhatsAppGeminiTextClient.java` (+ su test) | Borrados. Claude (`WhatsAppClaudeTextClient`) lo reemplaza. El interruptor de #721 pasa a `hotclick.whatsapp.ia.habilitado=false` (`HOTCLICK_WHATSAPP_IA`). |
| `application.properties` | Sin el bloque de Twilio (#693). Bloque de Meta y `whatsapp.ia.modelo` de los bots. |
| `sellerAdminRoutes.tsx` | Borrado (#688). Las rutas `bandeja` y `bot` ya estaban en `prototipo/compartido/SellerRoutes.tsx`. |
| `adminSidebarLinks.ts` | Versión de master + los enlaces de Bandeja y Bot de ventas. |
| `ClaudePrecios.java` | Tarifa larga de Haiku 5.5 (master) + Sonnet 5.5 de los bots. |
| `SecurityHeadersWriter.java` | CSP de master (sin `amazonaws`, `loremflickr`, `cdnjs`) + solo `metaConnect` en el panel. |
| `PedidoService.java` | Sin n8n; queda `PedidoBotEventos`. |
| `CheckoutLayout.tsx` | `useEsDesktop` desde `@/hooks`. |
| `MenuPage.tsx` | Contador de la bandeja con el color de botón de master. |
| `es/en/pt.json` | `enlaceCompra` y `bot`/`bandeja` de los bots + `categoriasPlataforma` de master; sin `socialProof*` (master lo quitó). |
| `amenazas-activas.md` | Filas de ambos lados. |
| `static/` | Se tomó HEAD y se regeneró con `pnpm build` en un commit aparte. |

## 3. Seguridad (paso 2 del informe, punto 3)

| Pieza | Cambio | Prueba |
| --- | --- | --- |
| Motor (`MotorAgente`) | Todo resultado de herramienta entra como `DatosNoConfiables.bloque(...)`. La respuesta de `NEGOCIO_VENTAS`, `HOTCLICK` y `ASESOR_WEB` pasa por `FiltroSalidaIa` con `Contexto(null, enlaceDeCompra, mensajeDelCliente)`: sin teléfonos, SINPE, cuentas, correos ni enlaces fuera de hotclick.lat; si se habla de pagar, nota con el enlace de compra. `NEGOCIO_INTERNO` (personal) no se filtra. | `MotorAgenteInyeccionTest` |
| Prompts (`PromptsAgente`) | `DatosNoConfiables.REGLA_PROMPT` en todos los perfiles con herramientas; nombre del negocio en una línea limpia (máx. 80). | `MotorAgenteInyeccionTest` |
| Bot de HotClick | Mismo motor: nombres de otras tiendas delimitados y salida filtrada. | `botHotClickFiltraLaRespuestaObediente` |
| Asesor web | `agente.asesor-web.habilitado=false` (`AGENTE_ASESOR_WEB_HABILITADO`). Si se enciende: filtro de salida propio y `chatInfo(empresaId, marketplace)` como #724. | `AsesorWebServiceTest` |
| CRM (`WhatsAppClaudeTextClient`) | `hotclick.whatsapp.ia.habilitado=false`; encendido, su salida pasa por `FiltroSalidaIa`. | `WhatsAppClaudeTextClientTest` |
| Pago rechazado (`AvisoPagoBotService`) | **Opción A (dueño, 3-dic):** solo reintentar con el mismo enlace de hotclick.lat. Sin SINPE, sin traspaso a persona, en el primer rechazo y en los siguientes. Fuera de las 24 h usa la plantilla `PAGO_RECHAZADO`. | `AvisoPagoBotServiceTest` |

Filas nuevas en `docs/security/amenazas-activas.md`: `agente-ia-terceros-salida`, `agente-asesor-web-interruptor`,
`whatsapp-crm-ia`, `agente-pago-rechazado-sinpe`.

## 4. Migraciones

- Las de los bots siguen en **V280 a V296** (sin V287 ni V292). No se renumeraron.
- Master llega hasta V269. No chocan.
- **FEC (#673):** no se usa mientras HotClick esté en el Régimen Simplificado, así que no se tocó. Hoy usa V244 y V245,
  que ya existen en master. `out-of-order` está apagado: **cuando se active el FEC, sus migraciones deben renumerarse
  por encima de V296** (o de la más alta que haya en master en ese momento).
- V282 (antes V246) sigue esperando el OK del dueño: hace `DROP NOT NULL` aunque su comentario dice «aditiva».

## 5. Cómo se verificó

- Maven local (offline): `ClaudePrecios*`, `Csp*`, `FiltroSalidaIaTest`, `WhatsApp*`, `MotorAgente*`, `Asesor*`,
  `AvisoPago*`, `FlujoVenta*`, `RedTeam*`, `PublicChat*` y el paquete `com.hotclick.agente` completo.
- Frontend: `pnpm typecheck`, vitest de `prototipo`, `layouts`, `pages/checkout` e `i18n`, `pnpm build`.
- CI del PR en borrador contra master (ver el PR).

## 6. Lo que falta del dueño

- **Meta:** Business verificado, app en modo Tech Provider, App Review de WhatsApp/Instagram/Messenger, variables
  `META_*` (incluidas `META_EMBEDDED_SIGNUP_CONFIG_ID` y `META_LOGIN_CONFIG_ID`), número de WhatsApp Cloud API con
  nombre visible aprobado.
- **Plantillas:** aprobar en Meta las 5 UTILITY de `docs/agente-ia/plantillas-meta.md`.
- **AG-15:** texto legal del aviso del primer mensaje. No está implementado; se implementa cuando el abogado lo apruebe.
- **Voz (AG-13):** aviso legal y proveedor (Groq gratis o Whisper propio). Sin aviso aprobado, `AGENTE_VOZ_API_KEY`
  no se configura.
- **Decisiones abiertas:** V282 y H-11 (si el rol LECTOR ve el contacto del lead); cupos y paquetes extra; productos
  sin tienda (Ley 7472); CSP del SDK de Facebook; comprobante al comprador; reactivar después de un STOP; topes y
  cobro de campañas; textos EN/PT.
- **Decidido el 3-dic:** pago rechazado = opción A (implementado). Asesor web entra apagado (implementado).
- **Servidor:** `AGENTE_INTERNO_PEPPER` en el `.env`.
- **OK final** para el PR único a master.

## 7. Siguiente paso sugerido

1. Con el OK legal: implementar AG-15 y el consentimiento de voz. No antes.
2. Si el FEC se activa antes que los bots: renumerar el FEC por encima de V296 (sección 4).
3. Cuando el dueño lo pida: sacar el PR de borrador, revisión de QA y Seguridad (toca pagos y datos de compradores),
   y merge solo con su OK.

## 8. Documentos relacionados

- Traspaso anterior: `docs/traspaso/TRASPASO-BOTS-IA-2026-11-28.md` (enlaces a Claude Docs en su sección 8).
- Informe del 04-dic: `ESTADO_BOTS_2026-12-04.md` (privado).
- `docs/agente-ia/`, `docs/security/amenazas-activas.md`.
