import { useEffect, useRef, useState } from 'react'
import { useToast } from '@/components/ui/Toast'
import {
  descripcionVisible,
  mensajeErrorEmpresa,
  unwrapEmpresa,
} from '@/pages/admin/mi-empresa/miEmpresaHelpers'
import { empresaService } from '@/services/empresaService'
import { confirmarAntesDeSubir } from '@/utils/avisoDesnudez/confirmarFoto'
import { armarDescripcion } from './datosNegocioHelpers'
import { inicialDe, vitrinaTrasGuardar } from './vitrinaGuardado'
import { urlSubida } from './vitrinaUrl'

export type Vitrina = {
  nombre: string
  tagline: string
  descripcion: string
  logoUrl: string
  portadaUrl: string
  descRaw: string
  inicial: string
}

type Imagen = 'logo' | 'portada'

/** Textos e imágenes de la vitrina que ve el comprador. */
export function useVitrinaEditable() {
  const toast = useToast()
  const [vitrina, setVitrina] = useState<Vitrina | null>(null)
  const [errorCarga, setErrorCarga] = useState('')
  const [sinNegocio, setSinNegocio] = useState(false)
  const [subiendo, setSubiendo] = useState<Imagen | ''>('')
  const [guardando, setGuardando] = useState(false)
  const peticion = useRef(0)

  function cargar() {
    const id = ++peticion.current
    setSinNegocio(false)
    setErrorCarga('')
    empresaService.getPerfil()
      .then(({ data }) => {
        if (peticion.current !== id) return
        const empresa = unwrapEmpresa(data)
        if (!empresa?.id) {
          setSinNegocio(true)
          setErrorCarga('No se encontró el negocio.')
          return
        }
        setVitrina(vitrinaDesde(empresa.nombreComercial || empresa.nombreEmpresa || '', empresa))
      })
      .catch((err: unknown) => {
        console.error('[vitrina]', err)
        if (peticion.current === id) setErrorCarga('No se pudo cargar tu tienda.')
      })
  }

  useEffect(() => { cargar() }, [])

  function cambiar(campo: 'nombre' | 'tagline' | 'descripcion', valor: string) {
    setVitrina((prev) => (prev ? { ...prev, [campo]: valor } : prev))
  }

  async function guardarTextos() {
    if (!vitrina) return
    if (!vitrina.nombre.trim()) {
      toast({ message: 'El nombre de la tienda es requerido', type: 'error' })
      return
    }
    const nombreEnviado = vitrina.nombre
    const descripcion = armarDescripcion(vitrina.descripcion, vitrina.descRaw)
    setGuardando(true)
    try {
      await empresaService.updatePerfil({
        nombreComercial: nombreEnviado.trim(),
        tagline: vitrina.tagline.trim(),
        descripcion,
      })
      setVitrina((prev) => (prev ? vitrinaTrasGuardar(prev, { nombre: nombreEnviado, descripcion }) : prev))
      toast({ message: 'Textos de la tienda guardados', type: 'success' })
    } catch (err: unknown) {
      toast({ message: mensajeErrorEmpresa(err, 'No se pudieron guardar los textos'), type: 'error' })
    } finally {
      setGuardando(false)
    }
  }

  async function subirImagen(tipo: Imagen, file?: File) {
    if (!file) return
    if (subiendo) return
    if (tipo === 'portada' && guardando) return
    setSubiendo(tipo)
    try {
      if (!(await confirmarAntesDeSubir(file))) return
      const fd = new FormData()
      fd.append('file', file)
      const { data } = tipo === 'logo'
        ? await empresaService.uploadLogo(fd)
        : await empresaService.uploadPortada(fd)
      const url = urlSubida(data)
      if (!url) throw new Error('sin url')
      const campo = tipo === 'logo' ? 'logoUrl' : 'portadaUrl'
      setVitrina((prev) => (prev ? { ...prev, [campo]: url } : prev))
      toast({ message: tipo === 'logo' ? 'Logo actualizado' : 'Portada actualizada', type: 'success' })
    } catch (err: unknown) {
      toast({ message: mensajeErrorEmpresa(err, 'No se pudo subir la imagen'), type: 'error' })
    } finally {
      setSubiendo('')
    }
  }

  async function quitarPortada() {
    if (subiendo === 'portada') return
    setGuardando(true)
    try {
      await empresaService.updatePerfil({ ogImagenUrl: '' })
      setVitrina((prev) => (prev ? { ...prev, portadaUrl: '' } : prev))
    } catch (err: unknown) {
      toast({ message: mensajeErrorEmpresa(err, 'No se pudo quitar la portada'), type: 'error' })
    } finally {
      setGuardando(false)
    }
  }

  return { vitrina, errorCarga, sinNegocio, subiendo, guardando, cambiar, guardarTextos, subirImagen, quitarPortada, recargar: cargar }
}

function vitrinaDesde(nombre: string, empresa: { tagline?: string | null; descripcion?: string; logoUrl?: string | null; ogImagenUrl?: string | null }): Vitrina {
  return {
    nombre,
    tagline: empresa.tagline ?? '',
    descripcion: descripcionVisible(empresa.descripcion),
    logoUrl: empresa.logoUrl ?? '',
    portadaUrl: empresa.ogImagenUrl ?? '',
    descRaw: empresa.descripcion ?? '',
    inicial: inicialDe(nombre),
  }
}
