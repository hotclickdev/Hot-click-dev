import { useEffect, useId, useState } from 'react'
import { Link } from 'react-router-dom'
import { useQuery } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { encontrarV3Activa } from '@/config/featureFlags'
import { negocioService } from '@/services/negocioService'
import AvatarTienda from '@/pages/home/navegacionV2/AvatarTienda'

const ESPERA_MS = 300
const MAX_RESULTADOS = 8
export const MIN_LETRAS = 2
const CAMPO = 'min-w-0 flex-1 bg-transparent text-[14px] text-hc-n-900 outline-none placeholder:text-hc-n-600'
/** Con «Encontrar»: sin el recuadro de la regla global de `index.css` y con el texto de ayuda legible en oscuro. */
const CAMPO_ENCONTRAR = `hc-input-libre ${CAMPO} dark:placeholder:text-[#A7B0BC]`

/** Buscador de tiendas por nombre (`GET /api/public/negocios?q=`). Los resultados son enlaces a cada tienda. */
export default function BuscadorTiendas({ className = '' }: Readonly<{ className?: string }>) {
  const { t } = useTranslation()
  const idInput = useId()
  const idResultados = `${idInput}-resultados`
  const [texto, setTexto] = useState('')
  const [consulta, setConsulta] = useState('')

  useEffect(() => {
    const id = window.setTimeout(() => setConsulta(texto.trim()), ESPERA_MS)
    return () => window.clearTimeout(id)
  }, [texto])

  const activa = consulta.length >= MIN_LETRAS
  const { data, isFetching } = useQuery({
    queryKey: ['marcas', 'buscar-tienda', consulta],
    queryFn: ({ signal }) => negocioService.buscar({ q: consulta, limite: MAX_RESULTADOS }, signal).then((r) => (Array.isArray(r.data) ? r.data : [])),
    enabled: activa,
    staleTime: 60_000,
  })
  const resultados = data ?? []

  return (
    <div className={`relative ${className}`}>
      <label htmlFor={idInput} className="sr-only">{t('marcasV2.buscarTienda')}</label>
      <span className="flex h-11 items-center gap-2 rounded-[12px] border border-hc-n-200 bg-hc-n-0 px-3 focus-within:border-hc-blue-600">
        <svg aria-hidden="true" viewBox="0 0 20 20" className="size-4 shrink-0 text-hc-n-600" fill="none" stroke="currentColor" strokeWidth="1.8">
          <circle cx="9" cy="9" r="6" />
          <path d="m14 14 4 4" strokeLinecap="round" />
        </svg>
        <input
          id={idInput}
          type="search"
          value={texto}
          onChange={(e) => setTexto(e.target.value)}
          placeholder={t('marcasV2.buscarTienda')}
          autoComplete="off"
          aria-controls={activa ? idResultados : undefined}
          className={encontrarV3Activa() ? CAMPO_ENCONTRAR : CAMPO}
        />
      </span>
      {activa && (
        <div id={idResultados} role="region" aria-live="polite" aria-label={t('marcasV2.resultadosAria')} className="absolute inset-x-0 top-[calc(100%+4px)] z-20 overflow-hidden rounded-[12px] border border-hc-n-200 bg-hc-n-0 shadow-[0_8px_24px_rgba(15,23,42,0.12)]">
          {resultados.length === 0 ? (
            <p className="px-3 py-3 text-[13px] text-hc-n-600">{isFetching ? t('marcasV2.buscando') : t('marcasV2.sinTiendas')}</p>
          ) : (
            <ul>
              {resultados.map((n) => (
                <li key={n.slug}>
                  <Link to={`/tienda/${encodeURIComponent(n.slug)}`} className="flex items-center gap-3 px-3 py-2 hover:bg-hc-n-50 focus-visible:bg-hc-n-50 focus-visible:outline-none">
                    <AvatarTienda nombre={n.nombre} logoUrl={n.logoUrl} />
                    <span className="flex min-w-0 flex-col">
                      <span className="truncate text-[14px] font-semibold text-hc-n-900">{n.nombre}</span>
                      {n.categoria && <span className="truncate text-[12px] text-hc-n-600">{n.categoria}</span>}
                    </span>
                  </Link>
                </li>
              ))}
            </ul>
          )}
        </div>
      )}
    </div>
  )
}
