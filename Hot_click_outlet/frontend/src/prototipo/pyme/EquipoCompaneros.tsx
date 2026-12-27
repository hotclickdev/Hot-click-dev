import { useTranslation } from 'react-i18next'
import { Link } from 'react-router-dom'
import { useTextoRolEquipo, type MiembroEquipo } from '@/pages/admin/equipo/equipoHelpers'
import { useSellerRuta } from '../compartido/SellerPlanContext'
import { nombreVisibleMiembro } from './equipoConfirmacionHelpers'
import EquipoInvitarSoporte from './EquipoInvitarSoporte'

type Props = Readonly<{ companeros: readonly Pick<MiembroEquipo, 'nombre' | 'rolEnEmpresa'>[] }>

/** El equipo visto por quien no lo gestiona: nombre y rol de cada persona, sin contacto ni acciones. */
export default function EquipoCompaneros({ companeros }: Props) {
  const { t } = useTranslation()
  const ruta = useSellerRuta()
  const textoRol = useTextoRolEquipo()
  return (
    <main className="px-5 pb-10 pt-8 md:px-12 md:py-12" data-mm="seller-equipo-companeros">
      <Link
        to={ruta('opciones')}
        className="mb-2 inline-flex min-h-11 items-center text-sm font-medium text-hc-primary-text md:hidden"
      >
        ← {t('equipoPanel.volver')}
      </Link>
      <h1 className="font-display text-[22px] font-bold md:text-[28px]">{t('equipoPanel.titulo')}</h1>
      <p className="mt-1 text-xs text-hc-muted md:text-sm">{t('equipoPanel.subtitulo')}</p>
      <EquipoInvitarSoporte />
      <ul className="mt-6 flex flex-col gap-3">
        {companeros.map((c, i) => (
          // El servidor no manda un id a quien no gestiona el equipo; la lista no se reordena.
          <li
            key={`${i}-${c.nombre ?? ''}`}
            className="rounded-[10px] border border-hc-border bg-hc-surface p-3.5 md:px-4 md:py-3"
          >
            <p className="truncate text-sm font-semibold md:text-[15px]">
              {nombreVisibleMiembro({ nombre: c.nombre })}
            </p>
            <p className="text-xs text-hc-muted md:text-[13px]">{textoRol(c.rolEnEmpresa).label}</p>
          </li>
        ))}
      </ul>
    </main>
  )
}
