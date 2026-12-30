-- V278 (15-dic-2026): M-QR, cobro por QR de ONVO en una parada de la ruta del repartidor.
--
-- Aditiva e idempotente. Cuando el comprador de una contra entrega no quiere pagar en efectivo, el repartidor
-- genera un enlace de pago de ONVO por el monto exacto del pedido. El pago lo confirma siempre una relectura por
-- GET a ONVO (webhook o conciliación), nunca el navegador.
--   * estado: CREADO (abierto) | PAGADO | CANCELADO | EXPIRADO | PAGADO_CONFLICTO (cobró pero el pedido ya estaba
--     pagado o cancelado: reembolso manual del admin).
--   * Un solo QR abierto por pedido (índice único parcial): mientras exista, no se confirma efectivo.
CREATE TABLE IF NOT EXISTS hot_click_cobro_qr_parada (
    id               BIGSERIAL PRIMARY KEY,
    pedido_id        BIGINT       NOT NULL REFERENCES hot_click_pedido_tb(id_pedido),
    ruta_id          BIGINT       NOT NULL REFERENCES hot_click_ruta_entrega(id),
    monto_crc        INT          NOT NULL,
    onvo_session_id  VARCHAR(100) NOT NULL,
    url              VARCHAR(500) NOT NULL,
    estado           VARCHAR(20)  NOT NULL DEFAULT 'CREADO',
    creado_en        TIMESTAMP    NOT NULL DEFAULT NOW(),
    expira_en        TIMESTAMP    NOT NULL,
    cerrado_en       TIMESTAMP,
    CONSTRAINT uq_cobro_qr_parada_sesion UNIQUE (onvo_session_id)
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_cobro_qr_parada_abierto
    ON hot_click_cobro_qr_parada (pedido_id) WHERE estado = 'CREADO';

CREATE INDEX IF NOT EXISTS idx_cobro_qr_parada_estado ON hot_click_cobro_qr_parada (estado, creado_en);

CREATE INDEX IF NOT EXISTS idx_cobro_qr_parada_pedido ON hot_click_cobro_qr_parada (pedido_id, creado_en);
