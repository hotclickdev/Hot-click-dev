-- V287 (16-dic-2026): registro de correos transaccionales ya enviados, para no repetirlos.
--
-- Aditiva e idempotente (IF NOT EXISTS, sin DROP). Un correo (tipo) sobre un recurso (referencia_tipo + referencia_id)
-- para un destinatario (rol: COMPRADOR o NEGOCIO) se envía una sola vez: el servicio inserta con ON CONFLICT DO NOTHING
-- y solo envía si insertó la fila. Si el envío falla, borra la fila para poder reintentar.
-- No guarda correos ni nombres: solo el rol del destinatario.
CREATE TABLE IF NOT EXISTS hot_click_notificacion_correo_log (
    id              BIGSERIAL    PRIMARY KEY,
    tipo            VARCHAR(40)  NOT NULL,
    referencia_tipo VARCHAR(30)  NOT NULL,
    referencia_id   BIGINT       NOT NULL,
    destinatario    VARCHAR(20)  NOT NULL,
    enviado_en      TIMESTAMP    NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_notificacion_correo_log UNIQUE (tipo, referencia_tipo, referencia_id, destinatario)
);
