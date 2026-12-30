<<<<<<<< HEAD:Hot_click_outlet/src/main/resources/static/assets/cerrarSesion-DiKR-r-n.js
import{t as e}from"./authService-CEcY31_h.js";async function t(t){await e.cerrarTodasSesiones(t.token),t.guardarAviso(),t.cerrarLocal(),t.navegar(`/login`)}async function n(t){t.token&&await e.logout(null,t.token).catch(()=>{}),t.cerrarLocal(),t.avisar?.(),t.navegar(t.destino??`/`)}export{t as n,n as t};
========
import{t as e}from"./authService-Cxm4Tl8r.js";async function t(t){await e.cerrarTodasSesiones(t.token),t.guardarAviso(),t.cerrarLocal(),t.navegar(`/login`)}async function n(t){t.token&&await e.logout(null,t.token).catch(()=>{}),t.cerrarLocal(),t.avisar?.(),t.navegar(t.destino??`/`)}export{t as n,n as t};
>>>>>>>> origin/master:Hot_click_outlet/src/main/resources/static/assets/cerrarSesion-FtXQ1skq.js
