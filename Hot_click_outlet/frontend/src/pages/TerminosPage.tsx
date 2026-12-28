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
        <p>Estos Términos y Condiciones regulan el acceso, el registro y el uso de la plataforma de comercio electrónico HotClick, disponible en {IDENTIDAD_COMERCIANTE.dominio} (la «Plataforma»). Se leen junto con la Política de Devoluciones y Garantía, la Política de Privacidad, la Política de Envíos, la Política de Cookies y, para los Vendedores, el Acuerdo de Vendedores. Ninguna cláusula limita los derechos irrenunciables que la legislación costarricense reconoce a la persona consumidora.</p>
        <p>HotClick es un marketplace: una plataforma tecnológica donde negocios y emprendedores de Costa Rica (los «Vendedores») publican y venden sus productos con su propia marca a las personas compradoras (el «Cliente»).</p>
        <ul>
          <li><strong>Compras a Vendedores del marketplace:</strong> el contrato de compraventa se celebra entre el Cliente y el Vendedor. HotClick actúa como intermediario. Publica la oferta, procesa el cobro por cuenta del Vendedor, facilita la comunicación entre las partes y ofrece un canal de reclamos y mediación.</li>
          <li><strong>Venta directa de HotClick:</strong> si HotClick vende un producto propio, la ficha del producto lo indica. En ese caso HotClick responde como vendedor.</li>
        </ul>
        <p>Cada producto indica quién lo vende, para que el Cliente conozca a su contraparte antes de pagar.</p>
      </>
    ),
  },
  {
    id: 'identificacion',
    num: 'CLÁUSULA SEGUNDA',
    title: 'Identificación y Contacto',
    content: (
      <BloqueIdentidad pie="Por esos medios se reciben consultas, reclamos, solicitudes sobre datos personales y cualquier comunicación relacionada con estos Términos. Cada Vendedor se identifica en su tienda dentro de la Plataforma." />
    ),
  },
  {
    id: 'capacidad',
    num: 'CLÁUSULA TERCERA',
    title: 'Capacidad Legal y Registro',
    content: (
      <>
        <p>El uso de la Plataforma está reservado a personas físicas mayores de 18 años con capacidad legal para contratar y a personas jurídicas debidamente representadas. Al registrarse, el usuario declara que es mayor de edad y que sus datos son veraces y actuales.</p>
        <p>No se permiten cuentas de personas menores de edad. Si HotClick detecta una, la cierra y, cuando corresponda, devuelve las sumas que no se hayan ejecutado.</p>
        <p>El usuario debe mantener en secreto sus credenciales y responde por las operaciones hechas con su cuenta. Si sospecha que alguien la usa sin permiso, debe avisar a HotClick sin demora.</p>
      </>
    ),
  },
  {
    id: 'compras',
    num: 'CLÁUSULA CUARTA',
    title: 'Compras, Precios, Entrega y Estado de los Productos',
    content: (
      <ul>
        <li><strong>Precios:</strong> se muestran en colones costarricenses (₡) e incluyen el impuesto al valor agregado y los demás impuestos aplicables. El costo de envío se muestra aparte. Antes de confirmar el pago, el Cliente ve un resumen con el total final y puede guardarlo o imprimirlo.</li>
        <li><strong>Perfeccionamiento:</strong> la compra se perfecciona cuando se confirma el pago. HotClick envía al Cliente una confirmación por correo electrónico.</li>
        <li><strong>Medios de pago:</strong> tarjeta y SINPE Móvil, procesados por ONVO (cláusula séptima).</li>
        <li><strong>Plazo de entrega:</strong> se informa antes de pagar, en la ficha del producto o en el resumen de la compra, y puede variar según el Vendedor y la zona. Si el plazo no se informó o no se cumple, el Cliente conserva los derechos que le da la ley, incluida la devolución de lo pagado cuando corresponda.</li>
        <li><strong>Estado del producto:</strong> los productos usados, reacondicionados, de exhibición, de liquidación o con empaque dañado se identifican así en la ficha del producto y en el comprobante. Todo producto que no lo indique se considera nuevo. La garantía se aplica también a esos productos, conforme a la <Link to="/devoluciones" style={{ color: 'var(--hc-accent)', textDecoration: 'none' }}>Política de Devoluciones y Garantía</Link>.</li>
        <li><strong>Cancelación antes del envío:</strong> mientras el pedido no haya salido a entrega, el Cliente puede pedir que se cancele, y se le devuelve el total pagado por el mismo medio de pago. Los productos personalizados o hechos a pedido se rigen por la cláusula octava.</li>
      </ul>
    ),
  },
  {
    id: 'comisiones',
    num: 'CLÁUSULA QUINTA',
    title: 'Condiciones Económicas y Comisiones (Vendedores)',
    content: (
      <>
        <p><strong>1. Comisión.</strong> Por cada venta pagada por medio de la Plataforma, el Vendedor paga a HotClick la comisión de su plan:</p>
        <ul>
          <li>plan Emprendedor (sin mensualidad): <strong>10 %</strong>;</li>
          <li>plan PyME: <strong>7,5 %</strong>;</li>
          <li>plan Negocio Plus: <strong>6 %</strong>.</li>
        </ul>
        <p>Además paga la mensualidad publicada de su plan, cuando la tenga. La comisión ya incluye el costo del procesador de pagos y no tiene monto mínimo por venta.</p>
        <p><strong>2. Sobre qué se calcula.</strong> La comisión se calcula sobre <strong>el valor de los productos vendidos</strong>, con el impuesto incluido y los descuentos ya aplicados. <strong>No se cobra comisión sobre el costo de envío</strong>: el envío se le paga completo al Vendedor. A veces el procesador de pagos retiene la comisión sobre el total cobrado, envío incluido. En ese caso HotClick le acredita al Vendedor, en su saldo, la diferencia que corresponde al envío.</p>
        <p><strong>3. Recargo por facturación.</strong> Si el Vendedor no ha acreditado en la Plataforma su inscripción tributaria y la verificación de su facturación, se le suman <strong>13 puntos porcentuales</strong> a la comisión de su plan (por ejemplo, 23 % en el plan Emprendedor). El recargo deja de aplicarse cuando la verificación queda completa.</p>
        <p><strong>4. Cambios y reembolsos.</strong> Los porcentajes vigentes se publican en la página de planes. Todo cambio se avisa con anticipación y no se aplica a pedidos ya liquidados. Si un pedido se reembolsa completo al Cliente, HotClick no cobra comisión por ese pedido y devuelve al Vendedor lo que hubiera retenido por ese concepto.</p>
        <p><strong>5. Saldo y liquidación.</strong> HotClick cobra por cuenta del Vendedor, descuenta su comisión y registra el monto neto en el saldo del Vendedor («Mi dinero»). El saldo se libera cuando se cumple una de estas condiciones:</p>
        <ul>
          <li>el Cliente confirma que recibió el pedido;</li>
          <li>si el Cliente no lo confirma, HotClick verifica la entrega con su procedimiento (contacto con el Cliente por WhatsApp o correo y consulta al repartidor).</li>
        </ul>
        <p>Una vez liberado, el Vendedor puede pedir que se le transfiera a la cuenta IBAN o al número SINPE que registró. Los detalles de la liquidación se regulan en el <Link to="/acuerdo-vendedores" style={{ color: 'var(--hc-accent)', textDecoration: 'none' }}>Acuerdo de Vendedores</Link>. HotClick puede retener el saldo de un pedido con un reclamo, un reembolso o un contracargo abierto hasta que se resuelva.</p>
      </>
    ),
  },
  {
    id: 'responsabilidad',
    num: 'CLÁUSULA SEXTA',
    title: 'Responsabilidad',
    content: (
      <ul>
        <li><strong>Productos vendidos por HotClick:</strong> HotClick responde por su calidad, su idoneidad y su garantía, conforme a la Ley N.° 7472, Ley de Promoción de la Competencia y Defensa Efectiva del Consumidor.</li>
        <li><strong>Productos de Vendedores del marketplace:</strong> cada Vendedor responde por sus productos: que coincidan con lo ofrecido, su calidad, su legalidad, su origen, su estado, su garantía y la facturación de sus ventas. Ante un reclamo por defecto, por diferencia con lo ofrecido o por garantía, responde en primer lugar el Vendedor. HotClick ofrece un canal de reclamos gratuito, ayuda a que las partes se comuniquen y puede mediar.</li>
        <li><strong>Responsabilidad de HotClick:</strong> HotClick responde por el funcionamiento de la Plataforma, por el cobro que procesa, por la información que publica como autor y por las obligaciones que la ley le asigne como intermediario o como parte de la cadena de comercialización. Cuando la ley establezca una responsabilidad solidaria o concurrente frente al consumidor, HotClick la asume y puede reclamar después al Vendedor lo que a este le corresponda.</li>
        <li><strong>Transporte:</strong> lo hace el Vendedor, su repartidor o un transportista independiente. Un retraso o un daño en el transporte se atiende por la vía de reclamos de estos Términos y de la Política de Devoluciones y Garantía.</li>
        <li><strong>Derechos del consumidor:</strong> nada de esta cláusula limita ni excluye los derechos irrenunciables del consumidor ni la responsabilidad que la ley no permite excluir.</li>
      </ul>
    ),
  },
  {
    id: 'pagos',
    num: 'CLÁUSULA SÉPTIMA',
    title: 'Procesamiento de Pagos',
    content: (
      <ul>
        <li><strong>Tarjeta:</strong> los pagos con tarjeta los procesa ONVO. HotClick no guarda ni ve el número completo de la tarjeta, su fecha de vencimiento ni su código de seguridad: los gestiona ONVO.</li>
        <li><strong>SINPE Móvil:</strong> para cobrar con SINPE Móvil, la Plataforma pide la identificación y el teléfono de quien paga y los envía a ONVO, que confirma el pago.</li>
        <li><strong>Reembolsos:</strong> cuando procede un reembolso, se hace por el mismo medio de pago, en los plazos de la Política de Devoluciones y Garantía.</li>
      </ul>
    ),
  },
  {
    id: 'retracto',
    num: 'CLÁUSULA OCTAVA',
    title: 'Retracto, devoluciones y garantía',
    content: (
      <>
        <p>Las compras en la Plataforma son compras a distancia.</p>
        <ul>
          <li><strong>Retracto:</strong> el Cliente puede <strong>retractarse dentro de los ocho (8) días hábiles siguientes a la entrega del producto</strong>, sin dar razones, siempre que la naturaleza del producto lo permita. El retracto se ejerce por el mismo medio por el que se compró o por los canales de contacto. Se devuelve el total pagado por el mismo medio de pago.</li>
          <li><strong>Productos que no admiten retracto por su naturaleza:</strong> por ejemplo, los personalizados o hechos a pedido según las indicaciones del Cliente, y los perecederos o de higiene personal que se hayan abierto. Esos casos se indican en la ficha del producto antes de comprar.</li>
          <li><strong>Garantía:</strong> todos los productos tienen una <strong>garantía de cuarenta (40) días hábiles desde la entrega</strong> (o desde que se descubre un defecto oculto), sin perjuicio de un plazo mayor que ofrezca el fabricante o el Vendedor o que fije la ley.</li>
        </ul>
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
        <p>El Cliente puede presentar sus reclamos gratis por el correo de contacto o por el canal de soporte de la Plataforma. HotClick acusa recibo en un máximo de tres (3) días hábiles. Dentro de un máximo de diez (10) días hábiles lo responde, o lo traslada al Vendedor y le da seguimiento.</p>
        <p>Reclamar ante HotClick no limita el derecho del Cliente de acudir en cualquier momento al Ministerio de Economía, Industria y Comercio (MEIC) y a su Comisión Nacional del Consumidor, o a los tribunales. La línea de atención del MEIC es 800-CONSUMO.</p>
      </>
    ),
  },
  {
    id: 'propiedad',
    num: 'CLÁUSULA DÉCIMA',
    title: 'Propiedad Intelectual',
    content: (
      <>
        <p>El nombre comercial, el logotipo, el diseño, el código fuente, la estructura y los contenidos editoriales de HotClick están protegidos por la Ley de Derechos de Autor y Derechos Conexos (Ley N.° 6683) y por la demás legislación de propiedad intelectual aplicable. No se pueden reproducir, distribuir ni explotar comercialmente sin autorización escrita previa de HotClick.</p>
        <p>Cada Vendedor declara que tiene derecho a usar las marcas, imágenes y textos que publica, y responde por ellos.</p>
      </>
    ),
  },
  {
    id: 'conducta',
    num: 'CLÁUSULA UNDÉCIMA',
    title: 'Contenido y Conducta en la Plataforma',
    content: (
      <>
        <p>Está prohibido usar la Plataforma para publicar o vender productos ilícitos, falsificados o peligrosos, para engañar al consumidor, para suplantar identidades o para afectar la seguridad o el funcionamiento del servicio.</p>
        <p>Las fotos que se publican pasan por un filtro automático que detecta contenido prohibido.</p>
        <p>HotClick puede retirar una publicación o suspender una cuenta que incumpla estos Términos o la ley. Antes de hacerlo, le explica el motivo al titular de la cuenta y le da oportunidad de responder. Hay una excepción: si existe un riesgo para los consumidores o para la Plataforma que exige actuar de inmediato, HotClick comunica la medida después, y el titular puede pedir que se revise por el canal de contacto.</p>
      </>
    ),
  },
  {
    id: 'ia',
    num: 'CLÁUSULA DUODÉCIMA',
    title: 'Asistentes de inteligencia artificial',
    content: (
      <>
        <p>El chat de la tienda y el copiloto de los Vendedores son asistentes de inteligencia artificial, no personas. Sus respuestas son orientativas y no cambian precios, existencias ni las condiciones publicadas en la ficha del producto y en estos documentos.</p>
        <p>No se deben escribir datos de menores de edad ni información sensible (salud, orientación sexual, datos biométricos ni datos de otras personas). La <Link to="/privacidad" style={{ color: 'var(--hc-accent)', textDecoration: 'none' }}>Política de Privacidad</Link> explica qué datos reciben estos asistentes y a qué proveedores se envían.</p>
      </>
    ),
  },
  {
    id: 'cierre',
    num: 'CLÁUSULA DECIMOTERCERA',
    title: 'Cierre de la cuenta',
    content: (
      <>
        <p>El usuario puede cerrar su cuenta en cualquier momento desde su perfil o escribiendo al canal de contacto. Los datos se tratan como indica la <Link to="/privacidad" style={{ color: 'var(--hc-accent)', textDecoration: 'none' }}>Política de Privacidad</Link>: algunos se conservan por obligación legal.</p>
        <p>Un Vendedor que cierre su cuenta debe terminar los pedidos pendientes y atender las garantías de las ventas ya hechas. Su saldo liberado se le liquida, salvo los montos retenidos por reclamos, reembolsos o contracargos abiertos.</p>
      </>
    ),
  },
  {
    id: 'modificacion',
    num: 'CLÁUSULA DECIMOCUARTA',
    title: 'Modificación de los Términos',
    content: (
      <>
        <p>HotClick puede actualizar estos Términos por cambios en la ley, en el servicio o en su operación. Avisa en la Plataforma o por correo electrónico con anticipación razonable, que no será menor de quince (15) días cuando el cambio sea sustancial.</p>
        <p>Los cambios no se aplican hacia atrás: cada compra se rige por los términos vigentes cuando se hizo. Si el usuario no está de acuerdo con un cambio, puede dejar de usar la Plataforma y cerrar su cuenta sin costo antes de que rija.</p>
      </>
    ),
  },
  {
    id: 'jurisdiccion',
    num: 'CLÁUSULA DECIMOQUINTA',
    title: 'Ley Aplicable y Controversias',
    content: (
      <>
        <p>Estos Términos se rigen por las leyes de la República de Costa Rica. Los contratos electrónicos con consumidores se entienden celebrados en el domicilio del consumidor. Las controversias se resuelven ante las autoridades competentes de Costa Rica, y el consumidor conserva su derecho de acudir al MEIC o a los tribunales que correspondan.</p>
        <p>Las partes pueden intentar primero una solución amistosa por el canal de contacto. Ese intento es voluntario: no es requisito para acudir a ninguna autoridad y no suspende ni acorta ningún plazo legal.</p>
        <p>Si una disposición resulta nula o inaplicable, las demás siguen vigentes. Si una cláusula admite dudas, se interpreta a favor del consumidor.</p>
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
        secciones={secciones}
        pregunta={t(`${L}.pregunta`)}
        correo={IDENTIDAD_COMERCIANTE.correo}
        enlaces={enlaces}
      />
    </>
  )
}
