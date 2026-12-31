/**
 * Interruptores de funciones (VITE_FF_*). Se leen en cada llamada para poder probarlos.
 * Desde 2026-12-18 el diseño nuevo queda ENCENDIDO por defecto (pedido del dueño: «implementalo»): solo el valor
 * exacto 'false' lo apaga; cualquier otro (vacío, ausente, 'true', '1') lo deja encendido.
 * - `VITE_FF_CONTENIDO`: contenido del vendedor y cola del admin. Sigue APAGADO por defecto (solo el valor exacto
 *   'true' lo enciende) porque requiere `hotclick.contenido.enabled` en el servidor; sin él el vendedor recibe 404.
 * - `VITE_FF_NAVEGACION_V2`: pestañas Marcas / Productos / Explorar («Mixto 4»).
 * - `VITE_FF_FICHA_V2`: ficha de producto nueva y perfil de tienda con estilo propio (#732), separada de la navegación.
 * Como `static/` va compilado en el repositorio, para cambiarlos hay que compilar y volver a subir `static/`
 * (con `VITE_FF_X=false` para volver atrás).
 */
/** Encendido salvo que el valor sea exactamente 'false'. */
export const encendidoSalvoFalse = (valor: string | undefined): boolean => valor !== 'false'

/** Contenido del vendedor (fotos, video y textos con revisión). Requiere el interruptor del servidor. */
export function contenidoActivo(): boolean {
  return import.meta.env.VITE_FF_CONTENIDO === 'true'
}

/** Navegación nueva del comprador («Mixto 4»): pestañas Marcas, Productos y Explorar en el inicio y `/contenido/:id`. */
export const navegacionV2Activa = (): boolean => encendidoSalvoFalse(import.meta.env.VITE_FF_NAVEGACION_V2)

/**
 * Ocasiones (`VITE_FF_OCASIONES`): página pública `/ocasion/:slug` y edición en `/plataforma/ocasiones` (solo ADMIN).
 * APAGADO por defecto: solo el valor exacto 'true' lo enciende. Requiere `hotclick.ocasiones.enabled` en el servidor
 * (V306, #945); sin él los endpoints responden 404. Apagado, no existen las rutas ni la entrada del menú.
 */
export const ocasionesActivas = (): boolean => import.meta.env.VITE_FF_OCASIONES === 'true'

/**
 * Ficha de producto nueva (asesor en línea, «Lo importante», pestañas) y perfil de tienda con estilo propio (#732).
 * Separada de la navegación (D-02) para poder encender una sin la otra.
 */
export const fichaV2Activa = (): boolean => encendidoSalvoFalse(import.meta.env.VITE_FF_FICHA_V2)

/**
 * Copiloto de IA para negocios PyME / Negocio Plus (`VITE_FF_COPILOTO_NEGOCIO`). APAGADO por defecto: solo el valor
 * exacto 'true' lo enciende. Apagado, «Consultas con Hot» muestra «muy pronto» y nunca datos inventados.
 */
export const copilotoNegocioActivo = (): boolean => import.meta.env.VITE_FF_COPILOTO_NEGOCIO === 'true'

/**
 * «Asesor» del negocio (`VITE_FF_ASESOR`): entrada en el menú lateral, botón flotante en móvil y cajón de conversación.
 * APAGADO por defecto: solo el valor exacto 'true' lo enciende. Apagado, no se dibuja nada ni se hace ninguna llamada.
 * Encendido, reemplaza a la fila «Consultas con Hot» de Opciones.
 */
export const asesorActivo = (): boolean => import.meta.env.VITE_FF_ASESOR === 'true'

/**
 * Compra rápida del comprador (`VITE_FF_COMPRA_RAPIDA`): «Comprar ahora» en la ficha, checkout en una sola pantalla en
 * móvil y «Volver a comprar» en el detalle del pedido. APAGADO por defecto: solo el valor exacto 'true' lo enciende.
 * Apagado, la ficha, el checkout y el pedido se comportan como antes.
 */
export const compraRapidaActiva = (): boolean => import.meta.env.VITE_FF_COMPRA_RAPIDA === 'true'

/**
 * «Encontrar» (rediseño del comprador, `VITE_FF_ENCONTRAR_V3`). APAGADO por defecto: solo el valor exacto 'true' lo
 * enciende. Encendido: buscador, cámara y asistente fijos arriba, atajos, pestaña «Tiendas», página de marca
 * (`/marca/:id`) y listado único de productos con filtros en la URL. Apagado, nada cambia.
 */
export const encontrarV3Activa = (): boolean => import.meta.env.VITE_FF_ENCONTRAR_V3 === 'true'

/**
 * Etiquetas de producto con código de barras en el panel del negocio (`VITE_FF_ETIQUETAS`). APAGADO por defecto: solo
 * el valor exacto 'true' lo enciende. Apagado, no existe la ruta `etiquetas` ni la fila en Opciones.
 */
export const etiquetasActivo = (): boolean => import.meta.env.VITE_FF_ETIQUETAS === 'true'

/**
 * Paquetes de inventario (digitalización) en la consola de plataforma, `/plataforma/paquetes`
 * (`VITE_FF_PAQUETES_INVENTARIO`). APAGADO por defecto: solo el valor exacto 'true' lo enciende. Apagado, la ruta
 * y la entrada del menú no existen. Los endpoints `/api/inventario/*` ya son solo ADMIN en el servidor.
 */
export const paquetesInventarioActivo = (): boolean => import.meta.env.VITE_FF_PAQUETES_INVENTARIO === 'true'

/**
 * «Importar productos» desde CSV/Excel en el panel del vendedor (`VITE_FF_IMPORTAR_PRODUCTOS`). APAGADO por defecto:
 * solo el valor exacto 'true' lo enciende. Apagado, no hay ruta ni botón. Usa `POST /api/productos/bulk`.
 */
export const importarProductosActivo = (): boolean => import.meta.env.VITE_FF_IMPORTAR_PRODUCTOS === 'true'

/**
 * Temas de la tienda pública y pantalla «Apariencia de tu tienda» (`VITE_FF_TEMAS_TIENDA`). APAGADO por defecto: solo
 * el valor exacto 'true' lo enciende. Apagado, no hay ruta, fila en Opciones ni petición de apariencia, y
 * `/tienda/:slug` se ve igual que siempre.
 */
export const temasTiendaActivo = (): boolean => import.meta.env.VITE_FF_TEMAS_TIENDA === 'true'

/**
 * «Entregas» del negocio (`VITE_FF_ENTREGAS_PASOS`): pedidos por etapa (Por preparar, Listo, En camino, Entregado) con un
 * solo botón por pedido («Ya lo preparé», «Salí a entregarlo»…), «Deshacer» en vez de pantalla de confirmar y
 * «Pedir que HotClick lo lleve» desde el pedido. APAGADO por defecto: solo el valor exacto 'true' lo enciende. Apagado,
 * el listado y el detalle del pedido funcionan como antes. Al encenderlo el comprador recibe el correo «Tu pedido está
 * listo para retirar» cuando el negocio toca «Ya lo preparé» en un retiro (correo que ya existe).
 */
export const entregasPasosActivo = (): boolean => import.meta.env.VITE_FF_ENTREGAS_PASOS === 'true'
