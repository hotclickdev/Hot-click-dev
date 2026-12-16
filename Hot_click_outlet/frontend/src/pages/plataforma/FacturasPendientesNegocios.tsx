import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { facturaNegocioService, facturasPendientes, type FacturasPendientes } from '@/services/facturaNegocioService'
import { formatPrice } from '@/utils/format'
import { textoCierre } from '@/utils/facturaNegocio'
import { Aviso, Carga, Metrica, Resumen, TABLA, TABLA_CAJA, TD, TH } from './piezas'

/** «18 de diciembre de 2026» a partir de una fecha ISO (aaaa-mm-dd). */
function fechaLarga(iso: string): string {
  const d = new Date(`${iso}T12:00:00`)
  if (Number.isNaN(d.getTime())) return iso
  return new Intl.DateTimeFormat('es-CR', { day: 'numeric', month: 'long', year: 'numeric' }).format(d)
}

/**
 * Solo ADMIN: facturas que los negocios todavía no subieron, agrupadas por negocio, y el resumen del trimestre
 * (cuántas faltan y cuánto IVA queda sin respaldar). Sin multas: el sistema solo recuerda.
 */
export default function FacturasPendientesNegocios() {
  const [datos, setDatos] = useState<FacturasPendientes | null>(null)
  const [error, setError] = useState(false)

  useEffect(() => {
    let vivo = true
    facturaNegocioService.pendientes()
      .then((r) => { if (vivo) setDatos(facturasPendientes(r)) })
      .catch(() => { if (vivo) setError(true) })
    return () => { vivo = false }
  }, [])

  if (error) return <Aviso>No se pudieron cargar las facturas pendientes.</Aviso>
  if (!datos) return <Carga />
  const t = datos.trimestre
  return (
    <section aria-labelledby="titulo-pendientes" className="flex flex-col gap-3">
      <div>
        <h2 id="titulo-pendientes" className="font-display text-lg font-extrabold text-hc-n-900">Facturas pendientes</h2>
        <p className="text-sm text-hc-n-600">
          Después del plazo, a cada negocio se le recuerda por correo cada {datos.intervaloDias} días, hasta {datos.maxRecordatorios} veces.
        </p>
      </div>
      {t && (
        <Resumen etiqueta="Resumen del trimestre">
          <Metrica etiqueta="Faltan en el trimestre" valor={String(t.facturasFaltantes)}
            nota={`${t.negocios} negocio(s) · ${textoCierre(t.diasParaCierre)}`} tono="neutro" />
          <Metrica etiqueta="Sin facturar" valor={formatPrice(t.montoSinFacturarCrc)}
            nota={`Del ${fechaLarga(t.desde)} al ${fechaLarga(t.hasta)}`} tono="neutro" />
          <Metrica etiqueta="IVA sin respaldar" valor={formatPrice(t.ivaSinRespaldarCrc)}
            nota="Estimado con la tarifa del 13 %" tono={t.ivaSinRespaldarCrc > 0 ? 'baja' : 'neutro'} />
        </Resumen>
      )}
      <div className={TABLA_CAJA}>
        <table className={`${TABLA} min-w-[640px]`}>
          <thead>
            <tr>
              <th scope="col" className={TH}>Negocio</th>
              <th scope="col" className={`${TH} text-right`}>Facturas</th>
              <th scope="col" className={`${TH} text-right`}>Vencidas</th>
              <th scope="col" className={`${TH} text-right`}>Monto</th>
              <th scope="col" className={`${TH} text-right`}>IVA estimado</th>
              <th scope="col" className={TH}>Límite más antiguo</th>
              <th scope="col" className={`${TH} text-right`}>Recordatorios</th>
            </tr>
          </thead>
          <tbody>
            {datos.negocios.length === 0 && (
              <tr><td colSpan={7} className="px-3.5 py-6 text-center text-hc-n-600">Ningún negocio tiene facturas pendientes.</td></tr>
            )}
            {datos.negocios.map((n) => (
              <tr key={n.empresaId} className="last:[&>td]:border-b-0">
                <td className={TD}>
                  <Link className="font-semibold text-hc-blue-600 hover:underline" to={`/plataforma/negocios/${n.empresaId}`}>
                    {n.nombreNegocio ?? `Negocio ${n.empresaId}`}
                  </Link>
                </td>
                <td className={`${TD} text-right tabular-nums`}>{n.facturas}</td>
                <td className={`${TD} text-right tabular-nums`}>{n.vencidas}</td>
                <td className={`${TD} text-right font-semibold tabular-nums`}>{formatPrice(n.montoCrc)}</td>
                <td className={`${TD} text-right tabular-nums`}>{formatPrice(n.ivaEstimadoCrc)}</td>
                <td className={`${TD} text-hc-n-600`}>{n.limiteMasAntiguo ?? '—'}</td>
                <td className={`${TD} text-right tabular-nums`}>{n.recordatorios} de {datos.maxRecordatorios}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </section>
  )
}
