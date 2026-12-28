import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { resolve, dirname } from 'node:path'
import { fileURLToPath } from 'node:url'
import { MOTIVOS_REPORTE } from '@/services/moderacionService'
import { LIMITE_DETALLE, datosReporte, estadoInicial, motivoInicial } from './reportarProductoDatos'

const src = resolve(dirname(fileURLToPath(import.meta.url)), '../..')
const leer = (ruta: string) => readFileSync(resolve(src, ruta), 'utf8')

describe('estado inicial del reporte de producto', () => {
  it('arranca con el primer motivo de la lista', () => {
    expect(motivoInicial()).toBe(MOTIVOS_REPORTE[0].id)
    expect(estadoInicial()).toEqual({ motivo: MOTIVOS_REPORTE[0].id, detalle: '' })
  })
})

describe('datos que se envían', () => {
  it('quita los espacios de sobra del detalle', () => {
    expect(datosReporte(7, 'SPAM', '  hola  ')).toEqual({ productoId: 7, motivo: 'SPAM', detalle: 'hola' })
  })

  it('si el detalle queda vacío no se manda detalle', () => {
    expect(datosReporte(7, 'SPAM', '   ')).toEqual({ productoId: 7, motivo: 'SPAM', detalle: undefined })
  })

  it('el detalle no pasa del largo que acepta el servidor (2000)', () => {
    expect(LIMITE_DETALLE).toBe(2000)
    expect(datosReporte(7, 'OTRO', 'a'.repeat(2001)).detalle).toHaveLength(2000)
  })
})

describe('cableado del botón de reporte (QA lector de pantalla)', () => {
  const boton = leer('pages/producto/ReportarProductoButton.tsx')

  it('el «Enviar» no manda dos reportes con dos toques seguidos', () => {
    expect(boton).toContain('const envioEnCurso = useRef(false)')
    expect(boton).toContain('if (envioEnCurso.current) return')
    expect(boton).toContain('envioEnCurso.current = true')
  })

  it('el selector y el detalle llevan nombre para el lector de pantalla', () => {
    expect(boton).toContain('aria-labelledby={idPregunta}')
    expect(boton).toContain("aria-label={t('product.reporte.detallePh')}")
  })

  it('«Cancelar» se apaga mientras se envía', () => {
    const bloque = boton.slice(boton.indexOf("t('product.reporte.cancelar')") - 400, boton.indexOf("t('product.reporte.cancelar')"))
    expect(bloque).toContain('disabled={enviando}')
  })

  it('el error del envío se ve dentro del formulario con role="alert"', () => {
    const bloque = boton.slice(boton.indexOf('fallo &&'), boton.indexOf('fallo &&') + 220)
    expect(bloque).toContain('role="alert"')
  })

  it('al cerrar o enviar el foco vuelve al botón «Reportar» y este lleva aria-expanded', () => {
    expect(boton).toContain('aria-expanded={abierto}')
    expect(boton).toContain('refBoton.current?.focus()')
  })

  it('los campos usan 16 px en celular y el detalle respeta el límite del servidor', () => {
    expect(boton).toContain('text-base md:text-sm')
    expect(boton).toContain('maxLength={LIMITE_DETALLE}')
  })

  it('si cambia el producto, el formulario se cierra y se limpia', () => {
    const bloque = boton.slice(boton.indexOf('useEffect'), boton.indexOf("useEffect(() => {\n    if (abierto)"))
    expect(bloque).toContain('[productoId]')
    expect(bloque).toContain('setAbierto(false)')
  })
})
