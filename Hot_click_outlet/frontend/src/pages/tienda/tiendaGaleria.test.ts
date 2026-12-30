import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it } from 'vitest'
import { ANCHOS_PROXY } from '@/utils/imageUtils'
import { GaleriaProducto } from './TiendaProductoPage'

const OCI = 'https://objectstorage.us-ashburn-1.oraclecloud.com/n/ns-prueba/b/hotclick-media/o'
const FOTOS = [`${OCI}/productos/a.jpg`, `${OCI}/productos/b.jpg`, `${OCI}/productos/c.jpg`]
const NOMBRE = 'Miel orgánica 500 g'

function galeria(imgActiva: number): string {
  return renderToStaticMarkup(createElement(GaleriaProducto, { imagenes: FOTOS, imgActiva, onElegir: () => undefined, nombre: NOMBRE }))
}

describe('galería de la ficha de tienda: anchos dentro de los permitidos por el proxy', () => {
  it('la foto principal usa 480/800/1200 y las miniaturas 80/160 (los más cercanos en ANCHOS_PROXY)', () => {
    for (const ancho of [480, 800, 1200, 80, 160]) expect(ANCHOS_PROXY).toContain(ancho)
  })
})

describe('galería de la ficha de tienda: foto principal liviana', () => {
  it('sirve la foto activa por el proxy con srcset 480/800/1200, prioridad alta y el alt del producto', () => {
    const html = galeria(0)
    expect(html).toContain('srcSet="/api/img?')
    expect(html).toContain('w=480 480w')
    expect(html).toContain('w=800 800w')
    expect(html).toContain('w=1200 1200w')
    expect(html).toContain('sizes="(min-width: 1024px) 580px, 100vw"')
    expect(html).toContain('loading="eager"')
    expect(html).toContain('fetchPriority="high"')
    expect(html).toContain('<link rel="preload" as="image"')
    expect(html).toContain(`alt="${NOMBRE}"`)
    expect(html).not.toContain('oraclecloud')
  })

  it('al cambiar de miniatura la principal pasa enseguida a la foto elegida, sin arrastrar el fallo de la anterior', () => {
    for (const activa of [0, 1, 2]) {
      const html = galeria(activa)
      const clave = ['a', 'b', 'c'][activa]
      expect(html).toContain(`src="/api/img?p=productos%2F${clave}.jpg&amp;q=80&amp;w=1200"`)
      expect(html).not.toContain('oraclecloud')
    }
  })

  it('conserva el marco de la foto (volar/tilt, cuadrada y borde de escritorio)', () => {
    const html = galeria(0)
    expect(html).toContain('data-volar-img')
    expect(html).toContain('data-tilt')
    expect(html).toContain('hc-tilt')
    expect(html).toContain('aspect-square')
    expect(html).toContain('lg:rounded-[16px]')
  })
})

describe('galería de la ficha de tienda: miniaturas livianas', () => {
  it('las miniaturas van por el proxy a 80/160 con sizes de 76px y carga diferida', () => {
    const html = galeria(0)
    expect(html).toContain('w=80 80w')
    expect(html).toContain('w=160 160w')
    expect(html).toContain('sizes="76px"')
    expect((html.match(/loading="lazy"/g) ?? []).length).toBe(FOTOS.length)
    expect((html.match(/loading="eager"/g) ?? []).length).toBe(1)
    expect(html).not.toContain('oraclecloud')
  })

  it('conserva los botones de miniatura: etiqueta, foto activa marcada y clases de borde', () => {
    const html = galeria(1)
    expect(html).toContain('aria-label="Foto 1 de 3"')
    expect(html).toContain('aria-label="Foto 2 de 3"')
    expect(html).toContain('aria-label="Foto 3 de 3"')
    expect((html.match(/aria-current="true"/g) ?? []).length).toBe(1)
    expect(html).toContain('border-2 border-hc-blue-600')
    expect(html).toContain('border border-hc-n-200')
  })
})

describe('galería de la ficha de tienda: casos borde', () => {
  it('sin fotos muestra el marcador y ninguna miniatura', () => {
    const html = renderToStaticMarkup(createElement(GaleriaProducto, { imagenes: [], imgActiva: 0, onElegir: () => undefined, nombre: NOMBRE }))
    expect(html).toContain('text-hc-n-400')
    expect(html).toContain('size-16')
    expect(html).not.toContain('aria-label')
    expect(html).not.toContain('srcSet')
  })

  it('con una sola foto no pinta miniaturas', () => {
    const html = renderToStaticMarkup(createElement(GaleriaProducto, { imagenes: [FOTOS[0]], imgActiva: 0, onElegir: () => undefined, nombre: NOMBRE }))
    expect(html).toContain('src="/api/img?p=productos%2Fa.jpg&amp;q=80&amp;w=1200"')
    expect(html).not.toContain('aria-label')
  })
})
