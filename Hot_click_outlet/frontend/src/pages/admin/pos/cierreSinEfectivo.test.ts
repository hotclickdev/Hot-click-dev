import { beforeAll, describe, expect, it } from 'vitest'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import i18n from '@/i18n'
import ConfirmarCierreSinEfectivo from './ConfirmarCierreSinEfectivo'
import { formatMontoPos } from './posHelpers'

function dibujar(props: { open?: boolean; esperado: number; guardando?: boolean }) {
  return renderToStaticMarkup(createElement(ConfirmarCierreSinEfectivo, {
    open: true, guardando: false, onCancelar: () => {}, onConfirmar: () => {}, ...props,
  }))
}

describe('confirmación de cierre con ₡0 contados (F2-12)', () => {
  beforeAll(async () => { await i18n.changeLanguage('es') })

  it('con efectivo esperado avisa el faltante exacto', () => {
    const html = dibujar({ esperado: 15000 })
    expect(html).toContain('¿Cerrar el turno con ₡0?')
    expect(html).toContain(`faltante de ₡${formatMontoPos(15000)}`)
    expect(html).toContain('Sí, cerrar con ₡0')
    expect(html).toContain('Volver a contar')
  })

  it('si no se esperaba efectivo no inventa un faltante', () => {
    expect(dibujar({ esperado: 0 })).not.toContain('faltante de')
  })

  it('cerrada no dibuja nada y guardando bloquea los botones', () => {
    expect(dibujar({ open: false, esperado: 0 })).toBe('')
    expect(dibujar({ esperado: 0, guardando: true }).match(/disabled=""/g)).toHaveLength(2)
  })
})
