import { describe, expect, it, vi } from 'vitest'
import { esperarFondoBlanco } from './fondoBlancoEspera'

type Estado = { id: string; estado: 'EN_COLA' | 'PROCESANDO' | 'LISTO' | 'ERROR'; codigo?: string; imagen?: string }

const pausaFalsa = () => Promise.resolve()

function falloDeRed(): Error {
  return new Error('red caída')
}

function falloHttp(estado: number, codigo?: string): Error {
  return Object.assign(new Error(`HTTP ${estado}`), {
    response: { status: estado, data: { data: codigo ? { codigo } : undefined } },
  })
}

/** Secuencia de respuestas o fallos, en orden; la última se repite al agotarse. */
function consultarSerie(pasos: Array<Estado | Error>) {
  let i = 0
  return vi.fn(async (): Promise<Estado> => {
    const paso = pasos[Math.min(i++, pasos.length - 1)]
    if (paso instanceof Error) throw paso
    return paso
  })
}

const LISTO: Estado = { id: 'e1', estado: 'LISTO', imagen: 'data:image/jpeg;base64,x' }
const PROCESANDO: Estado = { id: 'e1', estado: 'PROCESANDO' }

describe('esperarFondoBlanco', () => {
  it('devuelve la foto cuando llega LISTO con imagen', async () => {
    const consultar = consultarSerie([PROCESANDO, LISTO])
    const pausa = vi.fn(() => Promise.resolve())
    const r = await esperarFondoBlanco(consultar, pausa)
    expect(r).toEqual({ tipo: 'listo', imagen: LISTO.imagen })
    expect(consultar).toHaveBeenCalledTimes(2)
    expect(pausa).toHaveBeenCalledTimes(2)
  })

  it('tolera un fallo de red y sigue consultando', async () => {
    const consultar = consultarSerie([falloDeRed(), LISTO])
    const r = await esperarFondoBlanco(consultar, pausaFalsa)
    expect(r).toEqual({ tipo: 'listo', imagen: LISTO.imagen })
  })

  it('tolera un fallo 5xx y sigue consultando', async () => {
    const consultar = consultarSerie([falloHttp(503), LISTO])
    const r = await esperarFondoBlanco(consultar, pausaFalsa)
    expect(r).toEqual({ tipo: 'listo', imagen: LISTO.imagen })
  })

  it('tolera cinco fallos seguidos; una respuesta buena vuelve la cuenta a cero', async () => {
    const consultar = consultarSerie([
      falloDeRed(), falloDeRed(), falloDeRed(), falloDeRed(), falloDeRed(),
      PROCESANDO, falloDeRed(), LISTO,
    ])
    const r = await esperarFondoBlanco(consultar, pausaFalsa, { fallos: 5 })
    expect(r).toEqual({ tipo: 'listo', imagen: LISTO.imagen })
    expect(consultar).toHaveBeenCalledTimes(8)
  })

  it('con seis fallos seguidos termina en error sin más consultas', async () => {
    const consultar = consultarSerie(Array.from({ length: 6 }, falloDeRed))
    const r = await esperarFondoBlanco(consultar, pausaFalsa, { fallos: 5 })
    expect(r).toEqual({ tipo: 'error', clave: 'fondoBlancoError' })
    expect(consultar).toHaveBeenCalledTimes(6)
  })

  it('un 4xx termina de inmediato con la clave de su código', async () => {
    const consultar = consultarSerie([falloHttp(400, 'IMAGEN_INVALIDA')])
    const r = await esperarFondoBlanco(consultar, pausaFalsa)
    expect(r).toEqual({ tipo: 'error', clave: 'fondoBlancoFotoInvalida' })
    expect(consultar).toHaveBeenCalledTimes(1)
  })

  it('un estado ERROR del servidor termina con la clave de su código', async () => {
    const consultar = consultarSerie([{ id: 'e1', estado: 'ERROR', codigo: 'LENTO' }])
    const r = await esperarFondoBlanco(consultar, pausaFalsa)
    expect(r).toEqual({ tipo: 'error', clave: 'fondoBlancoNoDisponible' })
  })

  it('se cancela tras la espera y no vuelve a consultar', async () => {
    const consultar = consultarSerie([PROCESANDO, LISTO])
    let cancelada = false
    const pausa = vi.fn(async () => {
      cancelada = true
    })
    const r = await esperarFondoBlanco(consultar, pausa, { cancelado: () => cancelada })
    expect(r).toEqual({ tipo: 'cancelado' })
    expect(consultar).not.toHaveBeenCalled()
  })

  it('se cancela mientras consultar está en vuelo y no consulta de nuevo', async () => {
    let cancelada = false
    const consultar = vi.fn(async (): Promise<Estado> => {
      cancelada = true
      return PROCESANDO
    })
    const r = await esperarFondoBlanco(consultar, pausaFalsa, { cancelado: () => cancelada })
    expect(r).toEqual({ tipo: 'cancelado' })
    expect(consultar).toHaveBeenCalledTimes(1)
  })

  it('al agotar el tope de intentos termina con fondoBlancoNoDisponible', async () => {
    const consultar = consultarSerie([PROCESANDO])
    const pausa = vi.fn(() => Promise.resolve())
    const r = await esperarFondoBlanco(consultar, pausa, { intentos: 3 })
    expect(r).toEqual({ tipo: 'error', clave: 'fondoBlancoNoDisponible' })
    expect(consultar).toHaveBeenCalledTimes(3)
    expect(pausa).toHaveBeenCalledTimes(3)
  })
})
