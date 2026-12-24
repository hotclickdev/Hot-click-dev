import { beforeEach, describe, expect, it, vi } from 'vitest'

const post = vi.fn()
vi.mock('@/services/api', () => ({ default: { post: (...a: unknown[]) => post(...a) } }))

const api = await import('./productoAutocompletarApi')

const foto = () => new File([new Uint8Array([1])], 'f.jpg', { type: 'image/jpeg' })
const resp = {
  nombre: 'Taza', descripcionCorta: 'Corta', descripcionLarga: 'Larga', categoriaSugerida: null,
  ocasionesSugeridas: ['a', 'b', 'c', 'd'], etiquetas: ['x'], confianza: 'alta',
}

describe('autocompletarProducto', () => {
  beforeEach(() => vi.clearAllMocks())

  it('envía multipart con imagen y precio a la ruta del contrato', async () => {
    post.mockResolvedValue({ data: resp })
    const s = await api.autocompletarProducto(foto(), '2500')
    const [ruta, fd] = post.mock.calls[0] as [string, FormData]
    expect(ruta).toBe(api.RUTA_AUTOCOMPLETAR_PRODUCTO)
    expect((fd.get('imagen') as File).name).toBe('f.jpg')
    expect(fd.get('precioVenta')).toBe('2500')
    expect(s.ocasionesSugeridas).toHaveLength(0)
  })

  it('descarta ocasiones fuera de la lista cerrada y limita a 3', () => {
    const s = api.normalizarSugerencia({ ...resp, ocasionesSugeridas: ['inventada', 'para-mama', 'x', 'regalar', 'mascotas', 'para-hoy'] })
    expect(s.ocasionesSugeridas).toEqual(['para-mama', 'regalar', 'mascotas'])
  })

  it('omite el precio si está vacío', async () => {
    post.mockResolvedValue({ data: resp })
    await api.autocompletarProducto(foto(), '')
    expect((post.mock.calls[0][1] as FormData).has('precioVenta')).toBe(false)
  })

  it('clasifica errores: 429 límite, resto fallo', () => {
    expect(api.tipoErrorAutocompletar({ response: { status: 429 } })).toBe('limite')
    expect(api.tipoErrorAutocompletar({ response: { status: 502 } })).toBe('fallo')
    expect(api.tipoErrorAutocompletar({ response: { status: 400 } })).toBe('fallo')
    expect(api.tipoErrorAutocompletar(new Error('red'))).toBe('fallo')
  })

  it('solo rellena campos vacíos', () => {
    const s = api.normalizarSugerencia(resp)
    expect(api.camposARellenar({ nombre: '', descripcion: '' }, s)).toEqual({ nombre: 'Taza', descripcion: 'Larga' })
    expect(api.camposARellenar({ nombre: 'Mío', descripcion: ' ' }, s)).toEqual({ descripcion: 'Larga' })
    expect(api.camposARellenar({ nombre: 'Mío', descripcion: 'Mía' }, s)).toEqual({})
  })
})
