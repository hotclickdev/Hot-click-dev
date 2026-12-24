import { Link } from 'react-router-dom'
import { Helmet } from 'react-helmet-async'
import { useTranslation } from 'react-i18next'
import PaginaLegal, { type EnlaceLegal } from '@/components/comprador/PaginaLegal'
import BloqueIdentidad from '@/legal/BloqueIdentidad'
import { IDENTIDAD_COMERCIANTE, POLITICAS_ACTUALIZADAS_ISO, fechaPoliticas } from '@/legal/identidadComerciante'

const SITE_URL = IDENTIDAD_COMERCIANTE.sitio

const privacyJsonLd = {
  '@context': 'https://schema.org',
  '@type': 'WebPage',
  name: 'Política de Privacidad — HotClick',
  description: 'Política de privacidad y protección de datos personales de HotClick conforme a la Ley N.° 8968 de Costa Rica.',
  url: `${SITE_URL}/privacidad`,
  inLanguage: 'es-CR',
  isPartOf: { '@type': 'WebSite', name: 'HotClick', url: SITE_URL },
  about: { '@type': 'Thing', name: 'Protección de datos personales — Ley 8968 Costa Rica' },
  dateModified: POLITICAS_ACTUALIZADAS_ISO,
}

/**
 * Plazo de las solicitudes de /buscar/foto. Mismos días que EncargoFotoRetencion en el backend, que nace apagado: el
 * texto dice que hoy no hay borrado automático. Al encender la retención hay que cambiarlo en los tres idiomas.
 */
function PlazoSolicitudesFoto() {
  const { t } = useTranslation()
  return (
    <li><strong>{t('comprador.legal.privacidad.plazoFoto.titulo')}</strong> {t('comprador.legal.privacidad.plazoFoto.texto')}</li>
  )
}

