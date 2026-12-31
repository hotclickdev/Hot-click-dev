/**
 * Lector de los eventos SSE del Asesor. Entiende lo que ya manda el copiloto (`delta`, `done`, `error`, `ping`) y lo
 * que suma `/api/negocio/asesor/chat`:
 * - `paso`   { texto }                       «Revisando tu inventario…»
 * - `accion` { tipo: 'abrir_pantalla', pantalla, etiqueta }  botón que abre una pantalla del panel
 * - `tema`   { veredicto: 'FUERA', bloqueado }  el texto que sigue es el rechazo fijo
 * - `cifras` { cifras: [{ valor, etiqueta }] }  tarjetas con cifras (el servidor todavía no lo manda)
 */
export type CifraAsesor = { valor: string; etiqueta: string }
export type AccionAsesor = { pantalla: string; etiqueta: string }

export type EventoAsesor =
  | { tipo: 'delta'; texto: string }
  | { tipo: 'paso'; texto: string }
  | { tipo: 'accion'; accion: AccionAsesor }
  | { tipo: 'cifras'; cifras: CifraAsesor[] }
  | { tipo: 'tema' }
  | { tipo: 'error'; texto: string }
  | { tipo: 'fin' }

type Datos = Record<string, unknown>

const texto = (v: unknown): string => (typeof v === 'string' ? v : '')

function leerDatos(crudo: string): Datos {
  try {
    const datos: unknown = JSON.parse(crudo)
    return datos && typeof datos === 'object' ? datos as Datos : {}
  } catch {
    return {}
  }
}

function leerCifras(valor: unknown): CifraAsesor[] {
  if (!Array.isArray(valor)) return []
  return (valor as Datos[])
    .map((c) => ({ valor: String(c?.valor ?? ''), etiqueta: texto(c?.etiqueta) }))
    .filter((c) => c.valor && c.etiqueta)
    .slice(0, 6)
}

function interpretar(nombre: string, datos: Datos): EventoAsesor | null {
  if (nombre === 'done') return { tipo: 'fin' }
  if (nombre === 'error' || datos.error) return { tipo: 'error', texto: texto(datos.error) }
  if (nombre === 'tema') return { tipo: 'tema' }
  if (nombre === 'paso') return texto(datos.texto) ? { tipo: 'paso', texto: texto(datos.texto) } : null
  if (nombre === 'cifras') {
    const cifras = leerCifras(datos.cifras)
    return cifras.length > 0 ? { tipo: 'cifras', cifras } : null
  }
  if (nombre === 'accion') {
    const accion = { pantalla: texto(datos.pantalla), etiqueta: texto(datos.etiqueta) }
    return datos.tipo === 'abrir_pantalla' && accion.pantalla && accion.etiqueta ? { tipo: 'accion', accion } : null
  }
  return texto(datos.text) ? { tipo: 'delta', texto: texto(datos.text) } : null
}

function leerBloque(bloque: string): EventoAsesor | null {
  let nombre = 'message'
  const datos: string[] = []
  for (const linea of bloque.split(/\r?\n/)) {
    if (linea.startsWith('event:')) nombre = linea.slice(6).trim()
    else if (linea.startsWith('data:')) datos.push(linea.slice(5).trim())
  }
  return datos.length === 0 && nombre === 'message' ? null : interpretar(nombre, leerDatos(datos.join('\n')))
}

/** Acumula trozos de red y devuelve los eventos completos; `cerrar` lee lo que quedó sin línea en blanco final. */
export function crearLectorSse() {
  let pendiente = ''
  const leer = (bloques: string[]) => bloques.map(leerBloque).filter((e): e is EventoAsesor => e !== null)
  return {
    agregar(trozo: string): EventoAsesor[] {
      pendiente += trozo
      const bloques = pendiente.split(/\r?\n\r?\n/)
      pendiente = bloques.pop() ?? ''
      return leer(bloques)
    },
    cerrar(): EventoAsesor[] {
      const resto = pendiente
      pendiente = ''
      return leer([resto])
    },
  }
}
