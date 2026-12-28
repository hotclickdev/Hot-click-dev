import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { resolve, dirname } from 'node:path'
import { fileURLToPath } from 'node:url'

const src = resolve(dirname(fileURLToPath(import.meta.url)), '../..')
const leer = (ruta: string) => readFileSync(resolve(src, ruta), 'utf8')

const galeria = leer('pages/producto/ProductGalleryFullscreen.tsx')

/** En Tailwind cada paso de espaciado vale 4 px (0.5 vale 2 px). */
const px = (paso: string) => Number(paso) * 4
const tamano = (clases: string) => px(clases.match(/\bsize-([\d.]+)\b/)?.[1] ?? '0')
const extension = (clases: string) => px(clases.match(/after:-inset-([\d.]+)/)?.[1] ?? '0')

const clasesCerrar = galeria.match(/galeriaCerrar[\s\S]*?className="([^"]+)"/)?.[1] ?? ''
const clasesCompartir = galeria.match(/product\.share[\s\S]*?className="([^"]+)"/)?.[1] ?? ''

describe('galería a pantalla completa accesible', () => {
  it('cerrar y compartir se tocan en al menos 44×44 px (compartir sin reducir su área extendida)', () => {
    expect(tamano(clasesCerrar) + 2 * extension(clasesCerrar)).toBeGreaterThanOrEqual(44)
    expect(tamano(clasesCompartir) + 2 * extension(clasesCompartir)).toBeGreaterThanOrEqual(44)
    expect(clasesCompartir).toContain('after:-inset-3')
  })

  it('el contador de fotos anuncia los cambios en voz alta', () => {
    const contador = galeria.match(/<span[^>]*font-mono[^>]*>/)?.[0] ?? ''
    expect(contador).toContain('aria-live="polite"')
    expect(contador).toContain('aria-atomic="true"')
  })

  it('el aviso de enlace copiado sale del botón: vive en un role="status" previo y a 12 px', () => {
    const inicioBoton = galeria.indexOf("t('product.share')")
    const finBoton = galeria.indexOf('</button>', inicioBoton)
    const status = galeria.indexOf('<div role="status">', finBoton)
    expect(inicioBoton).toBeGreaterThan(-1)
    expect(finBoton).toBeGreaterThan(inicioBoton)
    expect(status).toBeGreaterThan(finBoton)
    expect(galeria.indexOf('{compartido && (', status)).toBeGreaterThan(status)
    expect(galeria.slice(status)).toMatch(/<span[^>]*text-\[12px\][^>]*>\s*\{t\('product\.enlaceCopiado'\)\}/)
    expect(galeria).not.toContain('text-[11px]')
  })

  it('el foco y Escape siguen a cargo de useFocusTrap', () => {
    expect(galeria).toContain('useFocusTrap(dialogRef, open)')
  })
})
