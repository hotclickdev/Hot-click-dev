/**
 * Identidad de cada página /categoria/:slug (Fase 1): color de acento, frase y foto de portada.
 * Es el ÚNICO lugar con estos datos. En la Fase 2 pasan a editarse desde admin: `identidadDe` recibirá
 * lo que mande la API y este mapa quedará solo como respaldo.
 *
 * - `acento`: un tono por tema. Los dos cumplen AA (4,5:1) sobre los fondos de la página (categoriaIdentidad.test.ts).
 * - `frase`: clave i18n (es/en/pt).
 * - `foto`: `null` usa la foto representativa que ya manda la API.
 */
export type IdentidadCategoria = {
  acento: { claro: string; oscuro: string }
  frase: string
  foto: string | null
}

const familia = (nombre: string, claro: string, oscuro: string): IdentidadCategoria => ({
  acento: { claro, oscuro },
  frase: `categoriaPagina.frases.${nombre}`,
  foto: null,
})

/** Para cualquier categoría fuera del mapa (nuevas o creadas por un negocio): el azul de HotClick. */
export const IDENTIDAD_POR_DEFECTO = familia('general', '#1747A8', '#9DBCFF')

const MODA = familia('moda', '#8A2A6B', '#F0A6D6')
const CALZADO = familia('calzado', '#7A4A12', '#E8BE85')
const JOYERIA = familia('joyeria', '#6B4E00', '#E6C766')
const BELLEZA = familia('belleza', '#A3254A', '#FFA9C0')
const ARTE = familia('arte', '#5B3A9E', '#C9B3FF')
const COMIDA = familia('comida', '#8F3A00', '#FFB784')
const HOGAR = familia('hogar', '#1F5F5B', '#8AD6CF')
const PAPELERIA = familia('papeleria', '#3B4A9E', '#B4BEFF')
const TECNOLOGIA = familia('tecnologia', '#1D4E89', '#93C5F5')
const MASCOTAS = familia('mascotas', '#2F6B2A', '#A2DB9A')
const DEPORTE = familia('deporte', '#0B6477', '#86D3E6')
const JUGUETES = familia('juguetes', '#8A3D00', '#FFBE85')
const SALUD = familia('salud', '#0F6B4F', '#86DDBF')
const JARDIN = familia('jardin', '#3F6212', '#BEDB8A')
const SERVICIOS = familia('servicios', '#3D4756', '#C2CAD6')

const IDENTIDADES: Readonly<Record<string, IdentidadCategoria>> = {
  'ropa-y-moda': MODA,
  'moda-y-estilo': MODA,
  'ropa-casual': MODA,
  calzado: CALZADO,
  'calzado-y-bolsos': CALZADO,
  joyeria: JOYERIA,
  accesorios: JOYERIA,
  'accesorios-y-bisuteria': JOYERIA,
  'belleza-y-cuidado-personal': BELLEZA,
  'belleza-natural': BELLEZA,
  skincare: BELLEZA,
  'cabello-y-cuerpo': BELLEZA,
  artesanias: ARTE,
  'arte-y-manualidades': ARTE,
  'reposteria-y-panaderia': COMIDA,
  'comidas-y-bebidas': COMIDA,
  hogar: HOGAR,
  'hogar-y-decoracion': HOGAR,
  'decoracion-del-hogar': HOGAR,
  'velas-y-aromaterapia': HOGAR,
  'sala-y-comedor': HOGAR,
  dormitorio: HOGAR,
  'papeleria-y-detalles': PAPELERIA,
  'libros-y-papeleria-escolar': PAPELERIA,
  oficina: PAPELERIA,
  'tecnologia-y-accesorios': TECNOLOGIA,
  electronica: TECNOLOGIA,
  'electronica-y-gadgets': TECNOLOGIA,
  computacion: TECNOLOGIA,
  gaming: TECNOLOGIA,
  'celulares-y-tablets': TECNOLOGIA,
  'audio-y-video': TECNOLOGIA,
  mascotas: MASCOTAS,
  'mascotas-y-amigos': MASCOTAS,
  'para-perros': MASCOTAS,
  'para-gatos': MASCOTAS,
  'deportes-y-fitness': DEPORTE,
  'deporte-y-aventura': DEPORTE,
  'gym-y-fitness': DEPORTE,
  'aire-libre': DEPORTE,
  'juguetes-y-ninos': JUGUETES,
  'juguetes-y-entretenimiento': JUGUETES,
  'juguetes-educativos': JUGUETES,
  'salud-y-bienestar': SALUD,
  'jardineria-y-plantas': JARDIN,
  'servicios-profesionales': SERVICIOS,
}

/** Todas las identidades del mapa más la de respaldo (para las pruebas de contraste y de textos). */
export const TODAS_LAS_IDENTIDADES: readonly IdentidadCategoria[] = [
  IDENTIDAD_POR_DEFECTO, ...new Set(Object.values(IDENTIDADES)),
]

export function identidadDe(slug: string): IdentidadCategoria {
  return Object.hasOwn(IDENTIDADES, slug) ? IDENTIDADES[slug] : IDENTIDAD_POR_DEFECTO
}
