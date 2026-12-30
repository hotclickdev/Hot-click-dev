import { describe, it, expect } from 'vitest'
import { decidirTeclaMazo, esControlEditable, type ElementoFoco } from './mazoTeclado'

const tecla = (extra: Record<string, unknown> = {}) =>
  ({ key: 'ArrowRight', altKey: false, ctrlKey: false, metaKey: false, shiftKey: false, repeat: false, defaultPrevented: false, foco: null, hayVentana: false, ...extra })

const foco = (tagName: string, extra: Partial<ElementoFoco> = {}): ElementoFoco => ({ tagName, ...extra })

describe('Descubrí · teclado del mazo', () => {
  it('flechas solas: → me gusta y ← saltar; otras teclas no hacen nada', () => {
    expect(decidirTeclaMazo(tecla())).toBe('meGusta')
    expect(decidirTeclaMazo(tecla({ key: 'ArrowLeft' }))).toBe('saltar')
    expect(decidirTeclaMazo(tecla({ key: ' ' }))).toBeNull()
    expect(decidirTeclaMazo(tecla({ key: 'a' }))).toBeNull()
  })

  it('flechas con Alt, Ctrl, Meta o Shift se ignoran (Alt+← vuelve en el navegador)', () => {
    expect(decidirTeclaMazo(tecla({ altKey: true }))).toBeNull()
    expect(decidirTeclaMazo(tecla({ ctrlKey: true }))).toBeNull()
    expect(decidirTeclaMazo(tecla({ metaKey: true }))).toBeNull()
    expect(decidirTeclaMazo(tecla({ shiftKey: true }))).toBeNull()
    expect(decidirTeclaMazo(tecla({ key: 'ArrowLeft', altKey: true }))).toBeNull()
  })

  it('tecla apretada (repeat) se ignora para no pasar muchas cartas de golpe', () => {
    expect(decidirTeclaMazo(tecla({ repeat: true }))).toBeNull()
    expect(decidirTeclaMazo(tecla({ key: 'ArrowLeft', repeat: true }))).toBeNull()
  })

  it('con el foco en un campo, selector, control deslizante o editable se ignora', () => {
    expect(decidirTeclaMazo(tecla({ foco: foco('INPUT') }))).toBeNull()
    expect(decidirTeclaMazo(tecla({ foco: foco('TEXTAREA') }))).toBeNull()
    expect(decidirTeclaMazo(tecla({ foco: foco('SELECT') }))).toBeNull()
    expect(decidirTeclaMazo(tecla({ foco: foco('DIV', { isContentEditable: true }) }))).toBeNull()
    expect(decidirTeclaMazo(tecla({ foco: foco('DIV', { getAttribute: () => 'slider' }) }))).toBeNull()
    expect(decidirTeclaMazo(tecla({ foco: foco('DIV', { getAttribute: () => 'combobox' }) }))).toBeNull()
    expect(decidirTeclaMazo(tecla({ key: 'ArrowLeft', foco: foco('INPUT') }))).toBeNull()
  })

  it('con el foco fuera de controles sí atiende la flecha', () => {
    expect(decidirTeclaMazo(tecla({ foco: foco('BODY') }))).toBe('meGusta')
    expect(decidirTeclaMazo(tecla({ foco: foco('BUTTON') }))).toBe('meGusta')
    expect(decidirTeclaMazo(tecla({ key: 'ArrowLeft', foco: foco('DIV') }))).toBe('saltar')
  })

  it('con una ventana abierta (aria-modal) se ignora', () => {
    expect(decidirTeclaMazo(tecla({ hayVentana: true }))).toBeNull()
    expect(decidirTeclaMazo(tecla({ key: 'ArrowLeft', hayVentana: true }))).toBeNull()
  })

  it('si otro componente ya atendió la tecla (defaultPrevented) se ignora', () => {
    expect(decidirTeclaMazo(tecla({ defaultPrevented: true }))).toBeNull()
    expect(decidirTeclaMazo(tecla({ key: 'ArrowLeft', defaultPrevented: true }))).toBeNull()
  })

  it('esControlEditable distingue controles con flechas propias', () => {
    expect(esControlEditable(null)).toBe(false)
    expect(esControlEditable(foco('P'))).toBe(false)
    expect(esControlEditable(foco('input'))).toBe(true)
    expect(esControlEditable(foco('DIV', { getAttribute: () => 'listbox' }))).toBe(true)
    expect(esControlEditable(foco('DIV', { getAttribute: () => null }))).toBe(false)
  })
})
