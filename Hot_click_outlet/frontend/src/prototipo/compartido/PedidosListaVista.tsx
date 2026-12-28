import { useId, useMemo, useState, type ReactNode } from 'react'
import { Link } from 'react-router-dom'
import { formatoColon } from '@/theme/formatoColon'
import { Chip } from './ui'
import EntradaPagina from './motion/EntradaPagina'
import EstadoVacioConversacional from './motion/EstadoVacioConversacional'
import { ItemListaStagger, ListaStagger } from './motion/ListaStagger'
import ListadoFeedback from './ListadoFeedback'
import type { PedidoMock } from './mock'
import { useTranslation } from 'react-i18next'
import {
  FILTROS_PEDIDOS,
  filtrarPedidos,
  estiloEstadoPedidoLista,
  etiquetaEstadoPedido,
  etiquetaFiltroPedidos,
  necesitaAccionPedido,
} from './pedidosListaHelpers'
import {
  type FiltroFecha,
  SIN_FILTRO_FECHA,
  agruparPorDia,
  fechaCortaDia,
  fechaLargaDia,
  filtrarPorFecha,
  filtroFechaInicial,
  hayFiltroFecha,
  hoyCR,
  horaPedido,
  partesFechaCR,
  rangoDeFiltro,
  resumirPedidos,
  tipoDeDia,
} from './pedidosFechas'
import PedidosFiltroFecha from './PedidosFiltroFecha'
import { textoFiltroFecha } from './textoFiltroFecha'
import { etiquetaOrigenPedido } from './ventaLlegada'
import PasoSiguientePedido from './PasoSiguientePedido'
import { FILTROS_ETAPA, contarPorEtapa, filtrarPorEtapa, modoEntrega, puedePedirHotclick, type EtapaEntrega, type FiltroEtapa } from './entregasPasos'
import { entregasPasosActivo } from '@/config/featureFlags'

export type PedidosListaVariante = 'emp' | 'seller'

type Props = Readonly<{
  pedidos: PedidoMock[]
  cargando: boolean
  error: string | null
  hrefPedido: (id: string) => string
  encabezado: ReactNode
  variante?: PedidosListaVariante
  mostrarSucursal?: 'negocioPlus' | 'siExiste' | 'nunca'
  /** Vuelve a pedir los pedidos al servidor (tras tocar el botón de un pedido en «Entregas»). */
  onRecargar?: () => void
  /** Ruta de «HotClick lo lleva»; con ella cada pedido ofrece pedirlo con sus datos ya llenos. */
  hrefHotclick?: (id: string) => string
}>

/** El backend baja a lo sumo 1000 pedidos (los más recientes); si llegan 1000 puede haber más. */
const TOPE_DESCARGA = 1000

/**
 * Vista compartida listado Pedidos — chrome lo aporta Emp / Seller.
 * Filtros de estado y de fecha (hora de Costa Rica) se combinan sobre los pedidos ya descargados.
 */
