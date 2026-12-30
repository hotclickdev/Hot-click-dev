# Qué necesita un producto para mostrarse en HotClick

Documento de referencia (escrito el 2026-12-23, revisado el 2026-12-25 contra `master` en `e56135993a`) para el equipo y para la guía del negocio. Las condiciones se verificaron leyendo el código en `master` (consultas públicas de `ProductoRepository`, `CatalogoPublicoGate` y las reglas de alta de producto). No se probó contra ningún ambiente en vivo.

Ruta de código: backend en `src/main/java/com/hotclick/`, frontend en `frontend/src/`.

## 1. Resumen

Un producto se muestra en el catálogo público cuando se cumplen **todas** estas condiciones:

1. El negocio está aprobado (`estado_empresa = ACTIVO`), con visibilidad pública, no es de prueba y su plan no está en `REQUIERE_MEMBRESIA`.
2. El producto está activo (`fk_id_estado = 1`).
3. El producto está en «Publicado» (`visible_catalogo = TRUE`).
4. El producto no está marcado como vendido (`vendido = FALSE`).

El **stock mayor que 0 no es condición del catálogo**: un producto agotado se sigue viendo con la etiqueta «Agotado». Sí lo exigen otras superficies (destacados, listado por marca, tienda propia, asistente IA, bot de Telegram, feed de compras y la lista de negocios destacados). Ver sección 3.

**La foto no es obligatoria.** Ni el servidor ni el formulario la exigen (el paso «Foto del producto» es opcional). Sin foto el producto se muestra igual, con un ícono de relleno, y tiene menos prioridad como destacado.

## 2. Condiciones, una por una

### 2.1 Del negocio (si fallan, todos sus productos dejan de verse)

| Condición | Qué ve el negocio si falta |
|---|---|
| Negocio aprobado y con visibilidad pública | Al guardar: «se publicará en el catálogo cuando tu negocio sea aprobado». El producto queda pausado hasta la aprobación. |
| Negocio que no es de prueba | Nada. Un negocio de prueba nunca se muestra. |
| Plan con membresía confirmada (distinto de `REQUIERE_MEMBRESIA`) | Hoy, nada: el producto se guarda como publicado pero no se ve hasta activar el plan. Es un hueco conocido (ver sección 6). |
| Ubicación de despacho (solo si la exigencia está activada por configuración) | «Cargá la ubicación de despacho antes de publicar». El producto queda pausado. |
| Sin sanción vigente | «Esta tienda tiene una sanción vigente y no puede publicar». |
| Al menos una bodega | «Creá una bodega antes de publicar». El formulario avisa antes de guardar. |
| Tienda no pausada por el administrador | Nada en el producto. La tienda propia responde 410, el cobro responde 409 y sus productos salen de destacados y del listado por marca, pero siguen en el catálogo general, las categorías, el carrusel, las ofertas y la ficha. Es incoherente (G6, sección 6). |

### 2.2 Del producto

| Condición | Detalle | Qué ve el negocio si falta |
|---|---|---|
| Nombre | De 2 a 200 caracteres | «Escribí el nombre del producto.» |
| Categoría | Debe elegirse una | «Seleccioná una categoría.» |
| Precio de venta | Mayor que 0. En productos por encargo se elige forma de cobro: precio fijo, rango o «a cotizar». | «Indicá el precio de venta.» |
| Precio de compra (costo) | El API lo pide, pero el formulario no lo valida y manda 0 si está vacío | Nada. No bloquea, pero sin costo no hay margen calculado. |
| Estado activo | Un producto «eliminado» pasa a inactivo | Desaparece de la lista del panel. |
| Publicado | Interruptor «Publicado / Pausado» | Se ve claro en el formulario. |
| No vendido | Se pone al marcar «vendido», que además deja el stock en 0 y no cambia «Publicado» | El panel lo sabe. |
| Stock | Para publicar, el formulario pide mínimo 1 | «Indicá el stock (mínimo 1 para que se vea en el catálogo)». |
| Texto permitido | Nombre, descripción y etiquetas pasan por moderación | Hoy el mensaje es genérico, sin decir qué campo falló. |
| Foto (si se sube) | Debe subirse a HotClick (no enlaces de otros sitios), JPG, PNG o WebP, hasta 10 MB. Se achica y se limpia sola. | «La imagen debe subirse a HotClick». |

