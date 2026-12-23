import type { ReactNode } from 'react'
import { Link } from 'react-router-dom'
import { Helmet } from 'react-helmet-async'
import { useTranslation } from 'react-i18next'
import PaginaInformativa, { BloqueInformativo } from '@/components/comprador/PaginaInformativa'
import { IDENTIDAD_COMERCIANTE } from '@/legal/identidadComerciante'
import { RUTA_POLITICA_DEVOLUCION } from '@/legal/politicaDevolucion'

const P = 'politicaDevolucion.pagina'
const CASOS = ['acepta', 'noAcepta', 'personalizado'] as const

/**
 * Momentos del pedido y si se puede cancelar o devolver, en el orden de `CASOS`.
 * Es la misma tabla que aplica el servidor en `PoliticaDevolucion`.
 */
const MOMENTOS = [
  { clave: 'antes', puede: [true, true, true] },
  { clave: 'preparacion', puede: [true, false, false] },
  { clave: 'aviso', puede: [false, false, false] },
  { clave: 'entregado', puede: [false, false, false] },
] as const

const PASOS = ['paso1', 'paso2', 'paso3'] as const
const NEGOCIO = ['negocio1', 'negocio2', 'negocio3', 'negocio4'] as const

function Tarjeta({ children }: { children: ReactNode }) {
  return <div className="flex flex-col gap-2 rounded-[16px] border border-hc-n-200 bg-hc-n-0 p-4 text-[14px] leading-[21px] text-hc-n-600">{children}</div>
}

/**
 * PENDIENTE DE REVISIÓN LEGAL (PR #941, M1): textos `retracto` e `irRetracto` en es/en/pt. Solo remiten a lo que ya
 * publica `/devoluciones` (8 días hábiles y garantía); si cambia ese plazo, cambiar también estos textos.
 */
function NotaRetracto() {
  const { t } = useTranslation()
  return (
    <p className="border-t border-hc-n-200 pt-2 text-[13px] leading-[18px] text-hc-n-600">
      {t(`${P}.retracto`)}{' '}
      <Link to="/devoluciones" className="font-semibold text-hc-blue-600">{t(`${P}.irRetracto`)}</Link>
    </p>
  )
}

function Momentos() {
  const { t } = useTranslation()
  return (
    <ul className="m-0 grid list-none gap-3 p-0 lg:grid-cols-2">
      {MOMENTOS.map((m) => (
        <li key={m.clave} className="flex flex-col gap-2 rounded-[16px] border border-hc-n-200 bg-hc-n-0 p-4">
          <h3 className="font-sans text-[15px] font-semibold tracking-normal text-hc-n-900">{t(`${P}.momentos.${m.clave}.titulo`)}</h3>
          <p className="text-[13px] leading-[18px] text-hc-n-600">{t(`${P}.momentos.${m.clave}.texto`)}</p>
          <dl className="m-0 flex flex-col">
            {CASOS.map((caso, i) => (
              <div key={caso} className="flex items-center justify-between gap-3 border-t border-hc-n-200 py-2">
                <dt className="text-[13px] text-hc-n-900">{t(`${P}.casos.${caso}`)}</dt>
                <dd className={`m-0 shrink-0 rounded-full px-2 py-[2px] text-[12px] font-semibold ${m.puede[i] ? 'bg-hc-success-bg text-hc-success-text' : 'bg-hc-n-100 text-hc-n-900'}`}>
                  {t(m.puede[i] ? `${P}.si` : `${P}.no`)}
                </dd>
              </div>
            ))}
          </dl>
          {m.clave === 'entregado' && <NotaRetracto />}
        </li>
      ))}
    </ul>
  )
}

/** Política de cancelación y devolución para clientes y negocios, sobre la plantilla informativa (Figma `28:1660`). */
export default function PoliticaDevolucionesPage() {
  const { t } = useTranslation()
  const url = `${IDENTIDAD_COMERCIANTE.sitio}${RUTA_POLITICA_DEVOLUCION}`
  return (
    <PaginaInformativa
      titulo={t('comprador.migas.politicaDevolucion')}
      encabezado={t(`${P}.titulo`)}
      subtitulo={t(`${P}.subtitulo`)}
      indice={[
        { id: 'momentos', texto: t(`${P}.momentosTitulo`) },
        { id: 'productos', texto: t(`${P}.productosTitulo`) },
        { id: 'como', texto: t(`${P}.comoTitulo`) },
        { id: 'negocios', texto: t(`${P}.negociosTitulo`) },
      ]}
      ancha
    >
      <Helmet>
        <title>{t(`${P}.seoTitulo`)}</title>
        <meta name="description" content={t(`${P}.subtitulo`)} />
        <link rel="canonical" href={url} />
      </Helmet>

      <BloqueInformativo id="momentos" titulo={t(`${P}.momentosTitulo`)}>
        <p className="text-[14px] leading-[21px] text-hc-n-600">{t(`${P}.momentosIntro`)}</p>
        <Momentos />
      </BloqueInformativo>

      <BloqueInformativo id="productos" titulo={t(`${P}.productosTitulo`)}>
        <Tarjeta>
          <p><strong className="font-semibold text-hc-n-900">{t(`${P}.casos.acepta`)}.</strong> {t(`${P}.productos.acepta`)}</p>
          <p><strong className="font-semibold text-hc-n-900">{t(`${P}.casos.noAcepta`)}.</strong> {t(`${P}.productos.noAcepta`)}</p>
          <p><strong className="font-semibold text-hc-n-900">{t(`${P}.casos.personalizado`)}.</strong> {t(`${P}.productos.personalizado`)}</p>
          <p>{t(`${P}.productos.varios`)}</p>
        </Tarjeta>
      </BloqueInformativo>

      <BloqueInformativo id="como" titulo={t(`${P}.comoTitulo`)}>
        <Tarjeta>
          <ol className="m-0 flex list-decimal flex-col gap-2 pl-5">
            {PASOS.map((paso) => <li key={paso}>{t(`${P}.${paso}`)}</li>)}
          </ol>
          <Link to="/mis-pedidos" className="font-semibold text-hc-blue-600">{t(`${P}.irPedidos`)}</Link>
        </Tarjeta>
      </BloqueInformativo>

      <BloqueInformativo id="problemas" titulo={t(`${P}.problemasTitulo`)}>
        <Tarjeta>
          <p>{t(`${P}.problemasTexto`)}</p>
          <Link to="/devoluciones" className="font-semibold text-hc-blue-600">{t(`${P}.irDevoluciones`)}</Link>
        </Tarjeta>
      </BloqueInformativo>

      <BloqueInformativo id="negocios" titulo={t(`${P}.negociosTitulo`)}>
        <Tarjeta>
          <ul className="m-0 flex list-disc flex-col gap-2 pl-5">
            {NEGOCIO.map((punto) => <li key={punto}>{t(`${P}.${punto}`)}</li>)}
          </ul>
        </Tarjeta>
      </BloqueInformativo>
      <div className="h-6" aria-hidden="true" />
    </PaginaInformativa>
  )
}
