import { create } from 'zustand'
import api from '@/services/api'
import useAuthStore from '@/store/authStore'
import type { TenantFeatures, TenantInfo, TenantUso } from '@/types/tienda'

type TenantState = {
  planNombre: string
  planId: number | null
  estadoPlan: string
  trialDias: number
  fechaVenc: string | null
  timezone: string
  maxUsuarios: number
  maxProductos: number
  maxBodegas: number
  maxCajas: number
  comisionPorcentaje: number
  comisionMinimaCrc: number
  features: TenantFeatures
  usoProductos: number
  usoUsuarios: number
  loaded: boolean
  loading: boolean
  loadError: boolean
  estadoEmpresa: string | null
  /** Plan elegido al registrarse; solo informa, no es el plan activo. */
  planSolicitado: string | null
  visibilidadPublica: boolean | null
  /** La ocultó un administrador de HotClick: el negocio no la puede volver a publicar (S-984-1). */
  ocultaPorPlataforma: boolean
  /** `GET /tenant/info`: true solo si este negocio recibiría hoy el primer mes gratis. Ausente = false. */
  primerMesGratisDisponible: boolean
  loadTenantInfo: () => Promise<void>
  loadTenantUso: () => Promise<void>
  /** Sin `ocultaPorPlataforma` se conserva el último valor conocido. */
  setEmpresaStatus: (status: { estadoEmpresa?: string | null; visibilidadPublica?: boolean; ocultaPorPlataforma?: boolean }) => void
  hasFeature: (feature: string) => boolean
  isAtLimit: (entidad: 'productos' | 'usuarios') => boolean
  usoPorcentaje: (entidad: 'productos' | 'usuarios') => number
  clear: () => void
}

/**
 * Store de información del tenant activo (plan, límites, features).
 *
 * Se carga desde /api/tenant/info al montar AdminLayout.
 * Se limpia en logout.
 *
 * Uso:
 *   const { plan, hasFeature, isAtLimit } = useTenantStore()
 */
const useTenantStore = create<TenantState>((set, get) => ({
  // Plan
  planNombre:   'FREE',
  planId:       null,
  estadoPlan:   'ACTIVO',
  trialDias:    -1,
  fechaVenc:    null,
  timezone:     'America/Costa_Rica',

  // Límites del plan
  maxUsuarios:  2,
  maxProductos: 50,
  maxBodegas:   1,
  maxCajas:     1,
  comisionPorcentaje: 0,
  comisionMinimaCrc:  0,

  // Features habilitadas para este plan
  features: {
    pos:      false,
    crm:      false,
    compras:  false,
    reportes: false,
    ai:       false,
    api:      false,
  },

  // Uso actual (cargado por separado)
  usoProductos: 0,
  usoUsuarios:  0,

  loaded: false,
  loading: false,
  loadError: false,

  estadoEmpresa: null,
  planSolicitado: null,
  visibilidadPublica: null,
  ocultaPorPlataforma: false,
  primerMesGratisDisponible: false,

  // ── Acciones ─────────────────────────────────────────────────────────────

  loadTenantInfo: async () => {
    if (get().loading) return
    // QA C-17: el servidor no le da /tenant/info al CAJERO («Solo caja»); pedirlo solo dejaba un 403 de fondo en
    // cada pantalla de la caja. Queda como cargado con los valores por defecto (lo mismo que tras el 403).
    if (useAuthStore.getState().userRole === 'CAJERO') {
      set({ loaded: true, loading: false, loadError: false })
      return
    }
    set({ loading: true })
    try {
      const { data } = await api.get<TenantInfo>('/tenant/info')
      set({
        planNombre:   data.planNombre   ?? 'FREE',
        planId:       data.planId       ?? null,
        estadoPlan:   data.estadoPlan   ?? 'ACTIVO',
        estadoEmpresa: data.estadoEmpresa ?? get().estadoEmpresa,
        planSolicitado: data.planSolicitado ?? null,
        trialDias:    data.trialDias    ?? -1,
        fechaVenc:    data.fechaVenc    ?? null,
        timezone:     data.timezone     ?? 'America/Costa_Rica',
        maxUsuarios:  data.maxUsuarios  ?? 2,
        maxProductos: data.maxProductos ?? 50,
        maxBodegas:   data.maxBodegas   ?? 1,
        maxCajas:     data.maxCajas     ?? 1,
        comisionPorcentaje: data.comisionPorcentaje ?? 0,
        comisionMinimaCrc:  data.comisionMinimaCrc  ?? 0,
        features:     data.features     ?? {},
        primerMesGratisDisponible: data.primerMesGratisDisponible === true,
        loaded: true,
        loading: false,
        loadError: false,
      })
    } catch {
      set({ loaded: true, loading: false, loadError: true })
    }
  },

  loadTenantUso: async () => {
    try {
      const { data } = await api.get<TenantUso>('/tenant/uso')
      set({ usoProductos: data.productos ?? 0, usoUsuarios: data.usuarios ?? 0 })
    } catch { /* silencioso */ }
  },

  setEmpresaStatus: ({ estadoEmpresa, visibilidadPublica, ocultaPorPlataforma }) => set({
    estadoEmpresa: estadoEmpresa ?? null,
    visibilidadPublica: visibilidadPublica === true,
    ocultaPorPlataforma: ocultaPorPlataforma ?? get().ocultaPorPlataforma,
  }),

  /**
   * Verifica si el plan activo incluye una feature.
   * Ejemplo: hasFeature('pos'), hasFeature('ai')
   */
  hasFeature: (feature) => {
    const { features, planNombre } = get()
    if (planNombre === 'ADMIN') return true
    return !!features[feature]
  },

  /**
   * Verifica si el uso actual alcanzó el límite del plan.
   * Ejemplo: isAtLimit('productos') → true si usoProductos >= maxProductos
   */
  isAtLimit: (entidad) => {
    const state = get()
    const limites = {
      productos: { uso: state.usoProductos, max: state.maxProductos },
      usuarios:  { uso: state.usoUsuarios,  max: state.maxUsuarios  },
    }
    const entry = limites[entidad]
    if (!entry) return false
    if (entry.max === -1) return false  // ilimitado
    return entry.uso >= entry.max
  },

  /**
   * Porcentaje de uso de una entidad (0–100). -1 si es ilimitado.
   */
  usoPorcentaje: (entidad) => {
    const state = get()
    const limites = {
      productos: { uso: state.usoProductos, max: state.maxProductos },
      usuarios:  { uso: state.usoUsuarios,  max: state.maxUsuarios  },
    }
    const entry = limites[entidad]
    if (!entry || entry.max === -1) return -1
    return Math.min(100, Math.round((entry.uso / entry.max) * 100))
  },

  clear: () => set({
    planNombre: 'FREE', planId: null, estadoPlan: 'ACTIVO',
    trialDias: -1, fechaVenc: null, features: {},
    usoProductos: 0, usoUsuarios: 0,
    loaded: false, loading: false, loadError: false,
    estadoEmpresa: null, planSolicitado: null, visibilidadPublica: null, ocultaPorPlataforma: false, primerMesGratisDisponible: false,
  }),
}))

export default useTenantStore