### 2.3 ¿La foto es obligatoria?

No. Se verificó en tres lugares: el DTO de producto no la exige, el alta de producto no la valida y el formulario del negocio la marca como paso opcional. Lo que pasa sin foto:

- El producto se muestra, con un ícono gris.
- Pierde prioridad en «negocios destacados» y en la foto de portada de la tienda.
- El asistente por foto del comprador tiene menos información para encontrarlo.

**Recomendación:** mantenerla opcional para publicar, pero tratarla como «muy recomendada» en los avisos (sección 5). Convertirla en obligatoria es una decisión del dueño (sección 7).

## 3. Stock y otros filtros: qué superficie pide qué

| Superficie | ¿Exige stock > 0? | ¿Exige «Publicado»? | ¿Excluye vendidos? |
|---|---|---|---|
| Catálogo, buscador, categorías, Explorar | No (sale «Agotado») | Sí | Sí |
| Listado por marca («Más de la marca», `/marca/:id`) | Sí | Sí | Sí |
| Destacados del inicio | Sí | Sí | Sí |
| Carrusel | No | Sí | Sí |
| Tienda propia del negocio | Sí | Sí | Sí |
| Lista de negocios, mapa y negocio destacado | El negocio cuenta si tiene al menos 1 producto con stock | Sí | Sí |
| Asistente IA y bot de Telegram | Sí (descontando reservas), salvo productos por encargo | Sí | Sí |
| Feed de compras | Sí | Sí | No |
| Ficha del producto | No | Sí | No filtra |
| Ofertas | No | Sí | No filtra (G11) |
| Otros colores o tallas en la ficha | No | Sí | No filtra (G11) |
| Recomendaciones de la ficha | Sí | Sí | Solo de forma indirecta: al marcar «vendido» el stock queda en 0 |

**Tienda en pausa.** De estas superficies, solo la excluyen los destacados, el listado por marca, la tienda propia y el bot de Telegram del comprador.

Otros detalles:

- El catálogo ordena del más nuevo al más viejo. El inicio solo toma los 24 más nuevos, por lo que un producto antiguo casi no aparece en el inicio si no es destacado.
- Los productos por encargo no usan reservas de stock y se muestran aunque el stock sea 0.
- Un producto agotado por más de 3 meses pasa a inactivo de forma automática (ver sección 6).

## 4. Mínimo para publicar y recomendado para vender

**Mínimo real hoy**

1. Negocio aprobado, con visibilidad pública y plan al día.
2. Nombre.
3. Categoría.
4. Precio de venta mayor que 0 (o forma de cobro, si es por encargo).
5. Stock de al menos 1 (no aplica a productos por encargo).
6. Estado «Publicado» y no vendido.
7. Al menos una bodega creada.

**Recomendado para vender mejor**

| Dato | Por qué |
|---|---|
| Foto principal clara (fondo limpio, producto centrado) | Sin foto sale con un ícono y pierde prioridad. |
| Descripción corta (1 a 2 frases, hasta 255 caracteres) | La usa el asistente IA para encontrarlo y el comprador para decidir. |
| Etiquetas y ocasiones | El asistente busca en nombre, etiquetas y categoría. Hoy el formulario solo guarda el nombre de la categoría como etiqueta. |
| Stock real y bodega correcta | Evita sobreventa. |
| Marca (si la tiene) | Alimenta «Más de la marca» y la página de marcas. |

## 5. Qué completa la IA al publicar

### 5.1 Flujo propuesto

El negocio sube **foto + precio** (y stock si quiere). El sistema propone; el negocio **revisa, corrige y publica**. La IA nunca publica sola.

| Campo | Lo propone la IA | Reglas |
|---|---|---|
| Nombre y título comercial | Sí, a partir de la foto | Siempre editable. Si la foto no alcanza, deja el campo vacío en vez de inventar. |
| Descripción corta (máx. 255) y larga | Sí | Pasa por la moderación de texto de siempre. |
| Categoría | Sí, eligiendo de la lista existente | Se muestra la sugerida con un «Cambiar». |
| Ocasiones | Sí, hasta 3 de la lista cerrada de 12 | El negocio las revisa antes de publicar. Falta resolver quién las edita (sección 5.5). |
| Etiquetas de búsqueda | Sí, en minúsculas | Mejora el asistente y la búsqueda por foto. |
| Texto alternativo de la imagen | Sí, una frase corta | Mejora accesibilidad y SEO. |
| Marca | Solo si se lee en la foto o el empaque | Si no, vacío. |

