import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it } from 'vitest'
import '@/i18n'
import i18n from '@/i18n'
import esJson from '@/i18n/locales/es.json'
import enJson from '@/i18n/locales/en.json'
import ptJson from '@/i18n/locales/pt.json'

const panel = await import('./TiendaRapidaPanel')
const { Abiertas, avisoDeCopia, CAMPO_TEL, CLASE_ACCION_FILA, CLASE_FOCO, CLASE_TEXTO_CAMPO, clasePlazo, estadoAbiertas, iniciaCreacion, pasoNuevo, presionadoPlazo } = panel

const claves = [panel.CLAVE_ERROR, panel.CLAVE_REINTENTO, panel.CLAVES_COPIA.ok, panel.CLAVES_COPIA.fallo]

/** Lee la clave por su ruta ('tienda.enlaceCopiado') directo del JSON: sin fallback es que oculte claves faltantes. */
function textoDe(locale: unknown, clave: string): string | undefined {
  let nodo: unknown = locale
  for (const parte of clave.split('.')) {
    if (!nodo || typeof nodo !== 'object') return undefined
    nodo = (nodo as Record<string, unknown>)[parte]
  }
  return typeof nodo === 'string' && nodo.trim() ? nodo : undefined
}

describe('avisos de tiendas rápidas', () => {
  it('las claves del aviso de carga y de copiar existen en es, en y pt', () => {
    for (const locale of [esJson, enJson, ptJson] as const) {
      for (const clave of claves) {
        expect(textoDe(locale, clave)).toBeTruthy()
      }
    }
    for (const clave of claves) {
      expect(i18n.t(clave)).not.toBe(clave)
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

  it('el paso de la persona pinta teléfono tipo tel y el aviso como alerta', () => {
    const nada = () => {}
    const html = renderToStaticMarkup(createElement(panel.PasoPersona, {
      persona: '', setPersona: nada, telefono: '', setTelefono: nada, onAtras: nada, onSigue: nada,
      aviso: 'Escribí el nombre de la persona.', setAviso: nada,
    }))
    expect(html).toContain('type="tel"')
    expect(html).toContain('role="alert"')
    expect(html).toContain('text-base')
  })

  it('el paso del plazo marca el plazo elegido con aria-pressed', () => {
    const nada = () => {}
    const html = renderToStaticMarkup(createElement(panel.PasoPlazo, {
      dias: 30, setDias: nada, negocio: 'Mi tienda', persona: 'Ana', onAtras: nada, onCrear: nada,
      ocupado: false, aviso: '',
    }))
    expect(html.match(/aria-pressed="true"/g)).toHaveLength(1)
    expect(html.match(/aria-pressed="false"/g)?.length).toBeGreaterThan(0)
  })

  it('ni el enlace ni el token ni los datos del cliente van a la consola', () => {
    const err = Object.assign(new Error('fallo de red'), {
      config: { data: { persona: 'Ana Pérez', telefono: '88887777', token: 'tok-secreto' } },
      response: { data: { token: 'tok-abc' } },
    })
    const visto = panel.mensajeLog(err)
    expect(visto).toBe('fallo de red')
    expect(visto).not.toContain('Ana')
    expect(visto).not.toContain('88887777')
    expect(visto).not.toContain('tok')
    expect(panel.mensajeLog('texto raro')).toBe('error')
  })
})
