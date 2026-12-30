import { describe, expect, it } from 'vitest'
import {
  actualizarPedidosConocidos, debePedirPedidos, debeRefrescarAlVolver, mezclarRemotos, remotosVisibles, SIN_REMOTOS,
  type DatosRemotos, type PedidosConocidos,
} from './guiaTiendaCarga'

const SEGUNDO = 1000
const MINUTO = 60 * SEGUNDO

describe('debeRefrescarAlVolver', () => {
  it('no refresca si la carga anterior sigue en curso', () => {
    expect(debeRefrescarAlVolver({ cargaEnCurso: true, ultimaCarga: null, ahora: MINUTO })).toBe(false)
  })

  it('refresca si nunca se ha cargado', () => {
    expect(debeRefrescarAlVolver({ cargaEnCurso: false, ultimaCarga: null, ahora: MINUTO })).toBe(true)
  })

  it('no refresca antes de 30 segundos desde la última carga', () => {
    expect(debeRefrescarAlVolver({ cargaEnCurso: false, ultimaCarga: MINUTO, ahora: MINUTO + 29 * SEGUNDO })).toBe(false)
  })

  it('refresca al cumplir 30 segundos desde la última carga', () => {
    expect(debeRefrescarAlVolver({ cargaEnCurso: false, ultimaCarga: MINUTO, ahora: MINUTO + 30 * SEGUNDO })).toBe(true)
  })
})

describe('debePedirPedidos', () => {
  it('sin negocio no pide pedidos', () => {
    expect(debePedirPedidos({}, null)).toBe(false)
  })

  it('pide la primera vez y ya no pide cuando se sabe que hay pedidos', () => {
    const sinNada: PedidosConocidos = {}
    expect(debePedirPedidos(sinNada, 7)).toBe(true)
    const conPedidos = actualizarPedidosConocidos(sinNada, 7, { tienePedidos: true })
    expect(debePedirPedidos(conPedidos, 7)).toBe(false)
  })

  it('un negocio sin pedidos se vuelve a preguntar: puede llegar el primero', () => {
    const conocidos = actualizarPedidosConocidos({}, 7, { tienePedidos: false })
    expect(debePedirPedidos(conocidos, 7)).toBe(true)
  })

  it('la memoria es por negocio: otro negocio se consulta', () => {
    const conocidos = actualizarPedidosConocidos({}, 7, { tienePedidos: true })
    expect(debePedirPedidos(conocidos, 9)).toBe(true)
  })
})

describe('mezclarRemotos', () => {
  it('sin previo devuelve lo nuevo', () => {
    expect(mezclarRemotos(null, { metodosCobro: 1 })).toEqual({ metodosCobro: 1 })
  })

  it('un paso que falló no desmarca lo que ya se sabía', () => {
    const previo: DatosRemotos = { bodegasConDireccion: 1, metodosCobro: 2 }
    expect(mezclarRemotos(previo, { bodegasConDireccion: 1 })).toEqual({ bodegasConDireccion: 1, metodosCobro: 2 })
  })

  it('un paso exitoso sobrescribe el valor anterior', () => {
    const previo: DatosRemotos = { bodegasConDireccion: 1 }
    expect(mezclarRemotos(previo, { bodegasConDireccion: 3, tienePedidos: true }))
      .toEqual({ bodegasConDireccion: 3, tienePedidos: true })
  })

  it('no muta lo guardado anteriormente', () => {
    const previo: DatosRemotos = { metodosCobro: 1 }
    mezclarRemotos(previo, { metodosCobro: 5 })
    expect(previo).toEqual({ metodosCobro: 1 })
  })
})

describe('remotosVisibles', () => {
  const datos: DatosRemotos = { contacto: '8888-0000' }

  it('muestra los datos solo si son del negocio actual', () => {
    expect(remotosVisibles(7, { empresaId: 7, datos })).toEqual(datos)
  })

  it('no muestra nada del negocio anterior mientras carga el nuevo', () => {
    expect(remotosVisibles(9, { empresaId: 7, datos })).toEqual({})
  })

  it('sin negocio no muestra nada', () => {
    expect(remotosVisibles(null, { empresaId: 7, datos })).toEqual({})
    expect(remotosVisibles(7, null)).toEqual({})
  })

  it('sin datos devuelve siempre la misma referencia (no invalida el useMemo)', () => {
    expect(remotosVisibles(9, { empresaId: 7, datos })).toBe(SIN_REMOTOS)
    expect(remotosVisibles(null, { empresaId: 7, datos })).toBe(SIN_REMOTOS)
    expect(remotosVisibles(9, null)).toBe(SIN_REMOTOS)
    expect(remotosVisibles(9, { empresaId: 7, datos })).toBe(remotosVisibles(null, null))
  })
})
