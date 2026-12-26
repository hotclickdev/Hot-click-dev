import type { EmpresaTiendaPublica } from '@/types/tienda'
import type { CSSProperties } from 'react'
import { textoLegibleSobre } from '@/utils/contraste'

const ROJO_HOT = '#E73B33'
/** = --hc-primary-boton: el Rojo Hot no llega a AA con texto blanco, así que en botones va un paso más oscuro. */
const ROJO_BOTON = '#D02A23'

/**
 * Colores de marca del vendedor. Los neutros viven en `.hc-tenant-theme`.
 * Cada color trae su `-texto`: blanco, tinta o negro según la luminancia, para que siempre se lea (4,5:1).
 */
export function estiloMarcaTienda(empresa: EmpresaTiendaPublica | null): CSSProperties {
  const elegido = empresa?.colorPrimario ?? ROJO_HOT
  const primario = elegido.trim().toUpperCase() === ROJO_HOT ? ROJO_BOTON : elegido
  const secundario = empresa?.colorSecundario ?? '#152B5E'
  const acento = empresa?.colorAcento ?? '#1747A8'
  return {
    '--t-primary': primario,
    '--t-primary-texto': textoLegibleSobre(primario),
    '--t-secondary': secundario,
    '--t-secondary-texto': textoLegibleSobre(secundario),
    '--t-accent': acento,
    '--t-accent-texto': textoLegibleSobre(acento),
  } as CSSProperties
}

/** Estilos de tienda que puede elegir el negocio (lista cerrada; el backend valida la misma lista). */
export const CLAVES_ESTILO_TIENDA = [
  'panaderia', 'cafe', 'casero', 'moda', 'casa', 'mano', 'tecnologia', 'natural',
] as const

export type EstiloTienda = typeof CLAVES_ESTILO_TIENDA[number]

/** Estilo que se usa cuando ni `estiloTienda` ni la categoría dicen nada. */
export const ESTILO_TIENDA_POR_DEFECTO: EstiloTienda = 'mano'

export type TemaTienda = {
  clave: EstiloTienda
  /** Fondo de la página, texto principal y secundario. */
  bg: string
  fg: string
  sub: string
  /** Un solo acento por componente: chips activos y detalles de la tienda. */
  acento: string
  /** Texto preferido sobre el acento; si no llega a 4,5:1 se calcula otro (`textoLegibleSobre`). */
  acentoTexto: string
  card: string
  borde: string
  bordeEstilo: 'solid' | 'dashed'
  radio: string
  patron: string
  mayusculas: boolean
  espaciado: string
}

