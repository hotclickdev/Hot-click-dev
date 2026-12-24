import { useMemo } from 'react'
import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import IconoFigma from '@/components/comprador/IconoFigma'
import { ICONOS_COMPRADOR } from '@/components/comprador/iconosComprador'
import EncabezadoSeccion from '../compra/EncabezadoSeccion'
import { FilaProductos } from '../navegacionV2/BloquesProductos'
import { ofertasDeLaSemana } from '../navegacionV2/navV2Helpers'
import { conStock } from '../homeCompraHelpers'
import { entradasPresupuesto } from './presupuestoInicio'
import { useCatalogoInicio } from './useCatalogoInicio'

/** «Regalos para todo presupuesto» (tres entradas sin cifras) y, debajo, una sola fila de ofertas. */
export default function PresupuestoYOfertas() {
  const { t } = useTranslation()
  const { data } = useCatalogoInicio()
  const entradas = useMemo(() => entradasPresupuesto(data ?? []), [data])
  const ofertas = useMemo(() => ofertasDeLaSemana(conStock(data ?? [])), [data])
  return (
    <>
      {entradas.length > 0 && (
        <section aria-labelledby="inicio-presupuesto" className="flex flex-col gap-3 lg:gap-4">
          <EncabezadoSeccion id="inicio-presupuesto" titulo={t('inicio.presupuesto.titulo')} />
          <ul className="grid gap-2 sm:grid-cols-3 sm:gap-3 lg:gap-4">
            {entradas.map((e) => (
              <li key={e.clave}>
                <Link
                  to={e.to}
                  className="flex h-full min-h-[64px] items-center gap-3 rounded-[14px] border border-hc-n-200 bg-hc-n-0 px-4 py-3 outline-none hover:border-hc-blue-600 focus-visible:ring-2 focus-visible:ring-hc-blue-600"
                >
                  <span className="flex min-w-0 flex-1 flex-col gap-[2px]">
                    <span className="font-display text-[15px] font-bold leading-[20px] text-hc-n-900">{t(`inicio.presupuesto.${e.clave}.titulo`)}</span>
                    <span className="text-[12px] leading-4 text-hc-n-600">{t(`inicio.presupuesto.${e.clave}.nota`)}</span>
                  </span>
                  <IconoFigma src={ICONOS_COMPRADOR.verTodo} size={18} className="text-hc-blue-600" />
                </Link>
              </li>
            ))}
          </ul>
        </section>
      )}
      <FilaProductos id="inicio-ofertas" titulo={t('navegacionV2.productos.ofertas')} productos={ofertas} />
    </>
  )
}
