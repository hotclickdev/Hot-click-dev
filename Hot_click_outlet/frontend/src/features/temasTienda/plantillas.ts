import type { AparienciaTienda, FondoModo } from '@/services/aparienciaTienda'
import { temaPorId } from './temas'

/** Tipos de negocio con los que se agrupan las plantillas. */
export const TIPOS_PLANTILLA = [
  'comida', 'moda', 'belleza', 'tecnologia', 'hogar', 'mascotas', 'deportes', 'regalos', 'servicios', 'minimalista',
] as const

export type TipoPlantilla = (typeof TIPOS_PLANTILLA)[number]

/**
 * Una plantilla no es un tema nuevo: es un tema que ya existe (`temaId`, el mismo que valida el backend) más el modo de
 * fondo que mejor le va. Aplicarla solo rellena el borrador; el nombre y la descripción están en
 * `aparienciaTienda.plantillas.<id>` (es, en, pt).
 */
export type PlantillaTienda = {
  id: string
  tipo: TipoPlantilla
  temaId: string
  fondoModo: FondoModo
}

export const PLANTILLAS: readonly PlantillaTienda[] = [
  { id: 'cafeteria', tipo: 'comida', temaId: 'cafeteria', fondoModo: 'cubrir' },
  { id: 'panaderia', tipo: 'comida', temaId: 'panaderia', fondoModo: 'mosaico' },
  { id: 'restaurante', tipo: 'comida', temaId: 'soda', fondoModo: 'cubrir' },
  { id: 'comidaRapida', tipo: 'comida', temaId: 'combo', fondoModo: 'mosaico' },
  { id: 'dulces', tipo: 'comida', temaId: 'heladeria', fondoModo: 'mosaico' },
  { id: 'ropa', tipo: 'moda', temaId: 'pasarela', fondoModo: 'cubrir' },
  { id: 'urbana', tipo: 'moda', temaId: 'calle', fondoModo: 'mosaico' },
  { id: 'joyeria', tipo: 'moda', temaId: 'joyero', fondoModo: 'cubrir' },
  { id: 'belleza', tipo: 'belleza', temaId: 'tocador', fondoModo: 'cubrir' },
  { id: 'bienestar', tipo: 'belleza', temaId: 'calma', fondoModo: 'cubrir' },
  { id: 'tecnologia', tipo: 'tecnologia', temaId: 'circuito', fondoModo: 'cubrir' },
  { id: 'repuestos', tipo: 'tecnologia', temaId: 'motor', fondoModo: 'mosaico' },
  { id: 'muebles', tipo: 'hogar', temaId: 'sala', fondoModo: 'cubrir' },
  { id: 'jardin', tipo: 'hogar', temaId: 'invernadero', fondoModo: 'cubrir' },
  { id: 'ferreteria', tipo: 'hogar', temaId: 'taller', fondoModo: 'mosaico' },
  { id: 'artesania', tipo: 'hogar', temaId: 'telar', fondoModo: 'mosaico' },
  { id: 'mascotas', tipo: 'mascotas', temaId: 'patitas', fondoModo: 'mosaico' },
  { id: 'deportes', tipo: 'deportes', temaId: 'cancha', fondoModo: 'cubrir' },
  { id: 'aventura', tipo: 'deportes', temaId: 'sendero', fondoModo: 'cubrir' },
  { id: 'fiestas', tipo: 'regalos', temaId: 'fiesta', fondoModo: 'mosaico' },
  { id: 'juguetes', tipo: 'regalos', temaId: 'juguetes', fondoModo: 'mosaico' },
  { id: 'papeleria', tipo: 'regalos', temaId: 'cuaderno', fondoModo: 'mosaico' },
  { id: 'servicios', tipo: 'servicios', temaId: 'taller', fondoModo: 'cubrir' },
  { id: 'consultoria', tipo: 'servicios', temaId: 'estante', fondoModo: 'cubrir' },
  { id: 'minimalista', tipo: 'minimalista', temaId: 'galeria', fondoModo: 'cubrir' },
  { id: 'sereno', tipo: 'minimalista', temaId: 'nube', fondoModo: 'cubrir' },
]

