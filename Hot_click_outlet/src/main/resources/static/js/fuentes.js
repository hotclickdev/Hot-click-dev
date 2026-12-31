/* Aplica la hoja de fuentes de marca sin frenar el primer pintado (N-014): el <link rel="preload"> del index.html la
   baja y acá se vuelve hoja de estilos. Mientras llega se ve la fuente del sistema (display=swap).
   Archivo externo para cumplir la CSP (script-src sin unsafe-inline: un onload en el <link> quedaría bloqueado). */
(function () {
  var precarga = document.querySelector('link[data-hc-fuentes]')
  if (!precarga) return
  var hoja = document.createElement('link')
  hoja.rel = 'stylesheet'
  hoja.href = precarga.href
  document.head.appendChild(hoja)
})()
