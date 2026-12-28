import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { join } from 'node:path'

const SRC = join(process.cwd(), 'src')
const leer = (rel: string) => readFileSync(join(SRC, rel), 'utf8')

const pagina = () => leer('pages/EmpresaSelectionPage.tsx')

describe('Selección de negocio accesible', () => {
  it('el error se anuncia con role=alert y usa el color del sistema', () => {
    const codigo = pagina()
    expect(codigo).toMatch(/role="alert"/)
    expect(codigo).toMatch(/text-hc-danger/)
    expect(codigo).not.toMatch(/text-red-400/)
  })

  it('la carga se anuncia con aria-busy, role=status y texto oculto', () => {
    const codigo = pagina()
    expect(codigo).toMatch(/aria-busy=/)
    expect(codigo).toMatch(/role="status"/)
    expect(codigo).toMatch(/sr-only[^>]*>\{t\('common\.loading'\)\}/)
    expect(codigo).toMatch(/aria-hidden="true"[^>]*className="block w-5 h-5 border-2 rounded-full animate-spin/)
  })

  it('el resaltado va por clases con hover y focus-visible, sin estilos a mano', () => {
    const codigo = pagina()
    expect(codigo).not.toMatch(/onMouseEnter|onMouseLeave/)
    expect(codigo).toMatch(/hover:border-hc-accent/)
    expect(codigo).toMatch(/focus-visible:outline/)
    expect(codigo).toMatch(/focus-visible:outline-hc-accent/)
  })

  it('la etiqueta pendiente usa los tokens de advertencia', () => {
    const codigo = pagina()
    expect(codigo).toMatch(/bg-hc-warning-bg/)
    expect(codigo).toMatch(/text-hc-warning/)
    expect(codigo).not.toMatch(/yellow-400/)
  })

  it('el logo usa ImagenLiviana con 48px, anchos 80/160 y alt vacío', () => {
    const codigo = pagina()
    expect(codigo).toMatch(/<ImagenLiviana src=\{emp\.logoUrl\}/)
    expect(codigo).toMatch(/anchos=\{\[80, 160\]\}/)
    expect(codigo).toMatch(/sizes="48px"/)
    expect(codigo).toMatch(/ImagenLiviana[^>]*alt=""/)
  })

  it('no muestra arroba suelta si falta el slug', () => {
    const codigo = pagina()
    expect(codigo).toMatch(/emp\.slug && \(/)
  })

  it('un segundo toque no lanza otro ingreso', () => {
    const codigo = pagina()
    expect(codigo).toMatch(/if \(loading !== null\) return/)
    expect(codigo).toMatch(/disabled=\{loading !== null\}/)
  })
})
