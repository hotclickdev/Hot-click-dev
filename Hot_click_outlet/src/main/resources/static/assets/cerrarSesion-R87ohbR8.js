<<<<<<<< HEAD:Hot_click_outlet/src/main/resources/static/assets/cerrarSesion-DQmt1n1u.js
import{t as e}from"./authService-Dy8sQCjQ.js";async function t(t){await e.cerrarTodasSesiones(t.token),t.guardarAviso(),t.cerrarLocal(),t.navegar(`/login`)}async function n(t){t.token&&await e.logout(null,t.token).catch(()=>{}),t.cerrarLocal(),t.avisar?.(),t.navegar(t.destino??`/`)}export{t as n,n as t};
========
import{t as e}from"./authService-440JuFUu.js";async function t(t){await e.cerrarTodasSesiones(t.token),t.guardarAviso(),t.cerrarLocal(),t.navegar(`/login`)}async function n(t){t.token&&await e.logout(null,t.token).catch(()=>{}),t.cerrarLocal(),t.avisar?.(),t.navegar(t.destino??`/`)}export{t as n,n as t};
>>>>>>>> 6e6bcaf:Hot_click_outlet/src/main/resources/static/assets/cerrarSesion-R87ohbR8.js
