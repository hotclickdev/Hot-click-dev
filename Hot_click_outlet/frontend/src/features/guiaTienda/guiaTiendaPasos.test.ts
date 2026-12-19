import { describe, expect, it } from 'vitest'
import {
  construirGuiaTienda, claveStorageGuia, guardarPrefGuia, leerPrefGuia, PREF_GUIA_INICIAL, segmentoDestino,
  type CtxGuiaTienda,
} from './guiaTiendaPasos'

const TODO: CtxGuiaTienda = {
  empresaId: 7, estadoEmpresa: 'ACTIVO', visibilidadPublica: true, estadoPlan: 'ACTIVO', planPanel: 'pyme',
  nombreComercial: 'Mi tienda', contacto: '8888-0000', categoria: 'Ropa',
  totalProductos: 3, maxProductos: 15, bodegasConDireccion: 1, metodosCobro: 1, usuarios: 1, maxUsuarios: 5,
}

const estados = (ctx: CtxGuiaTienda) => Object.fromEntries(construirGuiaTienda(ctx).pasos.map((p) => [p.id, p.estado]))

describe('construirGuiaTienda', () => {
  it('tiene 8 pasos obligatorios y 2 opcionales', () => {
    const g = construirGuiaTienda(TODO)
    expect(g.obligatorios).toHaveLength(8)
    expect(g.pasos.filter((p) => p.opcional).map((p) => p.id)).toEqual(['equipo', 'venta'])
  })

  it('orden de los 8 obligatorios y 2 opcionales', () => {
    expect(construirGuiaTienda(TODO).pasos.map((p) => p.id)).toEqual(
      ['negocio', 'aprobacion', 'plan', 'datos', 'entrega', 'producto', 'cobro', 'publicar', 'equipo', 'venta'],
    )
  })

  it('producto sale bloqueado hasta tener bodega y se desbloquea solo', () => {
    const sin = construirGuiaTienda({ ...TODO, totalProductos: 0, bodegasConDireccion: 0, visibilidadPublica: false })
    const producto = sin.pasos.find((p) => p.id === 'producto')
    expect(producto?.estado).toBe('bloqueado')
    expect(producto?.bloqueo).toBe('productoSinBodega')
    expect(sin.siguiente?.id).toBe('entrega')
    const con = construirGuiaTienda({ ...TODO, totalProductos: 0, bodegasConDireccion: 1, visibilidadPublica: false })
    expect(con.pasos.find((p) => p.id === 'producto')?.estado).toBe('siguiente')
    expect(con.pasos.find((p) => p.id === 'producto')?.bloqueo).toBeUndefined()
  })

  it('sin aprobación ni plan activo el servidor deja preparar: producto, datos y bodega NO se bloquean', () => {
    const g = construirGuiaTienda({
      empresaId: 7, estadoEmpresa: 'PENDIENTE_APROBACION', estadoPlan: 'REQUIERE_MEMBRESIA', planPanel: 'pyme', bodegasConDireccion: 1,
    })
    for (const id of ['datos', 'entrega', 'producto', 'cobro'] as const) {
      expect(g.pasos.find((p) => p.id === id)?.estado).not.toBe('bloqueado')
    }
    expect(g.pasos.find((p) => p.id === 'publicar')?.estado).toBe('bloqueado')
  })

  it('producto ya subido no aparece bloqueado aunque falte la bodega', () => {
    const p = construirGuiaTienda({ ...TODO, bodegasConDireccion: 0 }).pasos.find((x) => x.id === 'producto')
    expect(p?.estado).toBe('hecho')
    expect(p?.bloqueo).toBeUndefined()
  })

  it('primera venta (opcional) bloqueada sin plan activo o sin producto', () => {
    const venta = (ctx: CtxGuiaTienda) => construirGuiaTienda(ctx).pasos.find((p) => p.id === 'venta')
    expect(venta({ ...TODO, estadoPlan: 'REQUIERE_MEMBRESIA' })?.bloqueo).toBe('ventaSinPlan')
    expect(venta({ ...TODO, totalProductos: 0 })?.bloqueo).toBe('ventaSinProducto')
    expect(venta(TODO)?.bloqueo).toBeUndefined()
    expect(venta({ ...TODO, tienePedidos: true })?.estado).toBe('hecho')
  })

  it('negocio recién creado: 1 de 8, aprobación pendiente e informativa', () => {
    const g = construirGuiaTienda({ empresaId: 7, estadoEmpresa: 'PENDIENTE_APROBACION', visibilidadPublica: false, estadoPlan: 'ACTIVO', planPanel: 'emprendedor' })
    expect(g.hechos).toBe(2) // negocio + plan (sin membresía pendiente)
    expect(g.completa).toBe(false)
    const aprobacion = g.pasos.find((p) => p.id === 'aprobacion')
    expect(aprobacion?.estado).toBe('pendiente')
    expect(aprobacion?.nota).toBe('pendienteAprobacion')
    // la aprobación no se puede accionar: el siguiente es otro paso
    expect(g.siguiente?.id).toBe('datos')
  })

  it('todo listo: 8 de 8, 100 % y sin siguiente', () => {
    const g = construirGuiaTienda(TODO)
    expect(g.hechos).toBe(8)
    expect(g.porcentaje).toBe(100)
    expect(g.completa).toBe(true)
    expect(g.siguiente).toBeNull()
  })

  it('porcentaje redondeado sobre 8', () => {
    const g = construirGuiaTienda({ ...TODO, visibilidadPublica: false, metodosCobro: 0, bodegasConDireccion: 0 })
    expect(g.hechos).toBe(5)
    expect(g.porcentaje).toBe(63)
  })

  it('publicar bloqueado: primero falta producto, luego aprobación, luego membresía', () => {
    const base = { ...TODO, visibilidadPublica: false }
    expect(construirGuiaTienda({ ...base, totalProductos: 0 }).pasos.find((p) => p.id === 'publicar')?.bloqueo).toBe('publicarSinProducto')
    expect(construirGuiaTienda({ ...base, estadoEmpresa: 'PENDIENTE_APROBACION' }).pasos.find((p) => p.id === 'publicar')?.bloqueo).toBe('publicarSinAprobacion')
    expect(construirGuiaTienda({ ...base, estadoPlan: 'REQUIERE_MEMBRESIA' }).pasos.find((p) => p.id === 'publicar')?.bloqueo).toBe('membresiaSinPagar')
    const libre = construirGuiaTienda(base)
    expect(libre.pasos.find((p) => p.id === 'publicar')?.bloqueo).toBeUndefined()
    expect(libre.siguiente?.id).toBe('publicar')
  })

  it('la cuenta de cobro es recomendada y NO bloquea publicar', () => {
    const g = construirGuiaTienda({ ...TODO, visibilidadPublica: false, metodosCobro: 0 })
    const cobro = g.pasos.find((p) => p.id === 'cobro')
    expect(cobro?.recomendado).toBe(true)
    expect(cobro?.nota).toBe('cobroNoBloquea')
    expect(cobro?.bloqueo).toBeUndefined()
    expect(g.pasos.find((p) => p.id === 'publicar')?.bloqueo).toBeUndefined()
  })

  it('cuenta de cobro en revisión cuenta como hecha y lo avisa', () => {
    const cobro = construirGuiaTienda({ ...TODO, metodoCobroEnRevision: true }).pasos.find((p) => p.id === 'cobro')
    expect(cobro?.estado).toBe('hecho')
    expect(cobro?.nota).toBe('cobroEnRevision')
  })

  it('negocio rechazado o suspendido deja la nota correspondiente', () => {
    expect(construirGuiaTienda({ ...TODO, estadoEmpresa: 'RECHAZADO' }).pasos.find((p) => p.id === 'aprobacion')?.nota).toBe('rechazado')
    expect(construirGuiaTienda({ ...TODO, estadoEmpresa: 'SUSPENDIDO' }).pasos.find((p) => p.id === 'aprobacion')?.nota).toBe('suspendido')
  })

  it('membresía sin pagar: paso plan pendiente con nota, y publicar bloqueado', () => {
    const g = construirGuiaTienda({ ...TODO, estadoPlan: 'REQUIERE_MEMBRESIA', visibilidadPublica: false })
    expect(g.pasos.find((p) => p.id === 'plan')?.estado).toBe('siguiente')
    expect(g.pasos.find((p) => p.id === 'plan')?.nota).toBe('membresia')
    expect(g.pasos.find((p) => p.id === 'publicar')?.estado).toBe('bloqueado')
  })

  it('datos del negocio exige nombre, contacto y categoría', () => {
    expect(estados({ ...TODO, categoria: '  ' }).datos).not.toBe('hecho')
    expect(estados({ ...TODO, contacto: null }).datos).not.toBe('hecho')
    expect(estados({ ...TODO, nombreComercial: '' }).datos).not.toBe('hecho')
    expect(estados(TODO).datos).toBe('hecho')
  })

  it('productos: muestra el uso del plan y avisa el tope', () => {
    const p = construirGuiaTienda({ ...TODO, totalProductos: 15 }).pasos.find((x) => x.id === 'producto')
    expect(p?.uso).toEqual({ actual: 15, max: 15 })
    expect(p?.nota).toBe('topeProductos')
    expect(construirGuiaTienda({ ...TODO, maxProductos: -1 }).pasos.find((x) => x.id === 'producto')?.uso).toBeUndefined()
  })

  it('el Emprendedor no tiene el paso de equipo', () => {
    const ids = construirGuiaTienda({ ...TODO, planPanel: 'emprendedor' }).pasos.map((p) => p.id)
    expect(ids).not.toContain('equipo')
    expect(ids).toContain('venta')
  })

  it('los opcionales no cuentan para el progreso', () => {
    const g = construirGuiaTienda({ ...TODO, usuarios: 3, tienePedidos: true })
    expect(g.pasos.filter((p) => p.opcional).every((p) => p.estado === 'hecho')).toBe(true)
    expect(g.total).toBe(8)
    expect(construirGuiaTienda({ ...TODO, metodosCobro: 0 }).hechos).toBe(7)
  })

  it('datos sin cargar no cuentan como hechos', () => {
    const g = construirGuiaTienda({})
    expect(g.hechos).toBe(0)
    expect(g.porcentaje).toBe(0)
  })
})

