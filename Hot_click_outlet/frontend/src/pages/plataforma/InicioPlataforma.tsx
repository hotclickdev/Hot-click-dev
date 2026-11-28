import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { GraficaBarras, GraficaFilas } from './graficas'
import { cifra, estadoNegocio, textoPlan } from './textos'
import { campoLista, idSeguro, texto, type Fila } from './normalizar'
import { consolaService, objetoDe } from './consola'
import {
  Aviso, Carga, Chip, Encabezado, FilaSalud, ListaSalud, Metrica, Resumen,
  TABLA, TABLA_CAJA, TD, TH, TITULO, type NivelSalud,
} from './piezas'
import { usePulso } from './usePulso'

export default function InicioPlataforma() {
  const [dias, setDias] = useState<7 | 30>(7)
  const pulso = usePulso(dias)
  const serie = [
    { etiqueta: 'Visitas', valor: pulso?.visitas ?? 0 },
    { etiqueta: 'Producto', valor: pulso?.producto ?? 0 },
    { etiqueta: 'Carrito', valor: pulso?.carrito ?? 0 },
    { etiqueta: 'Pago', valor: pulso?.pago ?? 0 },
  ]

  return (
    <div className="flex flex-col gap-3.5">
      <Encabezado
        titulo="Inicio"
        detalle="Qué se movió en HotClick y qué pide una decisión."
        extra={(
          <div role="group" aria-label="Periodo" className="inline-flex gap-0.5 rounded-[12px] bg-hc-n-100 p-1">
            {([7, 30] as const).map((opcion) => (
              <button
                key={opcion}
                type="button"
                aria-pressed={dias === opcion}
                onClick={() => setDias(opcion)}
                className={`min-h-9 rounded-[9px] px-3 text-sm font-semibold focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-hc-blue-600 ${dias === opcion ? 'bg-hc-surface text-hc-blue-600 shadow-[var(--hc-consola-sombra)]' : 'text-hc-n-600 hover:text-hc-n-900'}`}
              >
                Últimos {opcion} días
              </button>
            ))}
          </div>
        )}
      />

      <Resumen etiqueta="Resumen del periodo">
        <Metrica etiqueta="Visitas" valor={cifra(pulso?.visitas)} nota="Sesiones de la plataforma" />
        <Metrica etiqueta="Vieron un producto" valor={cifra(pulso?.producto)} nota="No es la visita de un producto" />
        <Metrica etiqueta="Pedidos pendientes" valor={cifra(pulso?.pedidos)} nota="Pagados o por confirmar" tono={(pulso?.pedidos ?? 0) > 0 ? 'baja' : 'neutro'} />
        <Metrica etiqueta="Negocios en marcha" valor={cifra(pulso?.activos)} nota={`${cifra(pulso?.revision)} en revisión`} tono="sube" />
      </Resumen>

      <div className="grid items-start gap-3.5 xl:grid-cols-[minmax(0,1.4fr)_minmax(280px,0.8fr)]">
        <div className="flex min-w-0 flex-col gap-3.5">
          <div className="grid items-stretch gap-3.5 lg:grid-cols-2">
            <GraficaBarras
              titulo="Embudo del periodo"
              detalle={`Sesiones en ${dias} días por paso.`}
              serie={serie}
            />
            <GraficaFilas
              titulo="Dónde se cae"
              detalle="Misma fuente, para ver el salto entre pasos."
              serie={[
                { etiqueta: 'Visitas', valor: pulso?.visitas ?? 0 },
                { etiqueta: 'Producto', valor: pulso?.producto ?? 0, tono: 'azul' },
                { etiqueta: 'Carrito', valor: pulso?.carrito ?? 0, tono: 'rojo' },
                { etiqueta: 'Pedidos pagados', valor: pulso?.pago ?? 0, tono: 'verde' },
              ]}
            />
          </div>

          <section className="flex min-w-0 flex-col gap-2">
            <div className="flex items-center justify-between gap-3">
              <h2 className="font-display text-xl font-bold text-hc-n-900">Tiendas</h2>
              <Link to="/plataforma/negocios" className="rounded text-sm font-semibold text-hc-blue-600 hover:underline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-hc-blue-600">Ver todas</Link>
            </div>
            {pulso && pulso.tiendas.length === 0
              ? <Aviso>Todavía no hay tiendas en esta lista.</Aviso>
              : (
                <div className={TABLA_CAJA}>
                  <table className={TABLA}>
                    <thead>
                      <tr><th scope="col" className={TH}>Negocio</th><th scope="col" className={TH}>Plan</th><th scope="col" className={TH}>Estado</th></tr>
                    </thead>
                    <tbody>
                      {(pulso?.tiendas ?? []).slice(0, 6).map((fila) => {
                        const id = idSeguro(fila)
                        if (!id) return null
                        const estado = estadoNegocio(texto(fila.estadoEmpresa))
                        return (
                          <tr key={id} className="transition-colors last:[&>td]:border-b-0 hover:bg-hc-blue-50">
                            <td className={TD}>
                              <Link to={`/plataforma/negocios/${id}`} className="font-semibold text-hc-n-900 hover:text-hc-blue-600 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-hc-blue-600">
                                {texto(fila.nombreComercial, texto(fila.nombreEmpresa, 'Negocio'))}
                              </Link>
                            </td>
                            <td className={`${TD} text-hc-n-600`}>{textoPlan(texto(fila.plan, texto(fila.planSaas, '—')))}</td>
                            <td className={TD}><Chip tono={estado.tono}>{estado.texto}</Chip></td>
                          </tr>
                        )
                      })}
                    </tbody>
                  </table>
                </div>
              )}
          </section>
        </div>

        <aside className="flex min-w-0 flex-col gap-3.5">
          <ListaSalud titulo="Para decidir hoy">
            <FilaSalud nombre="En revisión" detalle="Negocios esperando aprobación" nivel={nivelDe(pulso?.revision, 'alerta')} estado={cifra(pulso?.revision)} />
            <FilaSalud nombre="Suspendidos" detalle="Suspendidos, inactivos o rechazados" nivel={nivelDe(pulso?.suspendidos, 'mal')} estado={cifra(pulso?.suspendidos)} />
            <FilaSalud nombre="Alertas abiertas" detalle="Seguridad, sin resolver" nivel={nivelDe(pulso?.alertas, 'mal')} estado={cifra(pulso?.alertas)} />
          </ListaSalud>
          <Reloj />
          <section className="rounded-[14px] border border-hc-n-200 bg-hc-surface p-4">
            <h2 className={TITULO}>Movimiento</h2>
            <ul className="mt-2 grid">
              {(pulso?.actividad ?? []).map((linea) => (
                <li key={linea} className="border-t border-hc-n-200 py-2 text-sm text-hc-n-900 first:border-t-0">{linea}</li>
              ))}
              {pulso && pulso.actividad.length === 0 && <li className="py-2 text-sm text-hc-n-600">Sin movimientos recientes.</li>}
            </ul>
          </section>
        </aside>
      </div>
    </div>
  )
}

