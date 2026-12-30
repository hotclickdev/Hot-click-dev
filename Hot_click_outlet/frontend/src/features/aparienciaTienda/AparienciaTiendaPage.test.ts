import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import { I18nextProvider } from 'react-i18next'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import i18n from '@/i18n'
import { PALETAS_SUGERIDAS } from './colores'

vi.mock('@/components/ui/Toast', () => ({ useToast: () => vi.fn() }))

const estado = vi.hoisted(() => ({ impersonando: false, empresaId: 7, empresaSlug: 'mi-negocio' }))
vi.mock('@/store/authStore', () => ({
  default: (selector: (s: typeof estado) => unknown) => selector(estado),
}))

vi.mock('@tanstack/react-query', () => ({
  useQuery: ({ queryKey }: { queryKey: unknown[] }) => {
    if (queryKey[1] === 'negocio') {
      return {
        isLoading: false,
        isError: false,
        refetch: vi.fn(),
        data: {
          perfil: {
            nombre: 'Café La Loma',
            colores: { colorPrimario: '#2F6B4F', colorSecundario: '#1D3B2C', colorAcento: '#3F7D5E' },
            estilo: '',
          },
          logoUrl: null,
          resto: { tagline: '', categoriaNegocio: 'Cafetería', descripcion: '', zonaEnvio: 'todo el país' },
          catalogo: [],
        },
      }
    }
    return {
      isLoading: false,
      isError: false,
      refetch: vi.fn(),
      data: { fondoUrl: null, fondoModo: 'cubrir', fondoRechazado: false },
    }
  },
  useMutation: () => ({ mutate: vi.fn(), isPending: false }),
  useQueryClient: () => ({ setQueryData: vi.fn(), invalidateQueries: vi.fn() }),
}))

import AparienciaTiendaPage from './AparienciaTiendaPage'

function pintar(): string {
  return renderToStaticMarkup(
    createElement(I18nextProvider, { i18n }, createElement(MemoryRouter, null, createElement(AparienciaTiendaPage, { incrustada: true }))),
  )
}

describe('AparienciaTiendaPage en modo solo lectura', () => {
  beforeEach(() => {
    Object.assign(estado, { impersonando: false })
  })

  it('con impersonando deshabilita guardar, los controles visibles de edición y la carga de archivos, y avisa que solo guarda el propietario', () => {
    Object.assign(estado, { impersonando: true })
    const html = pintar()
    expect(html).toContain('La apariencia de la tienda solo la puede guardar el propietario.')
    expect(html).toMatch(/<button[^>]*disabled=""[^>]*>(Guardar|Guardando…)<\/button>/)
    expect((html.match(/<input[^>]*type="file"[^>]*disabled=""/g) ?? []).length).toBe(2)
    // Botones visibles de carga (logo y fondo) y paletas de color, también bloqueados.
    expect(html).toMatch(/<button[^>]*disabled=""[^>]*>Subir logo<\/button>/)
    expect(html).toMatch(/<button[^>]*disabled=""[^>]*>Subir imagen<\/button>/)
    expect((html.match(/<button[^>]*aria-label="Usar la paleta [^"]*"[^>]*disabled=""/g) ?? []).length).toBe(PALETAS_SUGERIDAS.length)
    expect((html.match(/<input[^>]*type="color"[^>]*disabled=""/g) ?? []).length).toBe(3)
  })

  it('sin impersonar permite elegir archivos y editar los colores, y no muestra el aviso', () => {
    const html = pintar()
    expect(html).not.toContain('solo la puede guardar el propietario')
    expect(html).not.toMatch(/<input[^>]*type="file"[^>]*disabled=""/)
    expect((html.match(/<button[^>]*aria-label="Usar la paleta [^"]*"[^>]*disabled=""/g) ?? []).length).toBe(0)
  })
})