export default function PedidosListaVista({
  pedidos,
  cargando,
  error,
  hrefPedido,
  encabezado,
  variante = 'seller',
  mostrarSucursal = 'nunca',
  onRecargar,
  hrefHotclick,
}: Props) {
  const { t, i18n } = useTranslation()
  const pasos = entregasPasosActivo()
  const idioma = i18n.language
  const [filtro, setFiltro] = useState<string>('Todos')
  // null = el negocio aún no tocó la fecha: rige el valor inicial según cuántos pedidos hay.
  const [fechaElegida, setFechaElegida] = useState<FiltroFecha | null>(null)
  const fecha = fechaElegida ?? filtroFechaInicial(pedidos.length)
  const hoy = hoyCR()
  const rango = rangoDeFiltro(fecha, hoy)
  const conFiltroFecha = hayFiltroFecha(fecha)
  const { desde, hasta } = rango
  const visibles = useMemo(
    () => filtrarPorFecha(pasos ? filtrarPorEtapa(pedidos, filtro as FiltroEtapa) : filtrarPedidos(pedidos, filtro), { desde, hasta }),
    [pedidos, filtro, desde, hasta, pasos],
  )
  const porEtapa = useMemo(() => contarPorEtapa(filtrarPorFecha(pedidos, { desde, hasta })), [pedidos, desde, hasta])
  const etiquetaFiltro = (item: string): string => {
    if (!pasos) return etiquetaFiltroPedidos(item as (typeof FILTROS_PEDIDOS)[number], t)
    if (item === 'Todos') return t('pedidosVendedor.filtro.todos')
    if (item === 'cancelado') return t('pedidosVendedor.filtro.cancelados')
    return `${t(`entregas.etapa.${item}`)} (${porEtapa[item as EtapaEntrega]})`
  }
  const grupos = useMemo(() => agruparPorDia(visibles), [visibles])
  const resumen = useMemo(() => resumirPedidos(visibles), [visibles])
  const emp = variante === 'emp'
  const mainClass = emp
    ? 'flex flex-col gap-[18px] px-5 pb-10 pt-8 md:max-w-[960px] md:px-16 md:py-12'
    : 'px-5 pb-8 pt-[60px] md:px-12 md:py-12 md:pt-12'
  const listaClass = emp ? 'flex flex-col gap-[18px]' : 'space-y-3 md:max-w-[960px]'
  const quitarFecha = () => setFechaElegida(SIN_FILTRO_FECHA)
  const quitarTodos = () => {
    setFiltro('Todos')
    quitarFecha()
  }
  const etiquetas: { clave: string; texto: string; quitar: () => void }[] = []
  if (filtro !== 'Todos') {
    etiquetas.push({ clave: 'estado', texto: etiquetaFiltro(filtro), quitar: () => setFiltro('Todos') })
  }
  if (conFiltroFecha) {
    etiquetas.push({ clave: 'fecha', texto: textoFiltroFecha(fecha, idioma, t), quitar: quitarFecha })
  }

  return (
    <main className={mainClass}>
      <EntradaPagina className={emp ? 'flex flex-col gap-[18px]' : undefined}>
        {encabezado}
        <div className={emp ? 'flex flex-col gap-3' : 'mb-4 flex flex-col gap-3'} data-mm="seller-filtro-pedidos">
          <div
            className="flex gap-2 overflow-x-auto"
            role="group"
            aria-label={t('pedidosVendedor.filtros.grupoEstado')}
          >
            {(pasos ? FILTROS_ETAPA : FILTROS_PEDIDOS).map((item) => (
              <Chip key={item} activo={filtro === item} onClick={() => setFiltro(item)}>
                {etiquetaFiltro(item)}
              </Chip>
            ))}
          </div>
          <PedidosFiltroFecha filtro={fecha} onChange={setFechaElegida} hoy={hoy} />
          {etiquetas.length > 0 ? (
            <ul className="flex flex-wrap gap-2" aria-label={t('pedidosVendedor.filtros.activos')}>
              {etiquetas.map((e) => (
                <li key={e.clave}>
                  <button
                    type="button"
                    onClick={e.quitar}
                    aria-label={t('pedidosVendedor.filtros.quitarDe', { filtro: e.texto })}
                    className="inline-flex min-h-8 items-center gap-1.5 rounded-full border border-hc-border bg-hc-surface-2 px-3 text-[11px] font-medium text-hc-text"
                  >
                    {e.texto}
                    <span aria-hidden="true">✕</span>
                  </button>
                </li>
              ))}
            </ul>
          ) : null}
        </div>
        {!cargando && !error && pedidos.length > 0 ? (
          <ResumenRango resumen={resumen} limite={pedidos.length >= TOPE_DESCARGA} />
        ) : null}
        <div data-mm="seller-lista-pedidos">
          <ListadoFeedback
            cargando={cargando}
            error={error}
            cantidad={pedidos.length}
            skeletonVariante="tarjeta"
            skeletonLabel="Cargando pedidos"
            className={listaClass}
            empty={(
              <EstadoVacioConversacional
                titulo="Todavía no tenés pedidos"
                mensaje="Cuando alguien compre en tu tienda, vas a ver el estado acá."
              />
            )}
          >
            {visibles.length === 0 ? (
              <EstadoVacioConversacional
                titulo={conFiltroFecha ? t('pedidosVendedor.vacio.titulo') : t('pedidosVendedor.vacio.tituloEstado')}
                mensaje={conFiltroFecha ? t('pedidosVendedor.vacio.mensaje') : t('pedidosVendedor.vacio.mensajeEstado')}
                accion={(
                  <div className="flex flex-wrap justify-center gap-2">
                    {conFiltroFecha ? (
                      <button
                        type="button"
                        onClick={quitarFecha}
                        className="min-h-10 rounded-full bg-hc-primary-boton px-4 text-sm font-medium text-white"
                      >
                        {t('pedidosVendedor.vacio.quitarFecha')}
                      </button>
                    ) : null}
                    {etiquetas.length > 0 ? (
                      <button
                        type="button"
                        onClick={quitarTodos}
                        className="min-h-10 rounded-full border border-hc-border bg-hc-surface px-4 text-sm font-medium text-hc-text"
                      >
                        {t('pedidosVendedor.vacio.verTodos')}
                      </button>
                    ) : null}
                  </div>
                )}
              />
            ) : (
              <div className="flex flex-col gap-5">
                {grupos.map((grupo) => (
                  <GrupoDiaPedidos key={grupo.dia ?? 'sin-fecha'} dia={grupo.dia} hoy={hoy} resumen={grupo.resumen}>
                    <ListaStagger className={listaClass}>
                      {grupo.pedidos.map((pedido) => (
                        <ItemListaStagger key={pedido.id}>
                          <TarjetaPedido
                            pedido={pedido}
                            to={hrefPedido(pedido.id)}
                            emp={emp}
                            mostrarSucursal={mostrarSucursal}
                            pasos={pasos}
                            onRecargar={onRecargar}
                            hrefHotclick={hrefHotclick}
                          />
                        </ItemListaStagger>
                      ))}
                    </ListaStagger>
                  </GrupoDiaPedidos>
                ))}
              </div>
            )}
          </ListadoFeedback>
        </div>
      </EntradaPagina>
    </main>
  )
}

