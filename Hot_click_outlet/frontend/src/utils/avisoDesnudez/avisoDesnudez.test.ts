import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { evaluarPredicciones, UMBRAL_DESNUDEZ, type Prediccion } from './umbral'
import { confirmarAntesDeSubir, type DependenciasConfirmar } from './confirmarFoto'
import {
  reiniciarRevisionParaPruebas,
  revisarAntesDeSubir,
  type DependenciasRevision,
  type WorkerClasificador,
} from './revisarFoto'
import type { PedidoClasificar, RespuestaClasificar } from './clasificador.worker'
import es from './textos/es.json'
import en from './textos/en.json'
import pt from './textos/pt.json'

const foto = () => new File([new Uint8Array([1, 2, 3])], 'foto.jpg', { type: 'image/jpeg' })

function preds(valores: Partial<Record<string, number>>): Prediccion[] {
  return ['Drawing', 'Hentai', 'Neutral', 'Porn', 'Sexy'].map((className) => ({ className, probability: valores[className] ?? 0 }))
}

describe('umbral del aviso', () => {
  it('avisa con Porn o Hentai desde 0,85', () => {
    expect(UMBRAL_DESNUDEZ).toBe(0.85)
    expect(evaluarPredicciones(preds({ Porn: 0.85 }))).toBe('dudosa')
    expect(evaluarPredicciones(preds({ Hentai: 0.97 }))).toBe('dudosa')
    expect(evaluarPredicciones(preds({ Porn: 0.84, Hentai: 0.84 }))).toBe('ok')
  })

  it('ignora Sexy (trajes de baño, lencería) aunque sea casi 1', () => {
    expect(evaluarPredicciones(preds({ Sexy: 0.99 }))).toBe('ok')
  })

  it('valores raros no avisan', () => {
    expect(evaluarPredicciones([])).toBe('ok')
    expect(evaluarPredicciones([{ className: 'Porn', probability: Number.NaN }])).toBe('ok')
  })
})

/** Worker falso: responde lo que diga `responder` (o nada, para probar el tiempo máximo). */
function workerFalso(responder: (p: PedidoClasificar) => RespuestaClasificar | null) {
  const enviados: PedidoClasificar[] = []
  const w: WorkerClasificador = {
    onmessage: null,
    onerror: null,
    terminate: vi.fn(),
    postMessage: vi.fn((msg: PedidoClasificar) => {
      enviados.push(msg)
      const r = responder(msg)
      if (r) queueMicrotask(() => w.onmessage?.({ data: r } as MessageEvent<RespuestaClasificar>))
    }) as unknown as Worker['postMessage'],
  }
  return { w, enviados }
}

function deps(w: WorkerClasificador, extra: Partial<DependenciasRevision> = {}): DependenciasRevision {
  return {
    crearWorker: () => w,
    prepararImagen: async () => ({ width: 224, height: 224, close: vi.fn() }) as unknown as ImageBitmap,
    tiempoMaxMs: 5000,
    ...extra,
  }
}