**Revisión obligatoria del negocio.** Es una condición del flujo, no una recomendación:

1. Pedir la sugerencia no crea ni modifica ningún producto: solo devuelve texto para el formulario.
2. Cada campo que llenó la IA se marca como «Sugerido por IA» hasta que la persona lo edite o lo acepte.
3. La sugerencia no pisa lo que la persona ya escribió, salvo que ella lo pida.
4. Mientras queden campos sugeridos sin aceptar, publicar pide confirmar que se revisaron.
5. Si la confianza es baja, se avisa y la categoría queda sin elegir.
6. Al guardar corren las mismas validaciones y la misma moderación de texto que en un alta a mano.
7. La carga masiva con IA entra en «Pausado» hasta que el negocio la revise.

### 5.2 Lo que la IA no decide nunca

- Precio de venta y de compra (puede mostrar una referencia, no escribirla).
- Stock y bodega.
- Entrega, envío, tiempos de preparación y devoluciones.
- Si el producto es por encargo y cómo se cobra.
- Pausar o publicar: el último paso lo da el negocio.
- Ofertas y descuentos (requieren aprobación del administrador).
- Datos fiscales y garantía.

### 5.3 Reglas de seguridad y costo

- Cuota diaria por negocio, además del tope por minuto y los créditos por plan que ya existen.
- Validación de la salida de la IA antes de mostrarla (ya existe un filtro).
- La foto se manda al proveedor de IA solo para analizarla, reducida y sin datos de ubicación. Legal tiene que confirmar los plazos de retención del proveedor antes de encender la función.
- Se registra el consumo de cada llamada.
- Pruebas con cliente simulado, sin llamar a la API real, y prueba de instrucciones maliciosas escondidas en la foto.

### 5.4 Estado actual

El servidor ya tiene piezas de generación de ficha desde foto, extracción de detalles, importación de catálogo y fondo blanco, pero **ninguna está conectada al formulario nuevo del negocio**. Conectarlas es el trabajo de F3. Hasta entonces, el texto de la guía que promete «subí solo la foto y el precio» no debe publicarse.

Al 2026-12-25 hay trabajo hecho que **no está en `master`**:

| Rama | Qué trae | Interruptor |
|---|---|---|
| `feat/producto-autocompletar` | `POST /api/productos/autocompletar`: de una foto propone nombre, descripciones, categoría, ocasiones, etiquetas y un nivel de confianza. No crea nada. Cupo de 15 por día por defecto. | `hotclick.producto.autocompletar.enabled`, apagado |
| `feat/producto-autocompletar-front` | Panel de sugerencias en el formulario del negocio | Bandera propia en el frontend |
| `feat/ocasiones-backend` | Tablas de ocasiones (V306), lectura pública y edición por el administrador | No tiene |

Esa versión no propone marca ni texto alternativo de la imagen.

### 5.5 Qué hay que resolver antes de encenderlo

- **Quién edita las ocasiones.** En `feat/ocasiones-backend` solo las cambia el administrador. Eso no cumple la revisión obligatoria: el negocio publicaría una etiqueta que no puede corregir. Propuesta: el negocio acepta o quita las sugeridas antes de publicar, y el administrador conserva la corrección posterior.
- **Largo de la descripción corta.** La IA propone hasta 300 caracteres y el alta recorta a 255 sin avisar (G4), así que una sugerencia aceptada puede quedar cortada. Los dos lados tienen que usar el mismo tope.
- **Categoría vacía.** Si la IA no encuentra una categoría, el formulario la tiene que pedir; no se elige una por defecto.

## 6. Incoherencias conocidas

