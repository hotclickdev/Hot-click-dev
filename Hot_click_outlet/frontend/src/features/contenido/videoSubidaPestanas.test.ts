// @vitest-environment jsdom
import { createElement } from 'react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { act, cleanup, fireEvent, render, screen } from '@testing-library/react'
import i18n from '@/i18n'

const store = new Map<string, string>()
vi.stubGlobal('localStorage', {
  getItem: (k: string) => store.get(k) ?? null,
  setItem: (k: string, v: string) => { store.set(k, v) },
  removeItem: (k: string) => { store.delete(k) },
  clear: () => { store.clear() },
  key: () => null,
  length: 0,
})

const { default: PasoMedios, pestanaConTeclado } = await import('./PasoMedios')
const { default: VideoUploader } = await import('./VideoUploader')
const { contenidoService } = await import('@/services/contenidoService')
const { FORMULARIO_VACIO } = await import('./contenidoValidacion')

const subirVideo = vi.spyOn(contenidoService, 'subirVideo')

const archivo = () => new File(['v'], 'v.mp4', { type: 'video/mp4' })
const videoSubido = { videoClave: 'videos/x.mp4', videoUrl: null, posterUrl: null, enRevision: false, duracionSegundos: 30 }
const videoActual = { clave: 'videos/x.mp4', url: null, poster: null, enRevision: false }

let resolverSubida!: (v: typeof videoSubido) => void
const programarSubida = () => {
  subirVideo.mockImplementation(
    () => new Promise<typeof videoSubido>((res) => { resolverSubida = res }),
  )
}

const propsBase = {
  form: FORMULARIO_VACIO,
  errores: {},
  enRevision: new Set<string>(),
  video: null,
  onCambio: () => {},
  onFotoAgregada: () => {},
  onFotoQuitada: () => {},
  onFotoReemplazada: () => {},
  onVideoSubido: () => {},
  onVideoQuitado: () => {},
}

const propsUploader = {
  habilitado: true,
  actual: null,
  onSubido: vi.fn(),
  onQuitar: vi.fn(),
  onIrAEnlace: vi.fn(),
  onSubiendoCambio: vi.fn(),
}

const pintar = (form: Partial<typeof FORMULARIO_VACIO> = {}) =>
  render(createElement(PasoMedios, { ...propsBase, form: { ...FORMULARIO_VACIO, ...form } }))

const pintarUploader = (props: Partial<typeof propsUploader> = {}) =>
  render(createElement(VideoUploader, { ...propsUploader, ...props }))

afterEach(() => {
  cleanup()
  subirVideo.mockReset()
})

describe('pestañas de medios: los tres paneles viven en la página', () => {
  it('los ids de aria-controls existen: cada botón apunta a su panel', () => {
    const html = pintar().container.innerHTML
    for (const k of ['fotos', 'video', 'enlace']) {
      expect(html).toContain(`id="tab-medios-${k}"`)
      expect(html).toContain(`aria-controls="panel-medios-${k}"`)
      expect(html).toContain(`id="panel-medios-${k}"`)
      expect(html).toContain(`aria-labelledby="tab-medios-${k}"`)
    }
  })

  it('con Fotos elegida, video y enlace quedan montados pero escondidos', () => {
    const html = pintar().container.innerHTML
    expect(html).not.toMatch(/id="panel-medios-fotos"[^>]*hidden/)
    expect(html).toMatch(/id="panel-medios-video"[^>]*hidden/)
    expect(html).toMatch(/id="panel-medios-enlace"[^>]*hidden/)
    // El uploader de video está vivo aunque su panel esté escondido: si el usuario va a Fotos y
    // vuelve, la subida en curso sigue en pantalla.
    expect(html).toContain('data-testid="contenido-input-video"')
  })

  it('el foco con teclado entra solo por la pestaña elegida', () => {
    const html = pintar().container.innerHTML
    expect(html).toMatch(/id="tab-medios-fotos"[^>]*tabindex="0"/)
    expect(html).toMatch(/id="tab-medios-video"[^>]*tabindex="-1"/)
    expect(html).toMatch(/id="tab-medios-enlace"[^>]*tabindex="-1"/)
  })

  it('flechas, Inicio y Fin mueven la pestaña en círculo; otra tecla no hace nada', () => {
    expect(pestanaConTeclado('fotos', 'ArrowRight')).toBe('video')
    expect(pestanaConTeclado('video', 'ArrowRight')).toBe('enlace')
    expect(pestanaConTeclado('enlace', 'ArrowRight')).toBe('fotos')
    expect(pestanaConTeclado('fotos', 'ArrowLeft')).toBe('enlace')
    expect(pestanaConTeclado('enlace', 'ArrowLeft')).toBe('video')
    expect(pestanaConTeclado('cualquiera' as never, 'ArrowRight')).toBe('fotos')
    expect(pestanaConTeclado('video', 'Home')).toBe('fotos')
    expect(pestanaConTeclado('video', 'End')).toBe('enlace')
    expect(pestanaConTeclado('video', ' ')).toBeNull()
  })

  it('al mover la pestaña con el teclado, el foco se muda al botón nuevo', () => {
    const { getByRole } = pintar()
    fireEvent.keyDown(getByRole('tablist'), { key: 'ArrowRight' })
    expect(document.activeElement).toBe(document.getElementById('tab-medios-video'))
    fireEvent.keyDown(document.activeElement as Element, { key: 'End' })
    expect(document.activeElement).toBe(document.getElementById('tab-medios-enlace'))
  })
})