describe('revisarAntesDeSubir (worker)', () => {
  beforeEach(() => reiniciarRevisionParaPruebas())
  afterEach(() => vi.useRealTimers())

  it('foto dudosa → dudosa; solo viaja la imagen de 224 px', async () => {
    const { w, enviados } = workerFalso((p) => ({ id: p.id, ok: true, predicciones: preds({ Porn: 0.93 }) }))
    expect(await revisarAntesDeSubir(foto(), deps(w))).toBe('dudosa')
    expect(enviados).toHaveLength(1)
    expect(enviados[0].imagen.width).toBe(224)
  })

  it('foto normal → ok', async () => {
    const { w } = workerFalso((p) => ({ id: p.id, ok: true, predicciones: preds({ Neutral: 0.98 }) }))
    expect(await revisarAntesDeSubir(foto(), deps(w))).toBe('ok')
  })

  it('el modelo falla (sin WebGL, no bajó) → ok, sube sin aviso', async () => {
    const { w } = workerFalso((p) => ({ id: p.id, ok: false }))
    expect(await revisarAntesDeSubir(foto(), deps(w))).toBe('ok')
  })

  it('el worker no carga → ok', async () => {
    const { w } = workerFalso(() => null)
    w.postMessage = vi.fn(() => queueMicrotask(() => w.onerror?.({} as ErrorEvent))) as unknown as Worker['postMessage']
    expect(await revisarAntesDeSubir(foto(), deps(w))).toBe('ok')
    expect(w.terminate).toHaveBeenCalled()
  })

  it('no se puede decodificar la foto → ok', async () => {
    const { w } = workerFalso(() => null)
    const d = deps(w, { prepararImagen: () => Promise.reject(new Error('formato')) })
    expect(await revisarAntesDeSubir(foto(), d)).toBe('ok')
  })

  it('tarda más del máximo → ok', async () => {
    vi.useFakeTimers()
    const { w } = workerFalso(() => null)
    const resultado = revisarAntesDeSubir(foto(), deps(w))
    await vi.advanceTimersByTimeAsync(5000)
    expect(await resultado).toBe('ok')
  })

  it('SVG y archivos que no son imagen no se revisan', async () => {
    const { w, enviados } = workerFalso(() => null)
    const svg = new File(['<svg/>'], 'logo.svg', { type: 'image/svg+xml' })
    expect(await revisarAntesDeSubir(svg, deps(w))).toBe('ok')
    expect(enviados).toHaveLength(0)
  })
})

describe('confirmarAntesDeSubir (flujo del aviso)', () => {
  function con(revisar: DependenciasConfirmar['revisar'], respuesta: boolean | Error) {
    const preguntar = vi.fn(async () => {
      if (respuesta instanceof Error) throw respuesta
      return respuesta
    })
    return { preguntar, d: { revisar, preguntar } satisfies DependenciasConfirmar }
  }

  it('foto ok → sube sin preguntar', async () => {
    const { d, preguntar } = con(async () => 'ok', false)
    expect(await confirmarAntesDeSubir(foto(), {}, d)).toBe(true)
    expect(preguntar).not.toHaveBeenCalled()
  })

  it('foto dudosa → aviso; "Subir igual" → sube', async () => {
    const { d, preguntar } = con(async () => 'dudosa', true)
    expect(await confirmarAntesDeSubir(foto(), {}, d)).toBe(true)
    expect(preguntar).toHaveBeenCalledTimes(1)
  })

  it('foto dudosa → aviso; "Elegir otra" → no sube', async () => {
    const { d } = con(async () => 'dudosa', false)
    expect(await confirmarAntesDeSubir(foto(), {}, d)).toBe(false)
  })

  it('la revisión falla → sube igual, sin aviso', async () => {
    const { d, preguntar } = con(() => Promise.reject(new Error('modelo')), false)
    expect(await confirmarAntesDeSubir(foto(), {}, d)).toBe(true)
    expect(preguntar).not.toHaveBeenCalled()
  })

  it('el diálogo falla → sube igual', async () => {
    const { d } = con(async () => 'dudosa', new Error('chunk'))
    expect(await confirmarAntesDeSubir(foto(), {}, d)).toBe(true)
  })

  it('varias fotos dudosas → un aviso a la vez', async () => {
    let abiertos = 0
    let maximo = 0
    const preguntar = vi.fn(async () => {
      abiertos++
      maximo = Math.max(maximo, abiertos)
      await new Promise((r) => setTimeout(r, 5))
      abiertos--
      return true
    })
    const d: DependenciasConfirmar = { revisar: async () => 'dudosa', preguntar }
    await Promise.all([1, 2, 3].map(() => confirmarAntesDeSubir(foto(), {}, d)))
    expect(preguntar).toHaveBeenCalledTimes(3)
    expect(maximo).toBe(1)
  })
})

describe('textos del aviso (es/en/pt)', () => {
  it('los tres idiomas tienen las mismas claves y ninguna vacía', () => {
    const base = Object.keys(es).sort()
    for (const textos of [en, pt]) expect(Object.keys(textos).sort()).toEqual(base)
    for (const textos of [es, en, pt]) expect(Object.values(textos).every((v) => v.trim() !== '')).toBe(true)
  })

  it('dice que la foto no sale del dispositivo', () => {
    expect(es.privacidad).toMatch(/dispositivo/)
  })
})
