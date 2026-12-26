import { haciendaService } from '@/services/haciendaService'
import { consultableEnHacienda, type TipoIdentificacionPos } from './datosClientePos'

/**
 * Consulta de la cédula a Hacienda, SIEMPRE por el backend (GET /api/hacienda/contribuyente/{cedula}).
 * Falla con gracia: cualquier error de red o del servicio devuelve «no_disponible» y la caja sigue a mano.
 * Nunca se escribe la cédula en consola ni en logs.
 */
export type ResultadoCedulaPos =
  | { estado: 'encontrado'; nombre: string; tipo: TipoIdentificacionPos; persona: 'fisica' | 'juridica'; actividades: string[] }
  | { estado: 'no_encontrado' }
  | { estado: 'no_disponible' }

export type EstadoConsultaCedula = 'idle' | 'consultando' | ResultadoCedulaPos['estado']

export type ConsultarCedulaFn = (cedula: string) => Promise<ResultadoCedulaPos>

/** Deduce el tipo desde lo que devuelve Hacienda; si no lo reconoce, por el largo del número. */
export function tipoDesdeHacienda(tipoHacienda: unknown, numero: string): TipoIdentificacionPos {
  const texto = typeof tipoHacienda === 'string' ? tipoHacienda.toLowerCase() : ''
  if (texto.includes('jur')) return 'juridica'
  if (texto.includes('dimex')) return 'dimex'
  if (texto.includes('nite')) return 'nite'
  if (texto.includes('fis') || texto.includes('fís')) return 'fisica'
  if (numero.length >= 11) return 'dimex'
  return numero.length === 10 ? 'juridica' : 'fisica'
}

export function personaDeTipo(tipo: TipoIdentificacionPos): 'fisica' | 'juridica' {
  return tipo === 'juridica' ? 'juridica' : 'fisica'
}

/** Convierte la respuesta cruda del backend en un resultado seguro de usar en la pantalla. */
export function interpretarContribuyente(data: unknown, numero: string): ResultadoCedulaPos {
  if (!data || typeof data !== 'object') return { estado: 'no_disponible' }
  const d = data as Record<string, unknown>
  const estadoInscripcion = typeof d.estadoInscripcion === 'string' ? d.estadoInscripcion : ''
  if (estadoInscripcion === 'SERVICIO_NO_DISPONIBLE') return { estado: 'no_disponible' }
  const nombre = typeof d.nombre === 'string' ? d.nombre.trim() : ''
  if (estadoInscripcion === 'NO_ENCONTRADO' || nombre === '') return { estado: 'no_encontrado' }
  const tipo = tipoDesdeHacienda(d.tipoIdentificacion, numero)
  const actividades = Array.isArray(d.actividades) ? d.actividades.filter((a): a is string => typeof a === 'string') : []
  return { estado: 'encontrado', nombre, tipo, persona: personaDeTipo(tipo), actividades }
}

export const consultarCedulaHacienda: ConsultarCedulaFn = async (cedula) => {
  try {
    const resp = await haciendaService.getContribuyente(cedula)
    return interpretarContribuyente(resp.data, cedula)
  } catch {
    return { estado: 'no_disponible' }
  }
}

/**
 * Un solo intento por número: el resultado se recuerda en memoria mientras vive el controlador
 * (una venta); no se guarda en disco ni se comparte entre ventas. `reintentar` repite a pedido.
 */
export class ControladorConsultaCedula {
  private readonly intentos = new Map<string, ResultadoCedulaPos>()
  private temporizador: ReturnType<typeof setTimeout> | null = null
  private version = 0
  /** Se avisa cuando una consulta encuentra la cédula (la pantalla rellena nombre y tipo). */
  private alEncontrar: ((r: Extract<ResultadoCedulaPos, { estado: 'encontrado' }>) => void) | null = null

  alEncontrarUsar(f: ((r: Extract<ResultadoCedulaPos, { estado: 'encontrado' }>) => void) | null): void {
    this.alEncontrar = f
  }

  constructor(
    private readonly consultar: ConsultarCedulaFn,
    private readonly alCambiar: (estado: EstadoConsultaCedula, resultado: ResultadoCedulaPos | null) => void,
    private readonly esperaMs = 600,
  ) {}

  /** Llamar cada vez que cambia tipo o número. Consulta sola cuando el número ya está completo. */
  cambio(tipo: TipoIdentificacionPos, numero: string): void {
    this.cancelar()
    if (!consultableEnHacienda(tipo, numero)) { this.alCambiar('idle', null); return }
    const previo = this.intentos.get(numero)
    if (previo) { this.avisar(previo); return }
    const mia = this.version
    this.alCambiar('idle', null)
    this.temporizador = setTimeout(() => { void this.ejecutar(numero, mia) }, this.esperaMs)
  }

  /** Botón «Consultar de nuevo» / «Consultar en Hacienda»: ignora lo recordado de ese número. */
  reintentar(tipo: TipoIdentificacionPos, numero: string): void {
    if (!consultableEnHacienda(tipo, numero)) return
    this.cancelar()
    this.intentos.delete(numero)
    void this.ejecutar(numero, this.version)
  }

  cancelar(): void {
    if (this.temporizador) clearTimeout(this.temporizador)
    this.temporizador = null
    this.version += 1
  }

  private async ejecutar(numero: string, version: number): Promise<void> {
    this.alCambiar('consultando', null)
    const resultado = await this.consultar(numero)
    if (version !== this.version) return // el número cambió mientras tanto
    this.intentos.set(numero, resultado)
    this.avisar(resultado)
  }

  private avisar(resultado: ResultadoCedulaPos): void {
    this.alCambiar(resultado.estado, resultado)
    if (resultado.estado === 'encontrado') this.alEncontrar?.(resultado)
  }
}
