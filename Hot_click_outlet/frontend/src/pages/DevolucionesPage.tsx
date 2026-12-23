import { Helmet } from 'react-helmet-async'
import { useTranslation } from 'react-i18next'
import PaginaLegal, { type EnlaceLegal, type SeccionLegal } from '@/components/comprador/PaginaLegal'
import { fechaPoliticas } from '@/legal/identidadComerciante'
import { RUTA_POLITICA_DEVOLUCION } from '@/legal/politicaDevolucion'
import { IcoSrv } from './servicios/IcoSrv'
import WhatsAppSoporteDevoluciones from './devoluciones/WhatsAppSoporteDevoluciones'
import { SITE_URL, resumen, returnPolicyJsonLd, sections } from './devoluciones/devolucionesData'

const L = 'comprador.legal.devoluciones'

/** Clave i18n del título de cada sección (el cuerpo queda en español: versión vinculante). */
const CLAVE_SECCION: Record<string, string> = {
  resumen: 'resumen',
  reembolsos: 'reembolsos',
  'envio-devolucion': 'envioDevolucion',
  definiciones: 'definiciones',
  retracto: 'retracto',
  garantia: 'garantia',
  cambios: 'cambios',
  contacto: 'contacto',
}

/** "1. Resumen de la Política" → etiqueta "Sección 1" + título sin número. */
const secciones: SeccionLegal[] = sections.map((s) => {
  const m = /^(\d+)\.\s*(.*)$/.exec(s.title)
  return { id: s.id, num: m ? `Sección ${m[1]}` : '', title: m ? m[2] : s.title, content: s.content }
})

/** Resumen de la política en filas con ícono (derivado de Figma `28:1660`). */
function Resumen() {
  return (
    <ul className="m-0 flex list-none flex-col p-0">
      {resumen.map((r, i) => (
        <li key={r.title} className={`flex items-center gap-3 py-[10px] ${i === 0 ? 'pt-0' : 'border-t border-hc-n-200'} ${i === resumen.length - 1 ? 'pb-0' : ''}`}>
          <IcoSrv nombre={r.icono} size={20} />
          <span className="flex min-w-0 flex-1 flex-col gap-px leading-[normal]">
            <span className="text-[14px] font-semibold text-hc-n-900">{r.title}</span>
            <span className="text-[12px] text-hc-n-600">{r.desc}</span>
          </span>
        </li>
      ))}
    </ul>
  )
}

/** Devoluciones sobre la plantilla legal (derivado de Figma `28:1660`): resumen en filas, secciones y consulta. */
export default function DevolucionesPage() {
  const { t, i18n } = useTranslation()
  const seccionesVista = secciones.map((s) => (CLAVE_SECCION[s.id] ? { ...s, title: t(`${L}.secciones.${CLAVE_SECCION[s.id]}`) } : s))
  const enlaces: EnlaceLegal[] = [
    { to: RUTA_POLITICA_DEVOLUCION, texto: t('politicaDevolucion.pagina.titulo') },
    { to: '/envios', texto: t('comprador.migas.envios') },
    { to: '/informacion', texto: t('informacion.warranty') },
    { to: '/terminos', texto: t('comprador.migas.terminos') },
    { to: '/privacidad', texto: t('comprador.migas.privacidad') },
  ]
  return (
    <>
      <Helmet>
        <title>{t(`${L}.seoTitulo`)}</title>
        <meta name="description" content={t(`${L}.seoDesc`)} />
        <link rel="canonical" href={`${SITE_URL}/devoluciones`} />
        <link rel="alternate" hrefLang="es-CR" href={`${SITE_URL}/devoluciones`} />
        <link rel="alternate" hrefLang="es" href={`${SITE_URL}/devoluciones`} />
        <link rel="alternate" hrefLang="x-default" href={`${SITE_URL}/`} />
        <meta property="og:type" content="website" />
        <meta property="og:title" content={t(`${L}.seoTitulo`)} />
        <meta property="og:description" content={t(`${L}.ogDesc`)} />
        <meta property="og:url" content={`${SITE_URL}/devoluciones`} />
        <meta property="og:image" content={`${SITE_URL}/og-image.png`} />
        <meta property="og:locale" content="es_CR" />
        <meta property="og:site_name" content="HotClick" />
        <script type="application/ld+json">{JSON.stringify(returnPolicyJsonLd)}</script>
      </Helmet>
      <PaginaLegal
        titulo={t(`${L}.titulo`)}
        encabezado={t(`${L}.encabezado`)}
        subtitulo={t(`${L}.subtitulo`, { fecha: fechaPoliticas(i18n.language ?? 'es') })}
        intro={<Resumen />}
        secciones={seccionesVista}
        pregunta={t(`${L}.pregunta`)}
        correo="hotclick.cr@gmail.com"
        accion={<WhatsAppSoporteDevoluciones />}
        enlaces={enlaces}
      />
    </>
  )
}
