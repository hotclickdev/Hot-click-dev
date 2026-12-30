import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { Link, useParams, useSearchParams } from 'react-router-dom'
import { adminService } from '@/services/orderService'
import { fiscalService } from '@/services/fiscalService'
import useAuthStore from '@/store/authStore'
import { filtrarNegocios, idSeguro, texto, type Fila } from './normalizar'
import { FichaTienda } from './FichaTienda'
import TiendaRapidaPanel from './TiendaRapidaPanel'
import { Aviso, BOTON_PRIMARIO, Carga, Chip, Encabezado, Segmento, TITULO } from './piezas'
import { estadoNegocio, textoPlan } from './textos'
import { useCola } from './useCola'
import { avisoLista, leerFiscal, textoFiscal, type EstadoFiscal, type FiscalInfo } from './negociosFiscal'
import { ETIQUETA_DESTACADO, contarDestacados, filtrarPorDestacado, textoOrden } from './destacados'

const FILTROS = [
  { id: 'todos', label: 'Todos' },
  { id: 'pendientes', label: 'Pendientes' },
  { id: 'suspendidos', label: 'Suspendidos' },
]

export default function NegociosPlataforma() {
  const { id } = useParams()
  const [rapida, setRapida] = useState(false)
  const [marca, setMarca] = useState(0)
  useEffect(() => { setRapida(false) }, [id])
  if (id && !/^[1-9]\d*$/.test(id)) return <Aviso>Ese negocio no existe.</Aviso>
  return (
    <div className="grid items-start gap-4 lg:grid-cols-[minmax(260px,340px)_minmax(0,1fr)]">
        <ListaNegocios activo={id} marca={marca} onRapida={() => setRapida(true)} alVolverATienda={() => setRapida(false)} />
      <section className="min-w-0">
        {rapida
          ? <TiendaRapidaPanel onCerrar={() => setRapida(false)} />
          : id
          ? <FichaTienda id={id} alCambiar={() => setMarca((valor) => valor + 1)} />
          : (
            <div className="grid gap-3 rounded-[14px] border border-dashed border-hc-n-200 p-6 text-center">
              <h2 className={TITULO}>Elegí una tienda de la lista</h2>
              <p className="mx-auto max-w-md text-sm text-hc-n-600">Acá se abre la ficha: el plan, el stock, los pedidos y la sanción.</p>
              <ul className="mx-auto grid max-w-md gap-1 text-left text-sm text-hc-n-600">
                <li><b className="text-hc-n-900">Qué se mira:</b> productos con stock, último pedido y si la membresía está al día.</li>
                <li><b className="text-hc-n-900">Historial:</b> el cambio de nombre, de precio y de stock queda con la hora, para saber si lo hizo el vendedor o vos.</li>
              </ul>
            </div>
          )}
      </section>
    </div>
  )
}

