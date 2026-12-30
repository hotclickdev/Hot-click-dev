import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { Link } from 'react-router-dom'
import { orderService } from '@/services/orderService'
import { GraficaBarras, GraficaFilas } from './graficas'
import { cifra, estadoPedido, filaPedidoCola } from './textos'
import { filasDe, idSeguro, texto, type Fila } from './normalizar'
import { Aviso, BOTON_SECUNDARIO, Carga } from './piezas'
import { usePulso } from './usePulso'
import { cifraResumen, serieConDato } from './cifrasSinDato'

/** Pedidos de toda la plataforma, con el ritmo del día al lado. */
export default function PedidosPlataforma() {
  const pulso = usePulso(7)
  const [filas, setFilas] = useState<Fila[]>([])
  const [visibles, setVisibles] = useState(12)
  const [estado, setEstado] = useState<'carga' | 'listo' | 'error'>('carga')
  const vivo = useRef(true)

  const cargar = useCallback(() => {
    setEstado('carga')
    orderService.getPending()
      .then((respuesta) => { if (vivo.current) { setFilas(filasDe(respuesta.data)); setEstado('listo') } })
      .catch((err: unknown) => { if (vivo.current) { console.error(err); setEstado('error') } })
  }, [])

  useEffect(() => {
    vivo.current = true
    cargar()
    return () => { vivo.current = false }
  }, [cargar])

  const porEstado = useMemo(() => contarPor(filas, 'estadoPedido', 'estado'), [filas])
  const semanaSerie = serieConDato([
    { etiqueta: 'Visita', valor: pulso?.visitas },
    { etiqueta: 'Prod.', valor: pulso?.producto },
    { etiqueta: 'Carr.', valor: pulso?.carrito },
    { etiqueta: 'Pago', valor: pulso?.pago },
  ], pulso == null)

  return (
    <div className="flex flex-col gap-4">
      <div>
        <h1 className="font-display text-[28px] font-extrabold leading-8">Pedidos</h1>
        <p className="mt-1 text-sm text-hc-n-600">Lo que está por moverse, y cómo viene la semana.</p>
      </div>
      <div className="grid gap-3 sm:grid-cols-3">
        <Resumen etiqueta="En cola" valor={cifraResumen(estado === 'carga' ? null : filas.length, estado === 'carga')} />
        <Resumen etiqueta="Pagados en 7 días" valor={cifra(pulso?.pago)} />
        <Resumen etiqueta="Llegaron al carrito" valor={cifra(pulso?.carrito)} />
      </div>
      <div className="grid items-start gap-4 xl:grid-cols-[minmax(0,1.45fr)_minmax(280px,0.7fr)]">
        <section className="overflow-hidden rounded-[14px] border border-hc-n-200 bg-hc-surface">
          <div className="border-b border-hc-n-200 px-4 py-3">
            <h2 className="font-display text-[17px] font-bold">Cola</h2>
          </div>
          {estado === 'carga' && <Carga />}
          {estado === 'error' && (
            <div role="alert" className="grid justify-items-start gap-3 px-4 py-6">
              <p className="text-sm text-hc-primary-text">No se pudo cargar la cola.</p>
              <button type="button" className={BOTON_SECUNDARIO} onClick={cargar}>Reintentar</button>
            </div>
          )}
          {estado === 'listo' && filas.length === 0 && <p className="px-4 py-8 text-sm text-hc-n-600">No hay pedidos pendientes.</p>}
          <ul>
            {filas.slice(0, visibles).map((fila, indice) => {
              const vista = filaPedidoCola(fila)
              const id = idSeguro(fila)
              return (
                <li key={texto(fila.id, String(indice))} className="grid gap-1 border-t border-hc-n-200 px-4 py-3 sm:grid-cols-[1fr_8rem_7rem]">
                  <div>
                    {id ? (
                      <Link className="font-semibold text-hc-blue-600" to={`/plataforma/pedidos/${id}`}>{vista.titulo}</Link>
                    ) : (
                      <span className="font-semibold text-hc-n-900">{vista.titulo}</span>
                    )}
                    <p className="text-xs text-hc-n-600">{vista.fecha}</p>
                  </div>
                  <p className="text-sm font-semibold text-hc-blue-600">{vista.estado}</p>
                  <p className="text-sm tabular-nums">{vista.monto}</p>
                </li>
              )
            })}
          </ul>
          {estado === 'listo' && filas.length > 0 && (
            <div className="flex flex-wrap items-center justify-between gap-3 border-t border-hc-n-200 px-4 py-3">
              <p className="text-sm text-hc-n-600">Mostrando {Math.min(visibles, filas.length)} de {filas.length}</p>
              {visibles < filas.length && (
                <button type="button" className={BOTON_SECUNDARIO} onClick={() => setVisibles((n) => n + 12)}>Ver más</button>
              )}
            </div>
          )}
        </section>
        <div className="flex flex-col gap-4">
          {estado === 'carga' ? (
            <Carga />
          ) : estado === 'listo' ? (
            <GraficaFilas
              titulo="Por estado"
              detalle="Cuántos pedidos de la cola están en cada estado."
              serie={porEstado.length > 0 ? porEstado : [{ etiqueta: 'Sin cola', valor: 0 }]}
            />
          ) : null}
          {semanaSerie.estado === 'carga' ? (
            <Carga />
          ) : semanaSerie.estado === 'sinDato' ? (
            <Aviso>No se pudieron leer las visitas de la semana.</Aviso>
          ) : (
            <GraficaBarras
              titulo="La semana"
              detalle="Sesiones que avanzaron. Fuente: embudo de 7 días."
              serie={semanaSerie.serie}
            />
          )}
          <Link to="/plataforma/control" className="text-sm font-semibold text-hc-blue-600">Ver días y horas en Control</Link>
        </div>
      </div>
    </div>
  )
}

function Resumen({ etiqueta, valor }: { etiqueta: string; valor: string }) {
  return (
    <section className="rounded-[14px] border border-hc-n-200 bg-hc-surface p-4">
      <p className="text-xs font-semibold uppercase tracking-wide text-hc-n-600">{etiqueta}</p>
      <p className="mt-1 font-display text-[28px] font-extrabold leading-8">{valor}</p>
    </section>
  )
}

function contarPor(filas: Fila[], ...campos: string[]) {
  const mapa = new Map<string, number>()
  for (const fila of filas) {
    const crudo = campos.map((campo) => texto(fila[campo])).find(Boolean)
    const etiqueta = crudo ? estadoPedido(crudo) : 'Sin estado'
    mapa.set(etiqueta, (mapa.get(etiqueta) ?? 0) + 1)
  }
  return [...mapa.entries()].map(([etiqueta, valor]) => ({ etiqueta, valor }))
}
