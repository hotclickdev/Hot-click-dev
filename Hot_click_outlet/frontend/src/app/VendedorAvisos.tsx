import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import useAuthStore from '@/store/authStore'
import useTenantStore from '@/store/tenantStore'
import AccesoTiendaPublica from '@/components/sistema/AccesoTiendaPublica'
import { esUsuarioSistema } from '@/utils/sistemaUser'
import { RUTA_SISTEMA_VISIBILIDAD } from '@/utils/rutaTienda'
import { leerPerfilAviso } from './vendedorAvisosPerfil'
import AvisoRechazo from './AvisoRechazo'
import EnlaceSoporte from './EnlaceSoporte'

/**
 * Banners de aprobación / visibilidad en el shell Figma del vendedor.
 */
export default function VendedorAvisos() {
  const { t } = useTranslation()
  const userRole = useAuthStore((s) => s.userRole)
  const empresaId = useAuthStore((s) => s.empresaId)
  const estadoEmpresa = useTenantStore((s) => s.estadoEmpresa)
  const visibilidadPublica = useTenantStore((s) => s.visibilidadPublica)
  const ocultaPorPlataforma = useTenantStore((s) => s.ocultaPorPlataforma)
  const [motivoRechazo, setMotivoRechazo] = useState<string | null>(null)

  useEffect(() => {
    if (!esUsuarioSistema(userRole) || !empresaId) return
    void import('@/services/api').then(({ default: api }) => {
      api.get<unknown>('/empresa/perfil')
        .then(({ data }) => {
          const perfil = leerPerfilAviso(data)
          if (!perfil) return
          useTenantStore.getState().setEmpresaStatus({
            estadoEmpresa: perfil.estadoEmpresa,
            visibilidadPublica: perfil.visibilidadPublica,
            ocultaPorPlataforma: perfil.ocultaPorPlataforma,
          })
          setMotivoRechazo(perfil.motivoRechazo)
        })
        .catch((err: unknown) => console.error('[VendedorAvisos] perfil', err))
    })
  }, [userRole, empresaId])

  if (estadoEmpresa === 'RECHAZADO') return <AvisoRechazo motivo={motivoRechazo} />
  if (estadoEmpresa === 'PENDIENTE_APROBACION') {
    return (
      <div
        className="mx-5 mb-4 rounded-xl px-4 py-3 text-sm"
        style={{ background: 'var(--hc-warning-bg)', color: 'var(--hc-warning)', border: '1px solid var(--hc-border)' }}
      >
        <p className="font-semibold">{t('admin.avisos.pendienteTitulo')}</p>
        <AccesoTiendaPublica variante="muted" conCopiar={false} />
      </div>
    )
  }
  if (estadoEmpresa === 'SUSPENDIDO' || estadoEmpresa === 'INACTIVO') {
    return (
      <div
        className="mx-5 mb-4 rounded-xl px-4 py-3 text-sm"
        style={{ background: 'var(--hc-danger-bg)', color: 'var(--hc-danger)', border: '1px solid var(--hc-border)' }}
      >
        <p className="font-semibold">
          {estadoEmpresa === 'SUSPENDIDO' ? t('admin.avisos.suspendida') : t('admin.avisos.desactivada')}
        </p>
        <p className="mt-1 text-xs opacity-90">
          {t('admin.avisos.apagadaTexto')}
        </p>
      </div>
    )
  }
  if (estadoEmpresa === 'ACTIVO' && visibilidadPublica === false && ocultaPorPlataforma) {
    return (
      <div
        data-testid="aviso-oculta-plataforma"
        className="mx-5 mb-4 rounded-xl px-4 py-3 text-sm"
        style={{ background: 'var(--hc-danger-bg)', color: 'var(--hc-danger)', border: '1px solid var(--hc-border)' }}
      >
        <p className="font-semibold">{t('admin.avisos.ocultaPlataformaTitulo')}</p>
        <p className="mt-1 text-xs opacity-90">{t('admin.avisos.ocultaPlataformaTexto')}</p>
        <EnlaceSoporte />
      </div>
    )
  }
  if (estadoEmpresa === 'ACTIVO' && visibilidadPublica === false) {
    return (
      <div
        className="mx-5 mb-4 rounded-xl px-4 py-3 text-sm"
        style={{ background: 'var(--hc-info-bg)', color: 'var(--hc-info)', border: '1px solid var(--hc-border)' }}
      >
        <p className="font-semibold">{t('admin.avisos.pausadaTitulo')}</p>
        <Link to={RUTA_SISTEMA_VISIBILIDAD} className="mt-1 inline-flex min-h-11 items-center font-semibold underline">
          {t('admin.sidebar.configuracion')}
        </Link>
      </div>
    )
  }
  return null
}
