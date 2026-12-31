import { useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useLocation, useNavigate } from 'react-router-dom'
import { aprobacionService } from '@/services/aprobacionService'
import { reporteProductoService } from '@/services/moderacionService'
import { testimonioService } from '@/services/testimonioService'
import { filasDe, idSeguro, texto, type Fila } from './normalizar'
import { IconoDominio } from './iconos'
import ImagenesModeracion from './ImagenesModeracion'
import { vistaTestimonio } from './revisarTestimonio'
import { chipColas, chipGrupo, resumenColas, soloPendientes, type GrupoCola } from './moderacionCola'
import { HojaConfirmacion } from './HojaConfirmacion'
import { Aviso, Carga, Chip, Encabezado, FilaDecision, Marco, MarcoIcono, Segmento, TARJETA } from './piezas'

export default function ModeracionPlataforma() {
  const navigate = useNavigate()
  const ruta = useLocation().pathname
  const vista = vistaDeRuta(ruta)
  return (
    <div className="flex flex-col gap-4">
      <Encabezado titulo="Revisar" detalle="Cola: un negocio pide entrar, una oferta, una cuenta para cobrar o un testimonio. Reportes: un comprador marcó un producto y hay que decidir si se retira. Imágenes: fotos que el filtro marcó en duda o rechazó." />
      <Segmento
        opciones={[{ id: 'cola', label: 'Cola' }, { id: 'reportes', label: 'Reportes' }, { id: 'imagenes', label: 'Imágenes' }]}
        valor={vista}
        onChange={(id) => navigate(id === 'cola' ? '/plataforma/moderacion' : `/plataforma/moderacion/${id}`)}
      />
      {vista === 'reportes' && <Reportes />}
      {vista === 'imagenes' && <ImagenesModeracion />}
      {vista === 'cola' && <Cola />}
    </div>
  )
}

function vistaDeRuta(ruta: string): 'reportes' | 'imagenes' | 'cola' {
  if (ruta.endsWith('/reportes')) return 'reportes'
  if (ruta.endsWith('/imagenes')) return 'imagenes'
  return 'cola'
}

const BOTON_REINTENTAR = 'inline-flex h-11 items-center justify-center rounded-[12px] border border-hc-blue-600 px-4 text-sm font-semibold text-hc-blue-600 focus-visible:outline focus-visible:outline-2 focus-visible:outline-hc-blue-600'

type Carga = { titulo: string; pedir: () => Promise<{ data: unknown }>; armar: (data: unknown) => Fila[] }

const CARGAS: Carga[] = [
  { titulo: 'Negocios', pedir: () => aprobacionService.listEmpresas(), armar: filasDe },
  { titulo: 'Ofertas', pedir: () => aprobacionService.listOfertas(), armar: filasDe },
  { titulo: 'Métodos de cobro', pedir: () => aprobacionService.listMetodosCobro(), armar: filasDe },
  // El endpoint de admin devuelve también aprobados y rechazados: la cola solo muestra los PENDIENTE.
  { titulo: 'Testimonios', pedir: () => testimonioService.getAdmin(), armar: (data) => soloPendientes(filasDe(data)) },
]

