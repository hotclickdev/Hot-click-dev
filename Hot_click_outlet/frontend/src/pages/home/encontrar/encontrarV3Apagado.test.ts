import { afterEach, describe, expect, it, vi } from 'vitest'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { StaticRouter } from 'react-router-dom'
import { I18nextProvider } from 'react-i18next'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import i18n from '@/i18n'
import PestanasHome from '@/pages/home/navegacionV2/PestanasHome'
import HeaderMovil from '@/components/comprador/header/HeaderMovil'

/** Con `VITE_FF_ENCONTRAR_V3` apagada el inicio, el encabezado y las pestañas son exactamente los de siempre. */
function dibujar(nodo: () => ReturnType<typeof createElement>, url = '/') {
  const cliente = new QueryClient()
  return renderToStaticMarkup(
    createElement(QueryClientProvider, { client: cliente },
      createElement(I18nextProvider, { i18n },
        createElement(StaticRouter, { location: url }, nodo()))),
  )
}

describe('«Encontrar» apagado (por defecto) vs encendido', () => {
  afterEach(async () => { vi.unstubAllEnvs(); await i18n.changeLanguage('es') })

  it('pestañas: apagado dice «Marcas»; encendido dice «Tiendas» (es, en y pt)', async () => {
    const pestanas = () => createElement(PestanasHome, { vista: 'marcas' })
    vi.stubEnv('VITE_FF_ENCONTRAR_V3', '')
    expect(dibujar(pestanas)).toContain('>Marcas<')
    expect(dibujar(pestanas)).not.toContain('>Tiendas<')
    vi.stubEnv('VITE_FF_ENCONTRAR_V3', 'true')
    expect(dibujar(pestanas)).toContain('>Tiendas<')
    expect(dibujar(pestanas)).not.toContain('>Marcas<')
    for (const [lng, texto] of [['en', '>Stores<'], ['pt', '>Lojas<']] as const) {
      await i18n.changeLanguage(lng)
      expect(dibujar(pestanas)).toContain(texto)
    }
  })

  it('la URL y el orden de las tres pestañas no cambian con la bandera', () => {
    const pestanas = () => createElement(PestanasHome, { vista: 'productos' })
    const enlaces = (html: string) => [...html.matchAll(/href="([^"]+)"/g)].map((m) => m[1])
    vi.stubEnv('VITE_FF_ENCONTRAR_V3', '')
    const antes = enlaces(dibujar(pestanas))
    vi.stubEnv('VITE_FF_ENCONTRAR_V3', 'true')
    expect(enlaces(dibujar(pestanas))).toEqual(antes)
    expect(antes).toHaveLength(3)
  })

  it('encabezado móvil en el inicio: apagado no dibuja buscador; encendido sí (con cámara y asistente)', () => {
    const header = () => createElement(HeaderMovil, { onBuscarConFoto: () => {} })
    vi.stubEnv('VITE_FF_ENCONTRAR_V3', '')
    const apagado = dibujar(header)
    expect(apagado).not.toContain('Buscar con foto')
    expect(apagado).not.toContain('asistente de HotClick')
    vi.stubEnv('VITE_FF_ENCONTRAR_V3', 'true')
    const encendido = dibujar(header)
    expect(encendido).toContain('Buscar con foto')
    expect(encendido).toContain('Abrir el asistente de HotClick')
  })

  it('fuera del inicio el buscador ya estaba: apagado y encendido solo difieren en el botón del asistente', () => {
    const header = () => createElement(HeaderMovil, { onBuscarConFoto: () => {} })
    vi.stubEnv('VITE_FF_ENCONTRAR_V3', '')
    const apagado = dibujar(header, '/categorias')
    expect(apagado).toContain('Buscar con foto')
    expect(apagado).not.toContain('asistente de HotClick')
  })
})
