/**
 * Sube la foto y, solo si la subida da una URL, avisa a quien la usa (vista previa y «Completar con IA»).
 * Así la foto que se analiza es siempre la misma que se ve. Devuelve `null` si la subida se omitió.
 */
export async function entregarFotoSubida(
  file: File,
  subir: (f: File) => Promise<string | null>,
  alt: { onImagenChange: (url: string) => void; onArchivoElegido?: (f: File) => void },
): Promise<'ok' | 'sin-url' | 'omitida'> {
  const url = await subir(file)
  if (url === null) return 'omitida'
  if (!url) return 'sin-url'
  alt.onImagenChange(url)
  alt.onArchivoElegido?.(file)
  return 'ok'
}
