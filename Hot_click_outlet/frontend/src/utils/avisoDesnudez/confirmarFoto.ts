/**
 * Punto común del aviso de desnudez para todas las subidas del vendedor.
 * `confirmarAntesDeSubir(file)` → true: subir; false: el vendedor eligió no subir esta foto.
 * Nunca bloquea: el aviso solo pide confirmar, y si algo falla (modelo, worker, diálogo) se sube igual.
 * El filtro del servidor (#707) sigue siendo la última palabra.
 */
import { revisarAntesDeSubir } from './revisarFoto'
import type { ResultadoRevision } from './umbral'

export type ContextoAviso = {
  /** Sin selector a mano (cola de captura sincronizando): el botón dice "No subir la foto" en vez de "Elegir otra". */
  sinReemplazo?: boolean
}

export type DependenciasConfirmar = {
  revisar: (file: File) => Promise<ResultadoRevision>
  preguntar: (contexto: ContextoAviso) => Promise<boolean>
}

async function preguntarReal(contexto: ContextoAviso): Promise<boolean> {
  const { mostrarAvisoFoto } = await import('./dialogoAvisoFoto')
  return mostrarAvisoFoto(contexto)
}

const REAL: DependenciasConfirmar = { revisar: (f) => revisarAntesDeSubir(f), preguntar: preguntarReal }

/** Un aviso a la vez (la galería sube hasta 10 fotos juntas). */
let cola: Promise<unknown> = Promise.resolve()

export async function confirmarAntesDeSubir(
  file: File,
  contexto: ContextoAviso = {},
  deps: DependenciasConfirmar = REAL,
): Promise<boolean> {
  let resultado: ResultadoRevision
  try {
    resultado = await deps.revisar(file)
  } catch {
    return true
  }
  if (resultado !== 'dudosa') return true
  const turno = cola.then(() => deps.preguntar(contexto)).catch(() => true)
  cola = turno
  return turno
}

/** Error para servicios sin UI propia (p. ej. `marcaService.uploadLogo`): el vendedor no confirmó la foto. */
export class FotoNoConfirmadaError extends Error {
  constructor() {
    super('El vendedor eligió no subir la foto')
    this.name = 'FotoNoConfirmadaError'
  }
}

export function esFotoNoConfirmada(err: unknown): err is FotoNoConfirmadaError {
  return err instanceof FotoNoConfirmadaError
}
