import { mensajeErrorEmpresa } from '@/pages/admin/mi-empresa/miEmpresaHelpers'
import { empresaService } from '@/services/empresaService'
import useTenantStore from '@/store/tenantStore'

/** Publica o pausa la tienda en el catálogo y deja el store al día. */
export async function fijarVisibilidadPublica(visibilidadPublica: boolean): Promise<void> {
  await empresaService.setVisibilidad(visibilidadPublica)
  const tenant = useTenantStore.getState()
  tenant.setEmpresaStatus({ estadoEmpresa: tenant.estadoEmpresa, visibilidadPublica })
}

type AvisoVisibilidad = { message: string; type: 'success' | 'error' }

/** Ejecuta el cambio de visibilidad de a uno a la vez y avisa el resultado. */
export async function cambiarVisibilidadPublica(
  visible: boolean,
  deps: {
    enCurso: { current: boolean }
    setCambiando: (valor: boolean) => void
    toast: (aviso: AvisoVisibilidad) => void
    t: (clave: string) => string
  },
): Promise<void> {
  if (deps.enCurso.current) return
  deps.enCurso.current = true
  deps.setCambiando(true)
  try {
    await fijarVisibilidadPublica(visible)
    deps.toast({
      message: deps.t(visible ? 'aparienciaTienda.visibilidadPublica.publicada' : 'aparienciaTienda.visibilidadPublica.pausada'),
      type: 'success',
    })
  } catch (err) {
    deps.toast({ message: mensajeErrorEmpresa(err, deps.t('aparienciaTienda.visibilidadPublica.error')), type: 'error' })
  } finally {
    deps.enCurso.current = false
    deps.setCambiando(false)
  }
}
