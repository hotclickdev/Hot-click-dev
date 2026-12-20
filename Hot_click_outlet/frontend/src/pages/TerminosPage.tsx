import { Link } from 'react-router-dom'
import { Helmet } from 'react-helmet-async'
import { useTranslation } from 'react-i18next'
import PaginaLegal, { type EnlaceLegal } from '@/components/comprador/PaginaLegal'
import BloqueIdentidad from '@/legal/BloqueIdentidad'
import { IDENTIDAD_COMERCIANTE, POLITICAS_ACTUALIZADAS_ISO, fechaPoliticas } from '@/legal/identidadComerciante'

const SITE_URL = IDENTIDAD_COMERCIANTE.sitio

const termsJsonLd = {
  '@context': 'https://schema.org',
  '@type': 'WebPage',
  name: 'Términos y Condiciones — HotClick',
  description: 'Términos y condiciones de uso de HotClick Marketplace Costa Rica. Condiciones para compradores y vendedores emprendedores.',
  url: `${SITE_URL}/terminos`,
  inLanguage: 'es-CR',
  isPartOf: { '@type': 'WebSite', name: 'HotClick', url: SITE_URL },
  about: { '@type': 'Thing', name: 'Términos y condiciones de uso de marketplace' },
  dateModified: POLITICAS_ACTUALIZADAS_ISO,
}