| # | Gravedad | Hallazgo | Propuesta |
|---|---|---|---|
| G1 | Alta | Un negocio con plan pendiente de pago ve «Producto publicado», pero nada se muestra al público y no recibe aviso. | Revisar la membresía al publicar y avisar: «Tu producto está guardado; se verá cuando se active tu plan». |
| G2 | Alta | Un producto agotado por más de 3 meses pasa a inactivo en silencio y desaparece también de la lista del negocio. | Aviso previo y pestaña «Archivados» con «Reactivar». |
| G3 | Resuelto | «Más de la marca» podía mostrar productos pausados o vendidos. | Corregido en #957: solo publicados, no vendidos, con stock y de tiendas sin pausa. |
| G4 | Media | La descripción corta se recorta a 255 caracteres sin avisar (el API acepta 500 y la columna 300). | Alinear límites y poner contador. |
| G5 | Media | Al aprobar un negocio se publican también los productos que el negocio dejó «Pausado». | Guardar el motivo de la pausa. |
| G6 | Media | Una tienda pausada por el administrador sigue viéndose en el catálogo general, las categorías, el carrusel, las ofertas y la ficha. Destacados y marca ya la excluyen. | Excluirla o marcar «Tienda en pausa temporal». |
| G7 | Media | El stock se trata distinto según la superficie. | Definir una sola regla (ver decisión 1). |
| G8 | Media | Fotos: el mensaje de formatos lista uno que luego se rechaza, la foto principal no tiene texto alternativo y no hay aviso de «foto en revisión». | Corregir mensaje, guardar texto alternativo y mostrar sello. |
| G9 | Media | El rechazo de moderación de texto no dice qué campo falló. | «Revisá el nombre o la descripción». |
| G10 | Media | La IA, la importación y el fondo blanco no están en el formulario nuevo. | Es el trabajo principal de F3. |
| G11 | Media | Ofertas, los otros colores o tallas y la ficha no excluyen vendidos: un producto vendido y publicado sigue apareciendo ahí. | Agregar el filtro en ofertas y variantes; en la ficha, mostrar «Vendido» sin botón de compra. |
| G12 | Baja | La condición de visibilidad está copiada en muchas consultas y ya se desalineó (G3, G6, G11). | Una sola definición compartida y una prueba que recorra todas las superficies con los mismos casos. |

## 7. Mensajes sugeridos al negocio: «Qué le falta a este producto para mostrarse»

Mostrar como lista de pendientes en la tarjeta del producto en el panel, con un botón de acción al lado. Mostrar solo los que apliquen.

### 7.1 Bloquean la publicación

| Código | es-CR | en | pt |
|---|---|---|---|
| `falta_nombre` | Escribí el nombre del producto. | Add a product name. | Escreva o nome do produto. |
| `falta_categoria` | Elegí una categoría para que tus clientes lo encuentren. | Choose a category so customers can find it. | Escolha uma categoria para que os clientes o encontrem. |
| `falta_precio` | Indicá el precio de venta. Tiene que ser mayor que cero. | Enter the sale price. It must be greater than zero. | Informe o preço de venda. Deve ser maior que zero. |
| `falta_stock` | Indicá cuántas unidades tenés (mínimo 1). | Enter how many units you have (at least 1). | Informe quantas unidades você tem (mínimo 1). |
| `falta_bodega` | Creá una bodega antes de publicar. | Create a warehouse before publishing. | Crie um depósito antes de publicar. |
| `pausado` | Está en «Pausado». Cambialo a «Publicado» para que se vea. | It is set to "Paused". Switch it to "Published" to show it. | Está em "Pausado". Mude para "Publicado" para que apareça. |
| `vendido` | Está marcado como vendido, por eso no se muestra. | It is marked as sold, so it is hidden. | Está marcado como vendido, por isso não aparece. |
| `falta_ubicacion` | Cargá la ubicación de despacho para poder publicar. | Add your dispatch location to publish. | Cadastre o local de envio para poder publicar. |
| `negocio_sin_aprobar` | Tu producto está guardado. Se publicará solo cuando aprobemos tu negocio. | Your product is saved. It will go live as soon as your business is approved. | Seu produto está salvo. Será publicado assim que seu negócio for aprovado. |
| `plan_pendiente` | Tu producto está guardado. Se verá cuando se active tu plan. | Your product is saved. It will show once your plan is active. | Seu produto está salvo. Aparecerá quando seu plano for ativado. |
| `sancion` | Tu tienda tiene una sanción vigente y no puede publicar por ahora. | Your store has an active sanction and cannot publish for now. | Sua loja tem uma sanção vigente e não pode publicar por enquanto. |
| `contenido_no_permitido` | Revisá el nombre o la descripción: hay texto que no podemos publicar. | Check the name or description: some text cannot be published. | Revise o nome ou a descrição: há um texto que não podemos publicar. |
| `foto_externa` | Subí la foto directamente a HotClick; no se aceptan enlaces de otros sitios. | Upload the photo directly to HotClick; links from other sites are not accepted. | Envie a foto diretamente ao HotClick; links de outros sites não são aceitos. |

