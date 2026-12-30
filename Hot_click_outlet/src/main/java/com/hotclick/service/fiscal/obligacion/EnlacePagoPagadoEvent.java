package com.hotclick.service.fiscal.obligacion;

/** Un enlace de pago único de ONVO quedó PAGADO (confirmado por GET a ONVO). */
public record EnlacePagoPagadoEvent(Long enlaceId, Long empresaId) {}
