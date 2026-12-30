import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it, vi } from 'vitest'

vi.mock('react-i18next', () => ({ useTranslation: () => ({ t: (k: string) => k }) }))
vi.mock('@/components/ui/Toast', () => ({ useToast: () => vi.fn() }))
vi.mock('@/pages/admin/equipo/equipoHelpers', () => ({ mensajeErrorEquipo: () => '' }))
vi.mock('@/services/visibilidadInventarioService', () => ({
  visibilidadInventarioService: { ver: vi.fn(), guardar: vi.fn() },
}))

import VisibilidadInventarioEquipo, { OpcionesVisibilidad } from './VisibilidadInventarioEquipo'

describe('qué ve el equipo del inventario', () => {
  it('no pinta nada hasta que el servidor diga que se puede configurar', () => {
    expect(renderToStaticMarkup(createElement(VisibilidadInventarioEquipo))).toBe('')
  })

  it('marca lo que el equipo ve y deja sin marcar lo oculto', () => {
    const html = renderToStaticMarkup(createElement(OpcionesVisibilidad, {
      empleado: { bodega: true, existencias: true, costos: false },
      guardando: false,
      onCambio: vi.fn(),
    }))
    expect(html.match(/checked=""/g)).toHaveLength(2)
    expect(html).toContain('equipoPanel.inventario.costos')
  })
})
