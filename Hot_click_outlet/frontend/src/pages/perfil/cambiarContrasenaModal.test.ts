import { describe, expect, it } from 'vitest'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import { ToastProvider } from '@/components/ui/Toast'
import es from '@/i18n/locales/es.json'
import ChangePasswordModal from './ChangePasswordModal'

const pintar = () => renderToStaticMarkup(
  createElement(MemoryRouter, null,
    createElement(ToastProvider, null,
      createElement(ChangePasswordModal, { open: true, onClose: () => {}, refreshToken: 'rt' }))),
)

describe('ChangePasswordModal (ventana de cambiar contraseña, dibujo estático)', () => {
  it('dibuja los tres campos de contraseña y el aviso de política', () => {
    const html = pintar()
    expect(html.match(/type="password"/g)).toHaveLength(3)
    expect(html).toContain(es.profile.passwordWarning)
    expect(html).toContain(es.profile.updatePassword)
  })

  it('sin minLength nativo: la política la canta revisarCambioContrasena, no el navegador', () => {
    const html = pintar()
    expect(html).not.toMatch(/minlength/i)
  })
})
