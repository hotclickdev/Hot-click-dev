-- V305: el historial del copiloto pasa de ser por negocio a ser por usuario (M1 PR #949).
-- Aditiva e idempotente. Los mensajes anteriores quedan con fk_id_usuario NULL: solo los ve el dueño.
ALTER TABLE hot_click_ai_mensaje_tb
    ADD COLUMN IF NOT EXISTS fk_id_usuario BIGINT REFERENCES hot_click_usuario_tb(id_usuario) ON DELETE SET NULL;

CREATE INDEX IF NOT EXISTS idx_ai_msg_empresa_usuario
    ON hot_click_ai_mensaje_tb (fk_id_empresa, fk_id_usuario, fecha_creacion DESC);
