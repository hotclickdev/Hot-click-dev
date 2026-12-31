// @vitest-environment jsdom
import { beforeAll, beforeEach, afterEach, describe, expect, it, vi, type Mock } from 'vitest'
import { act, cleanup, fireEvent, render, screen, within } from '@testing-library/react'
import BarcodeCameraScan, { escapeCierraCamara } from '@/components/inventario/BarcodeCameraScan'
import api from '@/services/api'
import i18n from '@/i18n'
import PosRetiroTelegramModal, { escapeCierraVentana } from './PosRetiroTelegramModal'

vi.mock('@/services/api', () => ({ default: { post: vi.fn() } }))
vi.mock('@/components/inventario/barcodeCameraDetector', () => ({
  crearDetectorCamara: vi.fn(async () => ({ detener: vi.fn() })),
}))

const t = (clave: string, opciones?: Record<string, unknown>) => i18n.t(clave, opciones) as string

const post = api.post as unknown as Mock
let resolver!: (v: unknown) => void

function tecla(key: string) {
  act(() => {
    document.dispatchEvent(new KeyboardEvent('keydown', { key }))
  })
}

function stubCamara(ok: boolean) {
  Object.defineProperty(window.navigator, 'mediaDevices', {
    configurable: true,
    value: {
      getUserMedia: ok
        ? vi.fn(async () => ({ getTracks: () => [] }))
        : vi.fn(async () => { throw new Error('sin cámara') }),
    },
  })
}

beforeAll(() => {
  // jsdom no calcula layout: sin rects la trampa de foco no encuentra controles.
  Object.defineProperty(Element.prototype, 'getClientRects', {
    configurable: true,
    value: () => [{ width: 10, height: 10 }],
  })
  vi.spyOn(HTMLMediaElement.prototype, 'play').mockImplementation(() => Promise.resolve())
})

beforeEach(() => {
  vi.clearAllMocks()
  stubCamara(true)
})

afterEach(cleanup)

describe('capas de Escape en la ventana de retiro de Telegram', () => {
  it('una tecla cierra una sola capa: con la cámara abierta, la ventana espera', () => {
    expect(escapeCierraCamara('Escape')).toBe(true)
    expect(escapeCierraVentana(true, true, false)).toBe(false)
  })

  it('con la cámara cerrada, Escape cierra la ventana', () => {
    expect(escapeCierraVentana(true, false, false)).toBe(true)
  })

  it('mientras se envía el canje, Escape no cierra nada', () => {
    expect(escapeCierraVentana(true, false, true)).toBe(false)
    expect(escapeCierraVentana(true, true, true)).toBe(false)
  })

  it('ventana cerrada: Escape no hace nada', () => {
    expect(escapeCierraVentana(false, false, false)).toBe(false)
  })

  it('teclas que no son Escape no tocan la cámara', () => {
    expect(escapeCierraCamara('Enter')).toBe(false)
    expect(escapeCierraCamara('Tab')).toBe(false)
  })
})

