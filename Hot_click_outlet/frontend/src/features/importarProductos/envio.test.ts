import { describe, expect, it, vi } from 'vitest'
import { cuerpoBulk } from './importarApi'
import {
  apartarExistentes, conciliar, importarEnLotes, leerErroresDeFila,
  type ApiImportacion, type FilaEnvio, type OpcionesImportacion, type ProductoCatalogo,
} from './lotes'
import { mapeoVacio } from './mapeo'
import { puedeImportarProductos } from './permiso'
import type { Celda, Mapeo, ProductoImportado } from './tipos'
import { validarTabla } from './validar'

const CATEGORIAS = [{ id: 1, nombre: 'Ropa' }, { id: 2, nombre: 'Música' }]
const MAPEO: Mapeo = { nombre: 0, precio: 1, stock: 2, sku: 3, barcode: 4, categoria: 5, descripcion: 6 }

const validar = (filas: Celda[][], porDefecto: number | null = null, mapeo = MAPEO) =>
  validarTabla({ encabezados: [], filas: filas.map((celdas, i) => ({ numero: i + 2, celdas })) }, mapeo, CATEGORIAS, porDefecto)
const codigos = (fila: { errores: ReadonlyArray<{ codigo: string }> }) => fila.errores.map((e) => e.codigo)

describe('validación por fila', () => {
  it('una fila buena queda lista, con la categoría reconocida sin tildes ni mayúsculas', () => {
    const [fila] = validar([['Guitarra', '₡15.000', '3', 'G1', '7441-001 234567', 'MUSICA', 'Acústica']])
    expect(fila.errores).toEqual([])
    expect(fila.producto).toEqual({
      nombre: 'Guitarra', precio: 15000, stock: 3, sku: 'G1', barcode: '7441001234567', categoriaId: 2, descripcion: 'Acústica',
    })
  })

  it('no se detiene en la primera fila mala y junta todos los errores de cada una', () => {
    const filas = validar([
      ['', 'gratis', '-1', '', '12', 'Nave', ''],
      ['Gorra', '5000', '', '', '', 'Ropa', ''],
      ['Ejemplo: Camiseta', '0', '1,5', '', '7,44E+12', '', 'x'.repeat(256)],
    ])
    expect(codigos(filas[0])).toEqual(['nombreVacio', 'precioInvalido', 'stockInvalido', 'barcodeCorto', 'categoriaDesconocida'])
    expect(filas[1].producto).toMatchObject({ nombre: 'Gorra', stock: 0 })
    expect(filas[1].avisos).toEqual([{ codigo: 'stockVacio' }])
    expect(codigos(filas[2])).toEqual(['filaEjemplo', 'precioCero', 'stockInvalido', 'barcodeCientifico', 'categoriaVacia', 'descripcionLarga'])
  })

  it('redondea los colones y lo avisa', () => {
    const [fila] = validar([['Gorra', '1.500,50', 1, '', '', 'Ropa', '']])
    expect(fila.precio).toBe(1501)
    expect(fila.avisos).toEqual([{ codigo: 'precioRedondeado', datos: { precio: '1.501' } }])
  })

  it('la categoría por defecto cubre vacías y desconocidas', () => {
    const filas = validar([['Gorra', 1, 1, '', '', '', ''], ['Gorra 2', 1, 1, '', '', 'Nave', '']], 1)
    expect(filas.map((f) => f.producto?.categoriaId)).toEqual([1, 1])
    expect(filas[0].avisos).toEqual([])
    expect(filas[1].avisos[0].codigo).toBe('categoriaReemplazada')
  })

  it('detecta SKU y códigos de barras repetidos e indica la primera fila', () => {
    const filas = validar([
      ['A1', 1, 1, 'abc', '7441 0001', 'Ropa', ''],
      ['B1', 1, 1, 'ABC', '', 'Ropa', ''],
      ['C1', 1, 1, '', '7441-0001', 'Ropa', ''],
      ['D1', 1, 1, '', '', 'Ropa', ''],
    ])
    expect(filas[0].producto).not.toBeNull()
    expect(filas[1]).toMatchObject({ producto: null, errores: [{ codigo: 'skuDuplicado', datos: { fila: 2 } }] })
    expect(filas[2]).toMatchObject({ producto: null, errores: [{ codigo: 'barcodeDuplicado', datos: { fila: 2 } }] })
    expect(filas[3].producto).not.toBeNull()
  })

  it('sin columna asignada, el campo cuenta como vacío', () => {
    const [fila] = validar([['Gorra', 1]], 1, { ...mapeoVacio(), nombre: 0, precio: 1 })
    expect(fila.producto).toMatchObject({ nombre: 'Gorra', stock: 0, sku: '', barcode: '' })
  })
})

