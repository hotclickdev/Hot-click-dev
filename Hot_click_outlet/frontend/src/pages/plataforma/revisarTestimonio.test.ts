import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it } from 'vitest'
import i18n from '@/i18n'
import en from '@/i18n/locales/en.json'
import pt from '@/i18n/locales/pt.json'
import { FilaDecision } from './piezas'
import { vistaTestimonio } from './revisarTestimonio'

const t = i18n.getFixedT('es')

const pendiente = {
  id: 7,
  tipo: 'TESTIMONIO',
  nombreUsuario: 'Ana Mora',
  correoUsuario: 'ana@example.com',
  productoNombre: null,
  comentario: '  Muy buena atención, llegó rápido.  ',
  calificacion: 5,
  estado: 'PENDIENTE',
}

describe('H-81: Revisar muestra texto y autor del testimonio pendiente', () => {
  it('el título nombra al autor y la cita es el comentario', () => {
    const vista = vistaTestimonio(pendiente, t)
    expect(vista.titulo).toBe('Testimonio de Ana Mora')
    expect(vista.cita).toBe('Muy buena atención, llegó rápido.')
    expect(vista.meta).toContain('ana@example.com')
    expect(vista.meta).toContain('5/5')
    expect(vista.titulo).not.toBe('Ítem')
  })

  it('una reseña nombra el producto', () => {
    const vista = vistaTestimonio({ ...pendiente, tipo: 'RESENA', productoNombre: 'Gorra azul', calificacion: 4 }, t)
    expect(vista.titulo).toBe('Reseña de Ana Mora')
    expect(vista.meta).toContain('Gorra azul')
    expect(vista.meta).toContain('4/5')
  })

  it('sin comentario lo dice en vez de quedar en blanco', () => {
    const vista = vistaTestimonio({ ...pendiente, comentario: '   ', nombreUsuario: '' }, t)
    expect(vista.cita).toBe('Sin texto')
    expect(vista.titulo).toBe('Testimonio de Cliente')
  })

  it('FilaDecision pinta la cita del testimonio', () => {
    const vista = vistaTestimonio(pendiente, t)
    const html = renderToStaticMarkup(createElement(FilaDecision, {
      ...vista,
      onAprobar: async () => {},
      onRechazar: async () => {},
    }))
    expect(html).toContain('<blockquote')
    expect(html).toContain('Muy buena atención, llegó rápido.')
    expect(html).toContain('Testimonio de Ana Mora')
  })

  it('los textos existen en en y pt', () => {
    for (const locale of [en, pt] as unknown as Array<Record<string, object | undefined>>) {
      expect(Object.keys(locale.revisarTestimonio ?? {}).sort()).toEqual(
        ['autorAnonimo', 'calificacion', 'resenaDe', 'sinTexto', 'testimonioDe'],
      )
    }
  })
})