const secciones = [
  {
    id: 'responsable',
    num: 'SECCIÓN I',
    title: 'Identidad del Responsable',
    content: (
      <>
        <p>El responsable del tratamiento de los datos personales es HotClick, identificado por su sitio oficial. Su canal oficial de contacto para consultas y para ejercer los derechos descritos en esta Política es el correo y el canal de soporte por WhatsApp indicados a continuación.</p>
        <BloqueIdentidad />
      </>
    ),
  },
  {
    id: 'datos',
    num: 'SECCIÓN II',
    title: 'Datos que se Recogen y Finalidades',
    content: (
      <>
        <p>HotClick recoge los datos que el usuario proporciona o que se generan al usar la Plataforma: nombre completo, número de identificación (cédula física, jurídica o DIMEX) cuando se requiere para facturar, dirección de entrega, correo electrónico, número de teléfono, historial de pedidos, y datos técnicos de uso (dirección IP, tipo de dispositivo y navegador).</p>
        <p>Los datos se tratan para las siguientes finalidades:</p>
        <ul>
          <li>Crear y administrar la cuenta y el acceso del usuario.</li>
          <li>Procesar, cobrar, entregar y facturar las compras, y gestionar devoluciones, garantías y reembolsos.</li>
          <li>Enviar notificaciones sobre el estado de los pedidos y comunicaciones necesarias del servicio.</li>
          <li>Atender consultas y reclamos.</li>
          <li>Prevenir fraudes y abusos y mantener la seguridad de la Plataforma.</li>
          <li>Medir y mejorar el uso de la Plataforma, solo con el consentimiento del usuario cuando se trate de analítica o publicidad.</li>
          <li>Cumplir obligaciones legales, incluidas las tributarias.</li>
        </ul>
        <p>Los datos no se usan para finalidades incompatibles con estas. El usuario decide por separado si desea recibir comunicaciones comerciales; no se envían sin su consentimiento y puede retirarlo en cualquier momento.</p>
      </>
    ),
  },
  {
    id: 'consentimiento',
    num: 'SECCIÓN III',
    title: 'Consentimiento',
    content: (
      <p>Antes de recoger sus datos, la Plataforma informa al usuario quién es el responsable, para qué se usarán, a quién se entregarán y qué derechos tiene. El usuario otorga su consentimiento de forma expresa mediante una casilla que aparece desmarcada en el registro y en el pago. Los datos que son necesarios para cumplir la compra (nombre, teléfono y dirección de entrega) son obligatorios para ese fin; los demás son opcionales. El usuario puede retirar su consentimiento en cualquier momento por el canal de contacto, sin efecto sobre los tratamientos ya realizados.</p>
    ),
  },
  {
    id: 'transferencia',
    num: 'SECCIÓN IV',
    title: 'A Quién se Entregan los Datos',
    content: (
      <>
        <ul>
          <li><strong>Compras directas a HotClick:</strong> los datos de contacto y entrega son tratados por HotClick para ejecutar el pedido y no se entregan a vendedores externos.</li>
          <li><strong>Compras a vendedores del marketplace:</strong> HotClick entrega al Vendedor que debe despachar el producto los datos necesarios para la venta y la entrega (nombre, teléfono, dirección y detalle del pedido). El Vendedor solo puede usarlos para cumplir ese pedido, atender su garantía y cumplir sus obligaciones legales, y debe protegerlos conforme a la Ley N.° 8968.</li>
        </ul>
        <p>HotClick utiliza proveedores de servicios tecnológicos que tratan datos por cuenta de HotClick y solo para prestar el servicio contratado:</p>
        <ul>
          <li><strong>ONVO:</strong> datos de pago y del pedido, para el procesamiento de pagos con tarjeta (estándar PCI-DSS).</li>
          <li><strong>SINPE Móvil:</strong> el pago se confirma únicamente mediante el webhook de ONVO; no recopilamos datos adicionales del remitente para verificarlo.</li>
          <li><strong>Resend:</strong> correo electrónico y contenido del aviso, para el envío de correos transaccionales y notificaciones.</li>
          <li><strong>Clerk:</strong> correo, nombre y credenciales de acceso, para la autenticación y el acceso a la cuenta, incluido el inicio de sesión con proveedores sociales.</li>
          <li><strong>Almacenamiento en la nube</strong> (compatible con Amazon S3, en AWS u Oracle Cloud Infrastructure): imágenes y archivos que el usuario sube.</li>
          <li><strong>Correos de Costa Rica:</strong> nombre, dirección y teléfono, para la entrega de envíos postales.</li>
          <li><strong>Cloudflare (Turnstile):</strong> datos técnicos de la visita, para la verificación contra abusos y bots en formularios.</li>
          <li><strong>Sentry:</strong> datos técnicos del error, para detectar y corregir fallas (con ocultamiento de datos personales).</li>
          <li><strong>Anthropic y Voyage AI:</strong> mensajes escritos en el chat de la tienda, para generar las respuestas del asistente de inteligencia artificial.</li>
          <li><strong>Anthropic y Google (Cloud Vision):</strong> revisión de seguridad de las fotos que se publican en la Plataforma (productos, logos, portadas, reseñas). Se envía solo una versión reducida de la foto, sin metadatos (sin ubicación GPS ni datos del dispositivo) y sin datos del vendedor, para detectar contenido prohibido como desnudez, drogas o violencia.</li>
          <li><strong>Anthropic (Completar con IA):</strong> la foto del producto, reducida y sin metadatos, junto con el precio de venta y los nombres de las categorías del negocio, para sugerir nombre y descripción al dar de alta un producto. Solo ocurre cuando el vendedor pulsa «Completar con IA», no se guarda la foto en el proveedor y la persona revisa todo antes de publicar.</li>
          <li><strong>WhatsApp y Telegram:</strong> número de contacto y contenido del mensaje, para avisos y atención, solo si el usuario los usa o los elige.</li>
          <li><strong>Google Analytics 4, PostHog, Microsoft Clarity y Meta:</strong> datos de navegación y uso, para analítica y medición de publicidad, solo con consentimiento.</li>
        </ul>
        <p><strong>HotClick no vende ni cede a título oneroso los datos personales de sus usuarios.</strong></p>
      </>
    ),
  },
  {
    id: 'exterior',
    num: 'SECCIÓN V',
    title: 'Datos Fuera de Costa Rica',
    content: (
      <>
        <p>Algunos de los proveedores mencionados en la sección anterior operan o almacenan datos en servidores ubicados fuera de Costa Rica, en el país o países que cada proveedor utiliza para prestar su servicio. Por eso, al aceptar esta Política mediante la casilla de consentimiento del registro y del pago, el usuario consiente expresamente que sus datos sean transferidos y tratados por esos proveedores fuera de Costa Rica, únicamente para las finalidades descritas. HotClick elige proveedores que ofrecen medidas de seguridad adecuadas y solo les entrega los datos que necesitan para su función.</p>
        <p>El usuario puede negar o retirar este consentimiento escribiendo al canal de contacto. Si lo hace, algunas funciones que dependen de esos proveedores (por ejemplo, el pago con tarjeta, el inicio de sesión o el chat con inteligencia artificial) podrían no estar disponibles para él. Para la analítica y la publicidad, el usuario decide en el aviso de cookies y puede cambiar su elección en cualquier momento.</p>
      </>
    ),
  },
  {
    id: 'derechos',
    num: 'SECCIÓN VI',
    title: 'Derechos del Usuario',
    content: (
      <p>El titular de los datos tiene derecho a <strong>acceder</strong> a sus datos, <strong>rectificarlos</strong> cuando sean inexactos, <strong>solicitar su eliminación</strong>, <strong>oponerse</strong> a ciertos tratamientos y <strong>retirar su consentimiento</strong>. Para ejercerlos debe enviar una solicitud al correo <a href={`mailto:${IDENTIDAD_COMERCIANTE.correo}`} style={{ color: 'var(--hc-link)' }}>{IDENTIDAD_COMERCIANTE.correo}</a>, indicando su nombre y el derecho que desea ejercer. El ejercicio de estos derechos es gratuito. HotClick atenderá y resolverá la solicitud en un plazo máximo de <strong>cinco (5) días hábiles</strong> contados desde que la recibe. Para proteger al titular, HotClick puede pedirle que acredite su identidad. La eliminación procede salvo que exista una obligación legal de conservar el dato, como la tributaria.</p>
    ),
  },
  {
    id: 'cookies',
    num: 'SECCIÓN VII',
    title: 'Cookies y Tecnologías Similares',
    content: (
      <>
        <ul>
          <li><strong>Técnicas:</strong> son necesarias para el funcionamiento de la Plataforma (sesión, carrito, preferencias y seguridad).</li>
          <li><strong>Analítica y publicidad (Google Analytics 4, PostHog, Microsoft Clarity y Meta):</strong> se activan únicamente con el consentimiento expreso del usuario en el aviso de cookies, que puede cambiar en cualquier momento desde el enlace «Configurar cookies» del pie de página.</li>
          <li><strong>Almacenamiento local del navegador:</strong> guarda el carrito y las preferencias de la interfaz en el dispositivo del usuario.</li>
        </ul>
        <p>El detalle está en la <Link to="/cookies" style={{ color: 'var(--hc-accent)', textDecoration: 'none' }}>Política de Cookies</Link>.</p>
      </>
    ),
  },
  {
    id: 'retencion',
    num: 'SECCIÓN VIII',
    title: 'Conservación de los Datos',
    content: (
      <>
        <ul>
          <li><strong>Datos de pedidos y transacciones:</strong> cinco (5) años, por obligación tributaria y contable.</li>
          <li><strong>Registros de actividad técnica:</strong> noventa (90) días, por seguridad y detección de fallas.</li>
          <li><strong>Datos de carrito abandonado:</strong> treinta (30) días, para la atención de la compra pendiente.</li>
          <PlazoSolicitudesFoto />
          <li><strong>Cuenta activa de usuario:</strong> mientras esté activa y hasta su cierre, para la ejecución del contrato.</li>
        </ul>
        <p>Vencidos los períodos, los datos se eliminan o se anonimizan.</p>
      </>
    ),
  },
  {
    id: 'seguridad',
    num: 'SECCIÓN IX',
    title: 'Seguridad',
    content: (
      <p>HotClick aplica medidas técnicas y organizativas para proteger los datos: transmisión cifrada (HTTPS/TLS), almacenamiento de contraseñas mediante hash, sesiones con vigencia limitada, registro de las acciones administrativas y acceso restringido según el principio de mínimo privilegio. Si ocurre un incidente que afecte datos personales, HotClick lo comunicará a los titulares afectados y a las autoridades en los términos que exija la ley.</p>
    ),
  },
  {
    id: 'menores',
    num: 'SECCIÓN X',
    title: 'Personas menores de edad',
    content: (
      <p>La Plataforma está dirigida a personas mayores de dieciocho (18) años. No se permite el registro ni la compra a menores de edad y HotClick no recoge intencionalmente sus datos. Si un padre, madre o tutor advierte una cuenta de un menor, debe escribir a <a href={`mailto:${IDENTIDAD_COMERCIANTE.correo}`} style={{ color: 'var(--hc-accent)' }}>{IDENTIDAD_COMERCIANTE.correo}</a> para que sea cerrada. Cuando excepcionalmente proceda tratar datos de un menor, el consentimiento lo otorga quien ejerza la patria potestad.</p>
    ),
  },
  {
    id: 'ia',
    num: 'SECCIÓN XI',
    title: 'Asistentes de inteligencia artificial',
    content: (
      <p>El chat de la tienda es un asistente de inteligencia artificial y no una persona. Los mensajes que el usuario escribe se envían a los proveedores de inteligencia artificial indicados en la sección «A quién se entregan los datos» para generar la respuesta, y no se venden. Las respuestas son orientativas y no sustituyen la ficha del producto ni las condiciones publicadas. El usuario no debe escribir en el chat datos sensibles ni de menores de edad.</p>
    ),
  },
  {
    id: 'cambios',
    num: 'SECCIÓN XII',
    title: 'Cambios a esta Política',
    content: (
      <p>HotClick puede actualizar esta Política. Los cambios se comunican con aviso visible en la Plataforma o por correo electrónico con antelación razonable, no tienen efecto retroactivo sobre el tratamiento ya realizado, y cuando impliquen una nueva finalidad o una nueva transferencia, se solicitará un nuevo consentimiento.</p>
    ),
  },
  {
    id: 'autoridad',
    num: 'SECCIÓN XIII',
    title: 'Autoridad de Control',
    content: (
      <p>El titular puede presentar una reclamación ante la <strong>Agencia de Protección de Datos de los Habitantes (PRODHAB)</strong>, autoridad de control en materia de protección de datos personales en Costa Rica.</p>
    ),
  },
]