function Cola() {
  const [grupos, setGrupos] = useState<GrupoCola[]>([])
  const [listo, setListo] = useState(false)
  // Versión por grupo: descarta respuestas de recargas viejas si hay decisiones simultáneas.
  const versiones = useRef<number[]>([])

  function aplicarGrupo(indice: number, filas: Fila[], fallo: boolean) {
    setGrupos((prev) => prev.map((grupo, i) => (i === indice ? { ...grupo, filas, fallo } : grupo)))
  }

  /** Recarga solo este grupo; si falla, marca el grupo y conserva las filas restantes (la fila ya decidida no vuelve a la cola). */
  function recargarGrupo(indice: number): Promise<void> {
    const carga = CARGAS[indice]
    if (!carga) return Promise.resolve()
    versiones.current[indice] = (versiones.current[indice] ?? 0) + 1
    const version = versiones.current[indice]
    const vigente = () => versiones.current[indice] === version
    return carga.pedir()
      .then((r) => { if (vigente()) aplicarGrupo(indice, carga.armar(r.data), false) })
      .catch((err: unknown) => {
        console.error(err)
        setGrupos((prev) => prev.map((grupo, i) => (i === indice && vigente() ? { ...grupo, fallo: true } : grupo)))
      })
  }

  useEffect(() => {
    void Promise.allSettled(CARGAS.map(({ pedir }) => pedir())).then((resultados) => {
      setGrupos(resultados.map((resultado, i) => ({
        titulo: CARGAS[i].titulo,
        filas: resultado.status === 'fulfilled' ? CARGAS[i].armar(resultado.value.data) : [],
        fallo: resultado.status === 'rejected',
      })))
      setListo(true)
    })
  }, [])

  if (!listo) return <Carga />
  const resumen = resumenColas(grupos)
  return (
    <Marco
      principal={
        <div className="flex flex-col gap-4">
          {grupos.map((grupo, i) => (
            <section key={grupo.titulo} className="flex flex-col gap-3">
              {grupo.fallo && (
                <>
                  <Aviso>{`No se pudo cargar ${grupo.titulo}.`}</Aviso>
                  <button type="button" className={BOTON_REINTENTAR} onClick={() => void recargarGrupo(i)}>Reintentar</button>
                </>
              )}
              {grupo.titulo === 'Testimonios' && !grupo.fallo && (
                <Aviso tono="aviso">En testimonios, el motivo no se guarda ni se envía.</Aviso>
              )}
              {grupo.filas.map((fila) => {
                const id = idSeguro(fila)
                if (!id) return null
                return (
                  <Decision
                    key={`${grupo.titulo}-${id}`}
                    grupo={grupo.titulo}
                    fila={fila}
                    onListo={() => {
                      setGrupos((prev) => prev.map((grupo, gi) => (
                        gi === i ? { ...grupo, filas: grupo.filas.filter((otra) => idSeguro(otra) !== id) } : grupo
                      )))
                      void recargarGrupo(i)
                    }}
                  />
                )
              })}
            </section>
          ))}
          {resumen.total === 0 && !resumen.algunaFalla && (
            <Aviso>Nada en la cola. Acá llegan negocios por aprobar, ofertas, cuentas de cobro y testimonios.</Aviso>
          )}
        </div>
      }
      lado={<Tablero grupos={grupos} resumen={resumen} />}
    />
  )
}

function Tablero({ grupos, resumen }: { grupos: GrupoCola[]; resumen: { total: number; algunaFalla: boolean } }) {
  const chip = chipColas(resumen.total, resumen.algunaFalla)
  return (
    <div className="overflow-hidden rounded-[14px] border border-hc-n-200 bg-hc-surface">
      <div className="flex items-center justify-between border-b border-hc-n-200 bg-hc-n-50 px-4 py-3">
        <h2 className="font-display text-[17px] font-bold">Colas</h2>
        <Chip tono={chip.tono}>{chip.texto}</Chip>
      </div>
      <div className="grid grid-cols-[1fr_5rem_6rem] gap-2 px-4 py-2 text-xs font-semibold text-hc-n-600">
        <span>Cola</span><span>En espera</span><span>Estado</span>
      </div>
      {grupos.map((grupo) => {
        const chipGrupoActual = chipGrupo(grupo)
        return (
          <div key={grupo.titulo} className="grid grid-cols-[1fr_5rem_6rem] items-center gap-2 border-t border-hc-n-200 px-4 py-3">
            <span className="flex items-center gap-2 font-semibold">
              <span className="grid size-8 place-items-center rounded-lg bg-hc-blue-50 text-hc-blue-600">
                <IconoDominio id={iconoGrupo(grupo.titulo)} className="size-4" />
              </span>
              {grupo.titulo}
            </span>
            <span className="font-display text-lg font-extrabold">{grupo.filas.length}</span>
            <Chip tono={chipGrupoActual.tono}>{chipGrupoActual.texto}</Chip>
          </div>
        )
      })}
    </div>
  )
}

function iconoGrupo(titulo: string): string {
  if (titulo === 'Negocios') return 'negocios'
  if (titulo === 'Ofertas') return 'dinero'
  if (titulo === 'Métodos de cobro') return 'dinero'
  return 'moderacion'
}

function Decision({ grupo, fila, onListo }: { grupo: string; fila: Fila; onListo: () => void }) {
  const { t } = useTranslation()
  const id = idSeguro(fila)
  if (!id) return null
  const vista = grupo === 'Testimonios'
    ? vistaTestimonio(fila, t)
    : { titulo: texto(fila.nombreComercial, texto(fila.nombre, texto(fila.titulo, 'Ítem'))), meta: metaDecision(grupo, fila), cita: undefined }
  return (
    <FilaDecision
      titulo={vista.titulo}
      icono={iconoGrupo(grupo)}
      meta={vista.meta}
      cita={vista.cita}
      onAprobar={async () => { await aprobar(grupo, id); onListo() }}
      onRechazar={async (motivo) => { await rechazar(grupo, id, motivo); onListo() }}
    />
  )
}

