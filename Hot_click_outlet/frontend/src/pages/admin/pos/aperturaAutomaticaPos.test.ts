import { describe, expect, it, vi } from 'vitest'
import { asegurarTurnoPos, abrirTurnoAutomaticoPos, MONTO_APERTURA_AUTOMATICA } from './aperturaAutomaticaPos'

const sobre = (data: unknown) => ({ success: true, data })

describe('caja: apertura automática sin preguntar el monto', () => {
  it('si ya hay turno no abre otro', async () => {
    const abrirCaja = vi.fn()
    const turno = await asegurarTurnoPos({ getCajaActiva: async () => sobre({ id: 4 }), abrirCaja })
    expect(turno).toEqual({ id: 4 })
    expect(abrirCaja).not.toHaveBeenCalled()
  })

  it('sin turno abre uno solo, con monto 0', async () => {
    const abrirCaja = vi.fn(async () => sobre({ id: 9, montoInicial: 0 }))
    const turno = await asegurarTurnoPos({ getCajaActiva: async () => sobre(null), abrirCaja })
    expect(turno).toEqual({ id: 9, montoInicial: 0 })
    expect(abrirCaja).toHaveBeenCalledTimes(1)
    expect(abrirCaja).toHaveBeenCalledWith({ montoInicial: MONTO_APERTURA_AUTOMATICA })
    expect(MONTO_APERTURA_AUTOMATICA).toBe(0)
  })

  it('si el servidor no devuelve turno, devuelve null (la pantalla ofrece reintentar)', async () => {
    expect(await abrirTurnoAutomaticoPos({ abrirCaja: async () => sobre(null) })).toBeNull()
  })

  it('si abrir falla, el error sube a quien llama', async () => {
    const error = new Error('límite de plan')
    await expect(asegurarTurnoPos({
      getCajaActiva: async () => sobre(null),
      abrirCaja: async () => { throw error },
    })).rejects.toBe(error)
  })
})
