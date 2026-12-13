# Referencias del prototipo (Mixto 4)

Aquí van las imágenes contra las que se compara la app. Las agrega la cuenta 1 (el lienzo del prototipo es privado).
Mientras una imagen no esté, su prueba visual se salta con un mensaje que dice qué archivo falta.

## Nombres

`<marco>-<ancho>.png`, una captura del primer pantallazo del marco, recortada al tamaño de la ventana de la prueba:

| Archivo | Marco del prototipo | Tamaño |
|---|---|---|
| `MixPC4Orden-1440.png` | MixPC4Orden (Marcas, PC) | 1440 × 900 |
| `MixCel4Orden-390.png` | MixCel4Orden (Marcas, celular) | 390 × 844 |
| `MarcasPCMapaV2-1440.png` | MarcasPCMapaV2 (solo el bloque del mapa) | ancho del bloque × alto del bloque |
| `PCProductos-1440.png` | PCProductos | 1440 × 900 |
| `CelularProductos-390.png` | CelularProductos | 390 × 844 |
| `PCExplorar-1440.png` | PCExplorar | 1440 × 900 |
| `CelularExplorar-390.png` | CelularExplorar | 390 × 844 |

El tamaño tiene que ser exacto: si no coincide, Playwright marca diferencia de tamaño (eso también es una señal).

## Portada vieja

`viejo-portada-390.png` y `viejo-portada-1440.png` salen de la app con la bandera apagada (no del prototipo) y fijan
que la portada vieja no cambie. Se graban solo si faltan:

```bash
pnpm exec playwright test -c tests/fidelidad/playwright.fidelidad.config.ts --project=viejo --update-snapshots=missing
```

Las referencias del prototipo nunca se graban desde la app: la configuración usa `updateSnapshots: 'none'` y la
prueba se salta si la imagen falta.
