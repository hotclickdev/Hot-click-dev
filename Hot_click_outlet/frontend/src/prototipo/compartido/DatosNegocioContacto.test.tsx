import { readFileSync } from 'node:fs'
import { createElement, type ReactElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { I18nextProvider } from 'react-i18next'
import { describe, expect, it } from 'vitest'
import i18n from '@/i18n'
import { formatTelefonoCR } from '@/utils/telefono'
import SeccionIdentidad from '@/features/aparienciaTienda/SeccionIdentidad'
import SeccionColores from '@/features/aparienciaTienda/SeccionColores'
import { CLAVES_COLOR, type ColoresMarca } from '@/features/aparienciaTienda/colores'
import { errorWhatsappNegocio } from './datosNegocioHelpers'

function render(componente: ReactElement): string {
  return renderToStaticMarkup(
    createElement(I18nextProvider, { i18n }, componente),
  )
}

describe('Datos del negocio: contacto y ayudas', () => {
  const src = readFileSync(new URL('./DatosNegocioPage.tsx', import.meta.url), 'utf8')

  it('muestra el WhatsApp con formato, teclado telefónico y error inline sin cambiar el payload', () => {
    expect(src).toContain('formatTelefonoCR(form.whatsapp)')
    expect(src).toContain('inputMode="tel"')
    expect(src).toContain('placeholder="Ej: 8888-8888"')
    expect(src).toContain('errorMensaje={errorWhatsappNegocio(form.whatsapp)}')
    expect(src).toContain("setCampo('whatsapp')(digitosTelefonoCR(v))")
    expect(errorWhatsappNegocio('8888')).not.toBeNull()
    expect(errorWhatsappNegocio('88888888')).toBeNull()
    expect(formatTelefonoCR('88888888')).toBe('8888-8888')
  })

  it('agrega ejemplos en los campos de perfil', () => {
    expect(src).toContain('placeholder="Ej: Panadería La Esquina"')
    expect(src).toContain('placeholder="Ej: @tunegocio"')
    expect(src).toContain('placeholder="Ej: Panadería artesanal con productos frescos"')
    expect(src).toContain('placeholder="Ej: GAM y envíos a todo el país"')
  })
})

describe('Apariencia: errores de validación con estilo de peligro', () => {
  it('SeccionIdentidad muestra el nombre requerido con text-hc-danger', () => {
    const html = render(
      createElement(SeccionIdentidad, {
        nombre: '',
        onNombre: () => {},
        logoUrl: null,
        logoNuevo: false,
        onLogo: () => {},
      }),
    )
    expect(html).toMatch(/role="alert" class="[^"]*text-hc-danger/)
  })

  it('SeccionColores muestra el formato inválido con text-hc-danger', () => {
    const vacios = Object.fromEntries(CLAVES_COLOR.map((clave) => [clave, ''])) as ColoresMarca
    const html = render(createElement(SeccionColores, { colores: vacios, onCambiar: () => {} }))
    expect(html).toContain('role="alert"')
    expect(html).toContain('text-hc-danger')
  })
})
