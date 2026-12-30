import { useTranslation } from 'react-i18next'
import { useDivisionTerritorial } from '@/utils/useDivisionTerritorial'
import { Campo } from './ui'
import CampoSelectAnimado from './motion/CampoSelectAnimado'
import { conCanton, conProvincia, type ErroresUbicacion, type UbicacionDespacho } from './ubicacionDespachoHelpers'

type Props = Readonly<{
  ubicacion: UbicacionDespacho
  onChange: (ubicacion: UbicacionDespacho) => void
  /** Errores por campo; se pasan solo después de un intento de avanzar. */
  errores?: ErroresUbicacion
  /** `false` cuando la pantalla ofrece el retiro en otra sección. */
  conRetiro?: boolean
}>

/**
 * Ubicación de despacho de una bodega: provincia, cantón y distrito del IGN, dirección exacta y retiro en sitio.
 */
export default function CamposUbicacion({ ubicacion, onChange, errores = {}, conRetiro = true }: Props) {
  const { t } = useTranslation()
  const territorio = useDivisionTerritorial()
  const distritos = territorio.distritosDe(ubicacion.provincia, ubicacion.canton)
  return (
    <>
      {territorio.error && (
        <p className="mb-3 text-xs text-hc-muted" role="status">
          {t('admin.vendedor.ubicacion.divisionNoDisponible')}
        </p>
      )}
      <CampoSelectAnimado
        etiqueta={t('admin.vendedor.ubicacion.provincia')}
        valor={ubicacion.provincia}
        opciones={territorio.provincias}
        onChange={(provincia) => onChange(conProvincia(ubicacion, provincia))}
        placeholder={t('admin.vendedor.ubicacion.elegirOpcion')}
        errorMensaje={errores.provincia}
      />
      <CampoSelectAnimado
        etiqueta={t('admin.vendedor.ubicacion.canton')}
        valor={ubicacion.canton}
        opciones={territorio.cantonesDe(ubicacion.provincia)}
        onChange={(canton) => onChange(conCanton(ubicacion, canton))}
        placeholder={t(ubicacion.provincia ? 'admin.vendedor.ubicacion.elegirOpcion' : 'admin.vendedor.ubicacion.primeroProvincia')}
        deshabilitado={!ubicacion.provincia}
        errorMensaje={errores.canton}
      />
      <CampoSelectAnimado
        etiqueta={t('admin.vendedor.ubicacion.distrito')}
        valor={ubicacion.distrito ?? ''}
        opciones={distritos}
        onChange={(distrito) => onChange({ ...ubicacion, distrito })}
        placeholder={t(ubicacion.canton ? 'admin.vendedor.ubicacion.elegirOpcion' : 'admin.vendedor.ubicacion.primeroCanton')}
        deshabilitado={!ubicacion.canton || distritos.length === 0}
      />
      <Campo
        etiqueta={t('admin.vendedor.ubicacion.direccionExacta')}
        value={ubicacion.direccionExacta}
        onChange={(direccionExacta) => onChange({ ...ubicacion, direccionExacta })}
        placeholder={t('admin.vendedor.ubicacion.direccionPlaceholder')}
        errorMensaje={errores.direccionExacta}
      />
      {conRetiro ? (
        <InterruptorRetiro
          activo={ubicacion.permiteRetiroCliente}
          onCambiar={(permiteRetiroCliente) => onChange({ ...ubicacion, permiteRetiroCliente })}
        />
      ) : null}
    </>
  )
}

export function InterruptorRetiro({ activo, onCambiar }: Readonly<{ activo: boolean; onCambiar: (activo: boolean) => void }>) {
  const { t } = useTranslation()
  return (
    <div className="rounded-xl border border-hc-border bg-hc-surface p-4">
      <div className="flex items-start justify-between gap-3">
        <div className="min-w-0">
          <p className="text-sm font-semibold text-hc-text">{t('admin.vendedor.ubicacion.retiroTitulo')}</p>
          <p className="mt-1 text-xs text-hc-muted">
            {t('admin.vendedor.ubicacion.retiroTexto')}
          </p>
        </div>
        <button
          type="button"
          role="switch"
          aria-checked={activo}
          aria-label={t('admin.vendedor.ubicacion.retiroAria')}
          onClick={() => onCambiar(!activo)}
          className={`relative h-7 w-12 shrink-0 rounded-full transition-colors ${
            activo ? 'bg-hc-primary' : 'bg-[var(--hc-border-strong)]'
          }`}
        >
          <span
            className={`absolute top-0.5 size-6 rounded-full bg-white hc-papel-blanco shadow transition-transform ${
              activo ? 'left-5' : 'left-0.5'
            }`}
          />
        </button>
      </div>
    </div>
  )
}
