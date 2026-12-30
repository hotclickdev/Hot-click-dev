import { useId } from 'react'
import { useTranslation } from 'react-i18next'
import { Chip } from './ui'
import { type AtajoFecha, type FiltroFecha, SIN_FILTRO_FECHA } from './pedidosFechas'

const ATAJOS_VISIBLES: readonly Exclude<AtajoFecha, 'todos'>[] = ['hoy', 'ayer', 'ultimos7', 'mes', 'mesPasado', 'rango']

type Props = Readonly<{
  filtro: FiltroFecha
  onChange: (filtro: FiltroFecha) => void
  /** Hoy en Costa Rica (`YYYY-MM-DD`), solo para limitar el selector de fechas. */
  hoy: string
}>

/** Atajos de fecha (Hoy… Rango personalizado) y, con «Rango personalizado», dos campos de fecha nativos. */
export default function PedidosFiltroFecha({ filtro, onChange, hoy }: Props) {
  const { t } = useTranslation()
  const idDesde = useId()
  const idHasta = useId()

  return (
    <div className="flex flex-col gap-2" role="group" aria-label={t('pedidosVendedor.fecha.grupo')}>
      <div className="flex gap-2 overflow-x-auto">
        {ATAJOS_VISIBLES.map((atajo) => (
          <Chip
            key={atajo}
            activo={filtro.atajo === atajo}
            onClick={() => onChange(filtro.atajo === atajo ? SIN_FILTRO_FECHA : { ...filtro, atajo })}
          >
            {t(`pedidosVendedor.fecha.${atajo}`)}
          </Chip>
        ))}
      </div>
      {filtro.atajo === 'rango' ? (
        <div className="flex min-w-0 flex-wrap items-end gap-3">
          <div className="flex min-w-0 basis-40 grow flex-col gap-1">
            <label htmlFor={idDesde} className="text-[12px] font-medium text-hc-muted">
              {t('pedidosVendedor.fecha.desde')}
            </label>
            <input
              id={idDesde}
              type="date"
              value={filtro.desde}
              max={filtro.hasta || undefined}
              onChange={(e) => onChange({ ...filtro, desde: e.target.value })}
              className="min-h-11 rounded-lg border border-hc-border bg-hc-surface px-3 text-base text-hc-text md:text-sm"
            />
          </div>
          <div className="flex min-w-0 basis-40 grow flex-col gap-1">
            <label htmlFor={idHasta} className="text-[12px] font-medium text-hc-muted">
              {t('pedidosVendedor.fecha.hasta')}
            </label>
            <input
              id={idHasta}
              type="date"
              value={filtro.hasta}
              min={filtro.desde || undefined}
              max={hoy}
              onChange={(e) => onChange({ ...filtro, hasta: e.target.value })}
              className="min-h-11 rounded-lg border border-hc-border bg-hc-surface px-3 text-base text-hc-text md:text-sm"
            />
          </div>
        </div>
      ) : null}
    </div>
  )
}
