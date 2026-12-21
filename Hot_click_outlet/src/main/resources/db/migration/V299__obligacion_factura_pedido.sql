-- V299 (20-dic-2026): recargo diferido por factura de pedido incumplida. Aditiva e idempotente, sin DROP.
-- Interruptor general (apagado por defecto): con el valor false nada del dinero actual cambia.
ALTER TABLE hot_click_config_fiscal_tb ADD COLUMN IF NOT EXISTS factura_recargo_enabled BOOLEAN NOT NULL DEFAULT FALSE;

-- Suspension del negocio por recargo sin pagar (reversible: se guarda si la tienda ya estaba pausada).
ALTER TABLE hot_click_empresa_tb ADD COLUMN IF NOT EXISTS suspendido_factura BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE hot_click_empresa_tb ADD COLUMN IF NOT EXISTS suspendido_factura_en TIMESTAMP;
ALTER TABLE hot_click_empresa_tb ADD COLUMN IF NOT EXISTS pausa_previa_suspension BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE IF NOT EXISTS hot_click_obligacion_factura_tb (
    id_obligacion          BIGSERIAL    PRIMARY KEY,
    fk_id_pedido           BIGINT       NOT NULL,
    fk_id_empresa          BIGINT       NOT NULL,
    estado                 VARCHAR(40)  NOT NULL,
    modalidad              VARCHAR(10)  NOT NULL DEFAULT 'NEGOCIO',
    receptor_cedula        VARCHAR(30),
    receptor_nombre        VARCHAR(150),
    receptor_correo        VARCHAR(150),
    solicitada_en          TIMESTAMP    NOT NULL,
    fecha_limite           TIMESTAMP    NOT NULL,
    recordatorio_5_en      TIMESTAMP,
    recordatorio_10_en     TIMESTAMP,
    recordatorio_14_en     TIMESTAMP,
    xml_path               VARCHAR(300),
    clave_xml              VARCHAR(60),
    cumplida_en            TIMESTAMP,
    recargo_pct            NUMERIC(5,2),
    recargo_crc            BIGINT,
    vencida_en             TIMESTAMP,
    fk_enlace_pago         BIGINT,
    enlaces_previos        VARCHAR(200),
    enlace_avisado_en      TIMESTAMP,
    enlace_intentos        INTEGER      NOT NULL DEFAULT 0,
    enlace_ultimo_intento_en TIMESTAMP,
    enlace_ultimo_error    VARCHAR(80),
    alerta_admin_en        TIMESTAMP,
    recargo_pagado_en      TIMESTAMP,
    suspendida_en          TIMESTAMP,
    a_contactar_en         TIMESTAMP,
    contactado             BOOLEAN      NOT NULL DEFAULT FALSE,
    contactado_en          TIMESTAMP,
    contacto_nota          VARCHAR(500),
    anulada_en             TIMESTAMP,
    anulada_motivo         VARCHAR(60),
    version                BIGINT       NOT NULL DEFAULT 0,
    creado_en              TIMESTAMP    NOT NULL DEFAULT NOW(),
    actualizado_en         TIMESTAMP    NOT NULL DEFAULT NOW()
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_obligacion_factura_pedido ON hot_click_obligacion_factura_tb (fk_id_pedido);
CREATE INDEX IF NOT EXISTS idx_obligacion_factura_estado_limite ON hot_click_obligacion_factura_tb (estado, fecha_limite);
CREATE INDEX IF NOT EXISTS idx_obligacion_factura_empresa_estado ON hot_click_obligacion_factura_tb (fk_id_empresa, estado);
CREATE INDEX IF NOT EXISTS idx_obligacion_factura_enlace ON hot_click_obligacion_factura_tb (fk_enlace_pago);
