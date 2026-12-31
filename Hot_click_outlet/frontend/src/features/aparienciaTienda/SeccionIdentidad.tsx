import { useId, useRef } from 'react'
import { useTranslation } from 'react-i18next'
import { TIPOS_FONDO } from '@/services/aparienciaTienda'

export const NOMBRE_MAX = 80

type Props = {
  /** El nombre se edita en otra pestaña («Datos del negocio»): no se repite el campo. */
  sinNombre?: boolean
  nombre: string
  onNombre: (nombre: string) => void
  /** Logo que se ve ahora: el elegido sin guardar o el de la tienda. */
  logoUrl: string | null
  /** `true` si hay un logo elegido que se sube al guardar. */
  logoNuevo: boolean
  /** Solo lectura (soporte): no se puede elegir otro logo. */
  soloLectura?: boolean
  onLogo: (file: File | undefined) => void
}

/** Nombre comercial y logo. El logo se sube al tocar Guardar, igual que el resto. */
export default function SeccionIdentidad({ sinNombre = false, nombre, onNombre, logoUrl, logoNuevo, soloLectura = false, onLogo }: Props) {
  const { t } = useTranslation()
  const idTitulo = useId()
  const idNombre = useId()
  const idAyuda = useId()
  const entrada = useRef<HTMLInputElement>(null)
  const vacio = nombre.trim() === ''
  return (
    <section aria-labelledby={idTitulo} className="rounded-[14px] border border-hc-border bg-hc-surface p-4">
      <h2 id={idTitulo} className="font-display text-[17px] font-bold text-hc-text">{t('aparienciaTienda.identidad.titulo')}</h2>
      <p className="mt-0.5 text-sm text-hc-muted">{t('aparienciaTienda.identidad.ayuda')}</p>

      {!sinNombre && (
        <>
          <label htmlFor={idNombre} className="mt-4 block text-sm font-medium text-hc-text">{t('aparienciaTienda.identidad.nombre')}</label>
          <input
            id={idNombre}
            type="text"
            value={nombre}
            maxLength={NOMBRE_MAX}
            disabled={soloLectura}
            onChange={(e) => onNombre(e.target.value)}
            aria-invalid={vacio ? true : undefined}
            aria-describedby={vacio ? idAyuda : undefined}
            className="mt-1 min-h-11 w-full rounded-[12px] border border-hc-border bg-hc-surface px-3 text-sm text-hc-text"
          />
          {vacio && <p id={idAyuda} role="alert" className="mt-1 text-xs text-hc-danger">{t('aparienciaTienda.identidad.nombreRequerido')}</p>}
        </>
      )}

      <p className="mt-4 text-sm font-medium text-hc-text">{t('aparienciaTienda.identidad.logo')}</p>
      <div className="mt-1 flex flex-wrap items-center gap-3">
        <div className="flex size-16 shrink-0 items-center justify-center overflow-hidden rounded-[16px] border border-hc-border bg-hc-surface-2">
          {logoUrl ? <img src={logoUrl} alt={t('aparienciaTienda.identidad.logoActual')} className="size-full object-contain p-1" /> : <span className="px-1 text-center text-[11px] text-hc-muted">{t('aparienciaTienda.identidad.sinLogo')}</span>}
        </div>
        <input
          ref={entrada}
          type="file"
          accept={TIPOS_FONDO.join(',')}
          className="hidden"
          disabled={soloLectura}
          aria-label={t('aparienciaTienda.identidad.subirLogo')}
          onChange={(e) => {
            if (!soloLectura) onLogo(e.target.files?.[0])
            e.target.value = ''
          }}
        />
        <button type="button" disabled={soloLectura} onClick={() => entrada.current?.click()} className="min-h-11 rounded-[12px] border border-hc-border bg-hc-surface px-4 text-sm font-semibold text-hc-text disabled:opacity-40">
          {t(logoUrl ? 'aparienciaTienda.identidad.cambiarLogo' : 'aparienciaTienda.identidad.subirLogo')}
        </button>
      </div>
      <p className="mt-2 text-xs text-hc-muted">{t(logoNuevo ? 'aparienciaTienda.identidad.logoPendiente' : 'aparienciaTienda.identidad.logoAyuda')}</p>
    </section>
  )
}