function nivelDe(valor: number | null | undefined, siHay: NivelSalud): NivelSalud {
  if (valor == null) return 'apagado'
  return valor > 0 ? siHay : 'ok'
}

function Reloj() {
  const [filas, setFilas] = useState<Fila[]>([])
  const [estado, setEstado] = useState<'carga' | 'listo' | 'error'>('carga')
  useEffect(() => {
    consolaService.reloj()
      .then((respuesta) => { setFilas(campoLista(objetoDe(respuesta.data), 'filas')); setEstado('listo') })
      .catch((err: unknown) => { console.error(err); setEstado('error') })
  }, [])
  if (estado === 'carga') return <Carga />
  if (estado === 'error') return <Aviso>No se pudo leer el reloj.</Aviso>
  return (
    <ListaSalud titulo="Reloj">
      <li className="pt-2.5 text-sm text-hc-n-600">Pedido pagado sin movimiento desde hace un día hábil.</li>
      {filas.length === 0 && <FilaSalud nombre="Nada vencido" detalle="Todos los pedidos se movieron a tiempo" nivel="ok" estado="Al día" />}
      {filas.map((fila) => (
        <FilaSalud
          key={texto(fila.id)}
          nombre={(
            <Link className="text-hc-blue-600 hover:underline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-hc-blue-600" to={`/plataforma/pedidos/${texto(fila.id)}`}>
              {texto(fila.numero, 'Pedido')}
            </Link>
          )}
          detalle={`${texto(fila.empresaNombre, 'Tienda')} · ${texto(fila.fecha, '')}`}
          nivel="mal"
          estado="Atorado"
        />
      ))}
    </ListaSalud>
  )
}
