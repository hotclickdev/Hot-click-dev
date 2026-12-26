<<<<<<<< HEAD:Hot_click_outlet/src/main/resources/static/assets/cerrarSesion-C096sWII.js
import{t as e}from"./authService-WBaTQBdF.js";async function t(t){await e.cerrarTodasSesiones(t.token),t.guardarAviso(),t.cerrarLocal(),t.navegar(`/login`)}async function n(t){t.token&&await e.logout(null,t.token).catch(()=>{}),t.cerrarLocal(),t.avisar?.(),t.navegar(t.destino??`/`)}export{t as n,n as t};
========
import{t as e}from"./authService-BGNrKK4m.js";async function t(t){await e.cerrarTodasSesiones(t.token),t.guardarAviso(),t.cerrarLocal(),t.navegar(`/login`)}async function n(t){t.token&&await e.logout(null,t.token).catch(()=>{}),t.cerrarLocal(),t.avisar?.(),t.navegar(t.destino??`/`)}export{t as n,n as t};
>>>>>>>> origin/master:Hot_click_outlet/src/main/resources/static/assets/cerrarSesion-CiVoxf2c.js
