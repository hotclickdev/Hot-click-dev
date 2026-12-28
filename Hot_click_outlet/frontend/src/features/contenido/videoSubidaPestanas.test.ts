import { readFileSync } from 'node:fs'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it, vi } from 'vitest'

const leer = (r: string) => readFileSync(new URL(r, import.meta.url), 'utf8')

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
const { FORMULARIO_VACIO } = await import('./contenidoValidacion')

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

const pintar = (form: Partial<typeof FORMULARIO_VACIO> = {}) =>
  renderToStaticMarkup(createElement(PasoMedios, { ...propsBase, form: { ...FORMULARIO_VACIO, ...form } }))

describe('pestañas de medios: los tres paneles viven en la página', () => {
  it('los ids de aria-controls existen: cada botón apunta a su panel', () => {
    const html = pintar()
    for (const k of ['fotos', 'video', 'enlace']) {
      expect(html).toContain(`id="tab-medios-${k}"`)
      expect(html).toContain(`aria-controls="panel-medios-${k}"`)
      expect(html).toContain(`id="panel-medios-${k}"`)
      expect(html).toContain(`aria-labelledby="tab-medios-${k}"`)
    }
  })

  it('con Fotos elegida, video y enlace quedan montados pero escondidos', () => {
    const html = pintar()
    expect(html).not.toMatch(/id="panel-medios-fotos"[^>]*hidden/)
    expect(html).toMatch(/id="panel-medios-video"[^>]*hidden/)
    expect(html).toMatch(/id="panel-medios-enlace"[^>]*hidden/)
    // El uploader de video está vivo aunque su panel esté escondido: si el usuario va a Fotos y
    // vuelve, la subida en curso sigue en pantalla.
    expect(html).toContain('data-testid="contenido-input-video"')
  })

  it('el foco con teclado entra solo por la pestaña elegida', () => {
    const html = pintar()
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
})

describe('exclusividad: nunca quedan video y enlace a la vez dentro del paso', () => {
  it('con un enlace pegado, la pestaña de video no ofrece subir', () => {
    const html = pintar({ videoUrl: 'https://youtube.com/shorts/abc' })
    expect(html).not.toContain('data-testid="contenido-input-video"')
    expect(html).toContain('Solo puede haber un video')
    // El enlace pegado conserva su valor (los paneles no se desmontan).
    expect(html).toContain('value="https://youtube.com/shorts/abc"')
  })

  it('con un video ya subido, la pestaña de enlace no muestra el campo', () => {
    const html = pintar({ videoClave: 'videos/x.mp4' })
    expect(html).not.toContain('id="contenido-enlace"')
  })

  it('mientras sube un video, el campo del enlace queda apagado y se anuncia la subida', () => {
    const fuente = leer('./PasoMedios.tsx')
    expect(fuente).toContain('disabled={subiendo}')
    expect(fuente).toContain("subiendo ? t('contenido.medios.subiendoVideo')")
    // PasoMedios se entera de la subida por el uploader mismo.
    expect(fuente).toContain('onSubiendoCambio={setSubiendo}')
  })

  it('si ya hay enlace escrito, el video sube solo desde la pestaña sin enlace (como hoy)', () => {
    const fuente = leer('./PasoMedios.tsx')
    expect(fuente).toMatch(/conEnlace \? \(\s*<p className="text-sm text-hc-muted">\{t\('contenido\.medios\.videoExclusivo'\)\}/)
  })
})

describe('la subida del video no se pierde ni se duplica', () => {
  it('un segundo archivo no arranca mientras sube el primero (ni con dos toques rápidos)', () => {
    const fuente = leer('./VideoUploader.tsx')
    expect(fuente).toContain('if (!file || subiendoRef.current) return')
    expect(fuente).toContain('disabled={!habilitado || subiendo}')
  })

  it('el paso entero se entera de cuándo empieza y cuándo termina la subida', () => {
    const fuente = leer('./VideoUploader.tsx')
    expect(fuente).toContain('onSubiendoCambio(true)')
    expect(fuente).toMatch(/finally \{[\s\S]*?subiendoRef\.current = false[\s\S]*?onSubiendoCambio\(false\)/)
  })

  it('al terminar anuncia el resultado con role=status usando el texto de siempre', () => {
    const fuente = leer('./VideoUploader.tsx')
    expect(fuente).toMatch(/<p role="status" className="text-sm font-semibold text-hc-success-text">/)
  })

  it('el uploader solo se muestra en su panel: la exclusividad no depende del desmontaje', () => {
    const fuente = leer('./PasoMedios.tsx')
    for (const k of ['fotos', 'video', 'enlace']) {
      expect(fuente).toContain(`hidden={pestana !== '${k}'}`)
    }
  })

  it('si el usuario se va del paso a media subida, queda como hoy (el paso se desmonta entero)', () => {
    const fuente = leer('./VideoUploader.tsx')
    expect(fuente).toContain('setProgreso(null)')
  })
})

describe('VideoUploader directo: botón y entrada apagados sin reglas aceptadas', () => {
  it('sin habilitado no deja elegir video', () => {
    const html = renderToStaticMarkup(createElement(VideoUploader, {
      habilitado: false,
      actual: null,
      onSubido: () => {},
      onQuitar: () => {},
      onIrAEnlace: () => {},
      onSubiendoCambio: () => {},
    }))
    expect(html).toMatch(/disabled/)
    expect(html).toContain('data-testid="contenido-input-video"')
  })
})
