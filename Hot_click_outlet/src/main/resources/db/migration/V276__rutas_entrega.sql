-- V276 (13-dic-2026): rutas de reparto por enlace (contra entrega con repartidor sin cuenta).
--
-- Aditiva e idempotente. El admin de plataforma arma una ruta con pedidos de Envío Normal y le manda al
-- repartidor un enlace con un token aleatorio. En la base solo queda el SHA-256 del token (hex, 64).
--   * expira_en: fin del día siguiente a la creación (hora de Costa Rica). revocada: el admin la anuló.
--   * resultado de cada parada: PENDIENTE | ENTREGADO | NO_ENTREGADO.
--   * efectivo_reportado: colones que el repartidor dijo haber cobrado (no acredita nada).
CREATE TABLE IF NOT EXISTS hot_click_ruta_entrega (
    id                      BIGSERIAL PRIMARY KEY,
    token_hash              VARCHAR(64)  NOT NULL,
    nombre_repartidor       VARCHAR(100) NOT NULL,
    telefono_whatsapp       VARCHAR(20)  NOT NULL,
    creada_por_usuario_id   BIGINT,
    creada_en               TIMESTAMP    NOT NULL DEFAULT NOW(),
    expira_en               TIMESTAMP    NOT NULL,
    revocada                BOOLEAN      NOT NULL DEFAULT FALSE,
    CONSTRAINT uq_ruta_entrega_token_hash UNIQUE (token_hash)
);

CREATE INDEX IF NOT EXISTS idx_ruta_entrega_creada ON hot_click_ruta_entrega (creada_en);

CREATE TABLE IF NOT EXISTS hot_click_ruta_entrega_pedido (
    id                  BIGSERIAL PRIMARY KEY,
    ruta_id             BIGINT      NOT NULL REFERENCES hot_click_ruta_entrega(id),
    pedido_id           BIGINT      NOT NULL REFERENCES hot_click_pedido_tb(id_pedido),
    orden               INT         NOT NULL,
    resultado           VARCHAR(20) NOT NULL DEFAULT 'PENDIENTE',
    efectivo_reportado  INT,
    motivo              VARCHAR(200),
    actualizado_en      TIMESTAMP,
    CONSTRAINT uq_ruta_entrega_pedido UNIQUE (ruta_id, pedido_id)
);

CREATE INDEX IF NOT EXISTS idx_ruta_entrega_pedido_pedido ON hot_click_ruta_entrega_pedido (pedido_id);
