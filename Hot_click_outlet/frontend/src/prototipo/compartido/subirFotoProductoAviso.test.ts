import { beforeEach, describe, expect, it, vi } from 'vitest'

const uploadImage = vi.fn()
const revisar = vi.fn()
const preguntar = vi.fn()

vi.mock('@/services/productService', () => ({ productService: { uploadImage: (fd: FormData) => uploadImage(fd) } }))
vi.mock('@/utils/avisoDesnudez/revisarFoto', () => ({ revisarAntesDeSubir: (f: File) => revisar(f) }))
vi.mock('@/utils/avisoDesnudez/dialogoAvisoFoto', () => ({ mostrarAvisoFoto: () => preguntar() }))

const { subirFotoProducto } = await import('./subirFotoProducto')

const foto = () => new File([new Uint8Array([1, 2, 3])], 'foto.jpg', { type: 'image/jpeg' })

describe('subirFotoProducto con aviso de desnudez', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    uploadImage.mockResolvedValue({ data: { url: 'https://cdn/x.jpg' } })
  })

  it('foto normal: sube sin aviso', async () => {
    revisar.mockResolvedValue('ok')
    expect(await subirFotoProducto(foto())).toBe('https://cdn/x.jpg')
    expect(preguntar).not.toHaveBeenCalled()
    expect(uploadImage).toHaveBeenCalledTimes(1)
  })

  it('foto dudosa y el vendedor confirma: sube', async () => {
    revisar.mockResolvedValue('dudosa')
    preguntar.mockResolvedValue(true)
    expect(await subirFotoProducto(foto())).toBe('https://cdn/x.jpg')
    expect(preguntar).toHaveBeenCalledTimes(1)
    expect(uploadImage).toHaveBeenCalledTimes(1)
  })

  it('foto dudosa y el vendedor elige otra: no hay petición', async () => {
    revisar.mockResolvedValue('dudosa')
    preguntar.mockResolvedValue(false)
    expect(await subirFotoProducto(foto())).toBeNull()
    expect(uploadImage).not.toHaveBeenCalled()
  })

  it('el modelo falla: sube igual sin aviso', async () => {
    revisar.mockRejectedValue(new Error('sin WebGL'))
    expect(await subirFotoProducto(foto())).toBe('https://cdn/x.jpg')
    expect(preguntar).not.toHaveBeenCalled()
    expect(uploadImage).toHaveBeenCalledTimes(1)
  })
})
