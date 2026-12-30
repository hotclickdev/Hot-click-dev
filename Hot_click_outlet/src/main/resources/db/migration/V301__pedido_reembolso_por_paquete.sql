-- V301: reembolso por pedido (paquete) de una compra con varios negocios (un cobro de ONVO, varios pedidos).
CREATE TABLE IF NOT EXISTS hot_click_pedido_reembolso_tb (
    id_pedido_reembolso  BIGSERIAL    PRIMARY KEY,
    fk_id_pedido         BIGINT       NOT NULL,
    fk_id_pago           BIGINT       NOT NULL,
    monto                INTEGER      NOT NULL CHECK (monto > 0),
    estado               VARCHAR(12)  NOT NULL,
    onvo_reembolso_id    VARCHAR(64),
    idempotency_key      VARCHAR(80),
    error                VARCHAR(300),
    estado_pedido_previo VARCHAR(30),
    solicitado_por       VARCHAR(120),
    resuelto_por         VARCHAR(120),
    resolucion           VARCHAR(24),
    creado_en            TIMESTAMP    NOT NULL DEFAULT NOW(),
    actualizado_en       TIMESTAMP    NOT NULL DEFAULT NOW()
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_pedido_reembolso_pedido ON hot_click_pedido_reembolso_tb (fk_id_pedido);
CREATE UNIQUE INDEX IF NOT EXISTS uq_pedido_reembolso_onvo_id ON hot_click_pedido_reembolso_tb (onvo_reembolso_id) WHERE onvo_reembolso_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS ix_pedido_reembolso_pago ON hot_click_pedido_reembolso_tb (fk_id_pago);
