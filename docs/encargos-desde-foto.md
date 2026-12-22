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

## Qué negocios se muestran

Los del directorio público: aprobados, visibles, con membresía confirmada y que no son de prueba. El orden sale de los productos cercanos a la foto (distancia hasta 0,50) y de las palabras que coinciden con la categoría o el nombre del negocio.

Los umbrales 80 % y 0,50 no se calibraron con fotos reales.
