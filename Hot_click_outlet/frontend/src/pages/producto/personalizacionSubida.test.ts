// @vitest-environment happy-dom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { act, createElement, useState } from 'react'
import { createRoot, type Root } from 'react-dom/client'
import { renderToStaticMarkup } from 'react-dom/server'
import i18n from '@/i18n'
import type { Producto } from '@/types/producto'
import type { PersonalizacionCarrito } from '@/types/carrito'
import { ToastProvider } from '@/components/ui/Toast'
import { encargoService } from '@/services/encargoService'
import PersonalizacionPanel, { conImagenSubida } from './PersonalizacionPanel'

vi.mock('@/services/encargoService', async (importOriginal) => {
  const real = await importOriginal<typeof import('@/services/encargoService')>()
  return { ...real, encargoService: { ...real.encargoService, subirImagen: vi.fn() } }
})

;(globalThis as { IS_REACT_ACT_ENVIRONMENT?: boolean }).IS_REACT_ACT_ENVIRONMENT = true

const base = {
  id: 289,
  nombre: 'Zapatos pintados',
  precio: 1,
  stock: 1,
  esPersonalizado: true,
} as unknown as Producto

type RespuestaSubida = Awaited<ReturnType<typeof encargoService.subirImagen>>

/** Subida que queda en el aire hasta que la prueba la resuelve, como una red lenta. */
function subidaPendiente() {
  let resolver!: (data: RespuestaSubida) => void
  vi.mocked(encargoService.subirImagen).mockImplementationOnce(
    () => new Promise<RespuestaSubida>((res) => { resolver = res }),
  )
  return async (data: unknown) => {
    await act(async () => {
      resolver(data as RespuestaSubida)
      await Promise.resolve()
    })
  }
}

function html(pers: PersonalizacionCarrito = {} as PersonalizacionCarrito) {
  return renderToStaticMarkup(
    createElement(ToastProvider, null, createElement(PersonalizacionPanel, {
      product: base,
      tallaSeleccionada: null,
      personalizacion: pers,
      onChange: () => {},
      contacto: { nombre: '', email: '', telefono: '' },
      onContactoChange: () => {},
      requiereContacto: false,
    })),
  )
}

/** Anfitrión con estado propio, como la página real: guarda lo que el panel le manda por onChange. */
let desmontar: (() => void) | null = null

function montar(inicial: PersonalizacionCarrito) {
  const cont = document.createElement('div')
  document.body.appendChild(cont)
  let ultimo: PersonalizacionCarrito | undefined
  let elegirTallaAhora: (t: string | null) => void = () => {}

  function Host() {
    const [pers, setPers] = useState(inicial)
    const [talla, setTalla] = useState<string | null>(null)
    elegirTallaAhora = setTalla
    return createElement(ToastProvider, null, createElement(PersonalizacionPanel, {
      product: base,
      tallaSeleccionada: talla,
      personalizacion: pers,
      onChange: (next) => { ultimo = next; setPers(next) },
      contacto: { nombre: '', email: '', telefono: '' },
      onContactoChange: () => {},
      requiereContacto: false,
    }))
  }

  let root!: Root
  act(() => {
    root = createRoot(cont)
    root.render(createElement(Host))
  })

  async function elegirArchivo(input: HTMLInputElement) {
    await act(async () => {
      input.dispatchEvent(new Event('change', { bubbles: true }))
    })
  }

  desmontar = () => {
    act(() => { root.unmount() })
    cont.remove()
    desmontar = null
  }

  return {
    cont,
    ultimo: () => ultimo,
    elegirTalla: async (t: string) => {
      await act(async () => { elegirTallaAhora(t) })
    },
    escribirNotas: async (notas: string) => {
      const ta = cont.querySelector('textarea') as HTMLTextAreaElement
      // Setter nativo del prototipo: el value de instancia lo intercepta el rastreador de React.
      Object.getOwnPropertyDescriptor(HTMLTextAreaElement.prototype, 'value')?.set?.call(ta, notas)
      await act(async () => {
        ta.dispatchEvent(new Event('input', { bubbles: true }))
      })
    },
    elegirArchivo,
    quitar: async (slot: number) => {
      const btn = cont.querySelector(`#quitar-imagen-${slot}`)?.closest('button') as HTMLButtonElement
      await act(async () => {
        btn.dispatchEvent(new MouseEvent('click', { bubbles: true }))
      })
    },
  }
}

function elegir(input: HTMLInputElement, file: File) {
  ;(input as unknown as { files: File[] }).files = [file]
}

