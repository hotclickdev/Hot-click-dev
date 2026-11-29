import { fmtFechaSuscripcion } from './suscripcionHelpers'
import type { SuscripcionInfo } from './suscripcionHelpers'

export default function SuscripcionAcciones({
  esTrial,
  planDePago,
  sub,
  estado,
  onVerPlanes,
}: {
  esTrial: boolean
  /** PYME o Negocio Plus ya cobrado: no se cancela solo. */
  planDePago?: boolean
  sub: SuscripcionInfo | null
  estado: string
  onVerPlanes: () => void
}) {
  return (
    <div className="rounded-2xl p-5 space-y-3" style={{ backgroundColor: 'var(--hc-surface)', border: '1px solid var(--hc-border)' }}>
      <p className="text-sm font-semibold" style={{ color: 'var(--hc-text)' }}>Acciones</p>

      {esTrial && (
        <div className="flex items-center justify-between py-3 border-b" style={{ borderColor: 'var(--hc-border)' }}>
          <div>
            <p className="text-sm" style={{ color: 'var(--hc-text)' }}>Activar suscripción</p>
            <p className="text-xs" style={{ color: 'var(--hc-muted)' }}>Elegí un plan y pagá con tarjeta</p>
          </div>
          <button type="button"
            onClick={onVerPlanes}
            className="px-4 py-2 rounded-xl text-sm font-semibold"
            style={{ backgroundColor: 'var(--hc-accent)', color: '#fff' }}
          >
            Elegir plan
          </button>
        </div>
      )}

      {planDePago && (estado === 'ACTIVO' || estado === 'PAST_DUE') && (
        <p className="py-3 text-sm" style={{ color: 'var(--hc-muted)' }}>
          Para bajar o cancelar este plan mandá una solicitud desde Planes. HotClick la revisa; el plan sigue igual.
        </p>
      )}

      {sub?.cancelarAlVencer && (
        <div className="py-2 text-sm" style={{ color: '#fbbf24' }}>
          La suscripción se cancelará al vencer el período ({fmtFechaSuscripcion(sub?.fechaFin)}).
        </div>
      )}
    </div>
  )
}
