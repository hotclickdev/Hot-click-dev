import { describe, it, expect, vi, beforeEach } from 'vitest'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import RecoleccionPanel from './RecoleccionPanel'

// SSR (renderToStaticMarkup) lee el snapshot inicial de zustand: se simula el selector del store.
// Un miembro del equipo llega con userRole EMPRENDEDOR; lo que cambia son sus `capacidades`.
type Sesion = { userRole: string | null; capacidades: readonly string[] | null }
let sesion: Sesion = { userRole: null, capacidades: null }
vi.mock('@/store/authStore', () => ({
  default: (sel: (s: Sesion) => unknown) => sel(sesion),
}))
vi.mock('@/components/ui/Toast', () => ({ useToast: () => vi.fn() }))
vi.mock('@tanstack/react-query', () => ({ useQueryClient: () => ({ invalidateQueries: vi.fn() }) }))
vi.mock('./useRecolecciones', () => ({
  useRecolecciones: () => ({
    isLoading: false,
    data: [{ id: 1, estado: 'PENDIENTE', direccionRecoleccion: 'San José centro', direccionEntrega: 'Heredia', zona: 'GAM' }],
  }),
}))

function htmlCon(capacidades: readonly string[] | null): string {
  sesion = { userRole: 'EMPRENDEDOR', capacidades }
  return renderToStaticMarkup(createElement(RecoleccionPanel))
}

describe('RecoleccionPanel según capacidades del equipo', () => {
  beforeEach(() => { sesion = { userRole: null, capacidades: null } })

  it('el lector no ve crear (formulario de nueva solicitud) ni cancelar recolección', () => {
    const html = htmlCon(['pedidos', 'productos', 'stock', 'clientes'])
    expect(html).not.toContain('Nueva solicitud')
    expect(html).not.toContain('Cancelar solicitud')
    expect(html).toContain('Tus solicitudes')
  })

  it.each([
    ['con capacidad editar', ['pedidos', 'editar']],
    ['dueño sin capacidades en la sesión', null],
  ])('%s ve crear y cancelar', (_caso, capacidades) => {
    const html = htmlCon(capacidades)
    expect(html).toContain('Nueva solicitud')
    expect(html).toContain('Cancelar solicitud')
  })
})
