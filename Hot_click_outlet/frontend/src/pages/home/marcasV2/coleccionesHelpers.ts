import type { Producto } from '@/types/producto'
import { fotoProducto, tarjetaAgotada } from '@/components/comprador/productCardHelpers'

/**
 * Colecciones de la pestaña Marcas (Mixto 4). No hay colecciones editoriales en el backend:
 * se arman en el cliente con reglas simples sobre el catálogo público real (categoría del producto,
 * fecha de alta y la marca «destacado» que pone la tienda). Nada inventado: una colección sin
 * productos no se muestra.
 */
export const CLAVES_COLECCION = [
  'paraRegalar', 'desayunoTico', 'recienLlegadas', 'lasMasQueridas',
  'casaLinda', 'paraCuidarte', 'oficinaEstudio', 'estrenaRopa',
] as const
export type ClaveColeccion = typeof CLAVES_COLECCION[number]

/** Fragmentos (sin tildes, en minúsculas) que se buscan en el nombre de la categoría del producto. */
const PALABRAS: Partial<Record<ClaveColeccion, readonly string[]>> = {
  paraRegalar: ['regalo', 'artesan', 'accesorio', 'joy', 'bisuter', 'juguete', 'flor', 'detalle'],
  desayunoTico: ['cafe', 'comida', 'aliment', 'panad', 'reposter', 'dulce', 'bebida', 'mermelada', 'gourmet', 'snack'],
  casaLinda: ['hogar', 'decor', 'casa', 'vela', 'cocina', 'jardin', 'mueble', 'plantas'],
  paraCuidarte: ['belleza', 'salud', 'cuidado', 'cosmet', 'natural', 'spa', 'bienestar', 'higiene', 'mascota'],
  oficinaEstudio: ['tecnolog', 'oficina', 'papeler', 'electron', 'computa', 'libro', 'escolar', 'celular'],
  estrenaRopa: ['ropa', 'moda', 'vestir', 'calzado', 'zapat', 'textil', 'camis', 'bolso'],
}

export const MINIS_POR_COLECCION = 3
export const FOTOS_COLLAGE = 3
export const INICIALES_POR_COLECCION = 3

export type TiendaColeccion = { slug: string; nombre: string }

export type Coleccion = {
  clave: ClaveColeccion
  /** Hasta 3 fotos reales para el collage (sin foto no hay recuadro). */
  fotos: string[]
  /** Hasta 3 productos para las miniaturas (primero los que tienen foto). */
  productos: Producto[]
  /** Tiendas distintas de la colección, en orden de aparición. */
  tiendas: TiendaColeccion[]
}

export function sinTildes(texto: string): string {
  return texto.normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase().trim()
}

function categoriaDe(p: Producto): string {
  return sinTildes(p.categoriaNombre || p.categoria?.nombreCategoria || p.categoria?.nombre || '')
}

function fechaMs(p: Producto): number {
  const valor = (p as { fechaCreacion?: string | null }).fechaCreacion
  const ms = valor ? Date.parse(valor) : Number.NaN
  return Number.isNaN(ms) ? 0 : ms
}

/** Productos que se pueden mostrar: con nombre y sin agotar. */
function vendibles(catalogo: Producto[]): Producto[] {
  return catalogo.filter((p) => p.id != null && (p.nombre ?? '').trim() !== '' && !tarjetaAgotada(p))
}

export function enColeccion(clave: ClaveColeccion, p: Producto): boolean {
  const palabras = PALABRAS[clave]
  if (!palabras) return false
  const cat = categoriaDe(p)
  return cat !== '' && palabras.some((w) => cat.includes(w))
}

export function tiendasDe(productos: Producto[]): TiendaColeccion[] {
  const vistas = new Map<string, TiendaColeccion>()
  for (const p of productos) {
    const nombre = (p.empresaNombre ?? '').trim()
    const slug = (p.empresaSlug ?? '').trim()
    if (!nombre || !slug || vistas.has(slug)) continue
    vistas.set(slug, { slug, nombre })
  }
  return [...vistas.values()]
}

/** Iniciales (máx. 2 letras) del nombre de una tienda: «Café de la Finca» → «CF». */
export function iniciales(nombre: string): string {
  const palabras = nombre.trim().split(/\s+/).filter((w) => w.length > 2 || /^[A-ZÁÉÍÓÚÑ]/.test(w))
  const base = palabras.length > 0 ? palabras : nombre.trim().split(/\s+/)
  return base.slice(0, 2).map((w) => w.charAt(0)).join('').toLocaleUpperCase('es-CR')
}

function primeroConFoto(productos: Producto[]): Producto[] {
  return [...productos].sort((a, b) => Number(Boolean(fotoProducto(b))) - Number(Boolean(fotoProducto(a))))
}

function armar(clave: ClaveColeccion, productos: Producto[]): Coleccion | null {
  if (productos.length === 0) return null
  const ordenados = primeroConFoto(productos)
  const fotos = ordenados.map((p) => fotoProducto(p)).filter((f): f is string => Boolean(f)).slice(0, FOTOS_COLLAGE)
  return {
    clave,
    fotos,
    productos: ordenados.slice(0, MINIS_POR_COLECCION),
    tiendas: tiendasDe(productos),
  }
}

/**
 * Arma las colecciones en el orden del prototipo. `destacados` = `GET /productos/destacados` (los que la tienda
 * marcó como destacados). Una colección vacía se omite.
 */
export function armarColecciones(catalogo: Producto[], destacados: Producto[] = []): Coleccion[] {
  const base = vendibles(catalogo)
  const queridas = vendibles(destacados.length > 0 ? destacados : base.filter((p) => p.destacado))
  const resultado: Coleccion[] = []
  for (const clave of CLAVES_COLECCION) {
    let productos: Producto[]
    if (clave === 'recienLlegadas') {
      // Solo los que traen fecha de alta: sin fecha no se puede decir que son nuevos.
      productos = base.filter((p) => fechaMs(p) > 0).sort((a, b) => fechaMs(b) - fechaMs(a)).slice(0, 12)
    } else if (clave === 'lasMasQueridas') {
      productos = queridas
    } else {
      productos = base.filter((p) => enColeccion(clave, p))
    }
    const c = armar(clave, productos)
    if (c) resultado.push(c)
  }
  return resultado
}
