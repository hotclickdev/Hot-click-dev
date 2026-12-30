import { useId, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useToast } from '@/components/ui/Toast'
import { mensajeErrorEmpresa } from '@/pages/admin/mi-empresa/miEmpresaHelpers'
import {
  APARIENCIA_VACIA, TIPOS_FONDO, aparienciaTiendaService, errorArchivoFondo, fondoEnRevision, type AparienciaTienda, type FondoModo,
} from '@/services/aparienciaTienda'
import { confirmarAntesDeSubir } from '@/utils/avisoDesnudez/confirmarFoto'

const BOTON_SECUNDARIO = 'min-h-11 rounded-[12px] border border-hc-border bg-hc-surface px-4 text-sm font-semibold text-hc-text disabled:opacity-40'

/** Imagen de fondo de la tienda: se sube al elegirla, pero la tienda no cambia hasta tocar Guardar. */
export default function SeccionFondo({ apariencia, soloLectura = false, onCambiar }: { apariencia: AparienciaTienda; soloLectura?: boolean; onCambiar: (parte: Partial<AparienciaTienda>) => void }) {
  const { t } = useTranslation()
  const toast = useToast()
  const idTitulo = useId()
  const entrada = useRef<HTMLInputElement>(null)
  const [subiendo, setSubiendo] = useState(false)

  async function elegirArchivo(file: File | undefined) {
    if (!file || soloLectura) return
    const error = errorArchivoFondo(file)
    if (error) {
      toast({ message: t(`aparienciaTienda.fondo.error.${error}`), type: 'error' })
      return
    }
    setSubiendo(true)
    try {
      if (!(await confirmarAntesDeSubir(file))) return
      onCambiar({ fondoUrl: await aparienciaTiendaService.subirFondo(file) })
    } catch (err: unknown) {
      toast({ message: mensajeErrorEmpresa(err, t('aparienciaTienda.fondo.error.subir')), type: 'error' })
    } finally {
      setSubiendo(false)
    }
  }

  return (
    <section aria-labelledby={idTitulo} className="rounded-[14px] border border-hc-border bg-hc-surface p-4">
      <h2 id={idTitulo} className="font-display text-[17px] font-bold text-hc-text">{t('aparienciaTienda.fondo.titulo')}</h2>
      <p className="mt-0.5 text-sm text-hc-muted">{t('aparienciaTienda.fondo.ayuda')}</p>
      <input
        ref={entrada}
        type="file"
        accept={TIPOS_FONDO.join(',')}
        className="hidden"
        disabled={soloLectura}
        aria-label={t('aparienciaTienda.fondo.subir')}
        onChange={(e) => {
          if (!soloLectura) void elegirArchivo(e.target.files?.[0])
          e.target.value = ''
        }}
      />
      <div className="mt-3 flex flex-wrap items-center gap-2">
        <button type="button" disabled={subiendo || soloLectura} onClick={() => entrada.current?.click()} className={BOTON_SECUNDARIO}>
          {t(etiquetaSubir(subiendo, apariencia.fondoUrl))}
        </button>
        {apariencia.fondoUrl && (
          <>
            <button type="button" disabled={subiendo || soloLectura} onClick={() => onCambiar({ fondoUrl: APARIENCIA_VACIA.fondoUrl, fondoModo: APARIENCIA_VACIA.fondoModo })} className={BOTON_SECUNDARIO}>
              {t('aparienciaTienda.fondo.quitar')}
            </button>
            <ModoFondo modo={apariencia.fondoModo} soloLectura={soloLectura} onCambiar={(fondoModo) => onCambiar({ fondoModo })} />
          </>
        )}
      </div>
      {apariencia.fondoRechazado ? (
        <p role="alert" className="mt-3 text-sm text-hc-text">{t('aparienciaTienda.fondo.rechazada')}</p>
      ) : (
        fondoEnRevision(apariencia.fondoUrl) && <p role="status" className="mt-3 text-sm text-hc-text">{t('aparienciaTienda.fondo.enRevision')}</p>
      )}
    </section>
  )
}

function etiquetaSubir(subiendo: boolean, fondoUrl: string | null): string {
  if (subiendo) return 'aparienciaTienda.fondo.subiendo'
  return fondoUrl ? 'aparienciaTienda.fondo.cambiar' : 'aparienciaTienda.fondo.subir'
}

function ModoFondo({ modo, soloLectura = false, onCambiar }: { modo: FondoModo; soloLectura?: boolean; onCambiar: (modo: FondoModo) => void }) {
  const { t } = useTranslation()
  return (
    <div role="group" aria-label={t('aparienciaTienda.fondo.modo')} className="flex rounded-[12px] bg-hc-surface-2 p-1">
      {(['cubrir', 'mosaico'] as const).map((m) => (
        <button
          key={m}
          type="button"
          aria-pressed={modo === m}
          disabled={soloLectura}
          onClick={() => onCambiar(m)}
          className={`min-h-11 rounded-[10px] px-4 text-sm font-semibold disabled:opacity-40 ${modo === m ? 'bg-hc-surface text-hc-accent' : 'text-hc-muted'}`}
        >
          {t(`aparienciaTienda.fondo.modos.${m}`)}
        </button>
      ))}
    </div>
  )
}
