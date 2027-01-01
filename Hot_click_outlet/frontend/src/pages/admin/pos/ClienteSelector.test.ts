import { describe, expect, it } from 'vitest'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { readFileSync } from 'node:fs'
import path from 'node:path'
import { I18nextProvider } from 'react-i18next'
import { ToastProvider } from '@/components/ui/Toast'
import i18n from '@/i18n'
import ClienteSelector from './ClienteSelector'
import type { ClienteSeleccionadoPos } from './posHelpers'

const fuente = readFileSync(path.resolve(__dirname, 'ClienteSelector.tsx'), 'utf8')
const campos = fuente.match(/<input\b[\s\S]*?\/>/g) ?? []

const pintar = (cliente: ClienteSeleccionadoPos) => renderToStaticMarkup(
  createElement(I18nextProvider, { i18n }, createElement(ToastProvider, null, createElement(ClienteSelector, {
    cliente, onChange: () => undefined,
  }))),
)

describe('selector de cliente de la caja: accesible con teclado y lector', () => {
  it('cerrado, el botón anuncia aria-expanded="false" y no apunta a un panel inexistente', async () => {
    await i18n.changeLanguage('es')
    const html = pintar(null)
    expect(html).toContain('aria-expanded="false"')
    expect(html).not.toContain('aria-controls')
    expect(html).not.toContain('cliente-selector-panel')
    expect(html).not.toContain('role="status"')
    expect(html).toContain('Cliente: Mostrador')
  })

  it('con cliente elegido muestra el nombre y el botón de quitar etiquetado', async () => {
    await i18n.changeLanguage('es')
    const html = pintar({ id: 7, nombre: 'Ana' })
    expect(html).toContain('Ana')
    expect(html).toContain('aria-label="Quitar cliente"')
  })

  it('el botón que abre el panel anuncia el estado y apunta al id del panel solo cuando está abierto', () => {
    expect(fuente).toContain('aria-expanded={open}')
    expect(fuente).toContain('ref={botonRef}')
    expect(fuente).toContain('aria-controls={open ? ID_PANEL_CLIENTE : undefined}')
    expect(fuente).toContain('id={ID_PANEL_CLIENTE}')
    expect(fuente).toContain("const ID_PANEL_CLIENTE = 'cliente-selector-panel'")
  })

  it('los tres campos de texto llevan aria-label con la clave de su placeholder', () => {
    expect(campos).toHaveLength(3)
    for (const clave of ['buscarPh', 'nombrePh', 'telefonoPh']) {
      const campo = campos.find((b) => b.includes(`pos.cliente.${clave}`)) ?? ''
      expect(campo).not.toBe('')
      expect(campo).toContain(`placeholder={t('pos.cliente.${clave}')}`)
      expect(campo).toContain(`aria-label={t('pos.cliente.${clave}')}`)
    }
  })

  it('las claves de los campos ya existen en es, en y pt (sin claves nuevas)', () => {
    for (const lng of ['es', 'en', 'pt']) {
      for (const clave of ['buscarPh', 'nombrePh', 'telefonoPh']) {
        expect(i18n.t(`pos.cliente.${clave}`, { lng })).not.toBe(`pos.cliente.${clave}`)
      }
    }
  })

  it('las pestañas anuncian el estado con aria-pressed y cada resultado mide al menos 44 px', () => {
    expect(fuente).toContain('aria-pressed={tab === tabItem.id}')
    const resultado = /key=\{c\.id\}[\s\S]*?className="([^"]+)"/.exec(fuente)?.[1] ?? ''
    expect(resultado).toContain('min-h-11')
    expect(resultado).toContain('items-center')
  })

  it('«buscando» y «sin resultados» van en un elemento con role="status"', () => {
    const estados = fuente.match(/<p role="status"[^>]*>\{t\('pos\.cliente\.(buscando|sinResultados)'\)\}/g) ?? []
    expect(estados).toHaveLength(2)
  })

  it('Escape con el panel abierto lo cierra, devuelve el foco al botón y no llega a los atajos de la caja', () => {
    const manejador = /const alTeclaPanel = \(e: KeyboardEvent<HTMLDivElement>\) => \{[\s\S]*?\n {2}\}/.exec(fuente)?.[0] ?? ''
    expect(manejador).toContain("e.key !== 'Escape'")
    expect(manejador).toContain('e.stopPropagation()')
    expect(manejador).toContain('setOpen(false)')
    expect(manejador).toContain('botonRef.current?.focus()')
    // Solo el panel detiene la propagación, y solo existe abierto.
    expect(fuente).toContain('id={ID_PANEL_CLIENTE} onKeyDown={alTeclaPanel}')
    expect(fuente.match(/onKeyDown=/g)).toHaveLength(1)
    expect(fuente.indexOf('onKeyDown={alTeclaPanel}')).toBeGreaterThan(fuente.indexOf('{open && ('))
    expect(fuente).not.toContain("addEventListener('keydown'")
  })
})