function metaDecision(grupo: string, fila: Fila): string {
  const quien = texto(fila.correo, texto(fila.usuarioNombre, texto(fila.nombreEmpresa, grupo)))
  const que = texto(fila.titulo, texto(fila.nombre, texto(fila.estado, grupo)))
  return `${quien} · ${que}`
}

function aprobar(grupo: string, id: string) {
  if (grupo === 'Negocios') return aprobacionService.aprobarEmpresa(id)
  if (grupo === 'Ofertas') return aprobacionService.aprobarOferta(id)
  if (grupo === 'Métodos de cobro') return aprobacionService.aprobarMetodoCobro(id)
  return testimonioService.aprobar(id)
}

function rechazar(grupo: string, id: string, motivo: string) {
  if (grupo === 'Negocios') return aprobacionService.rechazarEmpresa(id, motivo)
  if (grupo === 'Ofertas') return aprobacionService.rechazarOferta(id, motivo)
  if (grupo === 'Métodos de cobro') return aprobacionService.rechazarMetodoCobro(id, motivo)
  return testimonioService.rechazar(id)
}

function Reportes() {
  const { filas, listo, fallo, recargar } = useReportes()
  if (!listo) return <Carga />
  if (fallo) {
    return (
      <div className="flex flex-col gap-2">
        <Aviso>No se pudieron cargar los reportes.</Aviso>
        <button type="button" className={BOTON_REINTENTAR} onClick={recargar}>Reintentar</button>
      </div>
    )
  }
  if (filas.length === 0) return <Aviso>Nadie reportó un producto. Cuando un comprador marca uno, el motivo y el producto aparecen acá para resolverlo.</Aviso>
  return (
    <ul className="flex flex-col gap-3">
      {filas.filter((fila) => idSeguro(fila) !== null).map((fila) => (
        <FilaReporte key={idSeguro(fila) ?? ''} fila={fila} recargar={recargar} />
      ))}
    </ul>
  )
}

function FilaReporte({ fila, recargar }: { fila: Fila; recargar: () => void }) {
  const id = idSeguro(fila)
  const [ocupado, setOcupado] = useState(false)
  const [error, setError] = useState('')
  const [confirmar, setConfirmar] = useState(false)
  if (!id) return null
  return (
    <li className={`${TARJETA} flex items-start gap-3`}>
      <MarcoIcono id="moderacion" />
      <div>
        <p className="font-display text-[17px] font-bold">{texto(fila.productoNombre, 'Producto')}</p>
        <p className="mt-1 text-xs text-hc-n-600">{texto(fila.motivo, 'Sin motivo')} · {texto(fila.detalle, '')}</p>
        <button
          type="button"
          className="mt-3 text-sm font-semibold text-hc-blue-600 disabled:opacity-50"
          disabled={ocupado}
          onClick={() => setConfirmar(true)}
        >
          Resolver
        </button>
        {error && <p role="alert" className="mt-2 text-sm font-semibold text-hc-danger">{error}</p>}
        {confirmar && (
          <HojaConfirmacion
            titulo="Resolver reporte"
            texto="Se cierra el reporte del comprador. Esta acción no oculta el producto."
            cta="Resolver"
            ocupado={ocupado}
            onConfirmar={() => { void resolver(id, recargar, setOcupado, setError, () => setConfirmar(false)) }}
            onCancelar={() => { if (!ocupado) setConfirmar(false) }}
          />
        )}
      </div>
    </li>
  )
}

function useReportes() {
  const [filas, setFilas] = useState<Fila[]>([])
  const [listo, setListo] = useState(false)
  const [fallo, setFallo] = useState(false)
  function cargar() {
    return reporteProductoService.listarPendientes()
      .then((r) => { setFilas(filasDe(r.data)); setFallo(false) })
      .catch((err: unknown) => { console.error(err); setFallo(true) })
      .finally(() => setListo(true))
  }
  function recargar() {
    setListo(false)
    void cargar()
  }
  useEffect(() => { void cargar() }, [])
  return { filas, listo, fallo, recargar }
}

async function resolver(id: string, recargar: () => void, ocupar: (v: boolean) => void, fallar: (mensaje: string) => void, cerrar: () => void) {
  ocupar(true)
  fallar('')
  try {
    await reporteProductoService.resolver(id, 'RESUELTO', 'Resuelto desde la consola', false)
    cerrar()
    recargar()
  } catch (err) {
    console.error(err)
    fallar('No se pudo resolver el reporte. Intentá de nuevo.')
  } finally {
    ocupar(false)
  }
}
