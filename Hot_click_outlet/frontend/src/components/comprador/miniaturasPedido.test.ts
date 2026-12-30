import { readFileSync } from 'node:fs'
import { dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'
import { describe, expect, it } from 'vitest'

const aqui = dirname(fileURLToPath(import.meta.url))
const leer = (ruta: string) => readFileSync(join(aqui, ruta), 'utf8')

const exitIntent = leer('../ui/ExitIntentModal.tsx')
const suma = leer('../../pages/carrito/SumaMismaTienda.tsx')
const hojaAlPedido = leer('./HojaAgregadoAlPedido.tsx')
const hojaAgregado = leer('./HojaAgregado.tsx')

/** Las miniaturas de las hojas de «agregado» y del carrito pasan por ImagenLiviana (ancho mostrado ×2 y ×3). */
describe('miniaturas del pedido livianas', () => {
  it('las cuatro fotos usan ImagenLiviana, no <img> con la URL original', () => {
    expect(exitIntent).toContain("import ImagenLiviana from '@/components/ui/ImagenLiviana'")
    expect(exitIntent).toContain('ImagenLiviana src={primero.imagenUrl}')
    expect(exitIntent).not.toContain('<img src={primero.imagenUrl}')

    expect(suma).toContain("import ImagenLiviana from '@/components/ui/ImagenLiviana'")
    expect(suma).toContain('ImagenLiviana src={foto}')
    expect(suma).not.toContain('<img src={foto}')

    expect(hojaAlPedido).toContain("import ImagenLiviana from '@/components/ui/ImagenLiviana'")
    expect(hojaAlPedido).toContain('ImagenLiviana src={foto}')
    expect(hojaAlPedido).not.toContain('<img src={foto}')

    expect(hojaAgregado).toContain("import ImagenLiviana from '@/components/ui/ImagenLiviana'")
    expect(hojaAgregado).toContain('ImagenLiviana src={producto.imagenUrl}')
    expect(hojaAgregado).not.toContain('<img src={producto.imagenUrl}')
  })

  it('anchos ≈ 2× y 3× del tamaño mostrado, con sizes en ese tamaño', () => {
    expect(exitIntent).toContain('anchos={[112, 168]}')
    expect(exitIntent).toContain('sizes="56px"')
    expect(hojaAlPedido).toContain('anchos={[112, 168]}')
    expect(hojaAlPedido).toContain('sizes="56px"')
    expect(hojaAgregado).toContain('anchos={[112, 168]}')
    expect(hojaAgregado).toContain('sizes="56px"')
    expect(suma).toContain('anchos={[96, 144]}')
    expect(suma).toContain("sizes={escritorio ? '44px' : '48px'}")
  })

  it('ExitIntentModal conserva el ícono del título como <img>', () => {
    expect(exitIntent).toContain('<img src={ICONOS_ESTADOS.salidaPedido}')
  })

  it('alt vacío y los recuadros quedan cuando no hay foto', () => {
    expect(exitIntent).toContain('alt=""')
    expect(exitIntent).toContain('bg-hc-n-100')
    expect(suma).toContain('bg-hc-n-200')
    expect(hojaAlPedido).toContain('bg-hc-n-200')
    expect(hojaAgregado).toContain('bg-hc-n-100')
  })

  it('no toca HojaInferior ni ExtrasCarritoMovil', () => {
    expect(exitIntent).toContain("import HojaInferior from '@/components/comprador/HojaInferior'")
    expect(suma).not.toContain('ExtrasCarritoMovil')
  })
})
