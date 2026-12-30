import { describe, expect, it, vi } from 'vitest'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import { crearIngreso, type EmpresaOpcion } from './empresaIngreso'
import EmpresaSelectionPage from './EmpresaSelectionPage'

const NEGOCIO: EmpresaOpcion = { id: 7, nombre: 'Panadería Ana', slug: 'pan-ana' }
const OTRO: EmpresaOpcion = { id: 9, nombre: 'Ferretería Beto' }

/** Duplicables de la fábrica: ningún depósito toca el api ni los stores reales. */
function dependencias() {
  const servicio = { seleccionarEmpresa: vi.fn() }
  const login = vi.fn()
  const navegar = vi.fn()
  const alIniciar = vi.fn()
  const alFallar = vi.fn()
  const planActual = vi.fn(() => null)
  const cargarTenant = vi.fn(async () => 'PYME')
  const deps = { tempToken: 'temporal', servicio, login, navegar, alIniciar, alFallar, planActual, cargarTenant }
  return { deps, servicio, login, navegar, alIniciar, alFallar, planActual, cargarTenant }
}

describe('Elegir negocio: ingreso (comportamiento)', () => {
  it('un segundo toque en el mismo tick no lanza otro ingreso, ni en otra tarjeta', async () => {
    const { deps, servicio, alIniciar, alFallar, login, navegar } = dependencias()
    let liberarPendiente: (respuesta: { data: unknown }) => void = () => {}
    servicio.seleccionarEmpresa.mockImplementation(
      () => new Promise((resolver) => { liberarPendiente = resolver }),
    )
    const ingreso = crearIngreso(deps)

    const primero = ingreso(NEGOCIO)
    const segundo = await ingreso(NEGOCIO)
    const otro = await ingreso(OTRO)

    expect(segundo).toBe(false)
    expect(otro).toBe(false)
    expect(servicio.seleccionarEmpresa).toHaveBeenCalledTimes(1)
    expect(alIniciar).toHaveBeenCalledTimes(1)
    expect(alIniciar).toHaveBeenCalledWith(7)
    expect(alFallar).not.toHaveBeenCalled()

    liberarPendiente({ data: { rol: 'ADMIN' } })
    await expect(primero).resolves.toBe(true)
    expect(login).toHaveBeenCalledWith({ rol: 'ADMIN' })
    expect(navegar).toHaveBeenCalledWith('/admin')
  })

  it('tras un error suelta el bloqueo, muestra el mensaje del API y se puede reintentar', async () => {
    const { deps, servicio, alFallar } = dependencias()
    servicio.seleccionarEmpresa
      .mockRejectedValueOnce({ response: { data: { message: 'El negocio está inactivo' } } })
      .mockResolvedValueOnce({ data: { data: { rol: 'EMPRENDEDOR', empresaId: 7 } } })
    const ingreso = crearIngreso(deps)

    await expect(ingreso(NEGOCIO)).resolves.toBe(false)
    expect(alFallar).toHaveBeenCalledWith('El negocio está inactivo')

    await expect(ingreso(NEGOCIO)).resolves.toBe(true)
    expect(servicio.seleccionarEmpresa).toHaveBeenCalledTimes(2)
  })

  it('sin mensaje del API usa el mensaje de respaldo', async () => {
    const { deps, servicio, alFallar } = dependencias()
    servicio.seleccionarEmpresa.mockRejectedValueOnce(new Error('red'))
    const ingreso = crearIngreso(deps)

    await expect(ingreso(NEGOCIO)).resolves.toBe(false)
    expect(alFallar).toHaveBeenCalledWith('Error al seleccionar el negocio')
  })

  it('ingresa, carga el tenant y va al panel del plan', async () => {
    const { deps, servicio, login, cargarTenant, navegar, alFallar } = dependencias()
    servicio.seleccionarEmpresa.mockResolvedValue({ data: { data: { rol: 'EMPRENDEDOR', empresaId: 7 } } })
    const ingreso = crearIngreso(deps)

    await expect(ingreso(NEGOCIO)).resolves.toBe(true)
    expect(login).toHaveBeenCalledWith({ rol: 'EMPRENDEDOR', empresaId: 7 })
    expect(cargarTenant).toHaveBeenCalledTimes(1)
    expect(navegar).toHaveBeenCalledWith('/pyme')
    expect(alFallar).not.toHaveBeenCalled()
  })

  it('sin empresaId (admin) no recarga el tenant y va al panel por rol', async () => {
    const { deps, servicio, cargarTenant, navegar } = dependencias()
    servicio.seleccionarEmpresa.mockResolvedValue({ data: { rol: 'ADMIN' } })
    const ingreso = crearIngreso(deps)

    await expect(ingreso(NEGOCIO)).resolves.toBe(true)
    expect(cargarTenant).not.toHaveBeenCalled()
    expect(navegar).toHaveBeenCalledWith('/admin')
  })
})

const render = (empresas: EmpresaOpcion[]) =>
  renderToStaticMarkup(
    createElement(
      MemoryRouter,
      { initialEntries: [{ pathname: '/elegir-negocio', state: { tempToken: 'temporal', empresas } }] },
      createElement(EmpresaSelectionPage),
    ),
  )

describe('Elegir negocio: DOM inicial', () => {
  it('muestra las tarjetas con @slug, sin spinner, sin error y sin bloqueo al inicio', () => {
    const html = render([NEGOCIO])
    expect(html).toContain('Panadería Ana')
    expect(html).toContain('@pan-ana')
    expect(html).toContain('aria-busy="false"')
    expect(html).not.toContain('role="status"')
    expect(html).not.toContain('role="alert"')
    expect(html).not.toContain('disabled=""')
  })

  it('sin slug no muestra arroba suelta', () => {
    const html = render([OTRO])
    expect(html).toContain('Ferretería Beto')
    expect(html).not.toContain('@')
  })
})
