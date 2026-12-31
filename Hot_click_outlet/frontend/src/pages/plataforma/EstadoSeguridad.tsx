import { useEffect, useState } from 'react'
import { securityService } from '@/services/securityService'
import { Aviso, BOTON_SECUNDARIO, Carga, Chip, FOCO, TARJETA } from './piezas'
import { estadoSeguridadDe, fechaHora, vistaDependencias, vistaRespaldo, type EstadoSeguridadDatos } from './estadoSeguridadHelpers'

/** Respaldo de la base y revisión de dependencias. Sin dato nunca se pinta como correcto. */
export default function EstadoSeguridad() {
  const [datos, setDatos] = useState<EstadoSeguridadDatos | null>(null)
  const [fallo, setFallo] = useState(false)
  const [marca, setMarca] = useState(0)

  useEffect(() => {
    let activo = true
    securityService.getEstado()
      .then((r) => { if (activo) { setDatos(estadoSeguridadDe(r.data)); setFallo(false) } })
      .catch((err: unknown) => { console.error(err); if (activo) setFallo(true) })
    return () => { activo = false }
  }, [marca])

  if (fallo) {
    return (
      <div className="flex items-center justify-between gap-3">
        <Aviso>No se pudo cargar el estado del respaldo y las dependencias.</Aviso>
        <button type="button" className={BOTON_SECUNDARIO} onClick={() => setMarca((n) => n + 1)}>Reintentar</button>
      </div>
    )
  }
  if (!datos) return <Carga />
  const respaldo = vistaRespaldo(datos.respaldo.estado)
  const dependencias = vistaDependencias(datos.dependencias.estado)
  return (
    <div className="grid gap-3 sm:grid-cols-2">
      <section className={TARJETA}>
        <h2 className="font-display text-[17px] font-bold">Respaldo de la base</h2>
        <p className="mt-2"><Chip tono={respaldo.tono}>{respaldo.etiqueta}</Chip></p>
        <p className="mt-2 text-xs text-hc-n-600">{`Último correcto: ${fechaHora(datos.respaldo.ultimoOk)}`}</p>
        {datos.respaldo.ultimoFallo && <p className="mt-1 text-xs text-hc-n-600">{`Último fallo: ${fechaHora(datos.respaldo.ultimoFallo)}`}</p>}
      </section>
      <section className={TARJETA}>
        <h2 className="font-display text-[17px] font-bold">Dependencias vulnerables</h2>
        <p className="mt-2"><Chip tono={dependencias.tono}>{dependencias.etiqueta}</Chip></p>
        <p className="mt-2 text-xs text-hc-n-600">{`Última revisión: ${fechaHora(datos.dependencias.fecha)}. Revisa el código de la rama principal, no lo que está publicado.`}</p>
        {datos.dependencias.url && (
          <a href={datos.dependencias.url} target="_blank" rel="noopener noreferrer" className={`mt-1 inline-block rounded text-sm font-semibold text-hc-blue-600 ${FOCO}`}>
            Ver la revisión
          </a>
        )}
      </section>
    </div>
  )
}
