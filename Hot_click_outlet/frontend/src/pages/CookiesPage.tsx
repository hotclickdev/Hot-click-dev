import { useTranslation } from 'react-i18next'
import Seo from '@/components/seo/Seo'
import PaginaLegal, { TarjetaLegal, type EnlaceLegal } from '@/components/comprador/PaginaLegal'
import { BloqueInformativo } from '@/components/comprador/PaginaInformativa'
import { IDENTIDAD_COMERCIANTE, fechaPoliticas } from '@/legal/identidadComerciante'

function claseCategoria(categoria: string) {
  if (categoria === 'Técnica') return 'bg-hc-green-50 text-hc-success-text'
  if (categoria === 'Publicidad') return 'bg-hc-blue-50 text-hc-blue-600'
  return 'bg-hc-warning-bg text-hc-warning'
}

const COOKIES_TABLE = [
  { nombre: 'hotclick-cart (localStorage)', categoria: 'Técnica', finalidad: 'Carrito de compras persistido localmente', duracion: 'Sesión / manual' },
  { nombre: 'hotclick-auth (localStorage)', categoria: 'Técnica', finalidad: 'Token JWT de autenticación', duracion: 'Hasta logout' },
  { nombre: 'cookie-consent (localStorage)', categoria: 'Técnica', finalidad: 'Preferencias de consentimiento del usuario', duracion: '1 año' },
  { nombre: '_ga, _ga_*', categoria: 'Analítica', finalidad: 'Google Analytics 4 — estadísticas agregadas', duracion: '2 años' },
  { nombre: 'ph_*, __ph_*', categoria: 'Analítica', finalidad: 'PostHog — analítica de producto y embudos', duracion: '1 año' },
  { nombre: '_clck, _clsk, CLID', categoria: 'Analítica', finalidad: 'Microsoft Clarity — mapas de calor y sesión (anonimizada)', duracion: '1 año' },
  { nombre: '_fbp, _fbc', categoria: 'Publicidad', finalidad: 'Meta — medición de anuncios, solo con consentimiento', duracion: '90 días' },
  { nombre: '__clerk_*', categoria: 'Técnica', finalidad: 'Autenticación social (Clerk)', duracion: 'Sesión' },
]

const clausulas = [
  {
    id: 'objeto',
    num: 'CLÁUSULA PRIMERA',
    title: 'Definición y Objeto',
    content: (
      <p>HotClick utiliza tecnologías de seguimiento denominadas cookies y almacenamiento local (en adelante, las "Cookies") para optimizar la experiencia de navegación, recordar las preferencias del usuario, mantener la sesión activa y gestionar el carrito de compras. Conforme a la normativa de la PRODHAB, el uso de estas tecnologías que procesan datos de identificación técnica (direcciones IP, identificadores de dispositivo y patrones de navegación) requiere el consentimiento del usuario.</p>
    ),
  },
  {
    id: 'clasificacion',
    num: 'CLÁUSULA SEGUNDA',
    title: 'Clasificación de las Cookies Utilizadas',
    content: (
      <>
        <p>La Plataforma emplea las siguientes categorías de Cookies:</p>
        <ul>
          <li><strong>a) Técnicas u Obligatorias:</strong> Esenciales para el correcto funcionamiento del sitio, la autenticación de usuarios y la seguridad de las transacciones. No pueden ser desactivadas.</li>
          <li><strong>b) De Rendimiento y Analítica:</strong> Administradas por terceros (Google Analytics 4, PostHog y Microsoft Clarity) para evaluar el rendimiento de la Plataforma. Se activan únicamente con consentimiento expreso.</li>
          <li><strong>c) De Publicidad:</strong> Meta, para medir anuncios. Se autoriza por separado en el panel de configuración. No se activa si las rechazás.</li>
        </ul>
      </>
    ),
  },
  {
    id: 'desactivacion',
    num: 'CLÁUSULA TERCERA',
    title: 'Mecanismo de Desactivación',
    content: (
      <p>Podés aceptar todas las cookies, rechazar las opcionales o configurarlas por categoría en el aviso que aparece al entrar y, después, en el enlace «Configurar cookies» del pie de página. También podés bloquearlas en el navegador. Desactivar las cookies técnicas puede impedir la compra. La elección se guarda durante un año o hasta que la cambiés.</p>
    ),
  },
  {
    id: 'fundamento',
    num: 'CLÁUSULA CUARTA',
    title: 'Fundamento Legal',
    content: (
      <>
        <p>El tratamiento de datos mediante cookies se fundamenta en:</p>
        <ul>
          <li><strong>Ley N.° 8968</strong>, artículo 5, inciso e): consentimiento libre, específico e informado.</li>
          <li><strong>Decreto N.° 37554-JP</strong>, artículo 9: requisitos formales del consentimiento informado.</li>
          <li><strong>Principio de proporcionalidad</strong> reconocido por la PRODHAB: solo se recopilan datos estrictamente necesarios para cada finalidad.</li>
        </ul>
        <p>Para ejercer derechos ARCO sobre datos de navegación, dirigir solicitud escrita a <a href={`mailto:${IDENTIDAD_COMERCIANTE.correo}`} style={{ color: 'var(--hc-accent)' }}>{IDENTIDAD_COMERCIANTE.correo}</a>.</p>
      </>
    ),
  },
]