describe('exclusividad: nunca quedan video y enlace a la vez dentro del paso', () => {
  it('con un enlace pegado, la pestaña de video no ofrece subir', () => {
    const html = pintar({ videoUrl: 'https://youtube.com/shorts/abc' }).container.innerHTML
    expect(html).not.toContain('data-testid="contenido-input-video"')
    expect(html).toContain('Solo puede haber un video')
    // El enlace pegado conserva su valor (los paneles no se desmontan).
    expect(html).toContain('value="https://youtube.com/shorts/abc"')
  })

  it('con un video ya subido, la pestaña de enlace no muestra el campo', () => {
    const html = pintar({ videoClave: 'videos/x.mp4' }).container.innerHTML
    expect(html).not.toContain('id="contenido-enlace"')
  })

  it('mientras sube un video, el campo del enlace queda apagado y se anuncia la subida', async () => {
    programarSubida()
    render(createElement(PasoMedios, propsBase))
    const enlace = document.getElementById('contenido-enlace') as HTMLInputElement

    fireEvent.change(screen.getByTestId('contenido-input-video'), { target: { files: [archivo()] } })

    expect(subirVideo).toHaveBeenCalledTimes(1)
    expect(enlace.disabled).toBe(true)
    expect(document.body.textContent).toContain(i18n.t('contenido.medios.subiendoVideo'))

    await act(async () => { resolverSubida(videoSubido) })

    expect(enlace.disabled).toBe(false)
    expect(document.body.textContent).not.toContain(i18n.t('contenido.medios.subiendoVideo'))
  })

  it('si ya hay enlace escrito, el video sube solo desde la pestaña sin enlace (como hoy)', () => {
    const html = pintar({ videoUrl: 'https://youtube.com/shorts/abc' }).container.innerHTML
    expect(html).toMatch(/id="panel-medios-video"[^>]*hidden/)
    expect(html).toContain('Solo puede haber un video')
  })
})

describe('la subida del video no se pierde ni se duplica', () => {
  it('un segundo archivo no arranca mientras sube el primero (ni con dos toques rápidos)', async () => {
    programarSubida()
    pintarUploader()
    const entrada = screen.getByTestId('contenido-input-video')

    fireEvent.change(entrada, { target: { files: [archivo()] } })
    fireEvent.change(entrada, { target: { files: [archivo()] } })

    expect(subirVideo).toHaveBeenCalledTimes(1)
    await act(async () => { resolverSubida(videoSubido) })
  })

  it('el paso entero se entera de cuándo empieza y cuándo termina la subida', async () => {
    programarSubida()
    const onSubiendoCambio = vi.fn()
    pintarUploader({ onSubiendoCambio })

    fireEvent.change(screen.getByTestId('contenido-input-video'), { target: { files: [archivo()] } })
    expect(onSubiendoCambio).toHaveBeenCalledWith(true)

    await act(async () => { resolverSubida(videoSubido) })
    expect(onSubiendoCambio).toHaveBeenLastCalledWith(false)
  })

  it('al terminar anuncia el resultado con role=status usando el texto de siempre', async () => {
    programarSubida()
    const { rerender } = pintarUploader()
    fireEvent.change(screen.getByTestId('contenido-input-video'), { target: { files: [archivo()] } })

    await act(async () => { resolverSubida(videoSubido) })
    rerender(createElement(VideoUploader, { ...propsUploader, actual: videoActual }))

    expect(screen.getByRole('status').textContent).toBe(i18n.t('contenido.medios.videoListo'))
  })

  it('si el usuario se va del paso a media subida, no se rompe nada al terminar', async () => {
    programarSubida()
    const { unmount } = pintarUploader()
    fireEvent.change(screen.getByTestId('contenido-input-video'), { target: { files: [archivo()] } })

    unmount()
    await expect(act(async () => { resolverSubida(videoSubido) })).resolves.toBeUndefined()
  })
})

describe('VideoUploader directo: botón y entrada apagados sin reglas aceptadas', () => {
  it('sin habilitado no deja elegir video (ni la entrada ni el botón)', () => {
    pintarUploader({ habilitado: false })
    const entrada = screen.getByTestId('contenido-input-video') as HTMLInputElement
    const boton = screen.getByRole('button') as HTMLButtonElement
    expect(entrada.disabled).toBe(true)
    expect(boton.disabled).toBe(true)
  })
})
