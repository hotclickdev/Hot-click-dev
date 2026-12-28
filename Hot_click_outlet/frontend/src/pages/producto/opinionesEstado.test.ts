import { describe, it, expect } from 'vitest'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { readFileSync } from 'node:fs'
import { resolve, dirname } from 'node:path'
import { fileURLToPath } from 'node:url'
import i18n from '@/i18n'
import OpinionesProducto from './OpinionesProducto'
import { vistaOpiniones, type CargaOpiniones } from './opinionesEstado'

const aqui = dirname(fileURLToPath(import.meta.url))
const fuente = readFileSync(resolve(aqui, 'OpinionesProducto.tsx'), 'utf8')

const listo = (cantidad: number): CargaOpiniones => ({
  estado: 'listo',
  productoId: 7,
  opiniones: Array.from({ length: cantidad }, (_, i) => ({ id: String(i + 1), autor: `A${i}`, comentario: `C${i}`, calificacion: 5 })),
})

describe('opiniones de la ficha · qué se muestra (QA C-26 de «Mis pedidos»)', () => {
  it('sin productoId no se pide nada y no hay error: espacio vacío', () => {
    expect(vistaOpiniones(undefined, { estado: 'cargando', productoId: null })).toBe('vacio')
    expect(vistaOpiniones(undefined, { estado: 'error', productoId: 7 })).toBe('vacio')
  })

  it('cargando y error tienen su propio espacio, nunca «Todavía no tiene opiniones»', () => {
    expect(vistaOpiniones(7, { estado: 'cargando', productoId: 7 })).toBe('cargando')
    expect(vistaOpiniones(7, { estado: 'error', productoId: 7 })).toBe('error')
    expect(vistaOpiniones(7, listo(0))).toBe('vacio')
    expect(vistaOpiniones(7, listo(3))).toBe('lista')
  })

  it('una respuesta de otro producto se ignora: se sigue mostrando carga', () => {
    expect(vistaOpiniones(8, listo(3))).toBe('cargando')
    expect(vistaOpiniones(8, { estado: 'error', productoId: 7 })).toBe('cargando')
  })
})

describe('opiniones de la ficha · componente', () => {
  it('mientras carga muestra un espacio con role="status" y no dice que no hay opiniones', () => {
    const html = renderToStaticMarkup(createElement(OpinionesProducto, { productoId: 7 }))
    expect(html).toContain('role="status"')
    expect(html).toContain('aria-busy="true"')
    expect(html).not.toContain(i18n.t('product.opinionesVacioTitulo'))
  })

  it('sin productoId no se muestra el error de conexión', () => {
    const html = renderToStaticMarkup(createElement(OpinionesProducto, { productoId: undefined }))
    expect(html).not.toContain(i18n.t('comprador.seguimiento.errorTexto'))
    expect(html).not.toContain('role="status"')
  })

  it('el fallo muestra el aviso de conexión con Reintentar de 44 px y vuelve a pedir', () => {
    expect(fuente).toContain("t('comprador.seguimiento.errorTexto')")
    expect(fuente).toContain("t('comprador.seguimiento.reintentar')")
    expect(fuente).toContain('h-[44px]')
    expect(fuente).toContain('onClick={reintentar}')
    expect(fuente).toContain('intento')
  })

  it('el número repetido junto a cada barra está oculto para lectores de pantalla', () => {
    expect(fuente).toMatch(/aria-hidden="true" className="w-6 shrink-0 text-right"/)
  })
})
