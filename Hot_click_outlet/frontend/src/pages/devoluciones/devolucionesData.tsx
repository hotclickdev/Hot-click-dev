import BloqueIdentidad from '@/legal/BloqueIdentidad'
import { IDENTIDAD_COMERCIANTE, POLITICAS_ACTUALIZADAS } from '@/legal/identidadComerciante'

export const SITE_URL = IDENTIDAD_COMERCIANTE.sitio
export const LAST_UPDATED = POLITICAS_ACTUALIZADAS

export const returnPolicyJsonLd = {
  '@context': 'https://schema.org',
  '@type': 'MerchantReturnPolicy',
  name: 'Política de devoluciones HotClick',
  description: 'Tenés 8 días hábiles desde la entrega para ejercer el retracto en HotClick, y todos los productos tienen garantía de 40 días hábiles.',
  url: `${SITE_URL}/devoluciones`,
  inLanguage: 'es-CR',
  applicableCountry: 'CR',
  returnPolicyCategory: 'https://schema.org/MerchantReturnFiniteReturnWindow',
  merchantReturnDays: 8,
  returnMethod: 'https://schema.org/ReturnByMail',
  returnFees: 'https://schema.org/FreeReturn',
  merchantReturnLink: `${SITE_URL}/devoluciones`,
  refundType: 'https://schema.org/FullRefund',
}

export const resumen = [
  { icono: 'inicioCaja', title: '8 días hábiles', desc: 'Para retractarte, desde la entrega' },
  { icono: 'encargoChat', title: 'Garantía de 40 días hábiles', desc: 'Desde la entrega' },
  { icono: 'inicioEscudo', title: 'Reembolso por el mismo medio', desc: 'Con mediación gratuita de HotClick' },
] as const

