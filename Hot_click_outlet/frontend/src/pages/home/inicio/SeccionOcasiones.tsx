import { useState } from 'react'
import { Link } from 'react-router-dom'
import { useQuery } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { ocasionesActivas } from '@/config/featureFlags'
import { ocasionesService } from '@/services/ocasionesService'
import EncabezadoSeccion from '../compra/EncabezadoSeccion'
import { rutaOcasion } from './destinosInicio'
import { ocasionesVisibles, type OcasionInicio } from './ocasionesInicio'

const VIGENCIA_MS = 5 * 60_000
/** En el celular la fila muestra 8; el resto sale con «Ver las N». En PC van todas en dos filas. */
export const OCASIONES_EN_FILA = 8

export function ListaOcasiones({ ocasiones }: Readonly<{ ocasiones: OcasionInicio[] }>) {
  const { t } = useTranslation()
  const [abierta, setAbierta] = useState(false)
  if (ocasiones.length === 0) return null
  return (
    <section aria-labelledby="inicio-ocasiones" className="flex flex-col gap-3 lg:gap-4">
      <EncabezadoSeccion id="inicio-ocasiones" titulo={t('inicio.ocasiones.titulo')} nota={t('inicio.ocasiones.nota')} />
      <ul id="inicio-ocasiones-lista" className={`${abierta ? 'grid grid-cols-3 sm:grid-cols-4' : '-mx-4 flex overflow-x-auto px-4 py-1 [scrollbar-width:none]'} gap-2 lg:mx-0 lg:grid lg:grid-cols-6 lg:gap-3 lg:overflow-visible lg:p-0`}>
        {ocasiones.map((o, i) => (
          <li key={o.slug} className={`${abierta ? 'min-w-0' : 'w-[104px] shrink-0'} lg:w-auto ${!abierta && i >= OCASIONES_EN_FILA ? 'hidden lg:block' : ''}`}>
            <Link
              to={rutaOcasion(o.slug)}
              className="flex h-full min-h-[88px] flex-col items-center justify-center gap-2 rounded-[14px] border border-hc-n-200 bg-hc-n-0 px-2 py-3 text-center text-[13px] font-semibold leading-[17px] text-hc-n-900 outline-none hover:border-hc-blue-600 focus-visible:ring-2 focus-visible:ring-hc-blue-600"
            >
              <svg aria-hidden="true" viewBox="0 0 24 24" className="size-6 shrink-0 text-hc-blue-600" fill="none" stroke="currentColor" strokeWidth={2} strokeLinecap="round" strokeLinejoin="round">
                {o.trazos.map((d) => <path key={d} d={d} />)}
              </svg>
              {t(`inicio.ocasiones.nombres.${o.slug}`)}
            </Link>
          </li>
        ))}
      </ul>
      {ocasiones.length > OCASIONES_EN_FILA && (
        <button
          type="button"
          aria-expanded={abierta}
          aria-controls="inicio-ocasiones-lista"
          onClick={() => setAbierta((v) => !v)}
          className="min-h-11 self-start rounded-[10px] text-[13px] font-semibold text-hc-blue-600 outline-none hover:underline focus-visible:ring-2 focus-visible:ring-hc-blue-600 lg:hidden"
        >
          {abierta ? t('inicio.ocasiones.verMenos') : t('inicio.ocasiones.verTodas', { total: ocasiones.length })}
        </button>
      )}
    </section>
  )
}

/** «Comprá por ocasión». Apagada por bandera (sin destino ni endpoint todavía); sin endpoint, con error o sin ocasiones, la sección no existe. */
export default function SeccionOcasiones() {
  const activa = ocasionesActivas()
  const { data } = useQuery({
    queryKey: ['inicio', 'ocasiones'],
    queryFn: ({ signal }) => ocasionesService.listar(signal),
    staleTime: VIGENCIA_MS,
    retry: false,
    enabled: activa,
    refetchOnWindowFocus: false,
  })
  if (!activa) return null
  return <ListaOcasiones ocasiones={ocasionesVisibles(data ?? [])} />
}
