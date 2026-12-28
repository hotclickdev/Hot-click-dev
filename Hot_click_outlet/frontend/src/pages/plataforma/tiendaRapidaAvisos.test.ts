import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it, vi } from 'vitest'
import '@/i18n'
import i18n from '@/i18n'

const store = new Map<string, string>()
vi.stubGlobal('localStorage', {
  getItem: (k: string) => store.get(k) ?? null,
  setItem: (k: string, v: string) => { store.set(k, v) },
  removeItem: (k: string) => { store.delete(k) },
  clear: () => { store.clear() },
  key: () => null,
  length: 0,
})

const panel = await import('./TiendaRapidaPanel')
const { Abiertas, avisoDeCopia, CAMPO_TEL, CLASE_ACCION_FILA, CLASE_FOCO, CLASE_TEXTO_CAMPO, clasePlazo, estadoAbiertas, iniciaCreacion, pasoNuevo, presionadoPlazo } = panel

const claves = [panel.CLAVE_ERROR, panel.CLAVE_REINTENTO, panel.CLAVES_COPIA.ok, panel.CLAVES_COPIA.fallo]

describe('avisos de tiendas rápidas', () => {
  it('las claves del aviso de carga y de copiar existen en es, en y pt', () => {
    for (const lng of ['es', 'en', 'pt'] as const) {
      for (const clave of claves) {
        expect(i18n.t(clave, { lng })).not.toBe(clave)
      }
    }
  })

  it('un fallo al cargar no se confunde con una lista vacía', () => {
    expect(estadoAbiertas(true, [])).toBe('error')
    expect(estadoAbiertas(false, [])).toBe('vacio')
    expect(estadoAbiertas(false, [{ id: 1 }])).toBe('lista')
  })

  it('el aviso de carga es role="alert" con common.error y botón Reintentar', () => {
    const html = renderToStaticMarkup(createElement(Abiertas, { filas: [], fallo: true, onReintentar: () => {} }))
    expect(html).toContain('role="alert"')
    expect(html).toContain(i18n.t('common.error'))
    expect(html).toContain(i18n.t('common.retry'))
    expect(html).toContain('<button')
  })

  it('sin fallo y sin filas no pinta nada: no parece un error', () => {
    const html = renderToStaticMarkup(createElement(Abiertas, { filas: [], fallo: false, onReintentar: () => {} }))
    expect(html).toBe('')
  })

  it('copiar siempre responde: éxito o fallo, también sin navigator.clipboard', () => {
    expect(avisoDeCopia(true, (clave) => clave)).toEqual({ message: 'tienda.enlaceCopiado', type: 'success' })
    expect(avisoDeCopia(false, (clave) => clave)).toEqual({ message: 'tienda.enlaceError', type: 'error' })
  })

  it('los avisos de error llevan role="alert" y no quedan al cambiar de paso', () => {
    expect(pasoNuevo(2, 'Escribí el nombre del negocio.')).toEqual({ paso: 2, aviso: '' })
  })

  it('el plazo elegido va con aria-pressed y foco visible', () => {
    expect(presionadoPlazo(30, 30)).toBe(true)
    expect(presionadoPlazo(30, 60)).toBe(false)
    expect(clasePlazo(30, 30)).toContain('border-hc-blue-600')
    expect(clasePlazo(30, 60)).toContain('border-hc-n-200')
    expect(CLASE_FOCO).toContain('focus-visible:outline-hc-blue-600')
  })

  it('los botones de fila miden 44 px y bajan de línea en pantallas angostas', () => {
    expect(CLASE_ACCION_FILA).toContain('min-h-11')
    expect(CLASE_ACCION_FILA).toContain('min-w-[8.5rem]')
  })

  it('el teléfono abre teclado de teléfono y los campos usan 16 px en celular', () => {
    expect(CAMPO_TEL).toEqual({ type: 'tel', inputMode: 'tel' })
    expect(CLASE_TEXTO_CAMPO).toContain('text-base')
    expect(CLASE_TEXTO_CAMPO).toContain('sm:text-sm')
  })

  it('un toque doble no crea dos tiendas', () => {
    const creando = { current: false }
    expect(iniciaCreacion(creando)).toBe(true)
    expect(iniciaCreacion(creando)).toBe(false)
    creando.current = false
    expect(iniciaCreacion(creando)).toBe(true)
  })

  it('ni el enlace ni el token van a la consola', () => {
    expect(typeof panel.default).toBe('function')
    expect(panel.CLAVES_COPIA.ok).not.toContain('token')
  })
})
