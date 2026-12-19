import { useCallback, useEffect, useMemo, useState } from 'react'
import { puede } from '@/utils/capacidades'
import { esDuenoNegocio } from '@/utils/rolEquipo'
import { esUsuarioSistema } from '@/utils/sistemaUser'
import useAuthStore from '@/store/authStore'
import useTenantStore from '@/store/tenantStore'
import { empresaService } from '@/services/empresaService'
import { warehouseService } from '@/services/orderService'
import { metodosCobroService } from '@/services/metodosCobroService'
import api from '@/services/api'
import { unwrapEmpresa } from '@/pages/admin/mi-empresa/miEmpresaHelpers'
import {
  construirGuiaTienda, guardarPrefGuia, leerPrefGuia,
  type CtxGuiaTienda, type GuiaTienda, type PrefGuia,
} from './guiaTiendaPasos'

/** Lista dentro de la respuesta: arreglo directo, `{ content }` (página) o `{ data }` (ResponseDTO). */
export function listaDesdeRespuesta(data: unknown): unknown[] {
  if (Array.isArray(data)) return data
  const o = data && typeof data === 'object' ? data as Record<string, unknown> : null
  if (!o) return []
  if (Array.isArray(o.content)) return o.content
  if (o.data !== undefined && o.data !== data) return listaDesdeRespuesta(o.data)
  return []
}

type DatosRemotos = Pick<
  CtxGuiaTienda,
  'nombreComercial' | 'contacto' | 'categoria' | 'bodegasConDireccion' | 'metodosCobro' | 'metodoCobroEnRevision' | 'tienePedidos'
>

async function cargarDatosRemotos(publicada: boolean): Promise<DatosRemotos> {
  // Cada llamada falla por separado: un 403/500 deja ese paso sin marcar, no rompe la guía.
  const [perfil, bodegas, cobros, pedidos] = await Promise.allSettled([
    empresaService.getPerfil(),
    warehouseService.getAll(),
    metodosCobroService.listar(),
    publicada ? api.get('/pedidos') : Promise.resolve(null),
  ])
  const out: DatosRemotos = {}
  if (perfil.status === 'fulfilled') {
    const e = unwrapEmpresa(perfil.value.data)
    out.nombreComercial = e?.nombreComercial ?? e?.nombreEmpresa ?? null
    out.contacto = e?.numeroWhatsapp || e?.telefonoEmpresa || null
    out.categoria = e?.categoriaNegocio ?? null
  }
  if (bodegas.status === 'fulfilled') {
    out.bodegasConDireccion = listaDesdeRespuesta(bodegas.value.data).filter((b) => {
      const dir = (b as { direccionExacta?: string } | null)?.direccionExacta
      return typeof dir === 'string' && dir.trim().length > 0
    }).length
  }
  if (cobros.status === 'fulfilled') {
    const lista = listaDesdeRespuesta(cobros.value.data) as { enRevision?: boolean }[]
    out.metodosCobro = lista.length
    out.metodoCobroEnRevision = lista.some((m) => m.enRevision === true)
  }
  if (pedidos.status === 'fulfilled' && pedidos.value) {
    out.tienePedidos = listaDesdeRespuesta(pedidos.value.data).length > 0
  }
  return out
}

/**
 * Progreso de «Dejá tu tienda lista» para el dueño. Lo hecho se deriva siempre de datos del servidor
 * (se refresca al volver a la pestaña); solo «ocultar» y «colapsar» se recuerdan en este dispositivo.
 */
export function useGuiaTienda(planPanel: CtxGuiaTienda['planPanel'], activo: boolean) {
  const empresaId = useAuthStore((s) => s.empresaId)
  const tenant = useTenantStore()
  const [remotos, setRemotos] = useState<DatosRemotos>({})
  const [cargando, setCargando] = useState(true)
  const [guardada, setGuardada] = useState<{ empresaId: number | null; pref: PrefGuia } | null>(null)
  const [refresco, setRefresco] = useState(0)
  const publicada = tenant.estadoEmpresa === 'ACTIVO' && tenant.visibilidadPublica === true
  const pref = guardada?.empresaId === empresaId ? guardada.pref : leerPrefGuia(globalThis.localStorage ?? null, empresaId)

  useEffect(() => {
    if (!activo || !empresaId) return
    let vivo = true
    const st = useTenantStore.getState()
    void Promise.allSettled([st.loadTenantInfo(), st.loadTenantUso()])
      .then(() => cargarDatosRemotos(publicada))
      .then((datos) => {
        if (!vivo) return
        setRemotos(datos)
        setCargando(false)
      })
    return () => { vivo = false }
  }, [activo, empresaId, publicada, refresco])

  // Estados que cambian rápido (aprobación, pago): refrescar al volver a la pestaña.
  useEffect(() => {
    if (!activo) return
    const alVolver = () => { if (document.visibilityState === 'visible') setRefresco((n) => n + 1) }
    document.addEventListener('visibilitychange', alVolver)
    return () => document.removeEventListener('visibilitychange', alVolver)
  }, [activo])

  const guia: GuiaTienda = useMemo(() => construirGuiaTienda({
    empresaId,
    estadoEmpresa: tenant.estadoEmpresa,
    visibilidadPublica: tenant.visibilidadPublica,
    estadoPlan: tenant.loaded ? tenant.estadoPlan : null,
    planPanel,
    totalProductos: tenant.usoProductos,
    maxProductos: tenant.maxProductos,
    usuarios: tenant.usoUsuarios,
    maxUsuarios: tenant.maxUsuarios,
    ...remotos,
  }), [empresaId, tenant.estadoEmpresa, tenant.visibilidadPublica, tenant.loaded, tenant.estadoPlan, tenant.usoProductos,
    tenant.maxProductos, tenant.usoUsuarios, tenant.maxUsuarios, planPanel, remotos])

  const cambiarPref = useCallback((cambio: Partial<PrefGuia>) => {
    const nueva = { ...pref, ...cambio }
    guardarPrefGuia(globalThis.localStorage ?? null, empresaId, nueva)
    setGuardada({ empresaId, pref: nueva })
  }, [empresaId, pref])

  return { guia, pref, cambiarPref, cargando }
}

/** Solo el dueño la ve: los empleados no tienen plan, dinero ni visibilidad de la tienda. */
export function useEsDuenoParaGuia(): boolean {
  const userRole = useAuthStore((s) => s.userRole)
  const rolEquipo = useAuthStore((s) => s.rolEquipo)
  const capacidades = useAuthStore((s) => s.capacidades)
  return esUsuarioSistema(userRole) && esDuenoNegocio(rolEquipo) && puede(capacidades, 'plan') && puede(capacidades, 'dinero')
}
