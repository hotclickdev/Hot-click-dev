import ImagenLiviana from '@/components/ui/ImagenLiviana'
/**
 * Logo redondo de una tienda. Sin logo muestra la inicial del nombre (D-05: nada de círculos grises vacíos).
 */
export default function AvatarTienda({ nombre, logoUrl }: Readonly<{ nombre: string; logoUrl: string | null | undefined }>) {
  if (logoUrl) {
    return (
      <span className="size-10 shrink-0 overflow-hidden rounded-full border border-hc-n-200 bg-hc-n-0">
        <ImagenLiviana src={logoUrl} anchos={[80, 160]} sizes="40px" conTransparencia alt="" className="size-full object-cover" />
      </span>
    )
  }
  const inicial = nombre.trim().charAt(0).toLocaleUpperCase('es-CR')
  return (
    <span aria-hidden="true" className="flex size-10 shrink-0 items-center justify-center rounded-full bg-hc-blue-50 font-display text-[16px] font-bold text-hc-blue-600">
      {inicial}
    </span>
  )
}
