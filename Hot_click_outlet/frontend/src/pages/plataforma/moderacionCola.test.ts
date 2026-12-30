import { describe, expect, it } from 'vitest'
import { chipColas, chipGrupo, resumenColas, soloPendientes } from './moderacionCola'
import type { Fila } from './normalizar'

const fila = (estado: unknown): Fila => ({ id: 1, estado })

describe('soloPendientes', () => {
  it('deja solo los PENDIENTE; aprobados y rechazados no aparecen en la cola', () => {
    const filas = [fila('PENDIENTE'), fila('APROBADO'), fila('RECHAZADO'), fila('PENDIENTE')]
    expect(soloPendientes(filas)).toEqual([fila('PENDIENTE'), fila('PENDIENTE')])
  })
  it('no distingue mayúsculas y suelta filas sin estado', () => {
    expect(soloPendientes([fila('pendiente')])).toEqual([fila('pendiente')])
    expect(soloPendientes([fila(null), fila(undefined), fila('')])).toEqual([])
  })
  it('tolera listas malformadas', () => {
    expect(soloPendientes([])).toEqual([])
    // estado con tipos inesperados: número, booleano, objeto y array no son PENDIENTE.
    expect(soloPendientes([fila(123), fila(true), fila({ estado: 'PENDIENTE' }), fila(['PENDIENTE'])])).toEqual([])
  })
})

describe('resumenColas', () => {
  it('suma las filas y detecta algún fallo', () => {
    const grupos = [
      { titulo: 'Negocios', filas: [fila('PENDIENTE')], fallo: false },
      { titulo: 'Testimonios', filas: [], fallo: true },
    ]
    expect(resumenColas(grupos)).toEqual({ total: 1, algunaFalla: true })
  })
  it('sin filas ni fallos queda al día', () => {
    expect(resumenColas([{ titulo: 'Ofertas', filas: [], fallo: false }])).toEqual({ total: 0, algunaFalla: false })
  })
})

describe('chipGrupo', () => {
  it('un grupo que falló no dice «Al día»', () => {
    expect(chipGrupo({ titulo: 'Testimonios', filas: [], fallo: true })).toEqual({ texto: 'Error', tono: 'alerta' })
  })
  it('con filas pide revisar; vacía y sin fallo está al día', () => {
    expect(chipGrupo({ titulo: 'Negocios', filas: [fila('PENDIENTE')], fallo: false })).toEqual({ texto: 'Revisar', tono: 'alerta' })
    expect(chipGrupo({ titulo: 'Ofertas', filas: [], fallo: false })).toEqual({ texto: 'Al día', tono: 'ok' })
  })
})

describe('chipColas', () => {
  it('con algún fallo no dice «Al día» aunque la cola esté vacía', () => {
    expect(chipColas(0, true)).toEqual({ texto: 'Fallo al cargar', tono: 'alerta' })
  })
  it('cuenta lo que espera o queda al día', () => {
    expect(chipColas(3, false)).toEqual({ texto: '3 en espera', tono: 'alerta' })
    expect(chipColas(0, false)).toEqual({ texto: 'Al día', tono: 'ok' })
  })
})