const producto = (n: number, extra: Partial<ProductoImportado> = {}): ProductoImportado =>
  ({ nombre: `Producto ${n}`, precio: 100, stock: 1, sku: '', barcode: '', categoriaId: 1, descripcion: '', ...extra })
const pendientes = (cantidad: number): FilaEnvio[] =>
  Array.from({ length: cantidad }, (_, i) => ({ numero: i + 2, producto: producto(i), estado: 'pendiente' as const }))
const enCatalogo = (id: number, p: ProductoImportado): ProductoCatalogo =>
  ({ id, nombre: p.nombre, precio: p.precio, barcode: p.barcode })
const estados = (filas: readonly FilaEnvio[]) => filas.map((f) => f.estado)
const errorHttp = (status: number, message?: string) => Object.assign(new Error('http'), { response: { status, data: { message } } })

/** Servidor falso: guarda lo que «crea» y permite fallar un envío concreto después de crear una parte. */
function servidor(fallos: Record<number, { creaAntes?: number; error: unknown }> = {}) {
  const creados: ProductoCatalogo[] = []
  const envios: number[] = []
  const api: { -readonly [K in keyof ApiImportacion]: ApiImportacion[K] } = {
    leerCatalogo: vi.fn(async () => [...creados]),
    enviar: vi.fn(async (productos) => {
      const fallo = fallos[envios.length]
      envios.push(productos.length)
      const guardar = fallo ? productos.slice(0, fallo.creaAntes ?? 0) : productos
      for (const p of guardar) creados.push(enCatalogo(creados.length + 1, p))
      if (fallo) throw fallo.error
      return { ok: productos.length, errores: 0, mensaje: '' }
    }),
  }
  return { api, creados, envios }
}

const opciones = (api: ApiImportacion, extra: Partial<OpcionesImportacion> = {}): OpcionesImportacion =>
  ({ api, idsPrevios: new Set(), alAvanzar: () => {}, debeDetenerse: () => false, esperar: async () => {}, ...extra })

