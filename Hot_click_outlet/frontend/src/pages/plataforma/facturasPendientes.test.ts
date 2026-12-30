import { afterEach, describe, expect, it } from 'vitest'
import type { AxiosAdapter } from 'axios'
import api from '@/services/api'
import { facturaNegocioService, facturasPendientes } from '@/services/facturaNegocioService'
import { textoCierre } from '@/utils/facturaNegocio'

/** La respuesta pasa por el interceptor real de `services/api.ts` (ResponseDTO → datos), como en adminPantallas. */
const servidor = (datos: unknown): AxiosAdapter => (config) => Promise.resolve({
  status: 200,
  statusText: 'OK',
  data: { success: true, message: 'OK', data: datos, timestamp: '2026-12-16T09:00:00' },
  headers: {},
  config,
})

afterEach(() => { delete api.defaults.adapter })

describe('Facturas pendientes por negocio (ADMIN)', () => {
  it('lee los negocios y el resumen del trimestre que manda el servidor', async () => {
    api.defaults.adapter = servidor({
      negocios: [{ empresaId: 5, nombreNegocio: 'Casa Luna', facturas: 2, vencidas: 1, montoCrc: 113000,
        ivaEstimadoCrc: 13000, limiteMasAntiguo: '2026-12-07', recordatorios: 2 }],
      trimestre: { desde: '2026-10-01', hasta: '2026-12-31', diasParaCierre: 15, facturasFaltantes: 3, negocios: 2,
        montoSinFacturarCrc: 226000, ivaSinRespaldarCrc: 26000 },
      intervaloDias: 7,
      maxRecordatorios: 4,
    })
    const d = facturasPendientes(await facturaNegocioService.pendientes())
    expect(d.negocios[0].nombreNegocio).toBe('Casa Luna')
    expect(d.trimestre?.ivaSinRespaldarCrc).toBe(26000)
    expect(d.maxRecordatorios).toBe(4)
  })

  it('sin datos devuelve una lista vacía (la tabla no se queda cargando)', async () => {
    api.defaults.adapter = servidor(null)
    const d = facturasPendientes(await facturaNegocioService.pendientes())
    expect(d).toEqual({ negocios: [], trimestre: null, intervaloDias: 7, maxRecordatorios: 4 })
  })

  it('días para el cierre del trimestre', () => {
    expect(textoCierre(0)).toBe('Cierra hoy')
    expect(textoCierre(1)).toBe('Cierra mañana')
    expect(textoCierre(15)).toBe('Cierra en 15 días')
  })
})