describe('la ventana de retiro por teclado', () => {
  it('es un diálogo con nombre, el foco entra al campo y los controles miden 44 px', () => {
    render(<PosRetiroTelegramModal open onClose={vi.fn()} />)
    const ventana = screen.getByRole('dialog', { name: t('pos.retiroTg.titulo') })
    expect(ventana.getAttribute('aria-modal')).toBe('true')
    expect(document.activeElement).toBe(screen.getByRole('textbox', { name: t('pos.retiroTg.campo') }))
    expect(screen.getByRole('textbox').className).toContain('text-base sm:text-sm')
    for (const clave of ['pos.retiroTg.escanear', 'pos.retiroTg.entregar', 'pos.retiroTg.cerrar']) {
      expect(screen.getByRole('button', { name: t(clave) }).className).toContain('min-h-11')
    }
  })

  it('Escape cierra la ventana', () => {
    const onClose = vi.fn()
    render(<PosRetiroTelegramModal open onClose={onClose} />)
    tecla('Escape')
    expect(onClose).toHaveBeenCalledTimes(1)
  })

  it('cerrada no dibuja nada', () => {
    const { container } = render(<PosRetiroTelegramModal open={false} onClose={vi.fn()} />)
    expect(container.childElementCount).toBe(0)
  })

  it('con la cámara abierta, Escape cierra solo la cámara', () => {
    const onClose = vi.fn()
    render(<PosRetiroTelegramModal open onClose={onClose} />)
    fireEvent.click(screen.getByRole('button', { name: t('pos.retiroTg.escanear') }))
    expect(screen.getByRole('dialog', { name: t('admin.escaner.titulo') })).toBeDefined()

    tecla('Escape')
    expect(onClose).not.toHaveBeenCalled()
    expect(screen.queryByRole('dialog', { name: t('admin.escaner.titulo') })).toBeNull()
    expect(screen.getByRole('dialog', { name: t('pos.retiroTg.titulo') })).toBeDefined()

    tecla('Escape')
    expect(onClose).toHaveBeenCalledTimes(1)
  })

  it('con la cámara abierta, Tab lo maneja la cámara: el foco no visita la ventana', () => {
    const onClose = vi.fn()
    render(<PosRetiroTelegramModal open onClose={onClose} />)
    fireEvent.click(screen.getByRole('button', { name: t('pos.retiroTg.escanear') }))
    const camara = screen.getByRole('dialog', { name: t('admin.escaner.titulo') })
    const cerrarCamara = within(camara).getByRole('button', { name: t('common.close') })
    expect(document.activeElement).toBe(cerrarCamara)

    const visitas: (EventTarget | null)[] = []
    screen.getByRole('dialog', { name: t('pos.retiroTg.titulo') }).addEventListener('focusin', (e) => visitas.push(e.target))
    tecla('Tab')
    expect(document.activeElement).toBe(cerrarCamara)
    expect(onClose).not.toHaveBeenCalled()
    expect(visitas).toHaveLength(0)
  })

  it('mientras se envía el canje, Escape no cierra nada y el resultado se anuncia', async () => {
    post.mockImplementation(() => new Promise((resolve) => { resolver = resolve }))
    const onClose = vi.fn()
    render(<PosRetiroTelegramModal open onClose={onClose} />)
    fireEvent.change(screen.getByRole('textbox', { name: t('pos.retiroTg.campo') }), { target: { value: ' OP-1 ' } })
    fireEvent.click(screen.getByRole('button', { name: t('pos.retiroTg.entregar') }))
    expect(post).toHaveBeenCalledWith('/pos/retiro-telegram/canjear', { codigo: 'OP-1' })

    tecla('Escape')
    expect(onClose).not.toHaveBeenCalled()

    await act(async () => {
      resolver({ data: { data: { numeroPedido: 'PED-9', comprador: 'Ana', items: [{ producto: 'Mesa', cantidad: 1 }] } } })
    })
    const estado = screen.getByRole('status')
    expect(estado.textContent).toContain(t('pos.retiroTg.entregado', { numero: 'PED-9' }))
    expect(estado.textContent).toContain(t('pos.retiroTg.comprador', { nombre: 'Ana' }))
    expect(estado.textContent).toContain('1 × Mesa')

    tecla('Escape')
    expect(onClose).toHaveBeenCalledTimes(1)
  })

  it('un canje inválido se anuncia y después Escape cierra la ventana', async () => {
    post.mockRejectedValueOnce({ response: { status: 404 } })
    const onClose = vi.fn()
    render(<PosRetiroTelegramModal open onClose={onClose} />)
    fireEvent.change(screen.getByRole('textbox', { name: t('pos.retiroTg.campo') }), { target: { value: 'X' } })
    fireEvent.click(screen.getByRole('button', { name: t('pos.retiroTg.entregar') }))

    expect((await screen.findByRole('alert')).textContent).toBe(t('pos.retiroTg.invalido'))
    // El aviso se pinta antes de que el efecto vuelva a escuchar Escape; sin esto falla a veces en CI.
    await act(async () => {})
    tecla('Escape')
    expect(onClose).toHaveBeenCalledTimes(1)
  })
})

describe('la cámara de la ventana por teclado', () => {
  it('es un diálogo con nombre, el foco entra en Cerrar y Escape la cierra', () => {
    const onClose = vi.fn()
    render(<BarcodeCameraScan crudo onScan={vi.fn()} onClose={onClose} />)
    const camara = screen.getByRole('dialog', { name: t('admin.escaner.titulo') })
    expect(camara.getAttribute('aria-modal')).toBe('true')
    const cerrarCamara = screen.getByRole('button', { name: t('common.close') })
    expect(document.activeElement).toBe(cerrarCamara)
    expect(cerrarCamara.className).toContain('min-h-11')

    tecla('Escape')
    expect(onClose).toHaveBeenCalledTimes(1)
  })

  it('sin cámara disponible, el error se anuncia', async () => {
    stubCamara(false)
    const onClose = vi.fn()
    render(<BarcodeCameraScan onScan={vi.fn()} onClose={onClose} />)
    await act(async () => {})
    expect((await screen.findByRole('alert')).textContent).toBe(t('admin.escaner.errorCamara'))
    expect(onClose).not.toHaveBeenCalled()
  })
})
