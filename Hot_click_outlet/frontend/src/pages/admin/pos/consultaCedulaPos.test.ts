import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import {
  ControladorConsultaCedula,
  interpretarContribuyente,
  tipoDesdeHacienda,
  type EstadoConsultaCedula,
  type ResultadoCedulaPos,
} from './consultaCedulaPos'

// Números ficticios: no existen en Hacienda; la prueba nunca llama a la API real.
const NUM = '111111111'

describe('interpretar la respuesta de Hacienda', () => {
  it('encontrado: nombre, tipo y persona', () => {
    const r = interpretarContribuyente({ nombre: 'Cliente de Prueba', tipoIdentificacion: 'Cédula Física', estadoInscripcion: 'INSCRITO', actividades: ['1 Venta', 5] }, NUM)
    expect(r).toEqual({ estado: 'encontrado', nombre: 'Cliente de Prueba', tipo: 'fisica', persona: 'fisica', actividades: ['1 Venta'] })
  })
  it('jurídica → persona jurídica', () => {
    const r = interpretarContribuyente({ nombre: 'Empresa de Prueba SA', tipoIdentificacion: 'Cédula Jurídica' }, '3101111111')
    expect(r).toMatchObject({ estado: 'encontrado', tipo: 'juridica', persona: 'juridica' })
  })
  it('sin tipo reconocible, decide por el largo del número', () => {
    expect(tipoDesdeHacienda('', '311111111')).toBe('fisica')
    expect(tipoDesdeHacienda(undefined, '3101111111')).toBe('juridica')
    expect(tipoDesdeHacienda(null, '111111111111')).toBe('dimex')
  })
  it('no encontrado y servicio caído vienen con 200 del backend', () => {
    expect(interpretarContribuyente({ estadoInscripcion: 'NO_ENCONTRADO' }, NUM)).toEqual({ estado: 'no_encontrado' })
    expect(interpretarContribuyente({ nombre: '', estadoInscripcion: 'INSCRITO' }, NUM)).toEqual({ estado: 'no_encontrado' })
    expect(interpretarContribuyente({ estadoInscripcion: 'SERVICIO_NO_DISPONIBLE' }, NUM)).toEqual({ estado: 'no_disponible' })
    expect(interpretarContribuyente(null, NUM)).toEqual({ estado: 'no_disponible' })
  })
})

describe('controlador de la consulta: un intento por número', () => {
  beforeEach(() => { vi.useFakeTimers() })
  afterEach(() => { vi.useRealTimers() })

  const armar = (resultado: ResultadoCedulaPos | (() => Promise<ResultadoCedulaPos>)) => {
    const consultar = vi.fn(typeof resultado === 'function' ? resultado : async () => resultado)
    const eventos: EstadoConsultaCedula[] = []
    const c = new ControladorConsultaCedula(consultar, (e) => eventos.push(e), 600)
    return { consultar, eventos, c }
  }
  const encontrado: ResultadoCedulaPos = { estado: 'encontrado', nombre: 'Cliente de Prueba', tipo: 'fisica', persona: 'fisica', actividades: [] }

  it('consulta sola cuando el número está completo, con espera (debounce)', async () => {
    const { consultar, eventos, c } = armar(encontrado)
    c.cambio('fisica', '11111111')   // incompleto
    c.cambio('fisica', NUM)
    expect(consultar).not.toHaveBeenCalled()
    await vi.advanceTimersByTimeAsync(600)
    expect(consultar).toHaveBeenCalledTimes(1)
    expect(consultar).toHaveBeenCalledWith(NUM)
    expect(eventos).toContain('consultando')
    expect(eventos.at(-1)).toBe('encontrado')
  })

  it('no vuelve a consultar el mismo número', async () => {
    const { consultar, eventos, c } = armar(encontrado)
    c.cambio('fisica', NUM)
    await vi.advanceTimersByTimeAsync(600)
    c.cambio('fisica', '11111111')
    c.cambio('fisica', NUM)
    await vi.advanceTimersByTimeAsync(2000)
    expect(consultar).toHaveBeenCalledTimes(1)
    expect(eventos.at(-1)).toBe('encontrado')
  })

  it('no encontrado y servicio caído se reportan, y solo se repite si el cajero lo pide', async () => {
    const { consultar, eventos, c } = armar({ estado: 'no_disponible' })
    c.cambio('fisica', NUM)
    await vi.advanceTimersByTimeAsync(600)
    expect(eventos.at(-1)).toBe('no_disponible')
    await vi.advanceTimersByTimeAsync(5000)
    expect(consultar).toHaveBeenCalledTimes(1)
    c.reintentar('fisica', NUM)
    await vi.advanceTimersByTimeAsync(0)
    expect(consultar).toHaveBeenCalledTimes(2)
  })

  it('un tipo no consultable (extranjero) o un número incompleto nunca llaman a la API', async () => {
    const { consultar, eventos, c } = armar(encontrado)
    c.cambio('extranjero', 'AB123456')
    c.cambio('fisica', '123')
    await vi.advanceTimersByTimeAsync(5000)
    expect(consultar).not.toHaveBeenCalled()
    expect(eventos.every((e) => e === 'idle')).toBe(true)
  })

  it('si el número cambia mientras consulta, ignora la respuesta vieja', async () => {
    let soltar: (r: ResultadoCedulaPos) => void = () => {}
    const { eventos, c } = armar(() => new Promise<ResultadoCedulaPos>((res) => { soltar = res }))
    c.cambio('fisica', NUM)
    await vi.advanceTimersByTimeAsync(600)
    c.cambio('fisica', '11111111') // borró un dígito
    soltar(encontrado)
    await vi.advanceTimersByTimeAsync(0)
    expect(eventos.at(-1)).toBe('idle')
  })
})
