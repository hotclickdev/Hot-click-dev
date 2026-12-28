// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { act, cleanup, fireEvent, render, screen } from '@testing-library/react'
import { createElement } from 'react'
import ReportarProductoButton from './ReportarProductoButton'
import { MOTIVOS_REPORTE, reporteProductoService } from '@/services/moderacionService'
import { LIMITE_DETALLE, datosReporte, estadoInicial, motivoInicial } from './reportarProductoDatos'
import type { Id } from '@/types/api'

const toastQA = vi.hoisted(() => ({ avisos: [] as Array<{ message: string; type?: string }> }))
const sesionQA = vi.hoisted(() => ({ token: 'token-qa' as string | null }))

vi.mock('@/components/ui/Toast', () => ({
  useToast: () => (aviso: { message: string; type?: string }) => {
    toastQA.avisos.push(aviso)
  },
}))

vi.mock('@/store/authStore', () => ({
  default: Object.assign(
    (selector: (s: { token: string | null }) => unknown) => selector({ token: sesionQA.token }),
    { getState: () => ({ token: sesionQA.token }) },
  ),
}))

vi.mock('@/services/moderacionService', async (importOriginal) => {
  const real = await importOriginal<typeof import('@/services/moderacionService')>()
  return { ...real, reporteProductoService: { ...real.reporteProductoService, crear: vi.fn() } }
})

const crear = vi.mocked(reporteProductoService.crear)
const BOTON_REPORTE = 'Reportar este producto'
const ENVIAR = 'Enviar'
const CANCELAR = 'Cancelar'

const renderBoton = (productoId: Id) => render(createElement(ReportarProductoButton, { productoId }))
const abrirFormulario = () => fireEvent.click(screen.getByRole('button', { name: BOTON_REPORTE }))
const colgada = () => new Promise<never>(() => {})

beforeEach(() => {
  toastQA.avisos.length = 0
  sesionQA.token = 'token-qa'
  crear.mockReset()
})

afterEach(() => {
  cleanup()
})

describe('estado inicial del reporte de producto', () => {
  it('arranca con el primer motivo de la lista', () => {
    expect(motivoInicial()).toBe(MOTIVOS_REPORTE[0].id)
    expect(estadoInicial()).toEqual({ motivo: MOTIVOS_REPORTE[0].id, detalle: '' })
  })
})

describe('datos que se envían', () => {
  it('quita los espacios de sobra del detalle', () => {
    expect(datosReporte(7, 'SPAM', '  hola  ')).toEqual({ productoId: 7, motivo: 'SPAM', detalle: 'hola' })
  })

  it('si el detalle queda vacío no se manda detalle', () => {
    expect(datosReporte(7, 'SPAM', '   ')).toEqual({ productoId: 7, motivo: 'SPAM', detalle: undefined })
  })

  it('el detalle no pasa del largo que acepta el servidor (2000)', () => {
    expect(LIMITE_DETALLE).toBe(2000)
    expect(datosReporte(7, 'OTRO', 'a'.repeat(2001)).detalle).toHaveLength(2000)
  })
})

