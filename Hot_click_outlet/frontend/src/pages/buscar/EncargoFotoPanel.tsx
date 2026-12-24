import { useState } from 'react'
import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import IconoFigma from '@/components/comprador/IconoFigma'
import { ICONOS_COMPRADOR } from '@/components/comprador/iconosComprador'
import type { EncargosFoto, NegocioSugerido } from './encargoFoto'
import EncargoFotoFormulario from './EncargoFotoFormulario'

const TARJETA = 'flex scroll-mb-64 flex-col gap-3 rounded-[16px] border border-hc-n-200 bg-hc-n-0 p-4'
const PRIMARIO = 'flex min-h-12 items-center justify-center rounded-[12px] bg-hc-primary-boton px-4 text-[14px] font-semibold text-hc-n-0 transition-colors hover:bg-hc-primary-boton-hover active:bg-hc-primary-boton-press focus-visible:outline-none focus-visible:shadow-[0_0_0_3px_var(--hc-blue-100)]'

type Props = {
  encargos: EncargosFoto
  archivo: File | null
  etiquetas: string[]
  /** Hubo parecidos pero ninguno era: cambia el título. */
  habiaParecidos: boolean
  /** La foto no se pudo analizar: no se dice que el catálogo no lo tiene. */
  sinAnalisis: boolean
  tieneSesion: boolean
}

/**
 * Las dos salidas cuando el producto no está: dejar un encargo o mirar negocios que podrían ofrecerlo.
 * Derivado de las tarjetas de `/buscar/foto` (Figma `27:882`) y de la fila de negocio del directorio.
 */
export default function EncargoFotoPanel({ encargos, archivo, etiquetas, habiaParecidos, sinAnalisis, tieneSesion }: Props) {
  const { t } = useTranslation()
  const [abierto, setAbierto] = useState(false)
  const [enviado, setEnviado] = useState(false)
  const motivo = sinAnalisis ? 'subSinAnalisis' : habiaParecidos ? 'subOtro' : 'subVacio'

  return (
    <div className="flex flex-col gap-3" data-testid="foto-encargo">
      <section className={TARJETA} aria-labelledby="encargo-titulo">
        {enviado ? (
          <div role="status" className="flex flex-col gap-2">
            <h2 id="encargo-titulo" className="flex items-center gap-2 font-display text-[15px] font-bold text-hc-n-900">
              <IconoFigma src={ICONOS_COMPRADOR.codigoCheck} size={18} className="text-hc-success" />
              {t('encargoFoto.enviado')}
            </h2>
            <p className="text-[13px] leading-[18px] text-hc-n-600">{t(tieneSesion ? 'encargoFoto.enviadoCuenta' : 'encargoFoto.enviadoInvitado')}</p>
            {tieneSesion && (
              <Link to="/servicios?vista=solicitudes" className="flex min-h-11 items-center self-start text-[14px] font-semibold text-hc-blue-600 hover:underline">
                {t('encargoFoto.verMisEncargos')}
              </Link>
            )}
          </div>
        ) : (
          <>
            <h2 id="encargo-titulo" className="font-display text-[15px] font-bold text-hc-n-900">{t('encargoFoto.titulo')}</h2>
            <p className="text-[13px] leading-[18px] text-hc-n-600">{t(`encargoFoto.${motivo}`)}</p>
            {abierto ? (
              <EncargoFotoFormulario encargos={encargos} archivo={archivo} etiquetas={etiquetas} tieneSesion={tieneSesion} onEnviado={() => setEnviado(true)} />
            ) : (
              <button type="button" className={PRIMARIO} onClick={() => setAbierto(true)}>{t('encargoFoto.abrir')}</button>
            )}
          </>
        )}
      </section>

      <section className={TARJETA} aria-labelledby="negocios-titulo">
        <h2 id="negocios-titulo" className="font-display text-[15px] font-bold text-hc-n-900">{t('encargoFoto.negociosTitulo')}</h2>
        <p className="text-[13px] leading-[18px] text-hc-n-600">
          {t(encargos.negocios.length > 0 ? 'encargoFoto.negociosSub' : 'encargoFoto.negociosVacio')}
        </p>
        {encargos.negocios.length > 0 ? (
          <ul className="m-0 grid list-none gap-2 p-0 sm:grid-cols-2">
            {encargos.negocios.map((n) => <FilaNegocio key={n.slug} negocio={n} />)}
          </ul>
        ) : (
          <Link to="/categorias" className="flex min-h-11 items-center self-start text-[14px] font-semibold text-hc-blue-600 hover:underline">
            {t('search.photoExplore')}
          </Link>
        )}
      </section>
    </div>
  )
}

function FilaNegocio({ negocio }: { negocio: NegocioSugerido }) {
  const { t } = useTranslation()
  return (
    <li>
      <Link
        to={`/tienda/${encodeURIComponent(negocio.slug)}`}
        className="flex min-h-16 items-center gap-3 rounded-[14px] border border-hc-n-200 bg-hc-n-0 p-3 hover:border-hc-n-400 focus-visible:outline-none focus-visible:shadow-[0_0_0_3px_var(--hc-blue-100)]"
      >
        <span aria-hidden="true" className="flex size-10 shrink-0 items-center justify-center overflow-hidden rounded-full bg-hc-blue-50 font-display text-[15px] font-bold text-hc-blue-600">
          {negocio.logoUrl
            ? <img src={negocio.logoUrl} alt="" width={40} height={40} loading="lazy" className="size-full object-cover" />
            : negocio.nombre.charAt(0).toUpperCase()}
        </span>
        <span className="flex min-w-0 flex-1 flex-col">
          <span className="truncate text-[14px] font-semibold text-hc-n-900">{negocio.nombre}</span>
          {negocio.categoria && <span className="truncate text-[12px] text-hc-n-600">{negocio.categoria}</span>}
        </span>
        <span className="shrink-0 text-[13px] font-semibold text-hc-blue-600">{t('encargoFoto.verTienda')}</span>
      </Link>
    </li>
  )
}
