import { describe, expect, it } from 'vitest'
import { avisoLista, leerFiscal, textoFiscal } from './negociosFiscal'

describe('fiscal en la lista de tiendas (admin)', () => {
  it('lee la respuesta fiscal, directa o envuelta', () => {
    const directa = leerFiscal([{ empresaId: 7, verifAuto: 'COINCIDE', cedulaDuplicada: false }])
    expect(directa.get('7')).toEqual({ verif: 'COINCIDE', duplicada: false })
    const envuelta = leerFiscal({ data: [{ empresaId: '8', verifAuto: 'NO_COINCIDE', cedulaDuplicada: true }, { empresaId: 9 }] })
    expect(envuelta.get('8')).toEqual({ verif: 'NO_COINCIDE', duplicada: true })
    expect(envuelta.get('9')).toEqual({ verif: null, duplicada: false })
    expect(leerFiscal('no').size).toBe(0)
  })

  it('ignora elementos nulos o sin empresaId', () => {
    const mapa = leerFiscal([null, undefined, { verifAuto: 'COINCIDE' }, { empresaId: 12, verifAuto: 'NO_COINCIDE' }])
    expect(mapa.size).toBe(1)
    expect(mapa.get('12')).toEqual({ verif: 'NO_COINCIDE', duplicada: false })
    expect(mapa.has('undefined')).toBe(false)
  })

  it('el botón nunca dice 0 por fallo: carga …, listo cuenta, error —', () => {
    expect(textoFiscal('carga', 0)).toBe('…')
    expect(textoFiscal('listo', 0)).toBe('0')
    expect(textoFiscal('listo', 3)).toBe('3')
    expect(textoFiscal('error', 0)).toBe('—')
    expect(textoFiscal('error', 3)).toBe('—')
  })

  it('qué aviso toca: carga, listo y error del filtro fiscal', () => {
    const base = { estadoLista: 'listo' as const, soloFiscal: true, visibles: 3, consulta: '' }
    expect(avisoLista({ ...base, estadoFiscal: 'carga' })).toBe('fiscal')
    expect(avisoLista({ ...base, estadoFiscal: 'listo', visibles: 3 })).toBe('sin-aviso')
    expect(avisoLista({ ...base, estadoFiscal: 'listo', visibles: 0 })).toBe('vacio')
    expect(avisoLista({ ...base, estadoFiscal: 'error', visibles: 0 })).toBe('fiscal')
    expect(avisoLista({ ...base, estadoFiscal: 'error', visibles: 3 })).toBe('fiscal')
  })

  it('sin el filtro fiscal, el vacío distingue búsqueda', () => {
    const base = { estadoLista: 'listo' as const, estadoFiscal: 'listo' as const, soloFiscal: false, visibles: 0 }
    expect(avisoLista({ ...base, consulta: 'café' })).toBe('vacio-busqueda')
    expect(avisoLista({ ...base, consulta: '   ' })).toBe('vacio')
    expect(avisoLista({ ...base, visibles: 1, consulta: 'café' })).toBe('sin-aviso')
  })

  it('la lista carga o falla por su lado', () => {
    const base = { estadoFiscal: 'listo' as const, soloFiscal: false, visibles: 0, consulta: '' }
    expect(avisoLista({ ...base, estadoLista: 'carga' })).toBe('carga')
    expect(avisoLista({ ...base, estadoLista: 'error' })).toBe('error')
  })
})