/** Paletas del prototipo «Mixto 4» (perfil de tienda con personalidad). */
export const TEMAS_TIENDA: Record<EstiloTienda, TemaTienda> = {
  panaderia: {
    clave: 'panaderia', bg: '#fff7ec', fg: '#3b2412', sub: '#7a5a3e', acento: '#c2631d', acentoTexto: '#ffffff',
    card: '#ffffff', borde: '#f1dcc2', bordeEstilo: 'solid', radio: '22px',
    patron: 'radial-gradient(#f0d3ae 1.6px, transparent 1.8px) 0 0/18px 18px', mayusculas: false, espaciado: '0',
  },
  cafe: {
    clave: 'cafe', bg: '#1f1611', fg: '#f6eadf', sub: '#c9b6a6', acento: '#d9a066', acentoTexto: '#1f1611',
    card: '#2b1f18', borde: '#3d2d23', bordeEstilo: 'solid', radio: '14px',
    patron: 'repeating-linear-gradient(135deg, rgba(255,255,255,.035) 0 2px, transparent 2px 12px)', mayusculas: false, espaciado: '0',
  },
  casero: {
    clave: 'casero', bg: '#fff8f6', fg: '#3a1f1f', sub: '#7d5a5a', acento: '#c0392b', acentoTexto: '#ffffff',
    card: '#ffffff', borde: '#f3d6d6', bordeEstilo: 'solid', radio: '18px',
    patron: 'repeating-conic-gradient(#fbe7e5 0 25%, transparent 0 50%) 0 0/28px 28px', mayusculas: false, espaciado: '0',
  },
  moda: {
    clave: 'moda', bg: '#ffffff', fg: '#111111', sub: '#5c5c5c', acento: '#111111', acentoTexto: '#ffffff',
    card: '#f4f4f4', borde: '#e2e2e2', bordeEstilo: 'solid', radio: '0px',
    patron: 'none', mayusculas: true, espaciado: '.12em',
  },
  casa: {
    clave: 'casa', bg: '#f7f1ea', fg: '#3d2e25', sub: '#7c6a5c', acento: '#b5643c', acentoTexto: '#ffffff',
    card: '#fffaf5', borde: '#ead9c8', bordeEstilo: 'solid', radio: '20px',
    patron: 'none', mayusculas: false, espaciado: '0',
  },
  mano: {
    clave: 'mano', bg: '#efe4d2', fg: '#3b2f22', sub: '#6e5d48', acento: '#2f6f4f', acentoTexto: '#ffffff',
    card: '#fbf6ee', borde: '#bfa77f', bordeEstilo: 'dashed', radio: '16px',
    patron: 'repeating-linear-gradient(0deg, rgba(120,90,50,.05) 0 1px, transparent 1px 6px)', mayusculas: false, espaciado: '0',
  },
  tecnologia: {
    clave: 'tecnologia', bg: '#0b1324', fg: '#e8eefb', sub: '#9fb0cf', acento: '#3d8bff', acentoTexto: '#ffffff',
    card: '#121d36', borde: '#22325a', bordeEstilo: 'solid', radio: '12px',
    patron: 'linear-gradient(rgba(61,139,255,.08) 1px, transparent 1px) 0 0/26px 26px, linear-gradient(90deg, rgba(61,139,255,.08) 1px, transparent 1px) 0 0/26px 26px', mayusculas: false, espaciado: '0',
  },
  natural: {
    clave: 'natural', bg: '#f1f6ef', fg: '#1f3324', sub: '#5b7262', acento: '#3f7d4e', acentoTexto: '#ffffff',
    card: '#ffffff', borde: '#d3e3d1', bordeEstilo: 'solid', radio: '28px 8px 28px 8px',
    patron: 'radial-gradient(circle at 20% 20%, rgba(63,125,78,.08) 0 40px, transparent 41px) 0 0/140px 140px', mayusculas: false, espaciado: '0',
  },
}

function sinAcentos(texto: string): string {
  return texto.normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase().trim()
}

/** Palabras de la categoría del negocio que apuntan a cada estilo (la primera que coincide gana). */
const PALABRAS_CATEGORIA: ReadonlyArray<readonly [EstiloTienda, RegExp]> = [
  ['panaderia', /panad|\bpan\b|reposter|pastel|queque|hornead/],
  ['cafe', /cafe|cafeter|tostad/],
  ['casero', /casero|comida|cocina|mermelad|dulce|alimento|gastronom|snack/],
  ['moda', /ropa|moda|vestid|calzado|zapato|prenda|accesorio|textil/],
  ['tecnologia', /tecnolog|electron|celular|comput|gadget|software|digital/],
  ['natural', /natural|cosmet|belleza|skincare|jabon|aroma|bienestar|salud|organic/],
  ['casa', /hogar|casa|decor|mueble|ceramic|vajilla|jardin/],
  ['mano', /artesan|a mano|manualidad|regalo|taller|hecho/],
]

export function esEstiloTienda(valor: unknown): valor is EstiloTienda {
  return typeof valor === 'string' && (CLAVES_ESTILO_TIENDA as readonly string[]).includes(valor)
}

/** Estilo según la categoría del negocio, o `null` si ninguna palabra coincide. */
export function estiloDesdeCategoria(categoria: string | null | undefined): EstiloTienda | null {
  const texto = sinAcentos(categoria ?? '')
  if (!texto) return null
  return PALABRAS_CATEGORIA.find(([, patron]) => patron.test(texto))?.[0] ?? null
}

/** Estilo elegido por el negocio; si no hay, el de su categoría; si tampoco, el de por defecto. */
export function resolverEstiloTienda(
  estiloTienda: string | null | undefined,
  categoriaNegocio: string | null | undefined,
): EstiloTienda {
  const elegido = sinAcentos(estiloTienda ?? '')
  if (esEstiloTienda(elegido)) return elegido
  return estiloDesdeCategoria(categoriaNegocio) ?? ESTILO_TIENDA_POR_DEFECTO
}

const HEX_SEIS = /^#[0-9a-f]{6}$/i

