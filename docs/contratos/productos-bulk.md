# Contrato: POST /api/productos/bulk

Importación masiva de productos del negocio de la sesión. Compatible hacia atrás: `data.ok` y `data.errors` siguen igual.

Entrada: arreglo JSON de 1 a 200 `ProductoRequestDTO` (mismos campos que el alta individual). Más de 200 o vacío: 400.

Respuesta 200 (`ResponseDTO.data`):

| campo | tipo | significado |
| --- | --- | --- |
| `ok` | int | filas creadas |
| `errors` | int | filas con error (validación, moderación, categoría o bodega inexistente, etc.) |
| `omitidos` | int | filas omitidas por duplicado (nuevo) |
| `total` | int | filas recibidas (nuevo) |
| `filas` | arreglo | una entrada por fila, en orden: `{fila (base 1), estado, productoId?, mensaje?}` (nuevo) |

`estado`: `CREADO` | `DUPLICADO` | `ERROR`. En `DUPLICADO` con `productoId` es el producto ya existente del negocio (no se modifica).

Reglas:
- Una fila mala no aborta el lote; cada fila se valida (`jakarta.validation`) y se crea en su propia transacción.
- Dedupe dentro del negocio: código de barras normalizado (sin espacios ni guiones, mínimo 4) y SKU exacto (sin espacios en los extremos). Existente en el catálogo (incluye archivados) o repetido en el mismo archivo = `DUPLICADO`. Reimportar el mismo archivo no crea nada.
- No hay upsert de campos: un duplicado nunca cambia precios, stock ni otros datos.
- El SKU de un producto nuevo lo asigna el sistema (`E<empresa>-NNNN`); un SKU enviado solo sirve para detectar duplicados.
- Una bodega que no es del negocio rechaza el lote completo (400, sin crear nada; misma respuesta que una bodega inexistente).
- El límite de productos del plan se verifica con las filas que se van a crear (los duplicados no cuentan).
- Un campo fuera de límite (p. ej. especificaciones de más de 5000 caracteres) ya no responde 400 al lote: responde 200 con esa fila en `ERROR` (mensaje de validación y número de fila) y la fila no se guarda; las demás se procesan. (Antes: 400 con `[i] campo`.)
