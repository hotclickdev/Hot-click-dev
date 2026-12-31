import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { describe, expect, it } from 'vitest'
import BloqueIdentidad from './BloqueIdentidad'
import { CLAVE_TITULAR, normalizarTitular } from './useTitularLegal'
import type { TitularLegal } from '@/services/legalService'

/** Datos ficticios: el repositorio es público. */
function pintar(datos?: Partial<TitularLegal>): string {
  const cliente = new QueryClient()
  if (datos) cliente.setQueryData(CLAVE_TITULAR, normalizarTitular(datos))
  return renderToStaticMarkup(
    createElement(QueryClientProvider, { client: cliente }, createElement(BloqueIdentidad)),
  )
}

describe('identificación del titular en las páginas legales', () => {
  it('sin datos del servidor muestra «HotClick» y no inventa cédula ni domicilio', () => {
    for (const html of [pintar(), pintar({ nombre: '', cedula: '', domicilio: '' })]) {
      expect(html).toContain('El titular de la Plataforma es <strong>HotClick</strong>, que opera en el sitio')
      expect(html).not.toContain('nombre comercial')
      expect(html).not.toContain('cédula')
      expect(html).not.toContain('domicilio en')
    }
  })

  it('con datos muestra nombre, cédula y domicilio', () => {
    const html = pintar({ nombre: ' Persona de Prueba ', cedula: '0-0000-0000', domicilio: 'Calle de prueba' })
    expect(html).toContain('<strong>Persona de Prueba</strong>')
    expect(html).toContain('Opera con el nombre comercial <strong>HotClick</strong>')
    expect(html).toContain('cédula <strong>0-0000-0000</strong>')
    expect(html).toContain('con domicilio en <strong>Calle de prueba</strong>')
  })

  it('tolera una respuesta incompleta o con otro tipo', () => {
    expect(normalizarTitular(null)).toEqual({ nombre: '', cedula: '', domicilio: '' })
    expect(normalizarTitular({ nombre: 5 as unknown as string })).toEqual({ nombre: '', cedula: '', domicilio: '' })
  })
})
