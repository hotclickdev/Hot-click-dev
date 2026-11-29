import { cifra } from './textos'
import { TARJETA, TITULO } from './piezas'

/** Barras verticales del prototipo (`.grafica`): azules y la última en rojo. */
export function GraficaBarras({
  titulo,
  detalle,
  serie,
}: {
  titulo: string
  detalle: string
  serie: Array<{ etiqueta: string; valor: number }>
}) {
  const maximo = Math.max(...serie.map((punto) => punto.valor), 1)
  return (
    <section className={`${TARJETA} flex h-full flex-col`}>
      <h2 className={TITULO}>{titulo}</h2>
      <p className="mt-0.5 text-sm text-hc-n-600">{detalle}</p>
      <ul className="mt-3 grid h-[170px] gap-2" style={{ gridTemplateColumns: `repeat(${serie.length}, minmax(0, 1fr))` }}>
        {serie.map((punto, indice) => (
          <li key={punto.etiqueta} className="flex h-full min-w-0 flex-col items-center gap-1">
            <b className="text-[11px] tabular-nums text-hc-n-900">{cifra(punto.valor)}</b>
            <span className="flex w-full flex-1 items-end justify-center">
              <i
                aria-hidden="true"
                className={`block w-full max-w-[56px] rounded-t-md rounded-b-[2px] ${indice === serie.length - 1 ? 'bg-hc-primary' : 'bg-hc-blue-600'}`}
                style={{ height: punto.valor === 0 ? '2px' : `${Math.max(6, (punto.valor / maximo) * 100)}%` }}
              />
            </span>
            <span className="w-full truncate text-center text-[11px] text-hc-n-600">{punto.etiqueta}</span>
          </li>
        ))}
      </ul>
    </section>
  )
}

/** Barras horizontales del prototipo (`.barra-h`): etiqueta, pista y cifra en una fila. */
export function GraficaFilas({
  titulo,
  detalle,
  serie,
}: {
  titulo: string
  detalle: string
  serie: Array<{ etiqueta: string; valor: number; tono?: 'azul' | 'rojo' | 'verde' }>
}) {
  const maximo = Math.max(...serie.map((punto) => punto.valor), 1)
  return (
    <section className={TARJETA}>
      <h2 className={TITULO}>{titulo}</h2>
      <p className="mt-0.5 text-sm text-hc-n-600">{detalle}</p>
      <ul className="mt-4 grid gap-2.5">
        {serie.map((punto) => (
          <li key={punto.etiqueta} className="grid grid-cols-[minmax(0,1.3fr)_2fr_auto] items-center gap-2.5 text-[13px]">
            <span className="truncate text-hc-n-900">{punto.etiqueta}</span>
            <span aria-hidden="true" className="h-2.5 overflow-hidden rounded-full bg-hc-n-100">
              <i
                className={`block h-full rounded-full ${punto.tono === 'rojo' ? 'bg-hc-primary' : punto.tono === 'verde' ? 'bg-hc-success' : 'bg-hc-blue-600'}`}
                style={{ width: `${Math.max(3, (punto.valor / maximo) * 100)}%` }}
              />
            </span>
            <b className="tabular-nums text-hc-n-900">{cifra(punto.valor)}</b>
          </li>
        ))}
      </ul>
    </section>
  )
}
