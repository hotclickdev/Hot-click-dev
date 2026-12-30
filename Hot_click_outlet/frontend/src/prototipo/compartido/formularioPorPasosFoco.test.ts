import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { describe, expect, it } from 'vitest'

const fuente = readFileSync(resolve(__dirname, 'FormularioPorPasos.tsx'), 'utf8')

describe('foco tras el error en FormularioPorPasos', () => {
  it('el foco va al primer campo marcado inválido, y si no hay, al mensaje de error', () => {
    expect(fuente).toContain("querySelector<HTMLElement>('[aria-invalid=\"true\"]')")
    expect(fuente).toMatch(/const campo = [^;]*aria-invalid/)
    expect(fuente).toMatch(/if \(campo\) campo\.focus\(\{ preventScroll: true \}\)\s*\n?\s*else errorRef\.current\?\.focus\(\{ preventScroll: true \}\)/)
  })

  it('no adivina el campo faltante: no consulta selectores de campo concretos', () => {
    expect(fuente).not.toMatch(/querySelector\([^\)]*(getElementById|#|input\[type)[^\)]*\)/)
  })

  it('el paso no se vuelve a montar con la key: la sacudida se repite sin borrar lo escrito', () => {
    expect(fuente).not.toContain('key={shakeKey}')
    expect(fuente).toContain("classList.remove('hc-wizard-shake')")
    expect(fuente).toContain('void caja.offsetWidth')
    expect(fuente).toContain("classList.add('hc-wizard-shake')")
  })

  it('la búsqueda del campo ocurre después del cambio (efecto tras el commit), no antes', () => {
    const efecto = fuente.match(/useEffect\(\(\) => \{\s*\n\s*if \(!error[\s\S]*?\}, \[shakeKey, error, reduced\]\)/)
    expect(efecto).not.toBeNull()
    expect(efecto?.[0]).toContain('[aria-invalid=')
    expect(fuente).not.toContain('queueMicrotask')
  })

  it('conserva role="alert" con tabIndex -1, el desplazamiento y la preferencia de reducir movimiento', () => {
    expect(fuente).toMatch(/role="alert"\s*\n?\s*tabIndex=\{-1\}/)
    expect(fuente).toContain("scrollIntoView({ behavior: reduced ? 'auto' : 'smooth', block: 'nearest' })")
  })

  it('la etiqueta «Opcional» se muestra a 12 px', () => {
    const lineas = fuente.split('\n')
    const indice = lineas.findIndex((l) => l.trim() === 'Opcional')
    const clase = indice > 0 ? lineas[indice - 1] : undefined
    expect(clase).toBeDefined()
    expect(clase).toContain('text-[12px]')
    expect(clase).not.toContain('text-[10px]')
  })
})
