import { useTranslation } from 'react-i18next'
import StepApertura from './StepApertura'
import StepVenta from './StepVenta'
import StepCobro from './StepCobro'
import StepQR from './StepQR'
import StepRecibo from './StepRecibo'
import { useToast } from '@/components/ui/Toast'
import type { AdminPOSController } from './useAdminPOS'

export default function AdminPOSSteps({ pos }: { pos: AdminPOSController }) {
  const { t } = useTranslation()
  const toast = useToast()
  return (
    <>
      {pos.step === 'apertura' && <StepApertura onAbrir={() => { void pos.handleAbrir() }} loading={pos.saving} />}

      {pos.step === 'venta' && (
        <StepVenta
          cartItems={pos.cartItems}
          onAdd={pos.agregarProducto}
          onSetCantidad={pos.setCantidad}
          onSetPrecio={pos.setPrecio}
          onRemove={pos.quitarItem}
          descuento={pos.descuento}
          onSetDescuento={pos.setDescuento}
          subtotal={pos.subtotal}
          total={pos.total}
          onNueva={pos.nuevaVenta}
          onCobrar={() => {
            if (pos.cartItems.length === 0) {
              toast({ message: t('pos.venta.carritoVacioAviso'), type: 'warning' })
              return
            }
            pos.setStep('cobro')
          }}
          onQrCliente={pos.handleQrCliente}
          loadingQr={pos.loadingVenta}
          cliente={pos.cliente}
          onSetCliente={pos.setCliente}
        />
      )}

      {pos.step === 'cobro' && (
        <StepCobro
          total={pos.total}
          impuesto={pos.impuestoCobro}
          cotizacionPendiente={pos.cotizacionPendiente}
          cartItems={pos.cartItems}
          descuento={pos.descuento}
          comprobante={pos.comprobante}
          onComprobante={pos.setComprobante}
          comprobanteListo={pos.comprobanteListo}
          onBack={() => pos.setStep('venta')}
          onConfirmar={pos.handleConfirmarPago}
          loading={pos.loadingVenta}
        />
      )}

      {pos.step === 'qr' && pos.qrData && (
        <StepQR
          qrData={pos.qrData}
          onConfirmSinpe={pos.handleQrConfirmSinpe}
          onCancelar={pos.handleQrCancelar}
          loadingConfirm={pos.loadingConfirm}
        />
      )}

      {pos.step === 'recibo' && pos.receipt && (
        <StepRecibo venta={pos.receipt} userName={pos.userName} onNueva={pos.nuevaVenta} />
      )}
    </>
  )
}
