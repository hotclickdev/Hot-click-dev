import { describe, expect, it } from 'vitest'
import {
  TIPOS_METODO_COBRO,
  decidirFuenteMetodosCobro,
  mascaraDesdeDato,
  validarDatoMetodo,
} from './metodosCobroDatos'

describe('TIPOS_METODO_COBRO', () => {
  it('el alta solo ofrece SINPE e IBAN', () => {
    expect(TIPOS_METODO_COBRO.map((t) => t.tipo)).toEqual(['sinpe', 'iban'])
  })
})

describe('decidirFuenteMetodosCobro', () => {
  it('usa API cuando la petición ok (lista vacía = prod, no demo)', () => {
    const r = decidirFuenteMetodosCobro({ ok: true, data: [] })
    expect(r.fuente).toBe('api')
    expect(r.metodos).toEqual([])
  })

  it('mapea métodos válidos de la API y descarta basura', () => {
    const r = decidirFuenteMetodosCobro({
      ok: true,
      data: [
        {
          id: 7,
          tipo: 'sinpe',
          nombre: 'SINPE Móvil',
          mascara: '••••-0000',
          nota: 'ok',
          predeterminado: true,
        },
        { id: 'malo' },
      ],
    })
    expect(r.fuente).toBe('api')
    expect(r.metodos).toHaveLength(1)
    expect(r.metodos[0]).toMatchObject({ id: '7', tipo: 'sinpe', predeterminado: true })
  })

  it('respuesta ok no-array → API vacío (no cae a demo)', () => {
    const r = decidirFuenteMetodosCobro({ ok: true, data: { error: 'x' } })
    expect(r.fuente).toBe('api')
    expect(r.metodos).toEqual([])
  })

  it('H-75: 403 (miembro que no es el dueño) → sin-acceso y sin cuentas de ejemplo', () => {
    const r = decidirFuenteMetodosCobro({ ok: false, status: 403 })
    expect(r.fuente).toBe('sin-acceso')
    expect(r.metodos).toEqual([])
  })

  it('H-75: 401 → sin-acceso', () => {
    expect(decidirFuenteMetodosCobro({ ok: false, status: 401 }).fuente).toBe('sin-acceso')
  })

  it('H-75: otro fallo (red, 500) → error y lista vacía, nunca demo', () => {
    for (const status of [undefined, 500, 502]) {
      const r = decidirFuenteMetodosCobro({ ok: false, status })
      expect(r.fuente).toBe('error')
      expect(r.metodos).toEqual([])
    }
  })
})

describe('validarDatoMetodo', () => {
  it('exige 8 dígitos en SINPE', () => {
    expect(validarDatoMetodo('sinpe', '8888')).toMatch(/8 dígitos/)
    expect(validarDatoMetodo('sinpe', '00000006')).toBeNull()
  })
})

describe('mascaraDesdeDato', () => {
  it('enmascara SINPE e IBAN sin mostrar el número completo', () => {
    expect(mascaraDesdeDato('sinpe', '00000000')).toBe('••••-0000')
    expect(mascaraDesdeDato('iban', 'CR21000012344521')).toContain('****')
  })
})
