import { describe, it, expect } from 'vitest'
import { readFileSync } from 'node:fs'
import { resolve, dirname } from 'node:path'
import { fileURLToPath } from 'node:url'

const root = resolve(dirname(fileURLToPath(import.meta.url)), '../../..')
const leer = (ruta: string) => readFileSync(resolve(root, ruta), 'utf8')

describe('filtro de imágenes — wiring estático', () => {
  it('Revisar tiene la pestaña Imágenes con su ruta', () => {
    const pagina = leer('src/pages/plataforma/ModeracionPlataforma.tsx')
    expect(pagina).toContain("label: 'Imágenes'")
    expect(pagina).toContain('ImagenesModeracion')
    expect(leer('src/app/AppRoutes.tsx')).toContain('path="moderacion/imagenes"')
  })

  it('la cola usa los endpoints de admin y muestra la foto difuminada hasta tocarla', () => {
    const svc = leer('src/services/imagenModeracionService.ts')
    expect(svc).toContain('/admin/imagenes')
    expect(svc).toContain('/aprobar')
    expect(svc).toContain('/rechazar')
    const cola = leer('src/pages/plataforma/ImagenesModeracion.tsx')
    expect(cola).toContain('blur-2xl')
    expect(cola).toContain('ImagenPrivada')
  })

  it('las fotos privadas se bajan con el token (blob), no con <img src> directo', () => {
    const comp = leer('src/components/ui/ImagenPrivada.tsx')
    expect(comp).toContain("responseType: 'blob'")
    expect(comp).toContain('URL.revokeObjectURL')
  })

  it('las fotos de referencia de encargos (privadas) se muestran con ImagenPrivada', () => {
    expect(leer('src/features/encargos/EncargoDetalle.tsx')).toContain('<ImagenPrivada')
    expect(leer('src/features/encargos/EncargosPanel.tsx')).toContain('<ImagenPrivada')
  })

  it('la política de privacidad declara el envío de fotos reducidas a Anthropic y Google (D2)', () => {
    const politica = leer('src/pages/PrivacidadPage.tsx')
    expect(politica).toContain('Google (Cloud Vision)')
    expect(politica).toContain('versión reducida de la foto, sin metadatos')
  })

  it('posible menor: la evidencia no se baja ni se ve hasta confirmar dos veces, y queda difuminada', () => {
    const cola = leer('src/pages/plataforma/ImagenesModeracion.tsx')
    expect(cola).toContain("const MOTIVO_MENOR = 'Posible menor en contexto inapropiado'")
    expect(cola).toContain('sensible && !confirmar ?')
    expect(cola).toContain("ver ? '' : 'blur-2xl'")
  })
})