describe('interacción real con el formulario (QA lector de pantalla)', () => {
  it('el «Enviar» no manda dos reportes con dos toques seguidos', async () => {
    crear.mockImplementation(() => colgada())
    renderBoton(7)
    abrirFormulario()
    const enviar = screen.getByRole('button', { name: ENVIAR })
    await act(async () => {
      fireEvent.click(enviar)
      fireEvent.click(enviar)
    })
    expect(crear).toHaveBeenCalledTimes(1)
  })

  it('«Reportar» alterna el formulario: abre y cierra con aria-expanded', () => {
    renderBoton(7)
    const boton = screen.getByRole('button', { name: BOTON_REPORTE })
    expect(boton.getAttribute('aria-expanded')).toBe('false')
    fireEvent.click(boton)
    expect(boton.getAttribute('aria-expanded')).toBe('true')
    expect(screen.getByRole('combobox')).not.toBeNull()
    fireEvent.click(boton)
    expect(boton.getAttribute('aria-expanded')).toBe('false')
    expect(screen.queryByRole('combobox')).toBeNull()
  })

  it('al enviar con éxito el foco vuelve al botón «Reportar» y avisa con un toast', async () => {
    crear.mockResolvedValue({ data: {} } as never)
    renderBoton(7)
    abrirFormulario()
    await act(async () => {
      fireEvent.click(screen.getByRole('button', { name: ENVIAR }))
    })
    expect(screen.queryByRole('combobox')).toBeNull()
    expect(document.activeElement).toBe(screen.getByRole('button', { name: BOTON_REPORTE }))
    expect(toastQA.avisos).toEqual([{ message: 'Gracias. Revisamos tu reporte.', type: 'success' }])
  })

  it('al cancelar el foco vuelve al botón «Reportar»', async () => {
    renderBoton(7)
    abrirFormulario()
    await act(async () => {
      fireEvent.click(screen.getByRole('button', { name: CANCELAR }))
    })
    expect(screen.queryByRole('combobox')).toBeNull()
    expect(document.activeElement).toBe(screen.getByRole('button', { name: BOTON_REPORTE }))
  })

  it('si falla muestra el error con role="alert" y un reintento lo limpia', async () => {
    crear.mockRejectedValueOnce(new Error('qa'))
    renderBoton(7)
    abrirFormulario()
    await act(async () => {
      fireEvent.click(screen.getByRole('button', { name: ENVIAR }))
    })
    expect(screen.getByRole('alert').textContent).toBe('No se pudo enviar el reporte')
    expect(toastQA.avisos.some((a) => a.type === 'error')).toBe(true)
    crear.mockImplementation(() => colgada())
    await act(async () => {
      fireEvent.click(screen.getByRole('button', { name: ENVIAR }))
    })
    expect(screen.queryByRole('alert')).toBeNull()
  })

  it('«Cancelar» se apaga mientras se envía', async () => {
    crear.mockImplementation(() => colgada())
    renderBoton(7)
    abrirFormulario()
    await act(async () => {
      fireEvent.click(screen.getByRole('button', { name: ENVIAR }))
    })
    expect((screen.getByRole('button', { name: CANCELAR }) as HTMLButtonElement).disabled).toBe(true)
  })

  it('si cambia el producto el formulario se cierra y arranca limpio', async () => {
    const vista = renderBoton(7)
    abrirFormulario()
    fireEvent.change(screen.getByRole('textbox'), { target: { value: 'qa' } })
    await act(async () => {
      vista.rerender(createElement(ReportarProductoButton, { productoId: 8 }))
    })
    expect(screen.queryByRole('combobox')).toBeNull()
    abrirFormulario()
    expect((screen.getByRole('textbox') as HTMLTextAreaElement).value).toBe('')
  })

  it('una respuesta tardía del producto anterior no toca al producto nuevo ni bloquea su envío', async () => {
    let resolver: (v: unknown) => void = () => {}
    crear.mockImplementation(() => new Promise((resolve) => { resolver = resolve }) as never)
    const vista = renderBoton(7)
    abrirFormulario()
    await act(async () => {
      fireEvent.click(screen.getByRole('button', { name: ENVIAR }))
    })
    await act(async () => {
      vista.rerender(createElement(ReportarProductoButton, { productoId: 8 }))
    })
    await act(async () => {
      resolver({ data: {} })
    })
    expect(toastQA.avisos).toHaveLength(0)
    abrirFormulario()
    await act(async () => {
      fireEvent.click(screen.getByRole('button', { name: ENVIAR }))
    })
    expect(crear).toHaveBeenCalledTimes(2)
    expect(crear).toHaveBeenLastCalledWith(8, MOTIVOS_REPORTE[0].id, undefined)
  })
})
