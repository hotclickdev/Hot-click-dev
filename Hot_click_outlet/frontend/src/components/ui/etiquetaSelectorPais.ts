/** Botón del selector de país de `react-international-phone` (trae `aria-label="Country selector"` fijo en inglés). */
export const SELECTOR_BOTON_PAIS = 'button.react-international-phone-country-selector-button'

/**
 * H-92: la librería no deja cambiar el nombre accesible del selector de país; se reemplaza en el DOM por el texto
 * traducido (`a11y.selectorPais`). React no vuelve a tocar el atributo porque la prop de la librería no cambia.
 */
export function etiquetarSelectorPais(contenedor: Pick<ParentNode, 'querySelector'> | null, etiqueta: string): boolean {
  const boton = contenedor?.querySelector(SELECTOR_BOTON_PAIS)
  if (!boton || !etiqueta) return false
  if (boton.getAttribute('aria-label') !== etiqueta) boton.setAttribute('aria-label', etiqueta)
  return true
}
