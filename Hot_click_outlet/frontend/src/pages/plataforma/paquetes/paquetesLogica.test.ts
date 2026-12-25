import { describe, expect, it } from 'vitest'
import {
  CREAR_VACIO, LINEA_VACIA, accionesPermitidas, cuerpoCrear, cuerpoLinea, destinoPaquete, filtrarPaquetes, formDeLinea,
  lineasEnConflicto, paquetesSeguros, stockCalculado, validarCrear, validarLinea, valorVentaCalculado,
} from './paquetesLogica'
import type { PaqueteInventario } from '@/services/inventarioPaqueteService'

const paquete = (id: number, estado: string): PaqueteInventario => ({ id, codigo: `PKG-${id}`, estado, totalLineas: 0 })

describe('paquetes de inventario: lógica', () => {
  it('el stock calculado suma las líneas e ignora valores raros', () => {
    expect(stockCalculado([{ stock: 3 }, { stock: 4 }])).toBe(7)
    expect(stockCalculado([{ stock: -2 }, { stock: Number.NaN }, { stock: 2.9 }])).toBe(2)
    expect(stockCalculado(undefined)).toBe(0)
  })

  it('el valor de venta es precio por stock', () => {
    expect(valorVentaCalculado([{ stock: 2, precioVenta: 1500 }, { stock: 1, precioVenta: 500 }])).toBe(3500)
    expect(valorVentaCalculado(null)).toBe(0)
  })

  it('cuenta las líneas en conflicto', () => {
    expect(lineasEnConflicto([{ estado: 'LISTO' }, { estado: 'conflicto' }])).toBe(1)
  })

  it('filtra por estado y «todos» devuelve la lista completa', () => {
    const lista = [paquete(1, 'ABIERTO'), paquete(2, 'CERRADO'), paquete(3, 'ASIGNADO')]
    expect(filtrarPaquetes(lista, 'todos')).toHaveLength(3)
    expect(filtrarPaquetes(lista, 'CERRADO').map((p) => p.id)).toEqual([2])
  })

  it('las acciones dependen del estado: abierto cierra y edita, cerrado reabre, asignado no cambia', () => {
    expect(accionesPermitidas('ABIERTO')).toEqual({ editar: true, cerrar: true, reabrir: false })
    expect(accionesPermitidas('CERRADO')).toEqual({ editar: false, cerrar: false, reabrir: true })
    expect(accionesPermitidas('ASIGNADO')).toEqual({ editar: false, cerrar: false, reabrir: false })
    expect(accionesPermitidas('XYZ')).toEqual({ editar: false, cerrar: false, reabrir: false })
  })

  it('crear exige empresa o nombre temporal y respeta los topes', () => {
    expect(validarCrear(CREAR_VACIO)).toBe('destino')
    expect(validarCrear({ ...CREAR_VACIO, nombreNegocioTemporal: '  Tienda Sol ' })).toBeNull()
    expect(validarCrear({ ...CREAR_VACIO, empresaId: '12' })).toBeNull()
    expect(validarCrear({ ...CREAR_VACIO, empresaId: 'abc' })).toBe('empresaId')
    expect(validarCrear({ ...CREAR_VACIO, empresaId: '0' })).toBe('empresaId')
    expect(validarCrear({ ...CREAR_VACIO, nombreNegocioTemporal: 'x'.repeat(201) })).toBe('nombreLargo')
    expect(validarCrear({ ...CREAR_VACIO, nombreNegocioTemporal: 'a', notas: 'n'.repeat(2001) })).toBe('notasLargas')
  })

  it('el cuerpo de crear omite lo vacío y recorta espacios', () => {
    expect(cuerpoCrear({ empresaId: '', nombreNegocioTemporal: ' Sol ', notas: ' ' })).toEqual({ nombreNegocioTemporal: 'Sol' })
    expect(cuerpoCrear({ empresaId: '9', nombreNegocioTemporal: '', notas: 'ok' })).toEqual({ empresaId: 9, notas: 'ok' })
  })

  it('valida la línea como el servidor', () => {
    expect(validarLinea(LINEA_VACIA)).toBe('nombre')
    expect(validarLinea({ ...LINEA_VACIA, nombre: 'Café' })).toBeNull()
    expect(validarLinea({ ...LINEA_VACIA, nombre: 'Café', precioVenta: '0' })).toBe('precioVenta')
    expect(validarLinea({ ...LINEA_VACIA, nombre: 'Café', precioCompra: '-1' })).toBe('precioCompra')
    expect(validarLinea({ ...LINEA_VACIA, nombre: 'Café', stock: '1.5' })).toBe('stock')
    expect(validarLinea({ ...LINEA_VACIA, nombre: 'Café', barcode: '1'.repeat(51) })).toBe('barcodeLargo')
  })

  it('arma el cuerpo de la línea con números', () => {
    expect(cuerpoLinea({ nombre: ' Café ', barcode: '', sku: 'S1', precioCompra: '800', precioVenta: '1500', stock: '6' }))
      .toEqual({ nombre: 'Café', sku: 'S1', precioCompra: 800, precioVenta: 1500, stock: 6 })
  })

  it('al editar conserva marca, categoría e imagen, que el PUT borraría si no viajan', () => {
    const original = {
      id: 5, nombre: 'Café', precioCompra: 1, precioVenta: 2, stock: 3, estado: 'LISTO',
      marcaTexto: 'Sol', categoriaTexto: 'Abarrotes', imagenUrl: 'https://img.test/a.webp',
    }
    expect(cuerpoLinea({ ...formDeLinea(original), stock: '9' }, original)).toEqual({
      nombre: 'Café', precioCompra: 1, precioVenta: 2, stock: 9,
      marcaTexto: 'Sol', categoriaTexto: 'Abarrotes', imagenUrl: 'https://img.test/a.webp',
    })
  })

  it('el destino prefiere el negocio y cae al nombre temporal', () => {
    expect(destinoPaquete({ empresaNombre: 'Taller Sol', nombreNegocioTemporal: 'x' })).toBe('Taller Sol')
    expect(destinoPaquete({ empresaNombre: null, nombreNegocioTemporal: ' Tienda ' })).toBe('Tienda')
  })

  it('descarta respuestas que no son paquetes', () => {
    expect(paquetesSeguros(null)).toEqual([])
    expect(paquetesSeguros([{ id: 1 }, null, { id: 'x' }, 4])).toEqual([{ id: 1 }])
  })
})