const clausulas = [
  {
    id: 'naturaleza',
    num: 'CLÁUSULA PRIMERA',
    title: 'Naturaleza de la Plataforma',
    content: (
      <>
        <p>HotClick es una plataforma de comercio electrónico que opera en dos modalidades:</p>
        <ul>
          <li><strong>Marketplace de negocios y emprendedores:</strong> HotClick pone a disposición su plataforma tecnológica para que negocios y emprendedores costarricenses publiquen y vendan sus productos con su propia marca. En estas compras el contrato de compraventa se celebra entre el Cliente y el Vendedor, y HotClick actúa como intermediario: publica la oferta, facilita el cobro y la comunicación entre las partes, y ofrece un canal de reclamos y de mediación.</li>
          <li><strong>Venta directa de HotClick:</strong> cuando HotClick venda directamente un producto propio, así se indicará en la ficha del producto y HotClick responderá como vendedor, con las obligaciones que la ley impone a todo comerciante.</li>
        </ul>
        <p>En cada producto se indica quién lo vende, de modo que el Cliente conozca a su contraparte antes de pagar.</p>
      </>
    ),
  },
  {
    id: 'identificacion',
    num: 'CLÁUSULA SEGUNDA',
    title: 'Identificación y Contacto',
    content: (
      <>
        <p>HotClick se identifica por su nombre comercial, su sitio oficial y su canal oficial de contacto. Por esos medios el Cliente y el Vendedor pueden presentar consultas, reclamos, solicitudes sobre sus datos personales y cualquier otra comunicación relacionada con estos Términos y Condiciones. Cada Vendedor se identifica en su tienda dentro de la Plataforma.</p>
        <BloqueIdentidad />
      </>
    ),
  },
  {
    id: 'capacidad',
    num: 'CLÁUSULA TERCERA',
    title: 'Capacidad Legal y Registro',
    content: (
      <>
        <p>El uso de la Plataforma está reservado a personas físicas con capacidad legal plena para contratar (mayores de 18 años) y a personas jurídicas debidamente representadas. Al registrarse, el usuario declara ser mayor de edad y que los datos que suministra son veraces y actuales.</p>
        <p>No se permiten cuentas de personas menores de edad. Si HotClick advierte que una cuenta pertenece a un menor, la cerrará y devolverá, cuando corresponda, las sumas que no se hayan ejecutado. Los padres o tutores pueden escribir a <a href={`mailto:${IDENTIDAD_COMERCIANTE.correo}`} style={{ color: 'var(--hc-accent)' }}>{IDENTIDAD_COMERCIANTE.correo}</a>.</p>
        <p>El usuario es responsable de mantener la confidencialidad de sus credenciales de acceso y de las operaciones realizadas con su cuenta, y debe avisar a HotClick sin demora si sospecha de un uso no autorizado.</p>
      </>
    ),
  },
  {
    id: 'compras',
    num: 'CLÁUSULA CUARTA',
    title: 'Compras, Precios, Entrega y Estado de los Productos',
    content: (
      <ul>
        <li><strong>Precios y resumen de la compra:</strong> los precios se expresan en colones costarricenses (₡) e incluyen los impuestos aplicables. El costo de envío se muestra de forma separada y el total final se presenta en un resumen antes de confirmar el pago. El Cliente puede guardar o imprimir esas condiciones.</li>
        <li><strong>Perfeccionamiento:</strong> la compra se perfecciona cuando se confirma el pago o, en los medios que lo requieran, cuando el Vendedor confirma el pedido. HotClick enviará al Cliente una confirmación por correo electrónico.</li>
        <li><strong>Plazo de entrega:</strong> el plazo estimado de entrega se informa antes de pagar, en la ficha del producto o en el resumen de la compra, y puede variar según el Vendedor y la zona. Si el plazo no se informó o se incumple, el Cliente conserva los derechos que le reconoce la ley, incluida la devolución de lo pagado cuando corresponda.</li>
        <li><strong>Estado del producto:</strong> los productos usados, reacondicionados, de exhibición, de liquidación o con empaque dañado se identifican como tales en la ficha del producto antes de la compra y en el comprobante. Un producto que no esté marcado de ese modo se considera nuevo. La garantía aplica igualmente a estos productos, conforme a la <Link to="/devoluciones" style={{ color: 'var(--hc-accent)', textDecoration: 'none' }}>Política de Devoluciones y Garantía</Link>.</li>
      </ul>
    ),
  },
  {
    id: 'comisiones',
    num: 'CLÁUSULA QUINTA',
    title: 'Condiciones Económicas y Comisiones (Vendedores)',
    content: (
      <>
        <p>El Vendedor acepta que el uso de los servicios de intermediación de la Plataforma está sujeto al pago de una comisión por transacción efectiva según el plan contratado, calculada sobre el total bruto del pedido y sin monto mínimo por venta: plan Emprendedor (sin membresía) <strong>10 %</strong>; plan PyME <strong>7,5 %</strong>; plan Negocio Plus <strong>6 %</strong>, además de la mensualidad publicada para cada plan que la tenga.</p>
        <p>Al Vendedor que no haya acreditado su inscripción tributaria y la verificación de su facturación en la Plataforma se le aplica, además, un recargo de <strong>13 puntos porcentuales</strong> sobre la comisión de su plan (por ejemplo, 23 % en el plan Emprendedor), que deja de aplicarse cuando la verificación queda completa.</p>
        <p>Los porcentajes vigentes se publican en la página de planes. Cualquier cambio se comunica con aviso previo y no se aplica a pedidos ya liquidados. Si un pedido es reembolsado en su totalidad al Cliente, HotClick no cobra comisión por ese pedido y devuelve al Vendedor cualquier monto retenido por ese concepto.</p>
        <p>HotClick gestiona la pasarela de pagos (incluidos los costos de ONVO) y retiene los montos correspondientes a sus honorarios antes de liquidar los saldos netos a favor del Vendedor. Cuando el pedido se entrega con envío propio del Vendedor, los fondos se liberan al Vendedor una vez que el Cliente confirma la recepción del pedido o, si no lo confirma, conforme al procedimiento de verificación que HotClick aplique (contacto con el Cliente por WhatsApp o correo electrónico y consulta al repartidor). Los detalles de la liquidación se regulan en el <Link to="/acuerdo-vendedores" style={{ color: 'var(--hc-accent)', textDecoration: 'none' }}>Acuerdo de Vendedores</Link>.</p>
      </>
    ),
  },
  {
    id: 'responsabilidad',
    num: 'CLÁUSULA SEXTA',
    title: 'Responsabilidad',
    content: (
      <ul>
        <li><strong>Productos vendidos por HotClick:</strong> HotClick responde por la calidad, la idoneidad y la garantía de los productos que vende directamente, conforme a la Ley N.° 7472, Ley de Promoción de la Competencia y Defensa Efectiva del Consumidor.</li>
        <li><strong>Productos de Vendedores del marketplace:</strong> cada Vendedor es responsable de sus productos: de que correspondan con lo ofrecido, de su calidad, su legalidad, su origen, su estado, su garantía y de la facturación de sus ventas. Ante un reclamo por un defecto, una diferencia con lo ofrecido o una garantía, el Vendedor es quien responde en primer lugar. HotClick mantiene un canal de reclamos gratuito, ayuda a que el Cliente y el Vendedor se comuniquen y puede mediar entre ellos.</li>
        <li><strong>Responsabilidad de HotClick:</strong> HotClick responde por el funcionamiento de la Plataforma, por el cobro que procesa, por la información que publica bajo su propia autoría y por las obligaciones que la ley le asigne como intermediario o como parte de la cadena de comercialización. Cuando la ley establezca una responsabilidad solidaria o concurrente frente al consumidor, HotClick la asume y puede reclamar luego al Vendedor lo que a este le corresponda.</li>
        <li><strong>Operadores logísticos:</strong> el transporte lo realizan el Vendedor, su repartidor o un operador logístico independiente. Un retraso o un daño en el transporte se atiende por la vía de reclamos de estos Términos y Condiciones y de la Política de Devoluciones y Garantía.</li>
        <li><strong>Derechos del consumidor:</strong> nada de lo dispuesto en esta cláusula limita ni excluye los derechos irrenunciables del consumidor ni la responsabilidad que la ley no permite excluir.</li>
      </ul>
    ),
  },
  {
    id: 'pagos',
    num: 'CLÁUSULA SÉPTIMA',
    title: 'Procesamiento de Pagos',
    content: (
      <>
        <p>Los pagos con tarjeta se procesan mediante el proveedor de pagos ONVO. HotClick acepta también SINPE Móvil. HotClick no almacena ni tiene acceso al número completo de la tarjeta, a su fecha de vencimiento ni al código de seguridad: esa información la gestiona exclusivamente el procesador de pagos conforme al estándar PCI-DSS.</p>
        <p>Cuando procede un reembolso, este se realiza por el mismo medio de pago utilizado en la compra, en los plazos de la Política de Devoluciones y Garantía.</p>
      </>
    ),
  },
  {
    id: 'retracto',
    num: 'CLÁUSULA OCTAVA',
    title: 'Retracto, devoluciones y garantía',
    content: (
      <>
        <p>Las compras en la Plataforma son compras a distancia. El Cliente puede <strong>retractarse dentro de los ocho (8) días hábiles siguientes a la entrega del producto</strong>, sin tener que explicar el motivo, siempre que la naturaleza del producto lo permita. El retracto se ejerce por el mismo medio por el que se compró y el reembolso vuelve por el mismo medio de pago.</p>
        <p>Además, todos los productos cuentan con una <strong>garantía de cuarenta (40) días hábiles contados desde la entrega</strong> (o desde que el defecto oculto se descubre), sin perjuicio de un plazo mayor que ofrezca el fabricante o el Vendedor, o que la ley establezca.</p>
        <p>Las condiciones, las excepciones y el procedimiento están en la <Link to="/devoluciones" style={{ color: 'var(--hc-accent)', textDecoration: 'none' }}>Política de Devoluciones y Garantía</Link>, que el Cliente puede consultar antes de pagar.</p>
      </>
    ),
  },
  {
    id: 'reclamos',
    num: 'CLÁUSULA NOVENA',
    title: 'Reclamos y Atención al Consumidor',
    content: (
      <>
        <p>El Cliente puede presentar sus reclamos sin costo por el correo de contacto, por el canal de soporte de la Plataforma. HotClick acusa recibo del reclamo en un máximo de tres (3) días hábiles y lo responde, o lo traslada al Vendedor y da seguimiento, en un máximo de diez (10) días hábiles.</p>
        <p>Presentar un reclamo ante HotClick no limita el derecho del Cliente a acudir en cualquier momento al Ministerio de Economía, Industria y Comercio (MEIC) y a su Comisión Nacional del Consumidor, o a los tribunales de justicia. La línea de atención del MEIC es 800-CONSUMO.</p>
      </>
    ),
  },
  {
    id: 'propiedad',
    num: 'CLÁUSULA DÉCIMA',
    title: 'Propiedad Intelectual',
    content: (
      <>
        <p>El nombre comercial, el logotipo, el diseño gráfico, el código fuente, la estructura y los contenidos editoriales de HotClick están protegidos por la Ley de Derechos de Autor y Derechos Conexos (Ley N.° 6683) de Costa Rica y por la legislación de propiedad intelectual aplicable. Queda prohibida su reproducción, distribución o explotación comercial sin autorización escrita previa de HotClick.</p>
        <p>Cada Vendedor declara que tiene derecho a usar las marcas, imágenes y textos que publica y responde por ellos.</p>
      </>
    ),
  },
  {
    id: 'conducta',
    num: 'CLÁUSULA UNDÉCIMA',
    title: 'Contenido y Conducta en la Plataforma',
    content: (
      <p>Está prohibido usar la Plataforma para publicar o vender productos ilícitos, falsificados o peligrosos, para engañar al consumidor, para suplantar identidades o para afectar la seguridad o el funcionamiento del servicio. HotClick puede retirar una publicación o suspender una cuenta que incumpla estos Términos y Condiciones o la ley. Antes de hacerlo informará al titular de la cuenta el motivo y le dará oportunidad de responder, salvo que exista un riesgo para consumidores o para la Plataforma que exija actuar de inmediato; en ese caso se le comunicará la medida y podrá pedir su revisión por el canal de contacto.</p>
    ),
  },
  {
    id: 'ia',
    num: 'CLÁUSULA DUODÉCIMA',
    title: 'Asistentes de inteligencia artificial',
    content: (
      <p>El chat de la tienda es un asistente de inteligencia artificial y no una persona. Sus respuestas son orientativas y no modifican precios, existencias ni las condiciones publicadas en la ficha del producto y en estos documentos. El usuario no debe ingresar en el chat datos de menores de edad ni información sensible (salud, orientación sexual, datos biométricos ni datos de terceros). El tratamiento de los mensajes se explica en la <Link to="/privacidad" style={{ color: 'var(--hc-accent)', textDecoration: 'none' }}>Política de Privacidad</Link>.</p>
    ),
  },
  {
    id: 'modificacion',
    num: 'CLÁUSULA DECIMOTERCERA',
    title: 'Modificación de los Términos',
    content: (
      <p>HotClick puede actualizar estos Términos y Condiciones para reflejar cambios en la ley, en el servicio o en su operación. Los cambios se comunican mediante un aviso visible en la Plataforma o por correo electrónico con una antelación razonable, que no será menor de quince (15) días cuando el cambio sea sustancial. Los cambios no tienen efecto retroactivo: las compras ya realizadas se rigen por los términos vigentes al momento de la compra. Si el usuario no está de acuerdo con una modificación, puede dejar de usar la Plataforma y cerrar su cuenta antes de que entre en vigencia, sin costo.</p>
    ),
  },
  {
    id: 'jurisdiccion',
    num: 'CLÁUSULA DECIMOCUARTA',
    title: 'Ley Aplicable y Controversias',
    content: (
      <>
        <p>Estos Términos y Condiciones se rigen por las leyes de la República de Costa Rica. Los contratos celebrados por medios electrónicos con consumidores se entienden celebrados en el domicilio del consumidor. Las controversias se resuelven ante las autoridades competentes de Costa Rica, y el consumidor conserva su derecho de acudir al MEIC o a los tribunales que correspondan.</p>
        <p>Las partes pueden intentar una solución amistosa escribiendo al canal de contacto de HotClick. Ese intento es voluntario, no es requisito previo para acudir a ninguna autoridad y no suspende ni acorta ningún plazo legal.</p>
        <p>Si alguna disposición de estos Términos y Condiciones resultara nula o inaplicable, las demás conservan su validez. En caso de duda sobre el sentido de una cláusula, se interpreta a favor del consumidor.</p>
      </>
    ),
  },
]

