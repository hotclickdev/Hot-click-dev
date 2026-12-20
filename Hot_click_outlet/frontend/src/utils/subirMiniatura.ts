import { productService } from '@/services/productService'

/**
 * Sube la miniatura WebP de una foto de producto recién publicada. Es un extra: nunca bloquea ni rompe la subida
 * principal. Si falla (foto en revisión, foto vieja, sin red), las tarjetas usan la foto grande por el proxy.
 */
export function subirMiniaturaEnSegundoPlano(urlGrande: string | null | undefined, miniatura: File | null): void {
  if (!miniatura || !urlGrande || !/^https:\/\/.+\.webp(\?|#|$)/i.test(urlGrande)) return
  void productService.uploadMiniatura(urlGrande, miniatura).catch(() => undefined)
}
