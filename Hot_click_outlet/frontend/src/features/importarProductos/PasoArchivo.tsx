import { useRef, useState, type DragEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { BTN_CONTORNO, BTN_PRIMARIO, TARJETA, TEXTO_ERROR } from '@/features/contenido/estilos'
import { descargarCsv, descargarPlantillaXlsx, filasPlantilla, type TextosPlantilla } from './descargas'
import { MAX_BYTES, MAX_FILAS } from './leerArchivo'
import type { Campo } from './tipos'

type Props = Readonly<{
  leyendo: boolean
  error: string | null
  categoriaEjemplo: string
  alElegir: (archivo: File) => void
}>

export default function PasoArchivo({ leyendo, error, categoriaEjemplo, alElegir }: Props) {
  const { t } = useTranslation()
  const input = useRef<HTMLInputElement>(null)
  const [encima, setEncima] = useState(false)
  const [errorPlantilla, setErrorPlantilla] = useState(false)

  function textosPlantilla(): TextosPlantilla {
    const columna = (campo: Campo) => t(`importarProductos.campos.${campo}`)
    return {
      columnas: {
        nombre: columna('nombre'),
        precio: columna('precio'),
        stock: columna('stock'),
        sku: columna('sku'),
        barcode: columna('barcode'),
        categoria: columna('categoria'),
        descripcion: columna('descripcion'),
      },
      ejemplo: {
        nombre: t('importarProductos.plantilla.ejemploNombre'),
        precio: 8500,
        stock: 10,
        sku: 'CAM-001',
        barcode: '7441000000017',
        categoria: categoriaEjemplo,
        descripcion: t('importarProductos.plantilla.ejemploDescripcion'),
      },
    }
  }

  const nombrePlantilla = t('importarProductos.plantilla.archivo')

  function bajarXlsx() {
    setErrorPlantilla(false)
    descargarPlantillaXlsx(textosPlantilla(), `${nombrePlantilla}.xlsx`).catch(() => setErrorPlantilla(true))
  }

  function soltar(e: DragEvent) {
    e.preventDefault()
    setEncima(false)
    const archivo = e.dataTransfer.files[0]
    if (archivo && !leyendo) alElegir(archivo)
  }

  return (
    <div className="flex flex-col gap-4">
      <section className={`${TARJETA} flex flex-col gap-3`} aria-labelledby="importar-plantilla">
        <h2 id="importar-plantilla" className="font-display text-[17px] font-bold text-hc-text">
          {t('importarProductos.plantilla.titulo')}
        </h2>
        <p className="text-sm text-hc-muted">{t('importarProductos.plantilla.ayuda')}</p>
        <div className="flex flex-wrap gap-2">
          <button type="button" className={BTN_CONTORNO} onClick={bajarXlsx}>
            {t('importarProductos.plantilla.excel')}
          </button>
          <button
            type="button"
            className={BTN_CONTORNO}
            onClick={() => descargarCsv(filasPlantilla(textosPlantilla()), `${nombrePlantilla}.csv`)}
          >
            {t('importarProductos.plantilla.csv')}
          </button>
        </div>
        {errorPlantilla && <p role="alert" className={TEXTO_ERROR}>{t('importarProductos.plantilla.error')}</p>}
      </section>

      <section
        aria-labelledby="importar-archivo"
        className={`flex flex-col items-center gap-3 rounded-[14px] border border-dashed p-6 text-center ${encima ? 'border-hc-blue-600 bg-hc-blue-50' : 'border-hc-n-400 bg-hc-surface'}`}
        onDragOver={(e) => { e.preventDefault(); setEncima(true) }}
        onDragLeave={() => setEncima(false)}
        onDrop={soltar}
      >
        <h2 id="importar-archivo" className="font-display text-[17px] font-bold text-hc-text">
          {t('importarProductos.archivo.titulo')}
        </h2>
        <p id="importar-archivo-ayuda" className="text-sm text-hc-muted">
          {t('importarProductos.archivo.ayuda', { mb: MAX_BYTES / 1024 / 1024, filas: MAX_FILAS })}
        </p>
        <input
          ref={input}
          type="file"
          accept=".csv,.xlsx"
          className="hidden"
          data-testid="importar-input"
          onChange={(e) => {
            const archivo = e.target.files?.[0]
            // Se limpia para poder elegir otra vez el mismo archivo después de corregirlo.
            e.target.value = ''
            if (archivo) alElegir(archivo)
          }}
        />
        <button
          type="button"
          className={BTN_PRIMARIO}
          disabled={leyendo}
          aria-describedby="importar-archivo-ayuda"
          onClick={() => input.current?.click()}
        >
          {leyendo ? t('importarProductos.archivo.leyendo') : t('importarProductos.archivo.elegir')}
        </button>
        {error && (
          <p role="alert" className={TEXTO_ERROR}>
            {t(`importarProductos.archivo.errores.${error}`, { mb: MAX_BYTES / 1024 / 1024, filas: MAX_FILAS })}
          </p>
        )}
      </section>
    </div>
  )
}
