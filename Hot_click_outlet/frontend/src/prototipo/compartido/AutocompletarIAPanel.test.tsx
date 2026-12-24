import { describe, expect, it, vi } from 'vitest'
import { renderToStaticMarkup } from 'react-dom/server'

vi.mock('react-i18next', () => ({ useTranslation: () => ({ t: (k: string) => k }) }))
vi.mock('@/services/api', () => ({ default: { post: vi.fn() } }))

const { default: Panel } = await import('./AutocompletarIAPanel')
const foto = new File([new Uint8Array([1])], 'f.jpg', { type: 'image/jpeg' })
const props = { venta: '', actual: { nombre: '', descripcion: '' }, onRellenar: vi.fn() }

describe('AutocompletarIAPanel', () => {
  it('no se muestra con la bandera apagada (por defecto)', () => {
    vi.stubEnv('VITE_FF_PRODUCTO_AUTOCOMPLETAR', '')
    expect(renderToStaticMarkup(<Panel archivo={foto} {...props} />)).toBe('')
  })

  it('con la bandera encendida y foto: botón habilitado y región aria-live', () => {
    vi.stubEnv('VITE_FF_PRODUCTO_AUTOCOMPLETAR', 'true')
    const html = renderToStaticMarkup(<Panel archivo={foto} {...props} />)
    expect(html).toContain('productoAutocompletar.boton')
    expect(html).toContain('aria-live="polite"')
    expect(html).toContain('aria-labelledby="autocompletar-ia-titulo"')
    expect(html).not.toContain('disabled=""')
  })

  it('sin foto el botón queda deshabilitado', () => {
    vi.stubEnv('VITE_FF_PRODUCTO_AUTOCOMPLETAR', 'true')
    const html = renderToStaticMarkup(<Panel archivo={null} {...props} />)
    expect(html).toContain('disabled=""')
    expect(html).toContain('productoAutocompletar.sinFoto')
  })
})