/** Colores que trae toda empresa nueva (los de `Empresa.java`): quien no los toca ve la tienda de siempre. */
export const COLORES_POR_DEFECTO = { colorPrimario: '#E73B33', colorSecundario: '#152B5E', colorAcento: '#1747A8' } as const

type ColoresEmpresa = { colorPrimario?: string | null; colorSecundario?: string | null; colorAcento?: string | null } | null

export type ColoresPersonalizados = { primario: boolean; secundario: boolean; acento: boolean; alguno: boolean }

function esPropio(valor: string | null | undefined, porDefecto: string): boolean {
  const color = valor?.trim() ?? ''
  return HEX_SEIS.test(color) && color.toUpperCase() !== porDefecto
}

/** Qué colores eligió el negocio: un hex válido distinto del predeterminado. Nulos o iguales al predeterminado no cuentan. */
export function coloresPersonalizados(empresa: ColoresEmpresa): ColoresPersonalizados {
  const primario = esPropio(empresa?.colorPrimario, COLORES_POR_DEFECTO.colorPrimario)
  const secundario = esPropio(empresa?.colorSecundario, COLORES_POR_DEFECTO.colorSecundario)
  const acento = esPropio(empresa?.colorAcento, COLORES_POR_DEFECTO.colorAcento)
  return { primario, secundario, acento, alguno: primario || secundario || acento }
}

export type MarcaTienda = {
  /** El banner usa el color principal (si no, el secundario, como siempre). */
  bannerPrincipal: boolean
  /** Fondos suaves y bordes de categorías con el color secundario propio. */
  suave: boolean
  /** Acento propio (botón «+», categoría elegida, íconos), o `null` para dejar el del estilo. */
  acento: string | null
}

/**
 * Mapeo de los tres colores del negocio. Solo aplica con `activo` (VITE_FF_TEMAS_TIENDA, o la vista previa) y si el negocio
 * personalizó algún color; si no, todo queda como siempre. Un color sin personalizar conserva su valor de siempre
 * (el secundario para el banner, el acento del estilo); el patrón solo aporta la trama y la forma.
 */
export function marcaTienda(empresa: ColoresEmpresa, activo: boolean): MarcaTienda {
  const propios = coloresPersonalizados(empresa)
  if (!activo || !propios.alguno) return { bannerPrincipal: false, suave: false, acento: null }
  return { bannerPrincipal: propios.primario, suave: propios.secundario, acento: propios.acento ? acentoPropio(empresa) : null }
}

/** Solo el acento propio, para la tienda sin fichas v2 (donde no hay variables de estilo). */
export function estiloAcentoMarca(acento: string): CSSProperties {
  return { '--t-accent': acento, '--t-accent-texto': textoLegibleSobre(acento) } as CSSProperties
}

/**
 * Acento de marca del negocio (`colorAcento`, un hex `#RRGGBB`), o `null` si falta o no es válido.
 * Úsalo vía `marcaTienda`: solo manda con colores personalizados y el interruptor encendido.
 */
export function acentoPropio(empresa: { colorAcento?: string | null } | null): string | null {
  const color = empresa?.colorAcento?.trim() ?? ''
  return HEX_SEIS.test(color) ? color : null
}

/** Variables CSS del estilo; solo las lee `.hc-estilo-tienda` (perfil de la tienda). `acentoMarca` pisa el acento del estilo. */
export function estiloPerfilTienda(tema: TemaTienda, acentoMarca: string | null = null): CSSProperties {
  const acento = acentoMarca ?? tema.acento
  return {
    '--e-radio': tema.radio,
    '--e-borde-estilo': tema.bordeEstilo,
    '--e-mayus': tema.mayusculas ? 'uppercase' : 'none',
    '--e-espaciado': tema.espaciado,
    '--t-surface': tema.card,
    '--t-border': tema.borde,
    '--t-hover': tema.bg,
    '--t-muted': tema.sub,
    '--t-accent': acento,
    '--t-accent-texto': textoLegibleSobre(acento, acentoMarca ? undefined : tema.acentoTexto),
    '--hc-n-900': tema.fg,
    '--hc-n-600': tema.sub,
    '--hc-n-500': tema.sub,
    background: tema.patron === 'none' ? tema.bg : `${tema.patron}, ${tema.bg}`,
    color: tema.fg,
  } as CSSProperties
}
