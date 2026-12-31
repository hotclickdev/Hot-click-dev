import { useEffect, useState } from 'react'
import { fiscalService } from '@/services/fiscalService'
import { leerEstadoFiscal, textoComisionReal, type EstadoFiscal } from '@/utils/fiscal'

/**
 * Comisión real del negocio antes de vender. El porcentaje de las tarjetas de plan es solo el del plan; el que
 * se cobra lo calcula el servidor (GET /api/empresa/fiscal) y aquí solo se muestra. Si la consulta falla o no
 * corresponde verla (equipo: 403), no se muestra nada. `version` vuelve a consultar tras guardar el registro.
 */
export function AvisoComisionReal({ version = 0 }: Readonly<{ version?: number }>) {
  const [estado, setEstado] = useState<EstadoFiscal | null>(null)

  useEffect(() => {
    let activo = true
    fiscalService
      .miEstado()
      .then(({ data }) => { if (activo) setEstado(leerEstadoFiscal(data)) })
      .catch(() => { if (activo) setEstado(null) })
    return () => { activo = false }
  }, [version])

  const texto = textoComisionReal(estado)
  if (!texto) return null
  return (
    <p role="note" className="mb-3 rounded-xl border border-hc-border bg-hc-surface p-3 text-[13px] font-semibold text-hc-text">
      {texto}
    </p>
  )
}