const L = 'comprador.legal.terminos'

export default function TerminosPage() {
  const { t, i18n } = useTranslation()
  // Marco traducido; el cuerpo de cada cláusula queda en español (versión vinculante).
  const secciones = clausulas.map((c) => ({ ...c, title: t(`${L}.secciones.${c.id}`) }))
  const enlaces: EnlaceLegal[] = [
    { to: '/envios', texto: t('comprador.migas.envios') },
    { to: '/devoluciones', texto: t('comprador.migas.devoluciones') },
    { to: '/privacidad', texto: t('comprador.migas.privacidad') },
    { to: '/cookies', texto: t('comprador.migas.cookies') },
  ]
  return (
    <>
      <Helmet>
        <title>{t(`${L}.seoTitulo`)}</title>
        <meta name="description" content={t(`${L}.seoDesc`)} />
        <link rel="canonical" href={`${SITE_URL}/terminos`} />
        <link rel="alternate" hrefLang="es-CR" href={`${SITE_URL}/terminos`} />
        <link rel="alternate" hrefLang="es" href={`${SITE_URL}/terminos`} />
        <link rel="alternate" hrefLang="x-default" href={`${SITE_URL}/`} />
        <meta name="robots" content="index, follow" />
        <meta property="og:type" content="website" />
        <meta property="og:title" content={t(`${L}.ogTitulo`)} />
        <meta property="og:url" content={`${SITE_URL}/terminos`} />
        <meta property="og:locale" content="es_CR" />
        <meta property="og:site_name" content="HotClick" />
        <script type="application/ld+json">{JSON.stringify(termsJsonLd)}</script>
      </Helmet>
      <PaginaLegal
        titulo={t(`${L}.titulo`)}
        encabezado={t(`${L}.encabezado`)}
        subtitulo={t(`${L}.subtitulo`, { fecha: fechaPoliticas(i18n.language ?? 'es') })}
        intro={<p>Las presentes condiciones generales regulan el acceso, el registro y el uso de la plataforma web y de comercio electrónico HotClick, disponible en {IDENTIDAD_COMERCIANTE.dominio}. Se leen junto con la Política de Devoluciones y Garantía, la Política de Privacidad, la Política de Envíos, la Política de Cookies y, para los Vendedores, el Acuerdo de Vendedores. Ninguna de sus cláusulas limita los derechos irrenunciables que la legislación costarricense reconoce al consumidor.</p>}
        secciones={secciones}
        pregunta={t(`${L}.pregunta`)}
        correo={IDENTIDAD_COMERCIANTE.correo}
        enlaces={enlaces}
      />
    </>
  )
}
