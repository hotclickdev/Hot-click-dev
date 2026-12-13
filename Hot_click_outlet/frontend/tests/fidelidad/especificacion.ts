/**
 * Valores que fija el prototipo «Mixto 4» (DISENO_MIXTO4/ESPECIFICACION.md, 2026-12-13) y medidas fijadas de la
 * portada vieja (bandera VITE_FF_NAVEGACION_V2 apagada).
 *
 * Un valor `null` quiere decir que la especificación escrita no da el número: la prueba revisa solo que sea parejo
 * (todas las tarjetas iguales, separación constante) y deja una anotación. Cuando la cuenta 1 mida el prototipo,
 * se cambia el `null` por el número en píxeles y la prueba pasa a exigirlo con `TOLERANCIA_PX`.
 */

/** Anchos de prueba: celular y PC. */
export const ANCHOS = { celular: 390, pc: 1440 } as const
export const ALTOS = { celular: 844, pc: 900 } as const
export type Ancho = keyof typeof ANCHOS

/** Diferencia aceptada entre una medida real y la del prototipo. */
export const TOLERANCIA_PX = 2

/** Selectores del contrato con las pantallas nuevas (los usan los PR de diseño Mixto 4; no se tocan pantallas aquí). */
export const SELECTORES_V2 = {
  pestanas: 'nav[aria-label="Secciones del inicio"]',
  titulo: 'h1#home-titulo',
  bloques: {
    colecciones: 'section[aria-labelledby="marcas-colecciones"]',
    asistente: 'section[aria-labelledby="marcas-asistente"]',
    mapa: 'section[aria-labelledby="marcas-mapa"]',
    provincias: 'section[aria-labelledby="marcas-provincias"]',
  },
  /** Tarjetas de la cuadrícula de Colecciones. */
  tarjetaColeccion: 'section[aria-labelledby="marcas-colecciones"] > ul > li',
} as const

/** Pestaña Marcas del prototipo. */
export const ESPEC_MARCAS = {
  encabezado: {
    /** PC: logo, buscador, Vende en HotClick y Tu pedido. Debajo, solo las 3 pestañas. */
    pc: {
      textosVisibles: [/Vend[eé] en HotClick/i, /Tu pedido/i],
      conBuscador: true,
    },
    /** Celular: logo, botón carrito oscuro, pestañas tipo interruptor y buscador de tienda. */
    celular: {
      textosVisibles: [] as RegExp[],
      conBuscador: true,
    },
    /** Nada de barra de categorías ni de planes en el encabezado. */
    textosProhibidos: [/Todas las categor[ií]as/i, /Emprendimientos/i, /\bPymes\b/i, /Negocio Plus/i, /Servicios HOT/i],
  },
  pestanas: ['Marcas', 'Productos', 'Explorar'],
  /** La pestaña activa va subrayada en rojo (Rojo 600 del manual, #D02A23). */
  colorSubrayadoActiva: 'rgb(208, 42, 35)',
  titulo: 'Tiendas',
  subtitulo: /tiendas? de toda Costa Rica/i,
  /** Orden fijo de bloques, de arriba hacia abajo. */
  ordenBloques: ['colecciones', 'asistente', 'mapa', 'provincias'] as const,
  colecciones: {
    columnas: { celular: 2, pc: 4 },
    nombres: ['Para regalar', 'Desayuno tico', 'Recién llegadas', 'Las más queridas', 'Casa linda', 'Para cuidarte', 'Oficina y estudio', /Estren[aá] ropa/],
    /** Collage de 3 fotos (una grande y dos pequeñas) y 3 mini productos con precio. */
    fotosCollage: 3,
    miniProductos: 3,
    tarjeta: {
      ancho: { celular: null as number | null, pc: null as number | null },
      alto: { celular: null as number | null, pc: null as number | null },
      separacion: { celular: null as number | null, pc: null as number | null },
    },
  },
} as const

/**
 * Portada vieja (bandera apagada), medida en master el 2026-12-13 con la API simulada de `datosFidelidad.ts`.
 * Si una de estas cambia, el diseño nuevo está tocando la portada vieja: eso no se permite.
 */
export const PORTADA_VIEJA = {
  celular: {
    destacados: { anchoTarjeta: 167, desplazaHorizontal: true },
    categorias: { columnas: 2, anchoTarjeta: 167 },
    nuevos: { columnas: 2, anchoTarjeta: 167 },
    ordenBloques: ['hero', 'categorias', 'nuevos'] as const,
  },
  pc: {
    destacados: { columnas: 4, anchoTarjeta: 167 },
    categorias: { columnas: 6, anchoTarjeta: 167 },
    nuevos: { columnas: 6, anchoTarjeta: 167 },
    ordenBloques: ['hero', 'categorias', 'nuevos'] as const,
  },
} as const

export const SELECTORES_VIEJA = {
  hero: 'section[aria-labelledby="home-titulo"]',
  destacados: 'ul[aria-labelledby="home-destacados"] > li',
  categorias: 'section[aria-labelledby="home-categorias"] ul > li',
  nuevos: 'section[aria-labelledby="home-nuevos"] ul > li',
  bloques: {
    hero: 'section[aria-labelledby="home-titulo"]',
    categorias: 'section[aria-labelledby="home-categorias"]',
    nuevos: 'section[aria-labelledby="home-nuevos"]',
  },
} as const