describe('envío por lotes', () => {
  it('parte en lotes de 200 y avisa el avance de cada uno', async () => {
    const { api, envios } = servidor()
    const avance: number[] = []
    const r = await importarEnLotes(pendientes(450), opciones(api, {
      alAvanzar: (filas) => avance.push(filas.filter((f) => f.estado === 'creada').length),
    }))
    expect(envios).toEqual([200, 200, 50])
    expect(avance).toEqual([200, 400, 450])
    expect(r.corte).toBeNull()
  })

  it('tras un corte a medio lote, reintentar no duplica lo que el servidor sí creó', async () => {
    const { api, creados, envios } = servidor({ 1: { creaAntes: 2, error: new Error('Network Error') } })
    const primera = await importarEnLotes(pendientes(9), opciones(api, { tamanoLote: 3 }))
    expect(primera.corte?.tipo).toBe('red')
    expect(estados(primera.filas).slice(3, 6)).toEqual(['incierta', 'incierta', 'incierta'])
    expect(envios).toEqual([3, 3])

    const segunda = await importarEnLotes(primera.filas, opciones(api, { tamanoLote: 3 }))
    expect(new Set(estados(segunda.filas))).toEqual(new Set(['creada']))
    expect(creados).toHaveLength(9)
    expect(new Set(creados.map((p) => p.nombre)).size).toBe(9)
  })

  it('espera a que el catálogo deje de crecer antes de reenviar', async () => {
    const { api } = servidor()
    const filas = pendientes(3).map((f) => ({ ...f, estado: 'incierta' as const }))
    const todos = filas.map((f, i) => enCatalogo(i + 1, f.producto))
    const lecturas = [todos.slice(0, 1), todos.slice(0, 2), todos, todos]
    api.leerCatalogo = vi.fn(async () => lecturas.shift() ?? todos)
    const r = await importarEnLotes(filas, opciones(api))
    expect(estados(r.filas)).toEqual(['creada', 'creada', 'creada'])
    expect(api.enviar).not.toHaveBeenCalled()
  })

  it('si no puede leer el catálogo, no reenvía nada', async () => {
    const { api } = servidor()
    api.leerCatalogo = vi.fn(async () => { throw new Error('sin red') })
    const filas = pendientes(2).map((f) => ({ ...f, estado: 'incierta' as const }))
    const r = await importarEnLotes(filas, opciones(api))
    expect(r.corte?.tipo).toBe('verificacion')
    expect(estados(r.filas)).toEqual(['incierta', 'incierta'])
    expect(api.enviar).not.toHaveBeenCalled()
  })

  it('un 403 de plan corta, muestra el motivo y deja todo pendiente', async () => {
    const { api, envios } = servidor({ 0: { error: errorHttp(403, 'Llegaste al límite de tu plan') } })
    const r = await importarEnLotes(pendientes(5), opciones(api, { tamanoLote: 2 }))
    expect(r.corte).toEqual({ tipo: 'limite', mensaje: 'Llegaste al límite de tu plan' })
    expect(new Set(estados(r.filas))).toEqual(new Set(['pendiente']))
    expect(envios).toHaveLength(1)
  })

  it('un 400 con filas señaladas aparta esas y deja las otras para continuar', async () => {
    const { api } = servidor({ 0: { error: errorHttp(400, '[1] precioVenta: debe ser mayor a 0; [1] sku: muy largo') } })
    const primera = await importarEnLotes(pendientes(3), opciones(api))
    expect(estados(primera.filas)).toEqual(['pendiente', 'rechazada', 'pendiente'])
    expect(primera.filas[1].motivo).toBe('precioVenta: debe ser mayor a 0; sku: muy largo')
    const segunda = await importarEnLotes(primera.filas, opciones(api))
    expect(estados(segunda.filas)).toEqual(['creada', 'rechazada', 'creada'])
  })

  it('con errores parciales detallados, asigna cada motivo a su fila', async () => {
    const { api } = servidor()
    api.enviar = async () => ({ ok: 2, errores: 1, mensaje: 'Importados: 2 productos, errores: 1. Fila 2: Contenido no permitido. ' })
    const r = await importarEnLotes(pendientes(3), opciones(api))
    expect(estados(r.filas)).toEqual(['creada', 'rechazada', 'creada'])
    expect(r.filas[1].motivo).toBe('Contenido no permitido.')
  })

  it('con el detalle por fila del contrato nuevo (filas, omitidos), no queda nada incierto ni se lee el catálogo', async () => {
    const { api } = servidor()
    api.enviar = async () => ({
      ok: 1, errores: 1, omitidos: 1, total: 3, mensaje: '',
      filas: [
        { fila: 1, estado: 'CREADO', productoId: 10 },
        { fila: 2, estado: 'DUPLICADO', productoId: 4 },
        { fila: 3, estado: 'ERROR', mensaje: 'Contenido no permitido.' },
      ],
    })
    const r = await importarEnLotes(pendientes(3), opciones(api))
    expect(estados(r.filas)).toEqual(['creada', 'rechazada', 'rechazada'])
    expect(r.filas[1]).toMatchObject({ yaExiste: true })
    expect(r.filas[2].motivo).toBe('Contenido no permitido.')
    expect(r.corte).toBeNull()
    expect(api.leerCatalogo).not.toHaveBeenCalled()
  })

  it('si el detalle por fila viene incompleto, vuelve a decidir con el texto y el catálogo', async () => {
    const { api } = servidor()
    api.enviar = async () => ({ ok: 3, errores: 0, mensaje: '', filas: [{ fila: 1, estado: 'CREADO' }] })
    const r = await importarEnLotes(pendientes(3), opciones(api))
    expect(estados(r.filas)).toEqual(['creada', 'creada', 'creada'])
  })

  it('si el servidor calla parte de los errores (solo da 5), los distingue con el catálogo', async () => {
    const filas = pendientes(8)
    const detalle = [1, 2, 3, 4, 5].map((n) => `Fila ${n}: Mal. `).join('')
    const api: ApiImportacion = {
      enviar: async () => ({ ok: 2, errores: 6, mensaje: `Importados: 2 productos, errores: 6. ${detalle}` }),
      leerCatalogo: async () => [enCatalogo(1, filas[5].producto), enCatalogo(2, filas[7].producto)],
    }
    const r = await importarEnLotes(filas, opciones(api))
    expect(estados(r.filas)).toEqual([...Array(5).fill('rechazada'), 'creada', 'pendiente', 'creada'])
  })

  it('«Detener» termina el lote en curso y «Continuar» sigue con lo que falta', async () => {
    const { api, envios, creados } = servidor()
    let detener = false
    const r = await importarEnLotes(pendientes(6), opciones(api, {
      tamanoLote: 2, alAvanzar: () => { detener = true }, debeDetenerse: () => detener,
    }))
    expect(envios).toEqual([2])
    expect(r.corte).toBeNull()
    await importarEnLotes(r.filas, opciones(api, { tamanoLote: 2 }))
    expect(creados).toHaveLength(6)
  })
})

