import { Link } from 'react-router-dom'
import { Helmet } from 'react-helmet-async'
import { useTranslation } from 'react-i18next'
import type { TFunction } from 'i18next'
import PaginaInformativa, { BloqueInformativo } from '@/components/comprador/PaginaInformativa'
import PreguntaFrecuente from '@/components/comprador/PreguntaFrecuente'
import { IcoSrv } from './servicios/IcoSrv'
import { TARIFAS, type FilaTarifa } from './envios/enviosData'
import { SITE_URL, shippingJsonLd } from './envios/enviosHelpers'
import { SOPORTE_WA } from '@/config/soporteTelefono'

const E = 'comprador.envios'

/** Recorrido del paquete (boceto demo-0410 · 03). Nombres de pasos provisorios. TODO copy Producto. */
const RECORRIDO = ['prepara', 'recoleccion', 'camino', 'casa'] as const

/** Textos de cada fila de tarifas por `id` (es/en/pt en `comprador.envios`). Los montos se calculan en el carrito. */
const TEXTOS_TARIFA: Record<string, { nombre: string; tiempo: string; nota?: string; detalle?: string; precio: string }> = {
  rapido: { nombre: 'rapidoNombre', tiempo: 'tiempoRapido', nota: 'notaPagoPrevio', precio: 'precioCarrito' },
  'normal-gam': { nombre: 'normalNombre', tiempo: 'tiempoNormal', nota: 'notaEstimado', precio: 'precioCarrito' },
  'fuera-gam': { nombre: 'fueraNombre', tiempo: 'tiempoFuera', nota: 'notaEstimado', precio: 'precioCarrito' },
  encomienda: { nombre: 'encomiendaNombre', tiempo: 'encomiendaDetalle', detalle: 'encomiendaDetalle', precio: 'precioVaria' },
  internacional: { nombre: 'internacionalNombre', tiempo: 'internacionalTiempo', precio: 'precioConsultar' },
}

const HREF_WA = SOPORTE_WA ? `https://wa.me/${SOPORTE_WA}` : '/contacto'
const CLASE_LINK = 'font-medium text-hc-blue-600 underline'

function Fila({ fila, primera, t }: { fila: FilaTarifa; primera: boolean; t: TFunction }) {
  const claves = TEXTOS_TARIFA[fila.id]
  const texto = (k?: string) => (k ? t(`${E}.${k}`) : '')
  const subtitulo = claves
    ? (claves.detalle ? texto(claves.detalle) : [texto(claves.tiempo), texto(claves.nota)].filter(Boolean).join(' · '))
    : fila.detalle ?? [fila.tiempo, fila.nota].filter(Boolean).join(' · ')
  const contenido = (
    <>
      <IcoSrv nombre="infoCamion" size={18} />
      <span className="flex min-w-0 flex-1 flex-col gap-px">
        <span className="text-[14px] font-medium text-hc-n-900">{claves ? texto(claves.nombre) : fila.nombre}</span>
        <span className="text-[12px] text-hc-n-600">{subtitulo}</span>
      </span>
      <span className="shrink-0 font-display text-[14px] font-semibold text-hc-n-900">{claves ? texto(claves.precio) : fila.precio}</span>
    </>
  )
  const clase = `flex items-center gap-3 py-3 ${primera ? '' : 'border-t border-hc-n-200'}`
  if (fila.href) {
    return (
      <li>
        <a href={fila.href.url} target="_blank" rel="noopener noreferrer" aria-label={t(`${E}.internacionalAria`)} className={clase}>
          {contenido}
        </a>
      </li>
    )
  }
  return <li className={clase}>{contenido}</li>
}

