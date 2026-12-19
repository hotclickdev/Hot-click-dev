import type { ReactNode } from 'react'
import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { useRequisitoBodega } from './useRequisitoBodega'

type AvisoProps = Readonly<{ to: string; className?: string }>

/** «Primero creá tu bodega» con botón a la pantalla de bodega. */
export function AvisoSinBodega({ to, className = '' }: AvisoProps) {
  const { t } = useTranslation()
  return (
    <div
      role="alert"
      data-testid="aviso-sin-bodega"
      className={`w-full rounded-xl px-4 py-3 text-sm ${className}`}
      style={{ background: 'var(--hc-warning-bg)', color: 'var(--hc-warning)', border: '1px solid var(--hc-border)' }}
    >
      <p className="font-semibold">{t('admin.vendedor.guiaTienda.requisito.sinBodega.titulo')}</p>
      <p className="mt-1">{t('admin.vendedor.guiaTienda.requisito.sinBodega.texto')}</p>
      <Link to={to} className="mt-1 inline-flex min-h-11 items-center font-semibold underline">
        {t('admin.vendedor.guiaTienda.requisito.sinBodega.boton')}
      </Link>
    </div>
  )
}

type PuertaProps = Readonly<{ to: string; children: ReactNode; /** `false` = no avisar (p. ej. al editar un producto existente). */ activo?: boolean }>

/** Muestra el aviso en lugar de `children` cuando el negocio no tiene bodega (el alta fallaría al guardar). */
export function RequiereBodega({ to, children, activo = true }: PuertaProps) {
  const estado = useRequisitoBodega()
  if (activo && estado === 'falta') return <AvisoSinBodega to={to} />
  return <>{children}</>
}