function ListaNegocios({ activo, marca, onRapida, alVolverATienda }: { activo?: string; marca: number; onRapida: () => void; alVolverATienda: () => void }) {
  const [params] = useSearchParams()
  const [filtro, setFiltro] = useState('todos')
  const [filtroDestacado, setFiltroDestacado] = useState('todos')
  const consulta = params.get('q') ?? ''
  // Base fiscal: negocios con inscripción por verificar (solo ADMIN); los que Hacienda confirmó van primero.
  const esAdmin = useAuthStore((s) => s.userRole) === 'ADMIN'
  const [soloFiscal, setSoloFiscal] = useState(false)
  const [fiscalPend, setFiscalPend] = useState<Map<string, FiscalInfo>>(new Map())
  const [fiscalEstado, setFiscalEstado] = useState<EstadoFiscal>('carga')
  const viva = useRef(true)
  useEffect(() => {
    viva.current = true
    return () => { viva.current = false }
  }, [])
  const peticion = useRef(0)
  const recargarFiscal = useCallback(() => {
    if (!esAdmin) return
    const numero = ++peticion.current
    setFiscalEstado('carga')
    fiscalService.pendientes()
      .then(({ data }) => {
        if (!viva.current || numero !== peticion.current) return
        setFiscalPend(leerFiscal(data))
        setFiscalEstado('listo')
      })
      .catch((err: unknown) => {
        console.error(err)
        if (!viva.current || numero !== peticion.current) return
        setFiscalEstado('error')
      })
  }, [esAdmin])
  const { filas, estado, mensaje, recargar } = useCola('negocios', () => adminService.getEmpresas())
  useEffect(() => {
    if (marca === 0) return
    recargar({ silencio: true })
  }, [marca, recargar])
  useEffect(() => {
    recargarFiscal()
  }, [marca, recargarFiscal])
  const porEstado = useMemo(() => filtrarNegocios(filas, filtro, consulta), [filas, filtro, consulta])
  const conteo = useMemo(() => contarDestacados(porEstado), [porEstado])
  const visibles = useMemo(() => {
    const base = filtrarPorDestacado(porEstado, filtroDestacado)
    if (!soloFiscal) return base
    const orden = (f: Fila) => (fiscalPend.get(idSeguro(f) ?? '')?.verif === 'COINCIDE' ? 0 : 1)
    return base.filter((f) => fiscalPend.has(idSeguro(f) ?? '')).sort((a, b) => orden(a) - orden(b))
  }, [porEstado, filtroDestacado, soloFiscal, fiscalPend])
  const aviso = avisoLista({ estadoLista: estado, estadoFiscal: fiscalEstado, soloFiscal, visibles: visibles.length, consulta })

  return (
    <div className="flex min-w-0 flex-col gap-3">
      <Encabezado
        titulo="Tiendas"
        detalle="Plan, estado y catálogo. La ficha se abre al lado."
        extra={<button type="button" className={BOTON_PRIMARIO} onClick={onRapida}>Crear tienda rápida</button>}
      />
      <Segmento opciones={FILTROS} valor={filtro} onChange={setFiltro} etiqueta="Filtrar por estado" />
      <div role="group" aria-label="Filtrar por destacado" className="flex flex-wrap gap-1.5">
        {([['todos', 'Todos'], ['destacados', 'Destacados'], ['sin-destacar', 'Sin destacar']] as const).map(([valor, etiqueta]) => (
          <button key={valor} type="button" aria-pressed={filtroDestacado === valor} onClick={() => setFiltroDestacado(valor)}
            className={`${PASTILLA} ${filtroDestacado === valor ? PASTILLA_ACTIVA : PASTILLA_INACTIVA}`}>
            {etiqueta} · {conteo[valor]}
          </button>
        ))}
        {esAdmin && (
          <button type="button" aria-pressed={soloFiscal} onClick={() => setSoloFiscal((v) => !v)}
            className={`${PASTILLA} ${soloFiscal ? PASTILLA_ACTIVA : PASTILLA_INACTIVA}`}>
            Fiscal por verificar · {textoFiscal(fiscalEstado, fiscalPend.size)}
          </button>
        )}
      </div>
      {fiscalEstado === 'error' && (
        <div role="alert" className="flex flex-wrap items-center gap-2 text-sm text-hc-n-600">
          <span>No pudimos cargar lo fiscal.</span>
          <button type="button" className="inline-flex min-h-11 items-center rounded-full border border-hc-n-200 bg-hc-surface px-3 text-[13px] font-semibold hover:border-hc-n-400 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-hc-blue-600 sm:min-h-9" onClick={recargarFiscal}>
            Reintentar
          </button>
        </div>
      )}
      {aviso === 'carga' && <Carga />}
      {aviso === 'fiscal' && fiscalEstado === 'carga' && <Carga />}
      {aviso === 'error' && (
        <Aviso>
          {mensaje}{' '}
          <button type="button" className="font-semibold text-hc-blue-600 underline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-hc-blue-600" onClick={() => recargar()}>
            Reintentar
          </button>
        </Aviso>
      )}
      {aviso === 'vacio-busqueda' && <Aviso>No hay tiendas que coincidan con tu búsqueda.</Aviso>}
      {aviso === 'vacio' && <Aviso>Nada en este filtro.</Aviso>}
      {visibles.length > 0 && (
        <ul className="overflow-hidden rounded-[14px] border border-hc-n-200 bg-hc-surface">
          {visibles.map((fila) => {
            const negocioId = idSeguro(fila)
            if (!negocioId) return null
            const elegido = negocioId === activo
            const est = estadoNegocio(texto(fila.estadoEmpresa, '—'))
            const fiscal = fiscalPend.get(negocioId)
            return (
              <li key={negocioId} className="border-t border-hc-n-200 first:border-t-0">
                <Link
                  to={`/plataforma/negocios/${negocioId}`}
                  aria-current={elegido ? 'page' : undefined}
                  onClick={() => { if (elegido) alVolverATienda() }}
                  className={`relative grid min-w-0 gap-1.5 px-3.5 py-3 transition-colors focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-hc-blue-600 ${elegido ? 'bg-hc-blue-50 before:absolute before:inset-y-2 before:left-0 before:w-[3px] before:rounded-r-[3px] before:bg-hc-primary' : 'hover:bg-hc-n-50'}`}
                >
                  <span className="flex min-w-0 items-center justify-between gap-2">
                    <span className="min-w-0 flex-1 truncate font-semibold text-hc-n-900">{texto(fila.nombreComercial, texto(fila.nombreEmpresa, 'Negocio'))}</span>
                    <span className="shrink-0"><Chip tono={est.tono}>{est.texto}</Chip></span>
                  </span>
                  <span className="flex flex-wrap items-center gap-1.5 text-[13px] text-hc-n-600">
                    <span>{textoPlan(texto(fila.plan, texto(fila.planSaas, 'Sin plan')))}</span>
                    <span aria-hidden="true">·</span>
                    <span>{fila.visibilidadPublica === true ? 'Catálogo visible' : 'Catálogo oculto'}</span>
                    {fiscal && <Chip tono={fiscal.verif === 'COINCIDE' ? 'ok' : 'aviso'}>{fiscal.verif === 'COINCIDE' ? 'Fiscal: coincide' : 'Fiscal por verificar'}</Chip>}
                    {fiscal?.duplicada === true && <Chip tono="alerta">Cédula repetida</Chip>}
                    {fila.destacado === true && <Chip tono="azul">{ETIQUETA_DESTACADO}</Chip>}
                    {fila.destacado === true && textoOrden(fila) && <Chip>{`Orden ${textoOrden(fila)}`}</Chip>}
                  </span>
                </Link>
              </li>
            )
          })}
        </ul>
      )}
    </div>
  )
}

const PASTILLA = 'inline-flex min-h-11 items-center rounded-full border px-3 text-[13px] font-semibold focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-hc-blue-600 sm:min-h-9'
const PASTILLA_ACTIVA = 'border-hc-blue-100 bg-hc-blue-50 text-hc-blue-600'
const PASTILLA_INACTIVA = 'border-hc-n-200 bg-hc-surface text-hc-n-600 hover:border-hc-n-400'
