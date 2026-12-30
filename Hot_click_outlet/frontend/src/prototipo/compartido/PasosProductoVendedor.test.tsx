import type { ComponentProps } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it, vi } from 'vitest'
import { PRECIO_MAX, STOCK_MAX, errorPrecioProducto } from '@/utils/limitesProducto'
import StepperNumero from './motion/StepperNumero'
import PasosProductoVendedor from './PasosProductoVendedor'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (k: string) => k, i18n: { language: 'es' } }),
}))

type Props = ComponentProps<typeof PasosProductoVendedor>

const base: Props = {
  idPaso: 'precios',
  personalizado: false,
  editar: false,
  idPrefijo: 'prod',
  nombre: 'Producto',
  onNombreChange: () => {},
  compra: '',
  onCompraChange: () => {},
  venta: '',
  onVentaChange: () => {},
  descripcion: '',
  onDescripcionChange: () => {},
  stock: '',
  onStockChange: () => {},
  categoriaId: 'cat-1',
  onCategoriaChange: () => {},
  estado: 'Publicado',
  onEstadoChange: () => {},
  instrucciones: '',
  onInstruccionesChange: () => {},
  modoPrecio: 'COTIZACION',
  onModoChange: () => {},
  precioMin: '',
  onPrecioMinChange: () => {},
  precioMax: '',
  onPrecioMaxChange: () => {},
  imagenUrl: '',
  onImagenChange: () => {},
  errorSubmit: null,
}

function html(overrides: Partial<Props> = {}) {
  return renderToStaticMarkup(<PasosProductoVendedor {...base} {...overrides} />)
}

describe('StepperNumero', () => {
  it('muestra el error inline con role alert y aria-invalid', () => {
    const salida = renderToStaticMarkup(
      <StepperNumero
        etiqueta="Precio de venta"
        value="10.5"
        onChange={() => {}}
        maximo={PRECIO_MAX}
        errorMensaje={errorPrecioProducto('precio de venta', '10.5')}
      />,
    )
    expect(salida).toContain('aria-invalid="true"')
    expect(salida).toContain('role="alert"')
    expect(salida).toContain('El precio de venta va en colones enteros, sin decimales.')
  })

  it('sin error no marca aria-invalid ni renderiza alerta', () => {
    const salida = renderToStaticMarkup(
      <StepperNumero etiqueta="Precio de venta" value="1000" onChange={() => {}} maximo={PRECIO_MAX} />,
    )
    expect(salida).not.toContain('aria-invalid')
    expect(salida).not.toContain('role="alert"')
  })
})

describe('PasosProductoVendedor errores inline', () => {
  it('marca decimales, negativos y montos sobre el tope en el campo exacto', () => {
    const decimal = html({ idPaso: 'precios', compra: '1500.75', venta: '2000' })
    expect(decimal.match(/aria-invalid="true"/g)).toHaveLength(1)
    expect(decimal).toContain('El precio de compra va en colones enteros, sin decimales.')
    expect(decimal).not.toContain('El precio de venta')

    const negativo = html({ idPaso: 'precios', compra: '1000', venta: '-5' })
    expect(negativo.match(/aria-invalid="true"/g)).toHaveLength(1)
    expect(negativo).toContain('El precio de venta no puede ser negativo.')

    const tope = html({ idPaso: 'precios', compra: String(PRECIO_MAX + 1), venta: '2000' })
    expect(tope.match(/aria-invalid="true"/g)).toHaveLength(1)
    expect(tope).toContain('El precio de compra no puede superar ₡50.000.000.')
  })

  it('muestra el error inline de stock con input numérico', () => {
    const decimal = html({ idPaso: 'detalle', stock: '2.5' })
    expect(decimal).toContain('inputMode="numeric"')
    expect(decimal).toContain('aria-invalid="true"')
    expect(decimal).toContain('role="alert"')
    expect(decimal).toContain('hc-wizard-campo--error')
    expect(decimal).not.toContain('hc-wizard-campo--ok')
    expect(decimal).toContain('El stock va en unidades enteras, sin decimales.')

    const negativo = html({ idPaso: 'detalle', stock: '-3' })
    expect(negativo).toContain('hc-wizard-campo--error')
    expect(negativo).not.toContain('hc-wizard-campo--ok')
    expect(negativo).toContain('El stock no puede ser negativo.')

    const tope = html({ idPaso: 'detalle', stock: String(STOCK_MAX + 1) })
    expect(tope).toContain('hc-wizard-campo--error')
    expect(tope).not.toContain('hc-wizard-campo--ok')
    expect(tope).toContain('El stock no puede superar 1.000.000 de unidades.')

    const valido = html({ idPaso: 'detalle', stock: '10' })
    expect(valido).toContain('hc-wizard-campo--ok')
    expect(valido).not.toContain('role="alert"')
  })

  it('muestra error inline en el precio máximo cuando el rango está invertido', () => {
    const salida = html({
      idPaso: 'cobro',
      personalizado: true,
      modoPrecio: 'RANGO',
      precioMin: '25000',
      precioMax: '5000',
    })
    expect(salida.match(/aria-invalid="true"/g)).toHaveLength(1)
    expect(salida).toContain('El precio máximo no puede ser menor que el precio mínimo.')

    const valido = html({
      idPaso: 'cobro',
      personalizado: true,
      modoPrecio: 'RANGO',
      precioMin: '5000',
      precioMax: '25000',
    })
    expect(valido).not.toContain('aria-invalid')
  })

  it('no marca error de rango cuando un precio solo tiene espacios', () => {
    const salida = html({
      idPaso: 'cobro',
      personalizado: true,
      modoPrecio: 'RANGO',
      precioMin: ' ',
      precioMax: '5000',
    })
    expect(salida).not.toContain('aria-invalid')
    expect(salida).not.toContain('El precio máximo no puede ser menor que el precio mínimo.')
  })

  it('muestra los precios de compra y venta en modo FIJO', () => {
    const salida = html({
      idPaso: 'cobro',
      personalizado: true,
      modoPrecio: 'FIJO',
      compra: '1500.75',
      venta: '2000',
    })
    expect(salida.match(/aria-invalid="true"/g)).toHaveLength(1)
    expect(salida).toContain('El precio de compra va en colones enteros, sin decimales.')
    expect(salida).not.toContain('El precio de venta')
  })

  it('el error de envío usa role alert', () => {
    const salida = html({ idPaso: 'estado', errorSubmit: 'Revisá los campos del producto.' })
    expect(salida).toContain('role="alert"')
    expect(salida).toContain('Revisá los campos del producto.')
  })
})
