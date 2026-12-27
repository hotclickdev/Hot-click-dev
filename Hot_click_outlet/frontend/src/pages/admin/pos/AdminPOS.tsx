import { useState } from 'react'
import POSHeader from './POSHeader'
import POSLoadingScreen from './POSLoadingScreen'
import AdminPOSSteps from './AdminPOSSteps'
import PosReporteModal from './PosReporteModal'
import CierreTurnoModal from './CierreTurnoModal'
import PosReportePendienteBanner from './PosReportePendienteBanner'
import { useAdminPOS } from './useAdminPOS'
import { posUi } from './posApariencia'
import useTenantStore from '@/store/tenantStore'
import AvisoMembresiaVender from '@/features/billing/AvisoMembresiaVender'
import { membresiaSinPagar } from '@/features/billing/membresiaVenta'

export default function AdminPOS() {
  const pos = useAdminPOS()
  const [reporteModalAbierto, setReporteModalAbierto] = useState(false)
  const [cierreAbierto, setCierreAbierto] = useState(false)
  // H-37: aprobado sin pagar la membresía → la caja no abre (el servidor también lo rechaza).
  const sinMembresia = membresiaSinPagar(useTenantStore((s) => s.estadoPlan))

  if (pos.step === 'loading') {
    return <POSLoadingScreen />
  }

  const cerrarReporteModal = () => {
    setReporteModalAbierto(false)
    pos.limpiarReportePendiente()
  }

  return (
    <div className="flex flex-col h-screen overflow-hidden"
      style={{ backgroundColor: posUi.fondo }}>
      <POSHeader userName={pos.userName} turno={pos.turno} step={pos.step}
        mostrarVolverSistema={pos.userRole !== 'CAJERO'}
        onCerrarTurno={() => setCierreAbierto(true)} />

      {pos.reportePendiente ? (
        <PosReportePendienteBanner
          mensaje={pos.reportePendiente.mensaje}
          onReportar={() => setReporteModalAbierto(true)}
        />
      ) : null}

      {sinMembresia && !pos.turno ? (
        <div className="flex flex-1 items-start justify-center p-6">
          <AvisoMembresiaVender className="w-full max-w-md" />
        </div>
      ) : (
        <AdminPOSSteps pos={pos} />
      )}

      <CierreTurnoModal
        open={cierreAbierto}
        onClose={() => setCierreAbierto(false)}
        turno={pos.turno}
        onCerrado={pos.turnoCerrado}
      />

      <PosReporteModal
        open={reporteModalAbierto}
        onClose={cerrarReporteModal}
        pasoActual={String(pos.step)}
      />
    </div>
  )
}