export const sections = [
  {
    id: 'resumen',
    title: '1. Resumen de la Política',
    content: (
      <>
        <p>Esta Política forma parte de los Términos y Condiciones de la Plataforma y no limita los derechos irrenunciables del consumidor. Si alguna regla resultara menos favorable que la ley, prevalece la ley; si otra resultara más favorable, prevalece la más favorable al consumidor. En HotClick distinguimos dos protecciones:</p>
        <ul>
          <li><strong>Derecho de retracto:</strong> <strong>8 días hábiles</strong> desde la entrega del producto (Ley N.° 7472). Se ejerce por el mismo medio de la compra o por correo, y el reembolso vuelve por el mismo medio de pago.</li>
          <li><strong>Garantía del producto:</strong> <strong>40 días hábiles</strong> desde la entrega, por defectos, errores o diferencias con lo ofrecido.</li>
        </ul>
        <p>HotClick es un marketplace que conecta compradores con negocios y emprendedores costarricenses: el proceso se coordina con el vendedor y HotClick media sin costo si hace falta.</p>
      </>
    ),
  },
  {
    id: 'definiciones',
    title: '2. Definiciones',
    content: (
      <ul>
        <li><strong>Retracto:</strong> derecho del Comprador de arrepentirse de una compra a distancia sin explicar el motivo, dentro del plazo de esta Política.</li>
        <li><strong>Garantía:</strong> derecho del Comprador a que el producto sea conforme con lo ofrecido y esté libre de defectos, durante el plazo de garantía.</li>
        <li><strong>Reembolso:</strong> devolución total o parcial del importe pagado por el Comprador, efectuada por el mismo medio de pago utilizado en la compra.</li>
        <li><strong>Producto defectuoso:</strong> artículo con fallas de fabricación, daños estructurales, mal funcionamiento o cualquier vicio, incluso oculto, que lo haga impropio para el uso al que ordinariamente se destina.</li>
        <li><strong>Producto incorrecto, incompleto o distinto:</strong> artículo que difiere del ofrecido en modelo, referencia, color, talla, cantidad, partes, accesorios u otras características publicadas en la Plataforma.</li>
        <li><strong>Día hábil:</strong> cualquier día que no sea sábado, domingo ni feriado de ley en Costa Rica.</li>
        <li><strong>Vendedor:</strong> el negocio o emprendedor que vende el producto en la Plataforma, o HotClick cuando el producto se indique como vendido directamente por esta.</li>
      </ul>
    ),
  },
  {
    id: 'retracto',
    title: '3. Derecho de retracto',
    content: (
      <>
        <p>Toda compra realizada en la Plataforma es una compra a distancia. El Comprador puede retractarse sin expresar el motivo y sin penalidad, dentro de los <strong>ocho (8) días hábiles siguientes a la entrega</strong> del producto.</p>
        <p>El Comprador comunica su decisión por el mismo medio por el que compró o por el correo <a href={`mailto:${IDENTIDAD_COMERCIANTE.correo}`} className="font-semibold text-hc-blue-600">{IDENTIDAD_COMERCIANTE.correo}</a>, indicando el número de pedido. El Vendedor o HotClick confirman el recibo de la solicitud e indican cómo y dónde entregar el producto. WhatsApp sirve para consultas.</p>
        <p>Para ejercer el retracto el producto debe devolverse sin uso, completo y con su empaque, accesorios y documentación. No procede el retracto cuando la naturaleza del producto no lo permite:</p>
        <ul>
          <li>productos personalizados o hechos a medida según especificaciones del Comprador;</li>
          <li>artículos de higiene personal o de uso íntimo (por ejemplo ropa interior, trajes de baño, cosméticos) cuyo sello o empaque de higiene haya sido abierto, por razones de salud pública;</li>
          <li>productos digitales, licencias o servicios ya entregados o ejecutados con el consentimiento del Comprador;</li>
          <li>productos perecederos o que por su naturaleza se deterioran con rapidez.</li>
        </ul>
        <p>Estas excepciones no se aplican a la garantía por defecto.</p>
      </>
    ),
  },
  {
    id: 'garantia',
    title: '4. Garantía',
    content: (
      <>
        <p>Todos los productos vendidos en la Plataforma tienen una garantía de <strong>cuarenta (40) días hábiles contados desde la entrega</strong>. Si el defecto estaba oculto, el plazo se cuenta desde que el Comprador lo descubre. Si el fabricante, el Vendedor o la ley establecen un plazo mayor, rige el mayor.</p>
        <p>La garantía cubre, entre otros, estos supuestos:</p>
        <ul>
          <li><strong>Producto defectuoso:</strong> fallas de fabricación, defectos estructurales o mal funcionamiento.</li>
          <li><strong>Producto incorrecto o distinto:</strong> el producto recibido no corresponde al pedido o a lo publicado en la Plataforma.</li>
          <li><strong>Producto incompleto:</strong> faltan partes, accesorios, manuales u otros componentes que se anunciaban como incluidos.</li>
          <li><strong>Diferencia significativa con la descripción:</strong> el producto difiere de manera sustancial de las imágenes, la descripción o las especificaciones publicadas.</li>
        </ul>
        <p>La garantía no cubre los daños causados por uso indebido, golpes, humedad, manipulación por terceros, desgaste normal ni por no seguir las instrucciones del fabricante o del Vendedor.</p>
        <p>Cuando un producto se ofrezca como usado, reacondicionado, de exhibición, de liquidación o con empaque dañado, así consta en la ficha del producto antes de la compra y en el comprobante. La garantía aplica igualmente a estos productos respecto de los defectos que no se hayan informado. Un producto que no esté identificado de ese modo se considera nuevo.</p>
        <p><strong>Cómo reclamar la garantía:</strong></p>
        <ul>
          <li><strong>Paso 1 — Reclamo:</strong> por el correo <a href={`mailto:${IDENTIDAD_COMERCIANTE.correo}`} className="font-semibold text-hc-blue-600">{IDENTIDAD_COMERCIANTE.correo}</a>, dentro del plazo de garantía, indicando el número de pedido, una descripción del problema y fotografías o video que lo muestren. WhatsApp sirve para consultas.</li>
          <li><strong>Paso 2 — Respuesta:</strong> el Vendedor acusa recibo y responde en un máximo de tres (3) días hábiles, indicando las instrucciones para continuar.</li>
          <li><strong>Paso 3 — Diagnóstico:</strong> cuando se requiera revisar el producto, el diagnóstico se completa en un máximo de quince (15) días naturales contados desde que el Vendedor recibe el producto o la evidencia suficiente.</li>
          <li><strong>Paso 4 — Solución:</strong> comprobado el defecto, el Comprador puede elegir entre la reparación del producto, su cambio por otro igual o equivalente, o la devolución del dinero pagado, según lo permita la naturaleza del defecto y la ley.</li>
        </ul>
        <p>Si el Comprador y el Vendedor no llegan a un acuerdo en esos plazos, cualquiera puede pedir la intervención de HotClick por el correo de contacto. HotClick analiza el caso, escucha a ambas partes y emite una recomendación en un máximo de cinco (5) días hábiles. La mediación es gratuita y no impide que el Comprador acuda en cualquier momento al MEIC o a los tribunales.</p>
      </>
    ),
  },
  {
    id: 'cambios',
    title: '5. Otras devoluciones y cambios',
    content: (
      <p>Fuera del retracto y de la garantía, un Vendedor puede aceptar cambios o devoluciones por motivos como talla, color o gusto, según la política que publique en su tienda. Esa política no reduce los derechos del Comprador descritos en las secciones de retracto y garantía.</p>
    ),
  },
  {
    id: 'reembolsos',
    title: '6. Reembolsos',
    content: (
      <>
        <p>Procede el reembolso cuando el Comprador ejerce el retracto de forma válida, cuando se comprueba un defecto, error o incumplimiento cubierto por la garantía y el Comprador elige la devolución del dinero, y cuando la ley lo disponga.</p>
        <p>En el retracto el reembolso es por el total pagado por el producto. Cuando la devolución se deba a un defecto, error o incumplimiento del Vendedor, el reembolso incluye también el costo de envío que el Comprador haya pagado.</p>
        <p>El reembolso se realiza por el mismo medio de pago de la compra y se ordena en un plazo máximo de <strong>ocho (8) días naturales</strong> contados desde que se recibe el producto devuelto o desde que se acepta el reclamo cuando no deba devolverse el producto. El tiempo en que el dinero aparece en la cuenta del Comprador depende de su banco o emisor.</p>
        <ul>
          <li><strong>Tarjeta (pasarela ONVO):</strong> reverso o devolución a la misma tarjeta; el reflejo depende del banco emisor.</li>
          <li><strong>SINPE Móvil:</strong> gestión manual de HotClick con la pasarela, mediante transferencia SINPE a la cuenta de origen; se confirma por correo electrónico cuando se completa.</li>
        </ul>
        <p>HotClick o el Vendedor, según corresponda, envían al Comprador una confirmación por correo electrónico cuando el reembolso se procesa, con el monto y el medio de pago utilizado.</p>
      </>
    ),
  },
  {
    id: 'envio-devolucion',
    title: '7. Costos de Envío en Devoluciones',
    content: (
      <ul>
        <li><strong>Defecto, error o incumplimiento del Vendedor</strong> (producto defectuoso, incorrecto, incompleto o distinto): el envío de devolución y el reenvío del producto de reemplazo corren por cuenta del Vendedor.</li>
        <li><strong>Retracto o cambio por gusto:</strong> el costo de enviar el producto de regreso lo asume el Comprador, salvo que el Vendedor ofrezca asumirlo. En el retracto, el Comprador recupera el precio pagado.</li>
      </ul>
    ),
  },
  {
    id: 'contacto',
    title: '8. Reclamos, autoridades y contacto',
    content: (
      <>
        <p>El Comprador puede reclamar sin costo por el correo de contacto, por el canal de soporte de la Plataforma. HotClick acusa recibo en un máximo de tres (3) días hábiles y responde o da seguimiento en un máximo de diez (10) días hábiles. Lo dispuesto en esta Política no limita los derechos que el consumidor puede ejercer ante el Ministerio de Economía, Industria y Comercio (MEIC) y su Comisión Nacional del Consumidor, o ante los tribunales de justicia. La línea de atención del MEIC es 800-CONSUMO.</p>
        <p>Esta Política se interpreta conforme a la legislación de la República de Costa Rica, en particular la Ley N.° 7472 y su Reglamento. HotClick puede modificarla con aviso previo razonable, conforme a los Términos y Condiciones; los cambios no tienen efecto retroactivo y cada compra se rige por la Política vigente al momento de realizarse.</p>
        <p>Si tenés dudas sobre tu devolución o necesitás que HotClick intervenga como mediador, contactanos:</p>
        <ul>
          <li><strong>Correo:</strong> <a href={`mailto:${IDENTIDAD_COMERCIANTE.correo}`} className="font-semibold text-hc-blue-600">{IDENTIDAD_COMERCIANTE.correo}</a></li>
          {IDENTIDAD_COMERCIANTE.telefonoWa && <li><strong>WhatsApp:</strong> <a href={`https://wa.me/${IDENTIDAD_COMERCIANTE.telefonoWa}`} className="font-semibold text-hc-blue-600" target="_blank" rel="noopener noreferrer">{IDENTIDAD_COMERCIANTE.telefono}</a></li>}
          <li><strong>Horario:</strong> Lun–Sáb 8:00–19:00</li>
        </ul>
        <BloqueIdentidad />
      </>
    ),
  },
]
