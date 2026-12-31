// @vitest-environment happy-dom
import { createElement } from 'react'
import { cleanup, render, screen, waitFor } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { AvisoComisionReal } from './AvisoComisionReal'

const miEstado = vi.fn()
vi.mock('@/services/fiscalService', () => ({ fiscalService: { miEstado: () => miEstado() } }))

/** Lo que responde GET /api/empresa/fiscal; los porcentajes los calcula el servidor. */
const respuesta = (verificado: boolean, extra: number) => ({
  data: {
    data: {
      situacionFiscal: 'REGIMEN_SIMPLIFICADO',
      fiscalVerificado: verificado,
      comisionPlanPct: 10,
      comisionExtraPct: extra,
      comisionEfectivaPct: 10 + extra,
    },
  },
})

afterEach(() => { cleanup(); miEstado.mockReset() })

describe('comisión real antes de vender', () => {
  it('Régimen Simplificado sin verificar: muestra el 23 % que se cobra, no solo el 10 % del plan', async () => {
    miEstado.mockResolvedValue(respuesta(false, 13))
    render(createElement(AvisoComisionReal))

    const aviso = await screen.findByRole('note')
    expect(aviso.textContent).toContain('Hoy se te cobra 23 % por venta')
    expect(aviso.textContent).toContain('10 % de tu plan más 13 % de extra')
  })

  it('verificado (sin extra): no hay aviso', async () => {
    miEstado.mockResolvedValue(respuesta(true, 0))
    render(createElement(AvisoComisionReal))

    await waitFor(() => expect(miEstado).toHaveBeenCalled())
    expect(screen.queryByRole('note')).toBeNull()
  })

  it('si el servidor responde 403 (equipo) no inventa un porcentaje', async () => {
    miEstado.mockRejectedValue({ response: { status: 403 } })
    render(createElement(AvisoComisionReal))

    await waitFor(() => expect(miEstado).toHaveBeenCalled())
    expect(screen.queryByRole('note')).toBeNull()
  })
})
