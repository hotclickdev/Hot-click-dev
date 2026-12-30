import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { BTN_CONTORNO, BTN_PRIMARIO, TARJETA, TEXTO_ERROR } from '@/features/contenido/estilos'
import { descargarCsv } from './descargas'
import type { Corte, EstadoFila, FilaEnvio } from './lotes'
import TituloPaso from './TituloPaso'
import type { FilaValidada, Problema } from './tipos'

type Props = Readonly<{
  filas: readonly FilaValidada[]
  envio: readonly FilaEnvio[]
  corte: Corte | null
  importando: boolean
  deteniendo: boolean
  rutaProductos: string
  alDetener: () => void
  alContinuar: () => void
  alEmpezar: () => void
}>

const cuantas = (envio: readonly FilaEnvio[], estado: EstadoFila) => envio.filter((f) => f.estado === estado).length

function Conteo({ etiqueta, valor }: Readonly<{ etiqueta: string; valor: number }>) {
  return (
    <div className={TARJETA}>
      <dt className="text-xs text-hc-muted">{etiqueta}</dt>
      <dd className="font-display text-[22px] font-bold text-hc-text">{valor}</dd>
    </div>
  )
}

export default function PasoResultado(props: Props) {
  const { filas, envio, corte, importando, deteniendo, rutaProductos, alDetener, alContinuar, alEmpezar } = props
  const { t } = useTranslation()

  const creadas = cuantas(envio, 'creada')
  const rechazadas = envio.filter((f) => f.estado === 'rechazada')
  const faltan = cuantas(envio, 'pendiente') + cuantas(envio, 'incierta')
  const conErrores = filas.length - envio.length
  const procesadas = envio.length - faltan
  const porcentaje = envio.length === 0 ? 0 : Math.round((procesadas / envio.length) * 100)
  const avance = t('importarProductos.resultado.avance', { hechas: procesadas, total: envio.length })

  const textoProblema = (p: Problema) => t(`importarProductos.problemas.${p.codigo}`, p.datos)
  const motivoRechazo = (f: FilaEnvio) =>
    f.yaExiste ? t('importarProductos.resultado.yaExiste') : (f.motivo ?? '')

  function descargarResumen() {
    const porNumero = new Map(envio.map((f) => [f.numero, f]))
    const cabecera = [
      t('importarProductos.revisar.fila'),
      t('importarProductos.campos.nombre'),
      t('importarProductos.campos.sku'),
      t('importarProductos.campos.barcode'),
      t('importarProductos.resultado.resultado'),
      t('importarProductos.resultado.detalle'),
    ]
    const cuerpo = filas.map((f) => {
      const enviada = porNumero.get(f.numero)
      const detalle = enviada?.estado === 'rechazada' ? [motivoRechazo(enviada)] : [...f.errores, ...f.avisos].map(textoProblema)
      return [
        f.numero, f.nombre, f.sku, f.barcode,
        t(`importarProductos.resultado.estados.${enviada?.estado ?? 'conError'}`),
        detalle.filter(Boolean).join(' '),
      ]
    })
    descargarCsv([cabecera, ...cuerpo], `${t('importarProductos.resultado.archivo')}.csv`)
  }

  let titulo = t('importarProductos.resultado.titulo')
  if (importando) titulo = t('importarProductos.resultado.importando')
  else if (faltan > 0) titulo = t('importarProductos.resultado.incompleta')

  return (
    <div className="flex flex-col gap-4">
      {/* `key`: al terminar o cortarse, el título nuevo vuelve a recibir el foco. */}
      <TituloPaso key={titulo}>{titulo}</TituloPaso>

      <div className={`${TARJETA} flex flex-col gap-2`}>
        <div
          role="progressbar"
          aria-label={t('importarProductos.resultado.progreso')}
          aria-valuemin={0}
          aria-valuemax={100}
          aria-valuenow={porcentaje}
          aria-valuetext={avance}
          className="h-3 overflow-hidden rounded-full bg-hc-n-200"
        >
          <div className="h-full rounded-full bg-hc-blue-600 transition-[width] motion-reduce:transition-none" style={{ width: `${porcentaje}%` }} />
        </div>
        <p role="status" className="text-sm text-hc-text">{avance}</p>
        {importando && <p className="text-xs text-hc-muted">{t('importarProductos.resultado.noCierres')}</p>}
      </div>

      {importando ? (
        <button type="button" className={`${BTN_CONTORNO} self-start`} disabled={deteniendo} onClick={alDetener}>
          {deteniendo ? t('importarProductos.resultado.deteniendo') : t('importarProductos.resultado.detener')}
        </button>
      ) : (
        <>
          {corte && (
            <div role="alert" className="rounded-[14px] bg-hc-danger-bg p-4">
              <p className={TEXTO_ERROR}>{t(`importarProductos.resultado.corte.${corte.tipo}`)}</p>
              {corte.mensaje && <p className="mt-1 text-sm text-hc-text">{corte.mensaje}</p>}
            </div>
          )}

          <dl className="grid grid-cols-2 gap-3 md:grid-cols-4">
            <Conteo etiqueta={t('importarProductos.resultado.creadas')} valor={creadas} />
            <Conteo etiqueta={t('importarProductos.resultado.rechazadas')} valor={rechazadas.length} />
            <Conteo etiqueta={t('importarProductos.resultado.faltan')} valor={faltan} />
            <Conteo etiqueta={t('importarProductos.resultado.conErrores')} valor={conErrores} />
          </dl>

          {rechazadas.length > 0 && (
            <section aria-labelledby="importar-rechazadas" className={TARJETA}>
              <h3 id="importar-rechazadas" className="text-sm font-bold text-hc-text">
                {t('importarProductos.resultado.rechazadasTitulo')}
              </h3>
              <ul className="mt-2 flex flex-col gap-1 text-sm text-hc-text">
                {rechazadas.slice(0, 20).map((f) => (
                  <li key={f.numero} className="break-words">
                    {t('importarProductos.resultado.filaMotivo', { fila: f.numero, nombre: f.producto.nombre, motivo: motivoRechazo(f) })}
                  </li>
                ))}
              </ul>
              {rechazadas.length > 20 && (
                <p className="mt-2 text-xs text-hc-muted">{t('importarProductos.resultado.verResumen', { count: rechazadas.length - 20 })}</p>
              )}
            </section>
          )}

          <div className="flex flex-wrap gap-2">
            {faltan > 0 && (
              <button type="button" className={BTN_PRIMARIO} onClick={alContinuar}>
                {t('importarProductos.resultado.continuar', { count: faltan })}
              </button>
            )}
            <button type="button" className={BTN_CONTORNO} onClick={descargarResumen}>{t('importarProductos.resultado.descargar')}</button>
            <Link to={rutaProductos} className={BTN_CONTORNO}>{t('importarProductos.resultado.verProductos')}</Link>
            <button type="button" className={BTN_CONTORNO} onClick={alEmpezar}>{t('importarProductos.otroArchivo')}</button>
          </div>
        </>
      )}
    </div>
  )
}
