import { useTranslation } from 'react-i18next'
import { useDivisionTerritorial } from '@/utils/useDivisionTerritorial'
import { Campo } from './ui'
import CampoSelectAnimado from './motion/CampoSelectAnimado'
import { conCanton, conProvincia, type ErroresUbicacion, type UbicacionDespacho } from './ubicacionDespachoHelpers'

type Territorio = ReturnType<typeof useDivisionTerritorial>

type Props = Readonly<{
  ubicacion: UbicacionDespacho
  onChange: (ubicacion: UbicacionDespacho) => void
  /** Errores por campo; se pasan solo después de un intento de avanzar. */
  errores?: ErroresUbicacion
  /** División ya cargada por la página; si no viene, el componente pide la suya. */
  territorio?: Territorio
  /** `false` deja el retiro para la sección «Más opciones» del alta de bodega. */
  mostrarRetiro?: boolean
}>

/**
 * Ubicación de despacho de una bodega: provincia, cantón y distrito del IGN, dirección exacta y retiro en sitio.
 */
export default function CamposUbicacion(props: Props) {
  if (props.territorio) return <CamposUbicacionVista {...props} territorio={props.territorio} />
  return <CamposUbicacionConHook {...props} />
}

function CamposUbicacionConHook(props: Props) {
  const territorio = useDivisionTerritorial()
  return <CamposUbicacionVista {...props} territorio={territorio} />
}

function CamposUbicacionVista({
  ubicacion,
  onChange,
  errores = {},
  territorio,
  mostrarRetiro = true,
}: Props & { territorio: Territorio }) {
  const { t } = useTranslation()
  const distritos = territorio.distritosDe(ubicacion.provincia, ubicacion.canton)
  const opcionesDistrito = ubicacion.distrito && !distritos.includes(ubicacion.distrito)
    ? [ubicacion.distrito, ...distritos]
    : distritos
  return (
    <>
      {territorio.error && (
        <p className="mb-3 text-xs text-hc-muted" role="status">
          {t('admin.vendedor.bodega.divisionNoDisponible')}
        </p>
      )}
      <CampoSelectAnimado
        etiqueta={t('admin.vendedor.bodega.campoProvincia')}
        valor={ubicacion.provincia}
        opciones={territorio.provincias}
        onChange={(provincia) => onChange(conProvincia(ubicacion, provincia))}
        errorMensaje={errores.provincia}
      />
      <CampoSelectAnimado
        etiqueta={t('admin.vendedor.bodega.campoCanton')}
        valor={ubicacion.canton}
        opciones={territorio.cantonesDe(ubicacion.provincia)}
        onChange={(canton) => onChange(conCanton(ubicacion, canton))}
        placeholder={ubicacion.provincia ? t('admin.vendedor.bodega.elegirOpcion') : t('admin.vendedor.bodega.primeroProvincia')}
        deshabilitado={!ubicacion.provincia}
        errorMensaje={errores.canton}
      />
      <CampoSelectAnimado
        etiqueta={t('admin.vendedor.bodega.campoDistrito')}
        valor={ubicacion.distrito ?? ''}
        opciones={opcionesDistrito}
        onChange={(distrito) => onChange({ ...ubicacion, distrito })}
        placeholder={ubicacion.canton ? t('admin.vendedor.bodega.elegirOpcion') : t('admin.vendedor.bodega.primeroCanton')}
        deshabilitado={!ubicacion.canton || opcionesDistrito.length === 0}
      />
      <Campo
        etiqueta={t('admin.vendedor.bodega.campoDireccionExacta')}
        value={ubicacion.direccionExacta}
        onChange={(direccionExacta) => onChange({ ...ubicacion, direccionExacta })}
        placeholder={t('admin.vendedor.bodega.direccionPlaceholder')}
        errorMensaje={errores.direccionExacta}
      />
      {mostrarRetiro ? (
        <InterruptorRetiro
          activo={ubicacion.permiteRetiroCliente}
          onCambiar={(permiteRetiroCliente) => onChange({ ...ubicacion, permiteRetiroCliente })}
        />
      ) : null}
    </>
  )
}

export function InterruptorRetiro({ activo, onCambiar }: { activo: boolean; onCambiar: (activo: boolean) => void }) {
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