/** Envíos con la plantilla informativa de Figma `28:1660`: intro con índice, tabla de tarifas y preguntas frecuentes. */
export default function EnviosPage() {
  const { t } = useTranslation()
  return (
    <PaginaInformativa
      titulo={t(`${E}.titulo`)}
      encabezado={t(`${E}.encabezado`)}
      subtitulo={t(`${E}.subtitulo`)}
      indice={[
        { id: 'como', texto: t(`${E}.indiceRecorrido`) },
        { id: 'tarifas', texto: t(`${E}.indiceTarifas`) },
        { id: 'preguntas', texto: t(`${E}.indicePreguntas`) },
      ]}
      ancha
    >
      <Helmet>
        <title>{t(`${E}.seoTitulo`)}</title>
        <meta name="description" content={t(`${E}.seoDesc`)} />
        <link rel="canonical" href={`${SITE_URL}/envios`} />
        <script type="application/ld+json">{JSON.stringify(shippingJsonLd)}</script>
      </Helmet>

      <BloqueInformativo id="como" titulo={t(`${E}.comoTitulo`)}>
        <ol className="m-0 flex list-none flex-col gap-0 p-0 lg:flex-row lg:gap-4">
          {RECORRIDO.map((paso, i) => (
            <li key={paso} className="relative flex gap-3 pb-5 lg:flex-1 lg:flex-col lg:items-center lg:pb-0 lg:text-center">
              {i < RECORRIDO.length - 1 && (
                <span aria-hidden="true" className="absolute left-[19px] top-10 h-[calc(100%-40px)] border-l-2 border-dashed border-hc-blue-100 lg:left-[calc(50%+24px)] lg:top-5 lg:h-0 lg:w-[calc(100%-32px)] lg:border-l-0 lg:border-t-2" />
              )}
              <span className={`relative flex size-10 shrink-0 items-center justify-center rounded-full font-display text-[15px] font-bold ${i === 0 ? 'bg-hc-blue-600 text-hc-n-0' : 'bg-hc-blue-50 text-hc-blue-600'}`}>{i + 1}</span>
              <span className="flex flex-col gap-0.5 pt-1 lg:pt-0">
                <span className="text-[14px] font-semibold text-hc-n-900">{t(`${E}.${paso}Titulo`)}</span>
                <span className="text-[13px] leading-[18px] text-hc-n-600">{t(`${E}.${paso}Texto`)}</span>
              </span>
            </li>
          ))}
        </ol>
      </BloqueInformativo>

      <div className="lg:grid lg:grid-cols-2 lg:items-start lg:gap-6">
      <BloqueInformativo id="tarifas" titulo={t(`${E}.tarifasTitulo`)}>
        <ul className="m-0 flex list-none flex-col rounded-[16px] border border-hc-n-200 bg-hc-n-0 px-4 py-1">
          {TARIFAS.map((f, i) => <Fila key={f.id} fila={f} primera={i === 0} t={t} />)}
        </ul>
      </BloqueInformativo>

      <BloqueInformativo id="preguntas" titulo={t(`${E}.preguntasTitulo`)}>
        <PreguntaFrecuente pregunta={t(`${E}.retiroP`)} abiertaInicial>
          {t(`${E}.retiroR`)}
        </PreguntaFrecuente>
        <PreguntaFrecuente pregunta={t(`${E}.preciosP`)}>{t(`${E}.preciosR`)}</PreguntaFrecuente>
        <PreguntaFrecuente pregunta={t(`${E}.rastrearP`)}>
          {t(`${E}.rastrearR1`)} <Link to="/mis-pedidos" className={CLASE_LINK}>{t(`${E}.rastrearLink`)}</Link> {t(`${E}.rastrearR2`)}{' '}
          <a href="https://www.correos.go.cr" target="_blank" rel="noopener noreferrer" className={CLASE_LINK}>correos.go.cr</a>.
        </PreguntaFrecuente>
        <PreguntaFrecuente pregunta={t(`${E}.problemaP`)}>
          {t(`${E}.problemaR1`)} <a href="mailto:hotclick.cr@gmail.com" className={CLASE_LINK}>hotclick.cr@gmail.com</a> {t(`${E}.problemaR2`)}{' '}
          <Link to="/devoluciones" className={CLASE_LINK}>{t(`${E}.problemaLink`)}</Link>.
        </PreguntaFrecuente>
        <PreguntaFrecuente pregunta={t(`${E}.coberturaP`)}>{t(`${E}.coberturaR`)}</PreguntaFrecuente>

        <div className="mt-2 flex flex-col gap-2 rounded-[16px] border border-hc-n-200 bg-hc-n-0 p-4">
          <p className="text-[14px] font-semibold text-hc-n-900">{t(`${E}.ayudaTitulo`)}</p>
          <Link to="/mis-pedidos" className="flex min-h-[48px] items-center justify-center rounded-[12px] border border-hc-n-200 bg-hc-n-0 px-4 text-[14px] font-semibold text-hc-blue-600">
            {t(`${E}.rastrear`)}
          </Link>
          <a href={HREF_WA} target="_blank" rel="noopener noreferrer" className="flex items-center justify-center rounded-[12px] border border-hc-n-200 bg-hc-n-0 px-4 py-[13px] text-[14px] font-semibold text-hc-n-900">
            {t(`${E}.whatsapp`)}
          </a>
          <p className="flex flex-wrap items-center justify-center gap-x-4 gap-y-1 pt-1 text-[13px] font-semibold text-hc-blue-600">
            <Link to="/categorias">{t(`${E}.pedirRapido`)}</Link>
            <Link to="/devoluciones">{t(`${E}.problemaLink`)}</Link>
            <Link to="/contacto">{t('comprador.migas.contacto')}</Link>
          </p>
        </div>
      </BloqueInformativo>
      </div>
      <div className="h-6" aria-hidden="true" />
    </PaginaInformativa>
  )
}
