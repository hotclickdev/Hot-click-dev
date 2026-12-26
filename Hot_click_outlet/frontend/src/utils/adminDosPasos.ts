import type { CuentaElevada } from '@/types/auth'

/** Mi cuenta con la explicación de por qué una cuenta ADMIN quedó como comprador y cómo entrar a administrar. */
export const RUTA_ADMIN_DOS_PASOS = '/perfil?admin2fa=1'

/** Destino de quien no puede entrar al panel: la cuenta ADMIN en sesión de comprador va a Mi cuenta; el resto, al inicio. */
export function rutaSinAccesoAlPanel(cuentaElevada: CuentaElevada | null | undefined): string {
  return cuentaElevada === 'ADMIN' ? RUTA_ADMIN_DOS_PASOS : '/'
}

export interface AvisoDosPasos {
  /** Último día de gracia, AAAA-MM-DD. */
  hasta: string
  /** Días que faltan; 0 es hoy. */
  dias: number
}

/** `/auth/2fa/status` trae la fecha solo durante la gracia y para un ADMIN sin app ni llave. Sin ella no hay aviso. */
export function leerAvisoDosPasos(data: unknown): AvisoDosPasos | null {
  if (!data || typeof data !== 'object') return null
  const { adminObligatorioHasta: hasta, adminObligatorioDias: dias } = data as Record<string, unknown>
  if (typeof hasta !== 'string' || !/^\d{4}-\d{2}-\d{2}$/.test(hasta)) return null
  if (typeof dias !== 'number' || dias < 0) return null
  return { hasta, dias }
}

/** Fecha larga en el idioma de la app. Se arma en hora local para que no se corra un día. */
export function fechaLimite(hasta: string, idioma: string): string {
  const [anio, mes, dia] = hasta.split('-').map(Number)
  return new Date(anio, mes - 1, dia).toLocaleDateString(idioma, { day: 'numeric', month: 'long', year: 'numeric' })
}