/** Anexo con la tabla de cookies, en una tarjeta de la plantilla informativa (derivado de Figma `28:1660`). */
function AnexoTablaCookies({ titulo }: { titulo: string }) {
  return (
    <BloqueInformativo id="tabla" titulo={titulo}>
      <div lang="es">
      <TarjetaLegal etiqueta="Anexo">
        <div className="-mx-[14px] overflow-x-auto px-[14px]">
          <table className="w-full border-collapse text-[13px] leading-[18px] text-hc-n-600">
            <thead>
              <tr className="border-b border-hc-n-200">
                {['Cookie / Tecnología', 'Categoría', 'Finalidad', 'Duración'].map((h) => (
                  <th key={h} className="whitespace-nowrap px-2 py-2 text-left text-[12px] font-semibold text-hc-n-900">{h}</th>
                ))}
              </tr>
            </thead>
            <tbody>
              {COOKIES_TABLE.map((row) => (
                <tr key={row.nombre} className="border-b border-hc-n-200 last:border-0">
                  <td className="px-2 py-2 font-mono text-[12px] text-hc-n-900">{row.nombre}</td>
                  <td className="px-2 py-2">
                    <span className={`inline-block whitespace-nowrap rounded-full px-2 py-[2px] text-[11px] font-semibold ${claseCategoria(row.categoria)}`}>
                      {row.categoria}
                    </span>
                  </td>
                  <td className="px-2 py-2">{row.finalidad}</td>
                  <td className="whitespace-nowrap px-2 py-2">{row.duracion}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </TarjetaLegal>
      </div>
    </BloqueInformativo>
  )
}

const L = 'comprador.legal.cookies'

export default function CookiesPage() {
  const { t, i18n } = useTranslation()
  // Marco traducido; el cuerpo de cada cláusula y el anexo quedan en español (versión vinculante).
  const secciones = clausulas.map((c) => ({ ...c, title: t(`${L}.secciones.${c.id}`) }))
  const enlaces: EnlaceLegal[] = [
    { to: '/envios', texto: t('comprador.migas.envios') },
    { to: '/devoluciones', texto: t('comprador.migas.devoluciones') },
    { to: '/terminos', texto: t('comprador.migas.terminos') },
    { to: '/privacidad', texto: t('comprador.migas.privacidad') },
  ]
  return (
    <>
      <Seo
        title={t(`${L}.seoTitulo`)}
        description={t(`${L}.seoDesc`)}
        url="https://hotclick.lat/cookies"
      />
      <PaginaLegal
        titulo={t(`${L}.titulo`)}
        encabezado={t(`${L}.encabezado`)}
        subtitulo={t(`${L}.subtitulo`, { fecha: fechaPoliticas(i18n.language ?? 'es') })}
        intro={<p>De conformidad con la <strong>Ley N.° 8968</strong> y los principios de transparencia y consentimiento informado reconocidos por la PRODHAB, HotClick informa al usuario sobre las tecnologías de seguimiento empleadas en la Plataforma.</p>}
        secciones={secciones}
        anexo={<AnexoTablaCookies titulo={t(`${L}.tablaTitulo`)} />}
        pregunta={t(`${L}.pregunta`)}
        correo={IDENTIDAD_COMERCIANTE.correo}
        enlaces={enlaces}
      />
    </>
  )
}
