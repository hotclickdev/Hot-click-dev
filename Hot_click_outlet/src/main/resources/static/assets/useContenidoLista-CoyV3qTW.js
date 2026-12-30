<<<<<<<< HEAD:Hot_click_outlet/src/main/resources/static/assets/useContenidoLista-BQi_O1j_.js
import{Mt as e}from"./marco-CJagVFlv.js";import{f as t}from"./TarjetaContenido-Ca1R4XLR.js";var n=6e4;function r(r,i=!0){let a=e({queryKey:[`contenido-publico`,`lista`,r.tipo??``,r.grupo??``,r.page??0,r.size??12],queryFn:()=>t.listar(r),enabled:i,staleTime:n,retry:!1});return{items:a.data?.items??[],cargando:a.isPending&&i,apagado:a.data===null}}export{r as t};
========
import{Mt as e}from"./marco-C5h-a0dp.js";import{f as t}from"./TarjetaContenido-DtQl_E9O.js";var n=6e4;function r(r,i=!0){let a=e({queryKey:[`contenido-publico`,`lista`,r.tipo??``,r.grupo??``,r.page??0,r.size??12],queryFn:()=>t.listar(r),enabled:i,staleTime:n,retry:!1});return{items:a.data?.items??[],cargando:a.isPending&&i,apagado:a.data===null}}export{r as t};
>>>>>>>> origin/master:Hot_click_outlet/src/main/resources/static/assets/useContenidoLista-CoyV3qTW.js
