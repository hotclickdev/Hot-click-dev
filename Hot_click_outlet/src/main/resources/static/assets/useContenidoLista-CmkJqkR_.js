<<<<<<<< HEAD:Hot_click_outlet/src/main/resources/static/assets/useContenidoLista-CmkJqkR_.js
import{Ot as e}from"./marco-vQSEGS_K.js";import{f as t}from"./TarjetaContenido-B9yeTZ7L.js";var n=6e4;function r(r,i=!0){let a=e({queryKey:[`contenido-publico`,`lista`,r.tipo??``,r.grupo??``,r.page??0,r.size??12],queryFn:()=>t.listar(r),enabled:i,staleTime:n,retry:!1});return{items:a.data?.items??[],cargando:a.isPending&&i,apagado:a.data===null}}export{r as t};
========
import{Mt as e}from"./marco-jUnh9FQF.js";import{f as t}from"./TarjetaContenido-Bx7weta7.js";var n=6e4;function r(r,i=!0){let a=e({queryKey:[`contenido-publico`,`lista`,r.tipo??``,r.grupo??``,r.page??0,r.size??12],queryFn:()=>t.listar(r),enabled:i,staleTime:n,retry:!1});return{items:a.data?.items??[],cargando:a.isPending&&i,apagado:a.data===null}}export{r as t};
>>>>>>>> origin/master:Hot_click_outlet/src/main/resources/static/assets/useContenidoLista-DCWjs0Oy.js