describe('conciliar y apartar', () => {
  it('no cuenta productos anteriores ni los de filas ya confirmadas', () => {
    const igual = producto(1)
    const filas: FilaEnvio[] = [
      { numero: 2, producto: igual, estado: 'creada' },
      { numero: 3, producto: igual, estado: 'incierta' },
      { numero: 4, producto: igual, estado: 'incierta' },
    ]
    const catalogo = [enCatalogo(1, igual), enCatalogo(2, igual), enCatalogo(3, igual)]
    expect(estados(conciliar(filas, catalogo, new Set([1])))).toEqual(['creada', 'creada', 'pendiente'])
  })

  it('aparta los códigos de barras que el negocio ya tiene', () => {
    const filas: FilaEnvio[] = [
      { numero: 2, producto: producto(1, { barcode: '74410001' }), estado: 'pendiente' },
      { numero: 3, producto: producto(2), estado: 'pendiente' },
    ]
    const r = apartarExistentes(filas, [{ id: 9, nombre: 'Otro', precio: 5, barcode: '7441-0001' }, { id: 10, nombre: 'X', precio: 1, barcode: '' }])
    expect(r[0]).toMatchObject({ estado: 'rechazada', yaExiste: true })
    expect(r[1].estado).toBe('pendiente')
  })
})

describe('leerErroresDeFila', () => {
  it('separa motivos con puntos adentro e ignora el aviso de auditoría', () => {
    const mensaje = 'Importados: 1 productos, errores: 2. Fila 1: No pudimos. Intentá de nuevo.. Fila 12: Sin bodega. (1 creados con la auditoría fallida: no los reimportes)'
    expect([...leerErroresDeFila(mensaje)]).toEqual([[0, 'No pudimos. Intentá de nuevo.'], [11, 'Sin bodega.']])
    expect(leerErroresDeFila('Error interno').size).toBe(0)
  })
})

describe('cuerpo y permisos', () => {
  it('arma lo que espera ProductoRequestDTO', () => {
    expect(cuerpoBulk(producto(1, { stock: 0, barcode: '74410001' }), false)).toMatchObject({
      nombreProducto: 'Producto 1', precioVenta: 100, precioCompra: 0, stockActual: 0, stockMinimo: 1,
      categoriaId: 1, barcode: '74410001', sku: null, visibleCatalogo: false, esPersonalizado: false,
    })
  })

  it('importan el dueño y el editor; lector y cajero no', () => {
    const sesion = (rolEquipo: string | null, capacidades: string[] | null, userRole = 'EMPRENDEDOR') =>
      puedeImportarProductos({ userRole, rolEquipo, capacidades })
    expect(sesion(null, null)).toBe(true)
    expect(sesion('PROPIETARIO', ['productos', 'editar', 'importar'])).toBe(true)
    expect(sesion('EDITOR', ['productos', 'editar'])).toBe(true)
    expect(sesion('LECTOR', ['productos'])).toBe(false)
    expect(sesion('LECTOR', null)).toBe(false)
    expect(sesion(null, null, 'LECTOR')).toBe(false)
    expect(sesion('CAJERO', null)).toBe(false)
  })
})
