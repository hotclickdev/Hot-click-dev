import { Link } from 'react-router-dom'
import { Helmet } from 'react-helmet-async'
import { useTranslation } from 'react-i18next'
import PaginaLegal, { type EnlaceLegal } from '@/components/comprador/PaginaLegal'
import BloqueIdentidad from '@/legal/BloqueIdentidad'
import TablaLegal from '@/legal/TablaLegal'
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

const CLASE_SUBTITULO = 'mb-2 mt-4 text-[15px] font-semibold text-hc-n-900 first:mt-0'

const correo = (
  <a href={`mailto:${IDENTIDAD_COMERCIANTE.correo}`} style={{ color: 'var(--hc-accent)' }}>{IDENTIDAD_COMERCIANTE.correo}</a>
)

/** Derechos ARCO, proveedores y plazos: lo que dice aquí tiene que coincidir con lo que la app hace hoy. */
const secciones = [
  {
    id: 'responsable',
    num: 'SECCIÓN I',
    title: 'Responsable',
    content: (
      <>
        <p>Esta Política se emite conforme a la <strong>Ley de Protección de la Persona frente al Tratamiento de sus Datos Personales (Ley N.° 8968)</strong> de la República de Costa Rica y su Reglamento (Decreto Ejecutivo N.° 37554-JP). Explica qué datos personales trata HotClick, para qué los usa, a quién se los entrega, cuánto tiempo los guarda y cómo puede ejercer sus derechos.</p>
        <BloqueIdentidad
          sujeto="El responsable de la base de datos y del tratamiento"
          pie="Esos son los canales oficiales de contacto, también para ejercer los derechos de la sección VIII."
        />
      </>
    ),
  },
  {
    id: 'aplica',
    num: 'SECCIÓN II',
    title: 'A quién se aplica',
    content: (
      <>
        <p>Esta Política se aplica a las personas que:</p>
        <ul>
          <li>visitan la Plataforma;</li>
          <li>compran en ella, con cuenta o sin ella;</li>
          <li>venden en ella o trabajan para un negocio que vende (en adelante, «Vendedores»);</li>
          <li>reciben una entrega o un aviso relacionado con un pedido.</li>
        </ul>
        <p>HotClick es un marketplace: cada producto lo vende un negocio independiente, salvo los que HotClick venda directamente (la ficha del producto lo indica). El Vendedor recibe los datos que necesita para cumplir el pedido (sección V) y debe usarlos solo con ese fin, según el Acuerdo de Vendedores.</p>
      </>
    ),
  },
  {
    id: 'datos',
    num: 'SECCIÓN III',
    title: 'Datos que se recogen',
    content: (
      <>
        <h3 className={CLASE_SUBTITULO}>1. Datos que la persona entrega</h3>
        <ul>
          <li><strong>Cuenta:</strong> nombre y apellidos, número de identificación (cédula física, DIMEX o cédula jurídica), correo electrónico, teléfono y, si la sube, foto de perfil. Hoy la identificación se pide al registrarse con correo.</li>
          <li><strong>Compra y entrega:</strong> dirección de entrega (señas), provincia y cantón, notas para la entrega, nombre y teléfono de quien recibe y, si la persona lo marca en el mapa o pulsa «Usar mi ubicación», el punto exacto de entrega.</li>
          <li><strong>Pago con SINPE Móvil:</strong> número de identificación, tipo de identificación y número de teléfono de quien paga. HotClick los envía a ONVO para crear y confirmar el cobro. <strong>HotClick no recibe ni guarda los datos completos de las tarjetas:</strong> se escriben directamente en el formulario de ONVO.</li>
          <li><strong>Factura electrónica:</strong> si la persona pide factura a su nombre, el nombre, la identificación y el correo de quien recibe la factura.</li>
          <li><strong>Mensajes:</strong> lo que se escribe en el chat de la tienda, en los bots de Telegram o WhatsApp de HotClick, en los tickets de soporte, en las solicitudes de garantía, en los pedidos personalizados (encargos) y en las reseñas, junto con las fotos que se adjunten.</li>
        </ul>
        <h3 className={CLASE_SUBTITULO}>2. Datos de los Vendedores y de su personal</h3>
        <ul>
          <li>Identificación del negocio y de su titular (nombre, cédula física o jurídica), datos de contacto, redes sociales y ubicación de retiro o de bodega.</li>
          <li>Datos para recibir pagos: cuenta IBAN o número SINPE, nombre del titular y banco.</li>
          <li>Datos para facturar ante el Ministerio de Hacienda: usuario y credenciales de facturación y certificado. HotClick guarda la clave y el PIN del certificado cifrados.</li>
          <li>Datos de las personas del equipo que el negocio invita: nombre, correo y teléfono.</li>
          <li>Datos de los repartidores que el negocio asigna a una ruta: nombre y número de WhatsApp.</li>
        </ul>
        <h3 className={CLASE_SUBTITULO}>3. Datos que se generan al usar la Plataforma</h3>
        <ul>
          <li>Historial de pedidos, pagos, reembolsos, garantías y reclamos.</li>
          <li>Datos técnicos y de seguridad: dirección IP, tipo de dispositivo y navegador, fechas de acceso, intentos de inicio de sesión fallidos y registros de acciones administrativas.</li>
          <li>Prueba del consentimiento: fecha, versión del documento aceptado, dirección IP y navegador.</li>
          <li>Seguridad de la cuenta: si la persona activa la verificación en dos pasos o una llave de acceso (passkey), HotClick guarda un secreto cifrado o una llave pública. <strong>HotClick no guarda huellas digitales ni datos del rostro:</strong> esos datos se quedan en el dispositivo de la persona.</li>
          <li>Origen de la visita (por ejemplo, el anuncio o el enlace por el que llegó), solo con consentimiento de cookies de análisis.</li>
        </ul>
        <h3 className={CLASE_SUBTITULO}>4. Datos que no se piden</h3>
        <p>HotClick no pide datos sensibles: origen racial o étnico, salud, religión, vida u orientación sexual, opiniones políticas ni datos biométricos. Le pedimos no escribirlos en el chat ni en los mensajes. Si una foto que se publica muestra a otra persona, quien la publica debe contar con su permiso.</p>
      </>
    ),
  },
  {
    id: 'finalidades',
    num: 'SECCIÓN IV',
    title: 'Para qué se usan los datos',
    content: (
      <>
        <TablaLegal
          columnas={['Finalidad', 'Datos principales', 'Por qué se tratan']}
          filas={[
            ['Crear y administrar la cuenta', 'Cuenta, seguridad', 'Consentimiento y ejecución del contrato'],
            ['Procesar, cobrar, entregar y facturar las compras', 'Compra, entrega, pago, factura', 'Ejecución del contrato y obligaciones tributarias'],
            ['Liquidar a los Vendedores lo que les corresponde', 'Datos de pago del Vendedor', 'Ejecución del contrato con el Vendedor'],
            ['Avisar el estado de los pedidos', 'Correo, teléfono, Telegram o WhatsApp', 'Ejecución del contrato'],
            ['Atender consultas, reclamos, devoluciones y garantías', 'Mensajes, pedidos', 'Ejecución del contrato y Ley N.° 7472'],
            ['Prevenir fraudes y proteger la Plataforma', 'Datos técnicos y de seguridad', 'Seguridad del servicio'],
            ['Responder con asistentes de inteligencia artificial (sección VII)', 'Mensajes y datos del negocio', 'Consentimiento y ejecución del contrato'],
            ['Recordar una compra que quedó sin terminar', 'Correo, productos del carrito', 'Consentimiento'],
            ['Medir el uso y la publicidad', 'Navegación y avisos de compra', 'La navegación, solo con consentimiento de cookies (ver sección X)'],
            ['Cumplir obligaciones legales', 'Facturas, pagos', 'Obligación legal'],
          ]}
        />
        <p>Los datos no se usan para finalidades incompatibles con estas. HotClick no envía comunicaciones comerciales sin consentimiento, y la persona puede retirarlo en cualquier momento.</p>
      </>
    ),
  },
  {
    id: 'transferencia',
    num: 'SECCIÓN V',
    title: 'A quién se entregan los datos',
    content: (
      <>
        <p><strong>1. Al Vendedor del pedido.</strong> En una compra en el marketplace, HotClick le entrega al Vendedor que despacha el producto el nombre, el teléfono, el correo electrónico, la dirección de entrega (con el punto del mapa, si se marcó) y el detalle del pedido. Si la persona pide factura, el Vendedor recibe también los datos de facturación. El Vendedor solo puede usarlos para cumplir ese pedido, atender la garantía y cumplir sus obligaciones legales. No puede usarlos para publicidad sin un consentimiento aparte de la persona.</p>
        <p><strong>2. Al repartidor.</strong> Si el Vendedor organiza una ruta de entregas, el repartidor recibe un enlace con el nombre, el teléfono y la dirección de cada parada. El enlace vence al final del día siguiente.</p>
        <p><strong>3. A los proveedores que trabajan para HotClick.</strong> Tratan los datos por cuenta de HotClick y solo para prestar su servicio:</p>
        <TablaLegal
          columnas={['Proveedor', 'Qué recibe', 'Para qué', 'Dónde trata los datos']}
          filas={[
            ['ONVO', 'Datos del pago y del pedido; en SINPE Móvil, identificación, tipo de identificación y teléfono de quien paga; datos de cobro de los Vendedores', 'Cobros con tarjeta y SINPE Móvil, reembolsos y mensualidades', 'Según las condiciones de ONVO'],
            ['SendGrid (Twilio) u otro servidor de correo', 'Correo, nombre y contenido del aviso (productos, montos, número de guía, códigos de verificación)', 'Correos del servicio', 'Estados Unidos u otros países'],
            ['Clerk', 'Correo, nombre y datos de acceso', 'Inicio de sesión con Google, Microsoft o Apple', 'Estados Unidos'],
            ['Oracle Cloud Infrastructure o Amazon Web Services', 'Todos los datos de la Plataforma (base de datos, archivos y registros)', 'Alojamiento del servidor y de los archivos', 'Fuera de Costa Rica'],
            ['Google (Drive)', 'Copias de seguridad cifradas (Google no puede leer su contenido)', 'Copias de seguridad', 'Estados Unidos u otros países'],
            ['Anthropic', 'Mensajes de los asistentes de IA, datos del negocio y fotos reducidas (sección VII)', 'Asistentes de IA y revisión de fotos', 'Estados Unidos'],
            ['Voyage AI', 'Textos de productos y de las búsquedas', 'Buscar productos por significado', 'Estados Unidos'],
            ['Google (Cloud Vision), si está activado', 'Fotos reducidas y sin metadatos', 'Revisión de fotos y búsqueda por foto', 'Estados Unidos'],
            ['Meta Platforms (WhatsApp Business)', 'Número de teléfono y texto del aviso', 'Avisos por WhatsApp', 'Estados Unidos y otros países'],
            ['Telegram', 'Usuario e identificador de Telegram, mensajes y, en compras por el bot, los datos de la compra y de entrega', 'Bots de Telegram de compradores y Vendedores, solo si la persona los usa', 'Fuera de Costa Rica'],
            ['OpenStreetMap (y su buscador Nominatim)', 'Dirección IP y zona que se mira en el mapa; la dirección que se escribe para buscar una bodega', 'Mostrar mapas y ubicar direcciones', 'Varios países'],
            ['Cloudflare (Turnstile)', 'Datos técnicos de la visita', 'Verificar que quien llena un formulario no es un robot', 'Varios países'],
            ['AbuseIPDB y, si está activado, un servicio de ubicación por IP', 'Dirección IP de quien inicia sesión', 'Detectar accesos sospechosos', 'Fuera de Costa Rica'],
            ['Sentry', 'Datos técnicos del error y un identificador interno del usuario. Antes del envío se tapan correo, identificación, teléfono, IBAN e IP', 'Detectar y corregir fallas', 'Estados Unidos'],
            ['Google Analytics 4, PostHog y Microsoft Clarity', 'Navegación y uso; Clarity graba la visita con los campos de los formularios ocultos', 'Analítica, con consentimiento de cookies', 'Estados Unidos y otros países'],
          ]}
        />
        <p>Además, cuando se paga un pedido, el servidor de HotClick puede enviar a Google Analytics 4 y a PostHog un aviso de la compra (monto, número de pedido, negocio e identificador interno de la cuenta), sin nombre, correo ni teléfono, aunque la persona no haya aceptado las cookies de análisis. Hoy HotClick no usa el píxel de Meta ni cookies de publicidad.</p>
        <p><strong>4. A autoridades.</strong> El Ministerio de Hacienda recibe los datos de las facturas electrónicas. HotClick también entrega datos cuando una autoridad competente lo ordena conforme a la ley.</p>
        <p><strong>5. Correos de Costa Rica u otro transportista.</strong> Si el Vendedor envía por un transportista, este recibe el nombre, la dirección y el teléfono que aparecen en la guía.</p>
        <p><strong>HotClick no vende ni alquila datos personales.</strong></p>
      </>
    ),
  },
  {
    id: 'exterior',
    num: 'SECCIÓN VI',
    title: 'Datos fuera de Costa Rica',
    content: (
      <>
        <p>Varios de los proveedores de la sección V tratan o guardan los datos fuera de Costa Rica, principalmente en Estados Unidos. Al aceptar esta Política, la persona autoriza expresamente esa transferencia, solo para las finalidades descritas. HotClick elige proveedores con medidas de seguridad adecuadas y les entrega solo los datos que necesitan.</p>
        <p>La persona puede negar o retirar esta autorización por los canales de la sección I. En ese caso podrían no estar disponibles las funciones que dependen de esos proveedores, por ejemplo el pago con tarjeta, el inicio de sesión con Google, Microsoft o Apple, o el chat con IA. La analítica y la publicidad se deciden por separado en el aviso de cookies.</p>
      </>
    ),
  },
  {
    id: 'ia',
    num: 'SECCIÓN VII',
    title: 'Asistentes de inteligencia artificial',
    content: (
      <>
        <p>HotClick usa inteligencia artificial en estas funciones. Ninguna es una persona y ninguna toma por sí sola decisiones que afecten a una persona: lo que la IA propone lo confirma una persona, salvo el filtro automático de fotos, cuyo rechazo se puede pedir que revise una persona por los canales de la sección I.</p>
        <ol className="mb-3 list-decimal pl-5">
          <li><strong>Chat de la tienda (compradores):</strong> lo que se escribe se envía a Anthropic para generar la respuesta, y el texto de búsqueda a Voyage AI para encontrar productos. La conversación se borra después de treinta (30) días sin actividad.</li>
          <li><strong>Memoria de preferencias:</strong> solo si la persona acepta las cookies de analítica, HotClick guarda un resumen de sus intereses (por ejemplo, categorías, marcas o rango de precio) unido a un identificador del navegador, para recomendarle productos. Si rechaza ese consentimiento, no se crea. Si lo retira, se borra el identificador del navegador y el resumen deja de usarse; el que quedó en el servidor todavía no se elimina de forma automática.</li>
          <li><strong>Copiloto del negocio (Vendedores):</strong> responde preguntas sobre ventas, inventario y clientes del propio negocio. Para hacerlo, envía a Anthropic las cifras del negocio, los productos y lo que se compró, sin nombres, correos ni teléfonos de los clientes: cada cliente aparece como «Cliente 1», «Cliente 2», etc. Lo que la persona escribe en el copiloto sí se envía tal cual, así que no debe escribir datos de sus clientes. Los mensajes del copiloto se borran a los treinta (30) días.</li>
          <li><strong>Herramientas internas de administración</strong> (por ejemplo, el asistente contable de HotClick): pueden procesar datos de los negocios. Las consultas se guardan doce (12) meses.</li>
          <li><strong>Revisión de fotos:</strong> las fotos que se publican (producto, logo, portada, reseña o encargo) se revisan para detectar contenido prohibido. Se envía a Anthropic (y a Google Cloud Vision, si está activado) una versión reducida de la foto, sin metadatos (sin ubicación GPS ni datos del dispositivo) y sin datos del Vendedor.</li>
        </ol>
        <p>Las respuestas de la IA son orientativas: no cambian precios, existencias ni las condiciones publicadas. No escriba en el chat datos sensibles, de menores de edad ni de otras personas.</p>
      </>
    ),
  },
  {
    id: 'derechos',
    num: 'SECCIÓN VIII',
    title: 'Derechos de la persona',
    content: (
      <>
        <p>La persona titular de los datos puede:</p>
        <ul>
          <li><strong>acceder</strong> a sus datos;</li>
          <li><strong>rectificarlos</strong> si son inexactos o están incompletos;</li>
          <li><strong>pedir su eliminación</strong>;</li>
          <li><strong>oponerse</strong> a un tratamiento y <strong>retirar su consentimiento</strong>, sin efecto sobre lo ya realizado.</li>
        </ul>
        <h3 className={CLASE_SUBTITULO}>Cómo ejercerlos</h3>
        <ul>
          <li>Desde la cuenta: puede descargar una copia de sus datos principales (identificación, contacto y un resumen de sus pedidos) y cerrar la cuenta.</li>
          <li>Para todo lo demás (por ejemplo, corregir el nombre, los apellidos, el teléfono, el correo o la identificación, obtener una copia completa, oponerse a un tratamiento o borrar mensajes o fotos), puede escribir a {correo} indicando su nombre, el derecho que ejerce y los datos de los que se trata.</li>
        </ul>
        <p>El trámite es gratuito. HotClick resuelve la solicitud en un plazo máximo de <strong>cinco (5) días hábiles</strong> desde que la recibe. Para proteger a la persona, HotClick puede pedirle que acredite su identidad.</p>
        <h3 className={CLASE_SUBTITULO}>Qué pasa al cerrar la cuenta</h3>
        <p>Al confirmar el cierre, HotClick corta todas las sesiones y reemplaza de inmediato el nombre, los apellidos, el correo, los teléfonos y la foto de la cuenta, y la desvincula del inicio de sesión social. No se borran en ese momento:</p>
        <ul>
          <li><strong>por obligación legal</strong>, los datos de pedidos y facturas, durante el plazo de la sección IX;</li>
          <li>la identificación, las direcciones de pedidos anteriores y los demás datos asociados (por ejemplo, mensajes de soporte, encargos o la vinculación con Telegram): los que tienen borrado automático se eliminan al vencer su plazo de la sección IX y los demás, cuando la persona lo pide.</li>
        </ul>
        <p>Si la persona pide expresamente que esos datos se borren, puede hacerlo por correo, y HotClick los elimina o anonimiza, salvo los que deba conservar por ley.</p>
        <p>Si la persona considera que no se respetaron sus derechos, puede presentar una denuncia ante la <strong>Agencia de Protección de Datos de los Habitantes (PRODHAB)</strong>.</p>
      </>
    ),
  },
  {
    id: 'retencion',
    num: 'SECCIÓN IX',
    title: 'Cuánto tiempo se guardan los datos',
    content: (
      <>
        <p>Los datos se conservan solo mientras sirven para su finalidad. Hoy algunos plazos se cumplen de forma automática y otros todavía no: cuando la tabla dice «sin borrado automático», HotClick elimina o anonimiza esos datos cuando la persona lo pide por los canales de la sección I, salvo los que deba conservar por ley.</p>
        <TablaLegal
          columnas={['Datos', 'Plazo']}
          filas={[
            ['Cuenta', 'Mientras la cuenta esté activa. Al cierre, ver sección VIII'],
            ['Pedidos, pagos, reembolsos y facturas (montos, fechas y datos del comprobante)', 'Cinco (5) años, por obligación tributaria y contable. Sin borrado automático'],
            ['Dirección de entrega, punto del mapa, nombre y teléfono de quien recibe', 'Plazo previsto: seis (6) meses después de la entrega. Sin borrado automático'],
            ['Identificación y teléfono que se dieron para pagar con SINPE Móvil', 'Los guarda ONVO según sus condiciones. HotClick no guarda la identificación; el teléfono puede quedar como contacto del pedido. Los comprobantes subidos con el método SINPE anterior se conservan y se pueden pedir que se eliminen'],
            ['Rutas de reparto', 'El enlace del repartidor vence al final del día siguiente. Datos de la ruta: plazo previsto de noventa (90) días, sin borrado automático'],
            ['Chat de la tienda', 'Treinta (30) días sin actividad (automático)'],
            ['Mensajes del copiloto del negocio', 'Treinta (30) días (automático)'],
            ['Memoria de preferencias', 'Plazo previsto: doce (12) meses desde la última visita. Sin borrado automático'],
            ['Registro de búsquedas del chat', 'Plazo previsto: doce (12) meses. Sin borrado automático'],
            ['Consultas de las herramientas internas de IA', 'Doce (12) meses (automático)'],
            ['Avisos enviados por WhatsApp', 'Treinta (30) días (automático)'],
            ['Conversación con los bots de Telegram (carrito y datos de entrega en curso)', 'Plazo previsto: treinta (30) días sin actividad. Sin borrado automático'],
            ['Carritos sin terminar', 'Treinta (30) días los vencidos o con aviso enviado (automático). Los que terminaron en compra, sin borrado automático'],
            ['Solicitudes desde la búsqueda por foto', 'Hoy no se eliminan de forma automática; la persona puede pedir su eliminación en cualquier momento por los canales de la sección I. Cuando la eliminación automática esté activa, se borrarán noventa (90) días después de resolverse, o ciento ochenta (180) días después de recibirse si nadie las atendió; las que estén en gestión se conservan hasta resolverse. La foto se elimina junto con la solicitud, salvo las rechazadas por el filtro de imágenes, que se guardan en privado como respaldo de moderación'],
            ['Encargos rechazados o vencidos', 'La solicitud se borra noventa (90) días después de creada (automático); sus fotos no siempre se borran con ella'],
            ['Tickets de soporte y solicitudes de garantía', 'Plazo previsto: un (1) año después de cerrados. Sin borrado automático'],
            ['Registros de seguridad (inicios de sesión, alertas, IP)', 'Plazo previsto: doce (12) meses. Sin borrado automático'],
            ['Registro de acciones administrativas', 'Noventa (90) días (automático)'],
            ['Prueba del consentimiento', 'Mientras la cuenta exista y cinco (5) años más, para poder demostrarlo. Sin borrado automático'],
            ['Origen de la visita', 'En el navegador, noventa (90) días. El que queda en el pedido: plazo previsto de doce (12) meses, sin borrado automático'],
            ['Registros técnicos del servidor', 'Siete (7) días en los archivos de registro; la consola del servidor se rota por tamaño'],
            ['Copias de seguridad cifradas', 'Se conservan en rotación hasta unos tres (3) meses. Las que se hacen antes de actualizar el servidor no tienen borrado automático'],
          ]}
        />
      </>
    ),
  },
  {
    id: 'cookies',
    num: 'SECCIÓN X',
    title: 'Cookies y tecnologías similares',
    content: (
      <>
        <ul>
          <li><strong>Técnicas:</strong> son necesarias para que la Plataforma funcione (sesión, carrito, preferencias y seguridad). No requieren consentimiento.</li>
          <li><strong>Analítica</strong> (Google Analytics 4, PostHog y Microsoft Clarity): solo se activan si la persona lo acepta en el aviso de cookies. Puede cambiar su decisión en cualquier momento desde «Configurar cookies», al pie de la página. Hoy HotClick no usa cookies de publicidad.</li>
          <li><strong>Almacenamiento local del navegador:</strong> guarda el carrito y las preferencias en el dispositivo.</li>
        </ul>
        <p>El detalle está en la <Link to="/cookies" style={{ color: 'var(--hc-accent)', textDecoration: 'none' }}>Política de Cookies</Link>.</p>
      </>
    ),
  },
  {
    id: 'seguridad',
    num: 'SECCIÓN XI',
    title: 'Seguridad',
    content: (
      <>
        <p>HotClick protege los datos con medidas técnicas y organizativas:</p>
        <ul>
          <li>conexión cifrada (HTTPS);</li>
          <li>contraseñas guardadas con un algoritmo de hash, nunca en texto legible;</li>
          <li>secretos de la verificación en dos pasos y credenciales de facturación cifrados;</li>
          <li>sesiones con vigencia limitada;</li>
          <li>registro de las acciones administrativas;</li>
          <li>acceso solo para quien lo necesita;</li>
          <li>copias de seguridad cifradas.</li>
        </ul>
        <p>Ningún sistema es infalible. Si ocurre un incidente que afecte datos personales, HotClick lo comunicará a las personas afectadas y a la PRODHAB en los términos y plazos que exija la normativa.</p>
      </>
    ),
  },
  {
    id: 'menores',
    num: 'SECCIÓN XII',
    title: 'Personas menores de edad',
    content: (
      <p>La Plataforma es para personas mayores de dieciocho (18) años. No se permite que menores de edad se registren ni compren, y HotClick no recoge sus datos intencionalmente. Si una madre, un padre o un tutor sabe de la cuenta de un menor, puede escribir a {correo} para cerrarla y borrar los datos, salvo los que deban conservarse por ley.</p>
    ),
  },
  {
    id: 'cambios',
    num: 'SECCIÓN XIII',
    title: 'Cambios a esta Política',
    content: (
      <p>HotClick puede actualizar esta Política. Avisará de los cambios en la Plataforma o por correo electrónico antes de que rijan. Los cambios no se aplican hacia atrás. Si un cambio agrega una finalidad nueva o una transferencia nueva, HotClick pedirá un nuevo consentimiento.</p>
    ),
  },
  {
    id: 'autoridad',
    num: 'SECCIÓN XIV',
    title: 'Autoridad de control',
    content: (
      <p>La autoridad de control en Costa Rica es la <strong>Agencia de Protección de Datos de los Habitantes (PRODHAB)</strong>.</p>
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
        secciones={seccionesVista}
        pregunta={t(`${L}.pregunta`)}
        correo={IDENTIDAD_COMERCIANTE.correo}
        enlaces={enlaces}
      />
    </>
  )
}
