import { useTranslation } from 'react-i18next'
import { BTN_CONTORNO, BTN_PRIMARIO, CAMPO, TARJETA, TEXTO_ERROR } from '@/features/contenido/estilos'
import { camposFaltantes } from './mapeo'
import TituloPaso from './TituloPaso'
import { CAMPOS, CAMPOS_OBLIGATORIOS, type Campo, type CategoriaOpcion, type Mapeo, type TablaArchivo } from './tipos'

type Props = Readonly<{
  tabla: TablaArchivo
  mapeo: Mapeo
  categorias: readonly CategoriaOpcion[]
  categoriaPorDefecto: number | null
  alMapear: (campo: Campo, columna: number | null) => void
  alElegirCategoria: (id: number | null) => void
  alVolver: () => void
  alSeguir: () => void
}>

/** Las primeras muestras con contenido, para reconocer la columna sin abrir el archivo. */
function muestra(tabla: TablaArchivo, columna: number): string {
  return tabla.filas
    .slice(0, 20)
    .map((f) => String(f.celdas[columna] ?? '').trim())
    .filter(Boolean)
    .slice(0, 3)
    .map((v) => (v.length > 40 ? `${v.slice(0, 40)}…` : v))
    .join(' · ')
}

export default function PasoColumnas(props: Props) {
  const { tabla, mapeo, categorias, categoriaPorDefecto, alMapear, alElegirCategoria, alVolver, alSeguir } = props
  const { t } = useTranslation()
  const faltan = camposFaltantes(mapeo)
  const sinCategoria = mapeo.categoria === null && categoriaPorDefecto === null

  return (
    <div className="flex flex-col gap-4">
      <div>
        <TituloPaso>{t('importarProductos.columnas.titulo')}</TituloPaso>
        <p className="mt-1 text-sm text-hc-muted">{t('importarProductos.columnas.ayuda')}</p>
      </div>

      <div className={`${TARJETA} grid gap-4 md:grid-cols-2`}>
        {CAMPOS.map((campo) => {
          const columna = mapeo[campo]
          const id = `importar-col-${campo}`
          const obligatorio = CAMPOS_OBLIGATORIOS.includes(campo)
          return (
            <div key={campo} className="flex min-w-0 flex-col gap-1">
              <label htmlFor={id} className="text-sm font-semibold text-hc-text">
                {t(`importarProductos.campos.${campo}`)}
                {obligatorio && <span className="font-normal text-hc-muted"> ({t('importarProductos.columnas.obligatorio')})</span>}
              </label>
              <select
                id={id}
                className={CAMPO}
                value={columna ?? ''}
                aria-required={obligatorio}
                aria-invalid={obligatorio && columna === null}
                aria-describedby={`${id}-ayuda`}
                onChange={(e) => alMapear(campo, e.target.value === '' ? null : Number(e.target.value))}
              >
                <option value="">{t('importarProductos.columnas.ninguna')}</option>
                {tabla.encabezados.map((encabezado, i) => (
                  <option key={`${i}-${encabezado}`} value={i}>
                    {encabezado || t('importarProductos.columnas.sinNombre', { numero: i + 1 })}
                  </option>
                ))}
              </select>
              <p id={`${id}-ayuda`} className="break-words text-xs text-hc-muted">
                {columna !== null && muestra(tabla, columna)}
                {columna !== null && campo === 'sku' && <span className="block">{t('importarProductos.columnas.avisoSku')}</span>}
              </p>
            </div>
          )
        })}
      </div>

      <div className={`${TARJETA} flex flex-col gap-1`}>
        <label htmlFor="importar-categoria" className="text-sm font-semibold text-hc-text">
          {t('importarProductos.columnas.categoriaDefecto')}
        </label>
        <select
          id="importar-categoria"
          className={CAMPO}
          value={categoriaPorDefecto ?? ''}
          aria-describedby="importar-categoria-ayuda"
          onChange={(e) => alElegirCategoria(e.target.value === '' ? null : Number(e.target.value))}
        >
          <option value="">{t('importarProductos.columnas.categoriaNinguna')}</option>
          {categorias.map((c) => <option key={c.id} value={c.id}>{c.nombre}</option>)}
        </select>
        <p id="importar-categoria-ayuda" className="text-xs text-hc-muted">
          {t('importarProductos.columnas.categoriaAyuda')}
        </p>
      </div>

      <div aria-live="polite" className="flex flex-col gap-1">
        {faltan.length > 0 && (
          <p className={TEXTO_ERROR}>
            {t('importarProductos.columnas.faltan', { campos: faltan.map((c) => t(`importarProductos.campos.${c}`)).join(', ') })}
          </p>
        )}
        {sinCategoria && <p className={TEXTO_ERROR}>{t('importarProductos.columnas.faltaCategoria')}</p>}
      </div>

      <div className="flex flex-wrap gap-2">
        <button type="button" className={BTN_CONTORNO} onClick={alVolver}>{t('importarProductos.otroArchivo')}</button>
        <button type="button" className={BTN_PRIMARIO} disabled={faltan.length > 0 || sinCategoria} onClick={alSeguir}>
          {t('importarProductos.columnas.seguir')}
        </button>
      </div>
    </div>
  )
}
