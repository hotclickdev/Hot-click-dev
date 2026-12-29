import { createElement, type ReactElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import { I18nextProvider } from 'react-i18next'
import { describe, expect, it, vi } from 'vitest'
import i18n from '@/i18n'
import { digitosTelefonoCR, formatTelefonoCR } from '@/utils/telefono'
import SeccionIdentidad from '@/features/aparienciaTienda/SeccionIdentidad'
import SeccionColores from '@/features/aparienciaTienda/SeccionColores'
import { CLAVES_COLOR, type ColoresMarca } from '@/features/aparienciaTienda/colores'
import { DatosNegocioPage } from './DatosNegocioPage'
import {
  FORM_NEGOCIO_INICIAL,
  bodyPerfilDesdeForm,
  errorWhatsappNegocio,
  type FormNegocio,
} from './datosNegocioHelpers'

const estadoPagina = vi.hoisted(() => ({
  paso: 0,
  form: null as FormNegocio | null,
}))

vi.mock('react', async (importOriginal) => {
  const actual = await importOriginal<typeof import('react')>()
  return {
    ...actual,
    useState: <T,>(inicial: T | (() => T)) => {
      if (new Error().stack?.includes('DatosNegocioPage.tsx')) {
        if (inicial === 0) return actual.useState(estadoPagina.paso as unknown as T)
        if (inicial === true) return actual.useState(false as unknown as T)
        if (typeof inicial === 'object' && inicial !== null && 'whatsapp' in inicial) {
          return actual.useState((estadoPagina.form ?? inicial) as T)
        }
      }
      return actual.useState(inicial)
    },
  }
})

vi.mock('@/components/ui/Toast', () => ({
  useToast: () => () => undefined,
}))

vi.mock('@/store/authStore', () => {
  const auth = {
    userId: null,
    userName: '',
    setUserName: () => undefined,
    userRole: 'EMPRENDEDOR',
    rolEquipo: null,
  }
  return { default: (selector: (s: typeof auth) => unknown) => selector(auth) }
})

function render(componente: ReactElement): string {
  return renderToStaticMarkup(
    createElement(I18nextProvider, { i18n }, componente),
  )
}

function renderPagina(paso: number, form: FormNegocio = FORM_NEGOCIO_INICIAL): string {
  estadoPagina.paso = paso
  estadoPagina.form = form
  return render(
    createElement(
      MemoryRouter,
      null,
      createElement(DatosNegocioPage, { volverA: '/app', sinApariencia: true }),
    ),
  )
}

describe('Datos del negocio: contacto y ayudas', () => {
  it('muestra el WhatsApp con formato, teclado telefónico y error inline sin cambiar el payload', () => {
    const form: FormNegocio = { ...FORM_NEGOCIO_INICIAL, nombre: 'Panadería', whatsapp: '88888888' }
    const html = renderPagina(1, form)
    expect(html).toContain('value="8888-8888"')
    expect(html).toContain('type="tel"')
    expect(html).toMatch(/inputmode="tel"/i)
    expect(html).toContain('placeholder="Ej: 8888-8888"')

    const mostrado = formatTelefonoCR(form.whatsapp)
    const trasEditar = { ...form, whatsapp: digitosTelefonoCR(mostrado) }
    expect(mostrado).toBe('8888-8888')
    expect(bodyPerfilDesdeForm(trasEditar, '')).toEqual(bodyPerfilDesdeForm(form, ''))

    const conError = renderPagina(1, { ...form, whatsapp: '8888' })
    expect(errorWhatsappNegocio('8888')).not.toBeNull()
    expect(conError).toContain(errorWhatsappNegocio('8888') as string)
    expect(conError).toMatch(/class="[^"]*text-hc-danger"[^>]*role="alert"/)
    expect(errorWhatsappNegocio('88888888')).toBeNull()
  })

  it('agrega ejemplos en los campos de perfil renderizados', () => {
    const identidad = renderPagina(0)
    expect(identidad).toContain('placeholder="Ej: Panadería La Esquina"')

    const contacto = renderPagina(1, { ...FORM_NEGOCIO_INICIAL, whatsapp: '88888888' })
    expect(contacto).toContain('placeholder="Ej: 8888-8888"')
    expect(contacto).toContain('placeholder="Ej: @tunegocio"')

    const publico = renderPagina(2)
    expect(publico).toContain('placeholder="Ej: Panadería artesanal con productos frescos"')
    expect(publico).toContain('placeholder="Ej: GAM y envíos a todo el país"')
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
    expect(html).toMatch(/role="alert" class="[^"]*text-hc-danger/)
  })
})
