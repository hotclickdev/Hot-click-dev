import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { describe, expect, it } from 'vitest'

const leer = (ruta: string) => readFileSync(resolve(process.cwd(), ruta), 'utf8')

const nombres = (texto: string, patron: RegExp) =>
  [...new Set([...texto.matchAll(patron)].map((m) => m[1]))].sort((a, b) => a.localeCompare(b))

describe('listas de interruptores de pantalla', () => {
  const enCodigo = nombres(leer('src/config/featureFlags.ts'), /import\.meta\.env\.(VITE_FF_\w+)/g)

  it('encuentra los interruptores del código', () => {
    expect(enCodigo.length).toBeGreaterThan(0)
  })

  it('.env.example lista los mismos que featureFlags.ts', () => {
    expect(nombres(leer('.env.example'), /^(VITE_FF_\w+)=/gm)).toEqual(enCodigo)
  })

  it('vite-env.d.ts declara los mismos que featureFlags.ts', () => {
    expect(nombres(leer('src/vite-env.d.ts'), /readonly (VITE_FF_\w+)\?/g)).toEqual(enCodigo)
  })
})