const L = 'comprador.legal.privacidad'

export default function PrivacidadPage() {
  const { t, i18n } = useTranslation()
  // Marco traducido; el cuerpo de cada sección queda en español (versión vinculante).
  const seccionesVista = secciones.map((s) => ({ ...s, title: t(`${L}.secciones.${s.id}`) }))
  const enlaces: EnlaceLegal[] = [
    { to: '/envios', texto: t('comprador.migas.envios') },
    { to: '/devoluciones', texto: t('comprador.migas.devoluciones') },
    { to: '/terminos', texto: t('comprador.migas.terminos') },
    { to: '/cookies', texto: t('comprador.migas.cookies') },
  ]
  return (
    <>
      <Helmet>
        <title>{t(`${L}.seoTitulo`)}</title>
        <meta name="description" content={t(`${L}.seoDesc`)} />
        <link rel="canonical" href={`${SITE_URL}/privacidad`} />
        <link rel="alternate" hrefLang="es-CR" href={`${SITE_URL}/privacidad`} />
        <link rel="alternate" hrefLang="x-default" href={`${SITE_URL}/`} />
        <meta name="robots" content="index, follow" />
        <meta property="og:type" content="website" />
        <meta property="og:title" content={t(`${L}.ogTitulo`)} />
        <meta property="og:url" content={`${SITE_URL}/privacidad`} />
        <meta property="og:locale" content="es_CR" />
        <meta property="og:site_name" content="HotClick" />
        <script type="application/ld+json">{JSON.stringify(privacyJsonLd)}</script>
      </Helmet>
      <PaginaLegal
        titulo={t(`${L}.titulo`)}
        encabezado={t(`${L}.encabezado`)}
        subtitulo={t(`${L}.subtitulo`, { fecha: fechaPoliticas(i18n.language ?? 'es') })}
        intro={<p>Esta Política se emite de conformidad con la <strong>Ley de Protección de la Persona frente al Tratamiento de sus Datos Personales (Ley N.° 8968)</strong> de la República de Costa Rica y su Reglamento (Decreto Ejecutivo N.° 37554-JP).</p>}
        secciones={seccionesVista}
        pregunta={t(`${L}.pregunta`)}
        correo={IDENTIDAD_COMERCIANTE.correo}
        enlaces={enlaces}
      />
    </>
  )
}
