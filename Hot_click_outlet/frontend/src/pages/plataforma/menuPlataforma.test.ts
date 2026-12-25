import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { describe, expect, it } from 'vitest'
import en from '@/i18n/locales/en.json'
import es from '@/i18n/locales/es.json'
import pt from '@/i18n/locales/pt.json'
import { GRUPOS, TODOS, itemsVisibles } from './menuPlataforma'

type Panel = { grupos: Record<string, string>; menu: Record<string, string> }
const paneles: Record<string, Panel> = { es: es.panelPlataforma, en: en.panelPlataforma, pt: pt.panelPlataforma }

describe('S-045: menú del panel de plataforma traducido', () => {
  it('cada grupo y cada entrada tiene texto en es, en y pt', () => {
    for (const [idioma, panel] of Object.entries(paneles)) {
      for (const grupo of GRUPOS) expect(panel.grupos[grupo.id], `${idioma} grupo ${grupo.id}`).toBeTruthy()
      for (const item of TODOS) expect(panel.menu[item.clave], `${idioma} menú ${item.clave}`).toBeTruthy()
    }
  })

  it('en inglés y portugués Rutas de reparto y el buscador no quedan en español', () => {
    expect(en.panelPlataforma.menu.rutas).toBe('Delivery routes')
    expect(pt.panelPlataforma.menu.rutas).not.toBe(es.panelPlataforma.menu.rutas)
    expect(en.panelPlataforma.buscarPlaceholder).not.toBe(es.panelPlataforma.buscarPlaceholder)
    expect(pt.panelPlataforma.buscarEtiqueta).not.toBe(es.panelPlataforma.buscarEtiqueta)
  })

  it('mismas rutas de antes', () => {
    expect(TODOS.map((i) => i.to)).toContain('/plataforma/rutas')
    expect(TODOS).toHaveLength(15)
  })

  it('Paquetes de inventario solo aparece con su interruptor encendido', () => {
    const apagado = itemsVisibles(TODOS, { paquetes: false })
    expect(apagado).toHaveLength(14)
    expect(apagado.map((i) => i.to)).not.toContain('/plataforma/paquetes')
    expect(itemsVisibles(TODOS, { paquetes: true }).map((i) => i.to)).toContain('/plataforma/paquetes')
  })

  it('el cascarón ya no tiene las etiquetas fijas en español', () => {
    const fuente = readFileSync(resolve(__dirname, 'PlataformaShell.tsx'), 'utf8')
    expect(fuente).not.toMatch(/>Buscar tienda<|placeholder='Buscar|>Salir<|>Ver la cuenta</)
    expect(fuente).toContain('panelPlataforma.menu.')
  })
})
