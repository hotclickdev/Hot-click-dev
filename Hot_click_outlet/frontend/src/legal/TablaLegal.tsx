import type { ReactNode } from 'react'

type Props = {
  columnas: string[]
  /** La primera celda de cada fila es su encabezado. */
  filas: ReactNode[][]
}

/** Tabla de las páginas legales: en móvil cada fila se apila con el nombre de la columna, sin scroll horizontal. */
export default function TablaLegal({ columnas, filas }: Props) {
  return (
    <table className="mb-3 w-full border-collapse text-left text-[14px] leading-[21px] max-lg:block">
      <thead className="max-lg:sr-only">
        <tr>
          {columnas.map((c) => (
            <th key={c} scope="col" className="border-b border-hc-n-200 py-2 pr-3 align-bottom font-semibold text-hc-n-900">{c}</th>
          ))}
        </tr>
      </thead>
      <tbody className="max-lg:block">
        {filas.map((fila, i) => (
          <tr key={i} className="max-lg:block max-lg:border-b max-lg:border-hc-n-200 max-lg:py-2 max-lg:last:border-b-0">
            {fila.map((celda, j) =>
              j === 0 ? (
                <th key={columnas[j]} scope="row" className="py-2 pr-3 align-top font-semibold text-hc-n-900 max-lg:block max-lg:py-0 lg:border-b lg:border-hc-n-200">
                  {celda}
                </th>
              ) : (
                <td key={columnas[j]} className="py-2 pr-3 align-top max-lg:block max-lg:py-0 lg:border-b lg:border-hc-n-200">
                  <span className="font-semibold lg:hidden">{columnas[j]}: </span>
                  {celda}
                </td>
              ),
            )}
          </tr>
        ))}
      </tbody>
    </table>
  )
}