function ResumenRango({ resumen, limite }: Readonly<{ resumen: ReturnType<typeof resumirPedidos>; limite: boolean }>) {
  const { t } = useTranslation()
  return (
    <div role="status" className="flex flex-col gap-0.5">
      <p className="text-sm font-semibold text-hc-text">
        {t('pedidosVendedor.resumen.linea', { count: resumen.cantidad, total: formatoColon(resumen.vendido) })}
        {resumen.porCobrarCantidad > 0 ? (
          <span className="ml-2 text-xs font-normal text-hc-muted">
            {t('pedidosVendedor.resumen.porCobrar', {
              count: resumen.porCobrarCantidad,
              total: formatoColon(resumen.porCobrar),
            })}
          </span>
        ) : null}
      </p>
      <p className="text-[11px] text-hc-muted">{t('pedidosVendedor.resumen.ayuda')}</p>
      {limite ? <p className="text-[11px] text-hc-warning">{t('pedidosVendedor.resumen.limite')}</p> : null}
    </div>
  )
}

function GrupoDiaPedidos({
  dia,
  hoy,
  resumen,
  children,
}: Readonly<{ dia: string | null; hoy: string; resumen: ReturnType<typeof resumirPedidos>; children: ReactNode }>) {
  const { t, i18n } = useTranslation()
  const idTitulo = useId()
  let titulo = t('pedidosVendedor.dia.sinFecha')
  if (dia) {
    const larga = fechaLargaDia(dia, i18n.language)
    const tipo = tipoDeDia(dia, hoy)
    titulo = tipo === 'otro' ? larga : `${t(`pedidosVendedor.dia.${tipo}`)}, ${larga}`
  }
  return (
    <section aria-labelledby={idTitulo} className="flex flex-col gap-2">
      <h3
        id={idTitulo}
        className="flex flex-wrap items-baseline justify-between gap-x-3 border-b border-hc-border pb-1.5 text-xs font-semibold text-hc-muted"
      >
        <span className="first-letter:uppercase">{titulo}</span>
        <span className="font-normal">
          {t('pedidosVendedor.dia.pedidos', { count: resumen.cantidad })} · {formatoColon(resumen.vendido)}
        </span>
      </h3>
      {children}
    </section>
  )
}