/** Palabras de la categoría del negocio que apuntan a cada tipo (la primera que coincide gana). */
const PALABRAS_TIPO: ReadonlyArray<readonly [TipoPlantilla, RegExp]> = [
  ['mascotas', /mascot|veterin|perro|gato|animal/],
  ['comida', /cafe|cafeter|tostad|panad|\bpan\b|reposter|pastel|comida|restaur|soda|helad|dulce|alimento|gastronom|snack|bebida|vino|licor/],
  ['belleza', /belleza|cosmet|maquill|skincare|jabon|aroma|bienestar|salud|farmacia|peluquer|\bspa\b/],
  ['moda', /ropa|moda|vestid|calzado|zapato|prenda|accesorio|textil|joyer|reloj|tenis/],
  ['tecnologia', /tecnolog|electron|celular|comput|gadget|software|digital|repuesto|\bauto|\bmoto/],
  ['hogar', /hogar|casa|decor|mueble|ceramic|vajilla|jardin|florer|florist|vivero|ferreter|herramienta|artesan/],
  ['deportes', /deporte|gimnas|fitness|turismo|aventura|camping/],
  ['regalos', /regalo|fiesta|evento|jugueter|papeler|libreri|\butiles/],
  ['servicios', /servicio|consult|asesor|taller|reparacion|clase|curso/],
  ['minimalista', /arte|fotograf|galeria|minimal/],
]

function sinAcentos(texto: string): string {
  return texto.normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase().trim()
}

/** Tipo de plantilla según la categoría del negocio, o `null` si no se puede inferir. */
export function tipoDeCategoria(categoria: string | null | undefined): TipoPlantilla | null {
  const texto = sinAcentos(categoria ?? '')
  if (!texto) return null
  return PALABRAS_TIPO.find(([, patron]) => patron.test(texto))?.[0] ?? null
}

/** Plantillas del tipo que corresponde a la categoría; lista vacía si no hay dato o no coincide. */
export function plantillasRecomendadas(categoria: string | null | undefined): readonly PlantillaTienda[] {
  const tipo = tipoDeCategoria(categoria)
  return tipo ? PLANTILLAS.filter((p) => p.tipo === tipo) : []
}

/**
 * Borrador que resulta de aplicar la plantilla. Cambia el tema y, solo si ya hay una imagen de fondo, su modo:
 * con el modo no se sube nada ni se guarda nada.
 */
export function aplicarPlantilla(actual: AparienciaTienda, plantilla: PlantillaTienda): AparienciaTienda {
  if (!temaPorId(plantilla.temaId)) return actual
  return { ...actual, temaId: plantilla.temaId, ...(actual.fondoUrl ? { fondoModo: plantilla.fondoModo } : {}) }
}

/** La plantilla está aplicada si el borrador usa su tema (y, con imagen de fondo, su modo). */
export function plantillaAplicada(actual: AparienciaTienda, plantilla: PlantillaTienda): boolean {
  return actual.temaId === plantilla.temaId && (!actual.fondoUrl || actual.fondoModo === plantilla.fondoModo)
}

/**
 * Plantilla que se marca como aplicada. Varias comparten tema, así que gana la última que tocó la persona
 * si sigue coincidiendo con el borrador; si no, la primera que coincide; si ninguna, `null`.
 */
export function plantillaActiva(actual: AparienciaTienda, ultimaId: string | null): string | null {
  const ultima = PLANTILLAS.find((p) => p.id === ultimaId)
  if (ultima && plantillaAplicada(actual, ultima)) return ultima.id
  return PLANTILLAS.find((p) => plantillaAplicada(actual, p))?.id ?? null
}
