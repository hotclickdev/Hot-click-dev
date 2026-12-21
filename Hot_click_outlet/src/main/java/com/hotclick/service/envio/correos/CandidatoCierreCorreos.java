package com.hotclick.service.envio.correos;

import java.time.LocalDateTime;

/** Pedido por Correos en ENVIADO con guía: lo mínimo para consultar el rastreo sin cargar la entidad completa. */
public record CandidatoCierreCorreos(Long pedidoId, String numeroGuia, LocalDateTime fechaEnvio) {}