### 7.2 No bloquean, pero ayudan a vender

| Código | es-CR | en | pt |
|---|---|---|---|
| `sin_foto` | Agregá una foto: los productos con foto se venden mucho más. | Add a photo: products with photos sell much more. | Adicione uma foto: produtos com foto vendem muito mais. |
| `sin_descripcion` | Sumá una descripción corta con medidas, material o para quién es. | Add a short description with size, material or who it is for. | Adicione uma descrição curta com medidas, material ou para quem é. |
| `sin_ocasion` | Elegí una ocasión (regalo, celebración, antojo…) para que te encuentren más fácil. | Pick an occasion (gift, celebration, treat…) so people find you more easily. | Escolha uma ocasião (presente, celebração, desejo…) para ser encontrado mais fácil. |
| `agotado` | Está agotado y se ve con la etiqueta «Agotado». Actualizá el stock cuando te llegue más. | It is sold out and shows the "Sold out" label. Update the stock when you get more. | Está esgotado e aparece com a etiqueta "Esgotado". Atualize o estoque quando chegar mais. |
| `agotado_largo` | Lleva mucho tiempo agotado. Si no lo reponés, lo archivaremos pronto. | It has been sold out for a long time. If you do not restock it, we will archive it soon. | Está esgotado há muito tempo. Se não repor, vamos arquivá-lo em breve. |
| `foto_en_revision` | Tu foto está en revisión. Se publicará en cuanto la aprobemos. | Your photo is under review. It will go live once approved. | Sua foto está em revisão. Será publicada assim que for aprovada. |

### 7.3 Aviso de ahorro de tiempo (solo cuando el flujo con IA esté activo)

| es-CR | en | pt |
|---|---|---|
| Subí solo la foto y el precio: te proponemos el nombre, la descripción, la categoría y las ocasiones. Vos revisás y publicás. | Upload just the photo and the price: we suggest the name, description, category and occasions. You review and publish. | Envie só a foto e o preço: sugerimos nome, descrição, categoria e ocasiões. Você revisa e publica. |

Nota: los códigos `plan_pendiente`, `foto_en_revision` y `agotado_largo` dependen de arreglar G1, G8 y G2; hasta entonces no deben mostrarse porque el sistema todavía no los detecta.

## 8. Decisiones pendientes del dueño

1. **Productos agotados:** ¿se muestran con «Avisarme cuando llegue» o se ocultan? Hoy el catálogo los muestra pero otras superficies los ocultan (G7). Recomendación: mostrarlos con el aviso y permitir stock 0 al editar.
2. **Filtro de imágenes:** ¿debe pasar de modo «solo registrar» a modo «activo» en producción? En modo activo, las fotos dudosas quedan «en revisión» hasta que el administrador las apruebe, y el negocio necesita ver ese estado (G8).
3. **Ubicación de despacho obligatoria:** ¿se activa la exigencia en producción? Cambia lo que dice la guía y exige unificar la regla en alta, edición y carga masiva.
4. **Agotados por más de 3 meses:** ¿se archivan con aviso previo o se dejan visibles como agotados? Hoy se archivan en silencio (G2).

Preguntas adicionales que surgen de este análisis (no estaban en la lista original):

- ¿La foto se vuelve obligatoria para publicar, o se mantiene opcional con aviso? (sección 2.3).
- ¿El negocio puede aceptar y quitar las ocasiones de sus productos, o solo el administrador? (sección 5.5). La lista de 12 ocasiones ya está en la rama pendiente.
- ¿Una tienda en pausa desaparece de todo el catálogo o se muestra como «en pausa»? (G6).
