import { useEffect, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { consolaService } from './consola'
import { filasDe, texto } from './normalizar'
import { lineaPedido, vistaFicha, type Cargado } from './fichaComprador'
import { Aviso, BOTON_SECUNDARIO, Carga, TARJETA } from './piezas'

export default function CompradorPlataforma() {
  const { id = '' } = useParams()
  const { t } = useTranslation()
  const [cargado, setCargado] = useState<Cargado | null>(null)
  const [intento, setIntento] = useState(0)

  useEffect(() => {
    if (!id) { setCargado(null); return }
    let vigente = true
    setCargado({ id, estado: 'carga', filas: [] })
    consolaService.comprador(id)
      .then((respuesta) => { if (vigente) setCargado({ id, estado: 'listo', filas: filasDe(respuesta.data) }) })
      .catch(() => { if (vigente) setCargado({ id, estado: 'error', filas: [] }) })
    return () => { vigente = false }
  }, [id, intento])

  const vista = vistaFicha(id, cargado)

  return (
    <div className="flex flex-col gap-4">
      <h1 className="font-display text-[28px] font-extrabold leading-8">Comprador</h1>
      <p className="text-sm text-hc-n-600">Pedidos en los que HotClick contesta, con la tienda de cada uno.</p>
      {vista.vista === 'carga' && <Carga />}
      {vista.vista === 'error' && (
        <div className="flex flex-col items-start gap-2">
          <Aviso>No se pudo abrir la ficha del comprador.</Aviso>
          {id && (
            <button type="button" className={`${BOTON_SECUNDARIO} w-fit`} onClick={() => setIntento((n) => n + 1)}>
              {t('common.retry')}
            </button>
          )}
        </div>
      )}
      {vista.vista === 'vacio' && <Aviso>Este comprador no tiene pedidos.</Aviso>}
      {vista.vista === 'lista' && (
        <ul className="flex flex-col gap-2">
          {vista.filas.map((fila) => (
            <li key={texto(fila.id)} className={TARJETA}>
              <Link
                className="inline-flex min-h-11 items-center font-semibold text-hc-blue-600"
                to={`/plataforma/pedidos/${texto(fila.id)}`}
              >
                {texto(fila.numero, 'Pedido')}
              </Link>
              <p className="mt-1 text-sm text-hc-n-600">{lineaPedido(fila)}</p>
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}
