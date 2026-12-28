import { describe, it, expect } from 'vitest'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { readFileSync } from 'node:fs'
import { resolve, dirname } from 'node:path'
import { fileURLToPath } from 'node:url'
import i18n from '@/i18n'
import type { Producto } from '@/types/producto'
import type { PersonalizacionCarrito } from '@/types/carrito'
import { ToastProvider } from '@/components/ui/Toast'
import PersonalizacionPanel, { conImagenSubida } from './PersonalizacionPanel'

const root = resolve(dirname(fileURLToPath(import.meta.url)), '../..')

const base = {
  id: 289,
  nombre: 'Zapatos pintados',
  precio: 1,
  stock: 1,
  esPersonalizado: true,
} as unknown as Producto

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

describe('PersonalizacionPanel · subir foto sin perder lo escrito', () => {
  it('la subida se combina con lo más reciente: notas y talla escritas mientras subía se conservan', () => {
    const final = conImagenSubida(
      { notas: 'gato blanco, talla 27', tallaSeleccionada: '27' } as PersonalizacionCarrito,
      '27',
      0,
      'https://cdn/a.png',
    )
    expect(final.notas).toBe('gato blanco, talla 27')
    expect(final.tallaSeleccionada).toBe('27')
    expect(final.imagenes).toEqual(['https://cdn/a.png'])
  })

  it('si se quitó otra foto mientras subía, no reaparece', () => {
    const subida = conImagenSubida({ imagenes: ['a.png'] } as PersonalizacionCarrito, null, 2, 'c.png')
    expect(subida.imagenes).toEqual(['a.png', 'c.png'])
    expect(subida.imagenes).not.toContain('b.png')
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

  it('los campos usan 16px en celular y 14px desde lg; al terminar se usan los valores más recientes', () => {
    const fuente = readFileSync(resolve(root, 'pages/producto/PersonalizacionPanel.tsx'), 'utf8')
    expect(fuente).toContain('text-[16px] lg:text-[14px]')
    expect(fuente).toContain("e.target.value = ''")
    expect(fuente).toContain('personalizacionRef')
    expect(fuente).toContain('tallaSeleccionadaRef')
  })
})
