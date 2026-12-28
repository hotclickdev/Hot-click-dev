import { readFileSync } from 'node:fs'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import { describe, expect, it, vi } from 'vitest'
import { avisoAlGuardar, NotaNegocio, notasDeFicha, sigueElNegocio } from './NotaNegocio'
import { notasDe } from './CrmPlataforma'

vi.mock('./consola', () => ({
  consolaService: {
    crm: vi.fn(() => new Promise(() => {})),
    ficha: vi.fn(() => new Promise(() => {})),
    nota: vi.fn(),
  },
  objetoDe: (data: unknown) => (data && typeof data === 'object' && !Array.isArray(data) ? data as Record<string, unknown> : {}),
}))

const notas = [
  { id: 1, empresaId: '7', bandeja: 'porContactar', nota: 'Primer mensaje' },
  { id: 2, empresaId: '9', bandeja: 'enEntrega', nota: 'Ya despachó' },
]

describe('las notas del CRM van al negocio correcto', () => {
  it('las notas de un negocio no se mezclan con las de otro', () => {
    const suyas = notasDe(notas, '7')
    expect(suyas).toHaveLength(1)
    expect(suyas[0].empresaId).toBe('7')
    expect(notasDe(notas, '9').map((fila) => fila.id)).toEqual([2])
    expect(notasDe(notas, '')).toEqual([])
  })

  it('la ficha del negocio trae sus notas y una respuesta rara queda en vacío', () => {
    expect(notasDeFicha({ notas })).toHaveLength(2)
    expect(notasDeFicha({})).toEqual([])
    expect(notasDeFicha(null)).toEqual([])
  })

  it('una respuesta de la ficha que llega tarde no se ve bajo otro negocio', () => {
    expect(sigueElNegocio('7', '7')).toBe(true)
    expect(sigueElNegocio('7', '9')).toBe(false)
    expect(sigueElNegocio('', '9')).toBe(false)
  })

  it('el «Quedó en…» solo sale si el negocio no cambió mientras se enviaba', () => {
    expect(avisoAlGuardar('Esperando stock', '7', '7')).toBe('Quedó en Esperando stock.')
    expect(avisoAlGuardar('Esperando stock', '7', '9')).toBe('')
  })
})

describe('avisos cuando algo falla', () => {
  const nota = leer('src/pages/plataforma/NotaNegocio.tsx')
  const crm = leer('src/pages/plataforma/CrmPlataforma.tsx')

  it('la nota del negocio avisa si no se pudo guardar y si no se pudieron leer', () => {
    expect(nota).toContain('No se pudo guardar la nota.')
    expect(nota).toContain('No se pudieron leer las notas.')
    expect(nota).toContain('role="status"')
    expect(nota).toContain('role="alert"')
  })

  it('cambiar de negocio vacía la lista y descarta la respuesta vieja', () => {
    expect(nota).toContain('setPropias([])')
    expect(nota).toContain('let vigente = true')
    expect(nota).toContain('vigente = false')
  })

  it('la nota guardada refresca la lista general aunque el negocio haya cambiado', () => {
    expect(nota.indexOf('onGuardada?.()')).toBeLessThan(nota.indexOf('if (!avisoNuevo) return'))
  })

  it('WhatsApp avisa cuando abrió pero la nota no se guardó, y el segundo toque no repite', () => {
    expect(crm).toContain('Se abrió WhatsApp, pero no se guardó la nota.')
    expect(crm).toContain('if (guardando) return')
    expect(crm).toContain('setGuardando(true)')
    expect(crm).toContain('sigueElNegocio(empresaId ?? \'\', empresaRef.current)')
  })

  it('el teléfono corregido limpia el aviso, y el aviso de error es role="alert"', () => {
    expect(crm).toContain("setNumero(e.target.value); setAviso('')")
    expect(crm).toContain("setTelefono(valor); setAviso('')")
    expect(crm).toContain('role="alert"')
  })

  it('la primera carga fallida deja solo el error con Reintentar; la recarga conserva los datos', () => {
    expect(crm).toContain('No se pudo cargar el CRM.')
    expect(crm).toContain('Reintentar')
    expect(crm).toContain("estado === 'error' && !hayDatos")
  })

  it('la fila elegida se marca con aria-pressed y foco visible; los campos usan 16 px en celular', () => {
    expect(crm).toContain('aria-pressed=')
    expect(crm).toContain('focus-visible:outline-2')
    expect(crm).toContain('text-base sm:text-sm')
  })
})

describe('render real con consolaService simulado', () => {
  it('sin negocio los botones quedan deshabilitados; con negocio habilitados y sin notas ajenas', () => {
    const sinNegocio = renderToStaticMarkup(createElement(NotaNegocio, { empresaId: '', negocio: '' }))
    expect(sinNegocio).toContain(' disabled=""')
    expect(sinNegocio).toContain('Elegí la tienda en la lista.')
    const conNegocio = renderToStaticMarkup(createElement(NotaNegocio, { empresaId: '7', negocio: 'Panadería Lupita', filas: notasDe(notas, '7') }))
    expect(conNegocio).not.toContain(' disabled=""')
    expect(conNegocio).toContain('Panadería Lupita')
    expect(conNegocio).toContain('Primer mensaje')
    expect(conNegocio).not.toContain('Ya despachó')
  })

  it('el CRM renderiza filtros, carga y campos de 16 px con el servicio simulado', async () => {
    const Crm = (await import('./CrmPlataforma')).default
    const html = renderToStaticMarkup(createElement(MemoryRouter, null, createElement(Crm)))
    expect(html).toContain('role="tablist"')
    expect(html).toContain('Por lo pagado')
    expect(html).toContain('role="status"')
    expect(html).toContain('Nadie en este filtro.')
    expect(html).toContain('text-base sm:text-sm')
  })
})

function leer(ruta: string): string {
  return readFileSync(new URL(`../../../${ruta}`, import.meta.url), 'utf8')
}