describe('preferencia local de la guía', () => {
  function memoria() {
    const m = new Map<string, string>()
    return { getItem: (k: string) => m.get(k) ?? null, setItem: (k: string, v: string) => { m.set(k, v) } }
  }

  it('guarda y lee por negocio', () => {
    const s = memoria()
    guardarPrefGuia(s, 1, { oculta: true, colapsada: false })
    expect(leerPrefGuia(s, 1)).toEqual({ oculta: true, colapsada: false })
    expect(leerPrefGuia(s, 2)).toEqual(PREF_GUIA_INICIAL)
    expect(claveStorageGuia(1)).not.toBe(claveStorageGuia(2))
  })

  it('tolera datos dañados y falta de storage', () => {
    expect(leerPrefGuia({ getItem: () => '{no json' }, 1)).toEqual(PREF_GUIA_INICIAL)
    expect(leerPrefGuia(null, 1)).toEqual(PREF_GUIA_INICIAL)
    expect(() => guardarPrefGuia({ setItem: () => { throw new Error('lleno') } }, 1, PREF_GUIA_INICIAL)).not.toThrow()
  })
})

describe('segmentoDestino', () => {
  it('el Emprendedor usa opciones/ y los demás planes rutas directas', () => {
    expect(segmentoDestino('cobro', 'emprendedor')).toBe('opciones/cobro')
    expect(segmentoDestino('cobro', 'pyme')).toBe('cobro')
    expect(segmentoDestino('plan', 'negocioPlus')).toBe('plan')
    expect(segmentoDestino('productoNuevo', 'emprendedor')).toBe('productos/nuevo')
    expect(segmentoDestino('tienda', 'emprendedor')).toBe('tienda')
  })
})
