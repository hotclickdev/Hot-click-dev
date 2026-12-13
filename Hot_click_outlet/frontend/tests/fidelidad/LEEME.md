# Verificador de fidelidad del diseño (Mixto 4)

Regla (DISENO_MIXTO4/COMO_VERIFICAR.md): una pantalla del diseño nuevo solo es **lista** si sus pruebas de medidas
pasan, la comparación visual con el prototipo pasa (o sus diferencias están explicadas en el PR) y la cuenta 1 miró
las capturas. Sin eso, el estado es **en revisión**.

## Cómo correrlo

Desde `Hot_click_outlet/frontend`:

```bash
pnpm exec playwright test -c tests/fidelidad/playwright.fidelidad.config.ts
```

La configuración levanta dos Vite con la API simulada (`datosFidelidad.ts`, no usa ningún backend):

| Proyecto | Puerto | Bandera `VITE_FF_NAVEGACION_V2` | Archivos |
|---|---|---|---|
| `v2` | 3101 | `true` | `*.v2.spec.ts` |
| `viejo` | 3102 | `false` | `*.viejo.spec.ts` |

Anchos: 390 × 844 (celular) y 1440 × 900 (PC).

## Qué hay

| Archivo | Para qué |
|---|---|
| `especificacion.ts` | Valores del prototipo (ESPECIFICACION.md) y medidas fijadas de la portada vieja. `null` = la especificación no da el número: se revisa que sea parejo y se anota el valor real. |
| `medidas.ts` | Helper: columnas, ancho y alto de tarjeta, separación, elementos del encabezado, texto de la franja de arriba, orden de bloques, transiciones, color del subrayado. |
| `visual.ts` | `toHaveScreenshot` contra `referencias/<nombre>.png` con máscaras en fotos, productos, tiendas y precios. Si falta la referencia, la prueba se salta con el nombre del archivo que falta. |
| `marcas.v2.spec.ts` | Pestaña Marcas: encabezado, pestañas, título, orden de bloques, Colecciones (columnas, tarjetas, contenido) y visual. |
| `productos-explorar.v2.spec.ts` | Explorar (Detrás de cada negocio primero) y visual de Productos y Explorar. |
| `portada.viejo.spec.ts` | Bandera apagada: la portada vieja no cambia (sin pestañas, orden y columnas fijadas, captura). |
| `referencias/` | Imágenes del prototipo (las agrega la cuenta 1). Ver `referencias/LEEME.md`. |

## Resultados esperados hoy

Las pruebas `v2` quedan en **rojo** hasta que los PR del diseño Mixto 4 dejen la pantalla igual al prototipo: ese es
su trabajo. Las `viejo` tienen que estar siempre en verde.

Con la configuración general (`playwright.config.ts`, y el check E5 de CI que corre los specs tocados) estas pruebas
se saltan todas: solo corren en los proyectos `v2` y `viejo` de su configuración, para que el rojo esperado de `v2`
no trabe otros PR.
