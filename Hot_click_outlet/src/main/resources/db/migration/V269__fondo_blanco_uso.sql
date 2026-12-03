-- V269 (1-dic-2026): cupo mensual del botón "Fondo blanco" (quitar el fondo de la foto de un producto).
--
-- Aditiva e idempotente. No toca tablas existentes ni datos.
--   * hot_click_fondo_blanco_uso_tb: una fila por negocio y mes con las fotos procesadas.
--     El backend reserva un cupo antes de procesar y lo devuelve si el trabajo falla.
-- No se guardan imágenes en la base.

CREATE TABLE IF NOT EXISTS hot_click_fondo_blanco_uso_tb (
    id_uso         BIGSERIAL PRIMARY KEY,
    fk_id_empresa  BIGINT   NOT NULL,
    anio           INTEGER  NOT NULL,
    mes            INTEGER  NOT NULL,
    usados         INTEGER  NOT NULL DEFAULT 0,
    CONSTRAINT uq_fondo_blanco_uso_empresa_mes UNIQUE (fk_id_empresa, anio, mes)
);