describe('PersonalizacionPanel · subir foto sin perder lo escrito', () => {
  beforeEach(() => {
    vi.mocked(encargoService.subirImagen).mockReset()
  })

  afterEach(() => {
    desmontar?.()
  })

  it('la subida se combina con lo más reciente: notas y talla escritas mientras subía se conservan', async () => {
    await i18n.changeLanguage('es')
    const resolver = subidaPendiente()
    const m = montar({} as PersonalizacionCarrito)
    const input = m.cont.querySelector('input[type="file"]') as HTMLInputElement
    const archivo = new File(['x'], 'foto.png', { type: 'image/png' })
    elegir(input, archivo)
    await m.elegirArchivo(input)
    await m.elegirTalla('27')
    await m.escribirNotas('gato blanco, talla 27')
    await resolver({ data: { url: 'https://cdn/nueva.png' } })
    const u = m.ultimo() as PersonalizacionCarrito
    expect(u.notas).toBe('gato blanco, talla 27')
    expect(u.tallaSeleccionada).toBe('27')
    expect(u.imagenes).toEqual(['https://cdn/nueva.png'])
  })

  it('si se quitó otra foto mientras subía, no reaparece', async () => {
    await i18n.changeLanguage('es')
    const resolver = subidaPendiente()
    const m = montar({ imagenes: ['a.png', 'b.png'] } as PersonalizacionCarrito)
    const input = m.cont.querySelector('input[type="file"]') as HTMLInputElement
    const archivo = new File(['x'], 'c.png', { type: 'image/png' })
    elegir(input, archivo)
    await m.elegirArchivo(input)
    await m.quitar(0)
    await resolver({ data: { url: 'https://cdn/c.png' } })
    const u = m.ultimo() as PersonalizacionCarrito
    expect(u.imagenes).toEqual(['b.png', 'https://cdn/c.png'])
    expect(u.imagenes).not.toContain('a.png')
  })

  it('nunca quedan más de 3 imágenes', () => {
    const llenas = conImagenSubida(
      { imagenes: ['1.png', '2.png', '3.png'] } as PersonalizacionCarrito,
      null,
      1,
      'nueva.png',
    )
    expect(llenas.imagenes).toEqual(['1.png', 'nueva.png', '3.png'])
  })

  it('el campo de archivo es alcanzable con teclado (sr-only) y la subida se anuncia', async () => {
    await i18n.changeLanguage('es')
    const h = html()
    expect(h).toContain('accept="image/*" class="sr-only"')
    expect(h).not.toContain('class="hidden"')
    expect(h).toContain('<span role="status"')
  })

  it('quitar: área de toque de 44px, texto de 12px y nombre unido al de su imagen', async () => {
    await i18n.changeLanguage('es')
    const h = html({ imagenes: ['https://cdn/a.png'] } as PersonalizacionCarrito)
    expect(h).toContain('aria-labelledby="referencia-0 quitar-imagen-0"')
    expect(h).toContain('id="referencia-0"')
    expect(h).toContain('flex size-[44px] items-center justify-center')
    expect(h).toContain('bg-hc-n-900/70 px-2 py-[3px] text-[12px]')
  })

  it('los campos usan 16px en celular y 14px desde lg', async () => {
    await i18n.changeLanguage('es')
    const m = montar({} as PersonalizacionCarrito)
    expect(m.cont.innerHTML).toContain('text-[16px] lg:text-[14px]')
  })

  it('el campo de archivo se limpia al elegirlo y admite el mismo archivo de nuevo', async () => {
    await i18n.changeLanguage('es')
    const resolver = subidaPendiente()
    const m = montar({} as PersonalizacionCarrito)
    const input = m.cont.querySelector('input[type="file"]') as HTMLInputElement
    const archivo = new File(['x'], 'foto.png', { type: 'image/png' })
    elegir(input, archivo)
    expect(input.value).not.toBe('')
    await m.elegirArchivo(input)
    expect(input.value).toBe('')
    expect(encargoService.subirImagen).toHaveBeenCalledTimes(1)
    expect(encargoService.subirImagen).toHaveBeenCalledWith(archivo)
    await resolver({ data: { url: 'https://cdn/foto.png' } })
    await m.quitar(0)
    const segunda = subidaPendiente()
    const input2 = m.cont.querySelector('input[type="file"]') as HTMLInputElement
    elegir(input2, archivo)
    await m.elegirArchivo(input2)
    expect(encargoService.subirImagen).toHaveBeenCalledTimes(2)
    expect(encargoService.subirImagen).toHaveBeenLastCalledWith(archivo)
    await segunda({ data: { url: 'https://cdn/foto2.png' } })
    expect((m.ultimo() as PersonalizacionCarrito).imagenes).toEqual(['https://cdn/foto2.png'])
  })
})