function TarjetaPedido({
  pedido,
  to,
  emp,
  mostrarSucursal,
  pasos,
  onRecargar,
  hrefHotclick,
}: {
  pedido: PedidoMock
  to: string
  emp: boolean
  mostrarSucursal: Props['mostrarSucursal']
  pasos: boolean
  onRecargar?: () => void
  hrefHotclick?: (id: string) => string
}) {
  const { t, i18n } = useTranslation()
  const sucursalLinea = lineaSucursal(pedido.sucursal, mostrarSucursal)
  const partes = partesFechaCR(pedido.fecha)
  const hora = horaPedido(pedido.fecha, i18n.language)
  const textoFecha = partes
    ? [fechaCortaDia(partes.dia, i18n.language, false), hora].filter(Boolean).join(' · ')
    : null
  const accion = necesitaAccionPedido(pedido)
  const caja = emp
    ? 'flex flex-col gap-1.5 rounded-[14px] border border-hc-border bg-hc-surface p-3.5'
    : 'flex flex-col gap-1.5 rounded-xl border border-hc-border bg-hc-surface p-3.5'
  const estiloBorde = accion ? { borderLeftWidth: 4, borderLeftColor: 'var(--hc-warning)' } : undefined
  // Con «Entregas» el botón del paso va dentro de la tarjeta: no puede ir dentro del enlace, así que la caja es el envoltorio.
  const contenido = (
    <>
      <div className="flex min-w-0 flex-1 flex-col gap-1">
        <div className="flex flex-wrap items-baseline gap-x-2">
          <p className={emp ? 'text-[13px] font-bold' : 'text-sm font-medium'}>
            {t('pedidosVendedor.tarjeta.pedido', { id: pedido.id })}
          </p>
          {textoFecha ? (
            <time dateTime={pedido.fecha} className="text-[11px] text-hc-muted">
              {textoFecha}
            </time>
          ) : null}
        </div>
        <p className="text-xs text-hc-muted">{pedido.cliente}</p>
        <p className="text-[11px] text-hc-blue-600">
          {t('pedidosVendedor.tarjeta.llegoPor', { origen: etiquetaOrigenPedido(pedido.origen) })}
        </p>
        {modoEntrega(pedido) === 'retiro' ? (
          <p className="text-[11px] font-medium text-hc-muted">{t('retiroTienda.titulo')}</p>
        ) : pasos && pedido.estado !== 'Cancelado' ? (
          <p className="text-[11px] font-medium text-hc-muted">{t(`entregas.modo.${modoEntrega(pedido)}`)}</p>
        ) : null}
        {sucursalLinea ? <p className="text-xs text-hc-muted">{sucursalLinea}</p> : null}
      </div>
      <div className="flex items-center justify-between gap-3 md:flex-col md:items-end">
        <span
          className="rounded-full px-2.5 py-1 text-[11px] font-medium"
          style={estiloEstadoPedidoLista(pedido)}
        >
          {etiquetaEstadoPedido(pedido, t)}
        </span>
        <p
          className={
            'text-sm font-bold text-hc-primary-text'
            + (pedido.estado === 'Cancelado' ? ' font-medium line-through opacity-70' : '')
          }
        >
          {formatoColon(pedido.total)}
        </p>
      </div>
    </>
  )
  if (!pasos) {
    return (
      <Link to={to} className={`${caja} md:flex-row md:items-center md:gap-5`} style={estiloBorde}>
        {contenido}
      </Link>
    )
  }
  return (
    <div className={caja} style={estiloBorde}>
      <Link to={to} className="flex flex-col gap-1.5 md:flex-row md:items-center md:gap-5">
        {contenido}
      </Link>
      <PasoSiguientePedido
        pedido={pedido}
        onHecho={() => onRecargar?.()}
        hrefHotclick={hrefHotclick && puedePedirHotclick(pedido) ? hrefHotclick(pedido.id) : undefined}
      />
    </div>
  )
}

function lineaSucursal(
  sucursal: string | undefined,
  modo: Props['mostrarSucursal'],
): string | null {
  if (modo === 'nunca') return null
  if (modo === 'negocioPlus') return `Sucursal: ${sucursal ?? '—'}`
  if (!sucursal) return null
  return `Sucursal: ${sucursal}`
}
