# Encargos desde la búsqueda por foto

Pantalla: `/buscar/foto`. Bandeja: `/plataforma/operacion/encargos`.

## Cómo funcionaba antes

1. `POST /api/public/shopping-assistant/search-by-image` recibe la foto (JPG, PNG, WebP o GIF, hasta 5 MB). La foto se procesa en memoria y no se guarda. Límite: 5 por minuto por IP y la cuota diaria del asistente.
2. Google Vision devuelve etiquetas. Con ese texto se busca en el catálogo por embeddings (Voyage, distancia coseno máxima 0,35) y por palabras.
3. Sin coincidencias se ofrecía «Sí, mandar solicitud»: subía la foto a un bucket privado y creaba una fila en `hot_click_solicitud_servicio_tb`.

Faltaba:

- La similitud era un número fijo por posición (94, 87, 80, 74, 68). Los tres primeros resultados siempre decían «Muy parecido».
- La solicitud adjuntaba la foto sin preguntar y no pedía consentimiento.
- La descripción no se podía editar.
- Nadie recibía aviso. En el panel solo se veía el texto y el estado, sin foto, contacto ni acciones.
- No se sugerían negocios.

## Cómo funciona ahora

Claude con visión (`claude-haiku-5-5`) describe la foto; Google Vision ya no es necesario. La foto sale reducida a 768 px y sin metadatos, solo hacia Anthropic. `hotclick.foto.busqueda.proveedor` elige `claude` (por defecto) o `google`. El respaldo en Google exige su clave y además `hotclick.foto.busqueda.respaldo-google.enabled=true`.

La similitud medida se usa siempre, también con los interruptores apagados. `confianza` vale `ALTA` (80 % o más), `BAJA` o `NINGUNA`. Con `BAJA`, la pantalla dice que los productos son parecidos, no exactos.

Con `hotclick.foto.encargos.enabled=true`:

- El comprador ve dos salidas: dejar un encargo y negocios que podrían ofrecerlo (hasta 6).
- El encargo exige aceptar el uso de datos. La foto se sube solo si la persona marca la casilla.
- El administrador gestiona los encargos en la bandeja: estado, nota interna y respuesta. La respuesta se ve en «Mis solicitudes» y sale por correo si hay uno.

| En la bandeja | En la base |
|---|---|
| Nuevo | `PENDIENTE` |
| En gestión | `EN_BUSQUEDA` |
| Resuelto | `ENCONTRADO`, `NO_ENCONTRADO`, `CANCELADO` |

Las solicitudes por foto anteriores también aparecen en la bandeja: la migración V303 las marca con `origen = 'FOTO'`.

Con `hotclick.foto.encargos.avisar-negocios.enabled=true`, además, el comprador puede autorizar hasta 3 negocios. El aviso sale cuando el administrador lo libera, nunca solo. Lleva la descripción, la cantidad y el presupuesto, sin contacto ni foto. El tope diario suma todos los encargos (20 por defecto).

## Consentimiento, conservación y avisos

- La solicitud simple («Sí, mandar solicitud», con los encargos apagados) también pide aceptar el uso de datos. Sin eso el servidor responde 400. Entra a la bandeja con `origen = 'FOTO'` y la fecha del consentimiento.
- `DELETE /api/servicios/{id}` borra primero la foto y después la fila. Si el almacenamiento falla, responde 503 y la fila queda para reintentar. Las fotos rechazadas por el filtro de imágenes no se borran: son evidencia de moderación.
- Un análisis de foto que falla no gasta la cuota diaria de la persona. Los topes por red sí cuentan, para frenar abusos.

| Interruptor | Qué hace al encenderlo | Por defecto |
|---|---|---|
| `hotclick.foto.encargos.retencion.enabled` | Borra foto y fila a los 90 días de resuelto o a los 180 de creado sin atender (`DataRetentionScheduler`, 2:30 a. m.) | apagado |
| `hotclick.foto.encargos.avisar-admin.enabled` | Telegram y correo al administrador por cada encargo, solo con el número. Necesita también `hotclick.foto.encargos.enabled` | apagado |

La política de privacidad dice que hoy no hay borrado automático y qué plazos van a regir cuando se active. Al encender la retención hay que quitar esa salvedad de `comprador.legal.privacidad.plazoFoto` en los tres idiomas. Cada corrida borra hasta 200 encargos; los que tienen una foto que no se puede borrar no frenan a los demás. Un encargo «En gestión» no tiene plazo y no se borra solo. Las filas cerradas antes de V304 empiezan a contar los 90 días desde la migración.

## Qué negocios se muestran

Los del directorio público: aprobados, visibles, con membresía confirmada y que no son de prueba. El orden sale de los productos cercanos a la foto (distancia hasta 0,50) y de las palabras que coinciden con la categoría o el nombre del negocio.

Los umbrales 80 % y 0,50 no se calibraron con fotos reales.
