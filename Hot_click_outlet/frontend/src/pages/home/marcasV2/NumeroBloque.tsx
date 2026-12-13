/** Número de encabezado de cada bloque de la pestaña Marcas (1 Colecciones, 2 asistente…), como en el prototipo. */
export function NumeroBloque({ n }: Readonly<{ n: number }>) {
  return (
    <span aria-hidden="true" className="flex size-6 shrink-0 items-center justify-center rounded-full bg-hc-n-900 text-[12px] font-bold text-hc-n-0">{n}</span>
  )
}
