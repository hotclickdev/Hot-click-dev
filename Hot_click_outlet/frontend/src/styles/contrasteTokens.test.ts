import { readdirSync, readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { describe, expect, it } from 'vitest'

/**
 * Contraste WCAG 2.x de los tokens de color (P19). Mide la paleta de `hotclick-tokens.css`:
 * los pares que pasan quedan fijados y los que no llegan a AA quedan listados como REQUIERE_DECISION
 * (son colores de Figma; no se cambian sin decisión de diseño).
 */
const CSS = readFileSync(new URL('./hotclick-tokens.css', import.meta.url), 'utf8')

function token(nombre: string): string {
  const m = new RegExp(`--${nombre}:\\s*(#[0-9A-Fa-f]{6})`).exec(CSS)
  if (!m) throw new Error(`Falta el token --${nombre}`)
  return m[1]
}

function luminancia(hex: string): number {
  const canal = (i: number) => {
    const c = Number.parseInt(hex.slice(i, i + 2), 16) / 255
    return c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4
  }
  return 0.2126 * canal(1) + 0.7152 * canal(3) + 0.0722 * canal(5)
}

function contraste(a: string, b: string): number {
  const [claro, oscuro] = [luminancia(a), luminancia(b)].sort((x, y) => y - x)
  return (claro + 0.05) / (oscuro + 0.05)
}

const FONDOS = ['hc-n-0', 'hc-n-50', 'hc-n-100']

describe('contraste de tokens (WCAG 2.x)', () => {
  it('el texto principal y secundario pasa AA (4.5:1) sobre blanco, n-50 y n-100', () => {
    for (const texto of ['hc-n-900', 'hc-n-700', 'hc-n-600', 'hc-blue-600', 'hc-link', 'hc-text', 'hc-text-secondary']) {
      for (const fondo of FONDOS) expect(contraste(token(texto), token(fondo)), `${texto} / ${fondo}`).toBeGreaterThanOrEqual(4.5)
    }
  })

  it('el anillo de foco pasa 3:1 (no texto) sobre los fondos claros', () => {
    for (const fondo of FONDOS) expect(contraste(token('hc-focus-ring'), token(fondo))).toBeGreaterThanOrEqual(3)
  })

  it('el blanco sobre el azul de acción pasa AA', () => {
    expect(contraste(token('hc-n-0'), token('hc-blue-600'))).toBeGreaterThanOrEqual(4.5)
  })

  it('el botón primario lleva texto blanco a AA en reposo, hover, activo e inactivo, sin tocar el Rojo Hot', () => {
    for (const estado of ['hc-primary-boton', 'hc-primary-boton-hover', 'hc-primary-boton-press', 'hc-primary-boton-inactivo']) {
      expect(contraste(token('hc-n-0'), token(estado)), estado).toBeGreaterThanOrEqual(4.5)
    }
    expect(token('hc-red-500')).toBe('#E73B33')
    expect(CSS).toMatch(/--hc-primary:\s*var\(--hc-red-500\)/)
  })

  it('R1: el texto usa n-600, red-600 y --hc-primary-text, que pasan AA sobre los fondos claros', () => {
    for (const texto of ['hc-n-600', 'hc-red-600']) {
      for (const fondo of FONDOS) expect(contraste(token(texto), token(fondo)), `${texto} / ${fondo}`).toBeGreaterThanOrEqual(4.5)
    }
    // Primario como texto en el tema superadmin (#C4181E) y en oscuro (#F0524A sobre #0C0E12).
    expect(contraste('#C4181E', token('hc-n-0'))).toBeGreaterThanOrEqual(4.5)
    expect(contraste('#F0524A', '#0C0E12')).toBeGreaterThanOrEqual(4.5)
    expect(CSS).toMatch(/--hc-primary-text:\s*var\(--hc-red-600\)/)
  })

  it('--hc-success-text (éxito como texto) pasa AA en claro, en Sistema y en oscuro', () => {
    for (const fondo of [...FONDOS, 'hc-success-bg']) {
      expect(contraste(token('hc-success-text'), token(fondo)), `hc-success-text / ${fondo}`).toBeGreaterThanOrEqual(4.5)
    }
    // Crema de Sistema (#ede5da) y superficies oscuras (#0C0E12, #050608, success-bg oscuro #10301F).
    expect(contraste(token('hc-success-text'), '#EDE5DA')).toBeGreaterThanOrEqual(4.5)
    for (const fondo of ['#0C0E12', '#050608', '#10301F']) expect(contraste('#3DCB82', fondo)).toBeGreaterThanOrEqual(4.5)
    expect(CSS.match(/--hc-success-text:\s*#107142/g)?.length).toBe(3)
    expect(CSS.match(/--hc-success-text:\s*#3DCB82/g)?.length).toBe(2)
  })

  it('pares por debajo de AA para texto normal: solo quedan en fondos, bordes, íconos y placeholders (decisión R1)', () => {
    const debajo = (a: string, b: string) => contraste(token(a), token(b)) < 4.5
    expect(debajo('hc-n-400', 'hc-n-0')).toBe(true)
    expect(debajo('hc-n-500', 'hc-n-50')).toBe(true)
    expect(debajo('hc-red-500', 'hc-n-0')).toBe(true)
    expect(debajo('hc-success', 'hc-n-0')).toBe(true)
    // n-500 sobre blanco queda justo por encima (4.59:1).
    expect(debajo('hc-n-500', 'hc-n-0')).toBe(false)
  })
})

/** Archivos .ts/.tsx de la app (sin tests ni prototipos). */
function fuentes(dir: URL): string[] {
  const out: string[] = []
  for (const e of readdirSync(dir, { withFileTypes: true })) {
    if (e.name === 'prototipo' || e.name.includes('.test.')) continue
    const sub = new URL(e.name + (e.isDirectory() ? '/' : ''), dir)
    if (e.isDirectory()) out.push(...fuentes(sub))
    else if (/\.tsx?$/.test(e.name)) out.push(fileURLToPath(sub))
  }
  return out
}

describe('R1: el texto no usa tokens por debajo de AA', () => {
  it('n-400, n-500 y red-500 como texto solo quedan en íconos, placeholders o sobre fondo oscuro', () => {
    const ICONO = /IconoFigma|Glyph|<svg|<[A-Z]\w*Icon\b|<Icon[A-Z]\w*/
    const TEXTO_BAJO = /(?<![\w:-])text-hc-(n-400|n-500|red-500)(?![\w-])/
    // SelfCheckoutFab: texto sobre fondo oscuro. MarcaComprador: logotipo «Hot», exento por WCAG 1.4.3.
    const EXENTOS = ['SelfCheckoutFab.tsx', 'MarcaComprador.tsx']
    const malos: string[] = []
    for (const archivo of fuentes(new URL('../', import.meta.url))) {
      readFileSync(archivo, 'utf8').split('\n').forEach((linea, i) => {
        if (TEXTO_BAJO.test(linea) && !ICONO.test(linea) && !EXENTOS.some((e) => archivo.endsWith(e))) {
          malos.push(`${archivo.replaceAll('\\', '/').split('/src/')[1]}:${i + 1}`)
        }
      })
    }
    expect(malos).toEqual([])
  })
})

describe('el verde de éxito como texto usa --hc-success-text', () => {
  it('ninguna clase ni estilo de texto usa --hc-success directo (íconos y sus círculos quedan con el verde de Figma)', () => {
    const ICONO = /IconoFigma|Glyph|<svg|<[A-Z]\w*Icon\b|<Icon[A-Z]\w*|Icono[A-Z]\w*|<path/
    // Contenedores de un ícono (círculos y casillas): no tienen texto propio.
    const CONTENEDORES = [
      'flex size-14 shrink-0 items-center justify-center rounded-full bg-hc-green-50 text-hc-success"',
      "`flex shrink-0 ${cumple ? 'text-hc-success'",
      "icono: revisionRecibido, color: 'text-hc-success'",
      'flex size-16 items-center justify-center rounded-full bg-hc-success-bg text-hc-success"',
    ]
    const TEXTO_EXITO = [
      /(?<![\w:-])text-hc-(success|green-600)(?![\w-])/,
      /text-\[var\(--hc-success\)\]/,
      /(?<![\w-])(color|text)\s*:[^,;{}\n]*var\(--hc-success\)/,
    ]
    const malos: string[] = []
    for (const archivo of fuentes(new URL('../', import.meta.url))) {
      readFileSync(archivo, 'utf8').split('\n').forEach((linea, i) => {
        if (!linea.includes('success') && !linea.includes('green-600')) return
        if (ICONO.test(linea) || CONTENEDORES.some((c) => linea.includes(c))) return
        if (TEXTO_EXITO.some((r) => r.test(linea))) malos.push(`${archivo.replaceAll('\\', '/').split('/src/')[1]}:${i + 1}`)
      })
    }
    expect(malos).toEqual([])
    const css = readFileSync(new URL('../index.css', import.meta.url), 'utf8')
    const inicio = css.indexOf('.hc-btn-success {')
    const bloque = css.slice(inicio, css.indexOf('}', inicio)).split('\n').map((l) => l.trim())
    expect(inicio).toBeGreaterThan(-1)
    expect(bloque).toContain('color: var(--hc-success-text);')
  }, 20_000)
  it('logo: «Hot» usa rojo profundo (aprobado por el dueño) con contraste AA en claro y oscuro', () => {
    const css = readFileSync(new URL('../index.css', import.meta.url), 'utf8')
    const claro = [...css.matchAll(/--hc-wordmark-hot:\s*(#C9302A);/gi)]
    const oscuro = [...css.matchAll(/--hc-wordmark-hot:\s*(#FF6A62);/gi)]
    expect(claro.length).toBeGreaterThanOrEqual(2)
    expect(oscuro.length).toBeGreaterThanOrEqual(2)
    expect(contraste('#C9302A', '#FFFFFF')).toBeGreaterThanOrEqual(5.3)
    expect(contraste('#FF6A62', '#0C0E12')).toBeGreaterThanOrEqual(6.4)
  })
})
