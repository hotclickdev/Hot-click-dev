import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { resolve, dirname } from 'node:path'
import { fileURLToPath } from 'node:url'

const src = resolve(dirname(fileURLToPath(import.meta.url)), '../..')
const leer = (ruta: string) => readFileSync(resolve(src, ruta), 'utf8')

/** QA 30-nov, M10: en escritorio el toast de «agregado» también lleva a «Ver pedido», como la hoja de móvil. */
describe('toast de agregado en escritorio', () => {
  it('la ficha agrega la acción «Ver pedido» hacia /carrito y el toast se cierra solo', () => {
    const ficha = leer('pages/producto/useProductDetail.ts')
    expect(ficha).toContain("label: t('comprador.hoja.verPedido')")
    expect(ficha).toContain("navigate('/carrito')")
    expect(ficha).toContain('seCierraSolo: true')
  })

  it('Toast respeta seCierraSolo aunque tenga acción', () => {
    expect(leer('components/ui/Toast.tsx')).toContain("if (type !== 'error' && (!accion || seCierraSolo))")
  })
})
