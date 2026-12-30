import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it, vi } from 'vitest'
import type { UbicacionDespachoForm } from '@/hooks/useUbicacionDespachoForm'
import UbicacionDespachoFieldset from './UbicacionDespachoFieldset'
import StepDatosEmpresa from '@/pages/registro-empresa/StepDatosEmpresa'

vi.mock('@/prototipo/compartido/CamposUbicacion', () => ({
  default: () => createElement('div', { 'data-testid': 'campos-ubicacion' }),
}))

const FORM_UBICACION = {
  ubicacion: {
    provincia: '',
    canton: '',
    distrito: '',
    direccionExacta: '',
    permiteRetiroCliente: false,
  },
  setUbicacion: () => undefined,
  errores: {},
  validar: () => false,
  reiniciar: () => undefined,
} as UbicacionDespachoForm

const HELP_OPCIONAL =
  'Podés cargarla ahora o después desde tu panel. Si empezás a llenarla, completá provincia, cantón y dirección.'

describe('UbicacionDespachoFieldset', () => {
  it('por defecto muestra el legend obligatorio con asterisco', () => {
    const html = renderToStaticMarkup(createElement(UbicacionDespachoFieldset, { form: FORM_UBICACION }))
    expect(html).toContain('Ubicación de despacho *')
    expect(html).not.toContain('(opcional)')
    expect(html).toContain('La necesitamos para aprobar el negocio.')
  })

  it('con opcional muestra el legend y la ayuda sin asterisco ni bloqueo', () => {
    const html = renderToStaticMarkup(
      createElement(UbicacionDespachoFieldset, { form: FORM_UBICACION, opcional: true }),
    )
    expect(html).toContain('Ubicación de despacho (opcional)')
    expect(html).not.toContain('Ubicación de despacho *')
    expect(html).toContain(HELP_OPCIONAL)
    expect(html).not.toContain('La necesitamos para aprobar el negocio.')
  })

  it('StepDatosEmpresa muestra la ubicación como opcional', () => {
    const html = renderToStaticMarkup(
      createElement(StepDatosEmpresa, {
        form: {
          nombreEmpresa: '',
          correoEmpresa: '',
          telefonoEmpresa: '',
          nombreAdmin: '',
          correoAdmin: '',
          passwordAdmin: '',
          telefonoAdmin: '',
          situacionFiscal: '',
          aceptaDeclaracionFiscal: false,
        },
        ubicacion: FORM_UBICACION,
        error: '',
        onCampo: () => () => undefined,
        onTelefono: () => undefined,
        onSituacionFiscalChange: () => undefined,
        onAceptaDeclaracionChange: () => undefined,
        onSubmit: () => undefined,
      }),
    )
    expect(html).toContain('Ubicación de despacho (opcional)')
    expect(html).toContain(HELP_OPCIONAL)
    expect(html).not.toContain('Ubicación de despacho *')
  })
})
