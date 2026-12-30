import { useTranslation } from 'react-i18next'
import { PaqueteEntrega } from '@/pages/checkout/PasoEntrega'
import TiendaCheckoutDireccion from '@/pages/tienda/TiendaCheckoutDireccion'
import type { EstadoEntregaEncargo } from './useEntregaEncargo'

/**
 * Entrega del pago de un encargo cotizado (H-80): las mismas opciones y la misma dirección
 * (provincia / cantón / distrito / señas) que el checkout del comprador.
 */
export default function EntregaEncargo({ estado }: { estado: EstadoEntregaEncargo }) {
  const { t } = useTranslation()
  return (
    <div className="flex flex-col gap-3">
      <h2 className="font-display text-[16px] font-bold leading-5 tracking-normal text-hc-n-900">{t('checkout.f.comoLlega', { count: 1 })}</h2>
      <PaqueteEntrega
        paquete={estado.paquete}
        numero={1}
        escritorio={false}
        metodo={estado.metodo}
        varios={false}
        destinoGAM={estado.destinoGAM}
        destinoPendiente={estado.destinoPendiente}
        onElegir={estado.setMetodo}
        encomienda={estado.encomienda}
        onEncomienda={estado.setEncomienda}
      />
      {/* Oculta (no desmontada) con retiro: así lo escrito y lo validado siguen siendo lo mismo al volver a envío. */}
      <section hidden={!estado.necesitaDireccion} className="flex flex-col gap-3 rounded-[16px] border border-hc-n-200 bg-hc-n-0 p-4 [&[hidden]]:hidden" aria-labelledby="encargo-direccion">
        <h2 id="encargo-direccion" className="font-display text-[16px] font-semibold leading-5 tracking-normal text-hc-n-900">{t('checkout.f.direccionTitulo')}</h2>
        <TiendaCheckoutDireccion value={estado.entrega.direccion} onChange={estado.setDireccion} onDestino={estado.setDestino} />
      </section>
    </div>
  )
}
