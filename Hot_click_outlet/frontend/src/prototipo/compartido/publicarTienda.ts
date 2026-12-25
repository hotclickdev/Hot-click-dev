import { empresaService } from '@/services/empresaService'
import useTenantStore from '@/store/tenantStore'
import { esDuenoNegocio } from '@/utils/rolEquipo'

type EstadoPublicacion = Readonly<{
  estadoEmpresa: string | null
  /** null mientras no llegó el perfil. */
  visibilidadPublica: boolean | null
  rolEquipo: string | null
}>

type RespuestaVisibilidad = { estadoEmpresa?: string; visibilidadPublica?: boolean }

/**
 * Misma regla que PUT /empresa/perfil/visibilidad: solo una cuenta ACTIVA, y solo el dueño o el ADMIN de equipo.
 * Pendiente, suspendida o desactivada por HotClick: no se ofrece (lo explica VendedorAvisos).
 */
export function puedeCambiarPublicacion({ estadoEmpresa, visibilidadPublica, rolEquipo }: EstadoPublicacion): boolean {
  if (estadoEmpresa !== 'ACTIVO' || visibilidadPublica === null) return false
  return esDuenoNegocio(rolEquipo) || rolEquipo === 'ADMIN'
}

/** Publica o pausa la tienda y deja en el store lo que respondió el servidor. */
export async function cambiarPublicacion(publicar: boolean): Promise<boolean> {
  const { data } = await empresaService.setVisibilidad(publicar)
  const raw = data as (RespuestaVisibilidad & { data?: RespuestaVisibilidad }) | undefined
  const actual = raw?.data ?? raw
  const visible = actual?.visibilidadPublica ?? publicar
  const store = useTenantStore.getState()
  store.setEmpresaStatus({
    estadoEmpresa: actual?.estadoEmpresa ?? store.estadoEmpresa,
    visibilidadPublica: visible,
  })
  return visible
}
