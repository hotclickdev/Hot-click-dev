-- V297 (4-dic-2026): producto publicado que se oculta solo porque el filtro rechazó una de sus fotos.
--
-- Decisión del dueño (4-dic-2026): en modo `activo`, si una foto de un producto visible queda RECHAZADA,
-- el producto pasa a visible_catalogo=false y se avisa al vendedor y al admin (sin la foto ni su URL).
-- Esta tabla guarda por qué se ocultó, para poder revertirlo: el producto vuelve a mostrarse solo si
-- lo ocultó este flujo (o sea, estaba visible antes) y el admin aprueba la foto o el vendedor la cambia.
--
-- Aditiva e idempotente. No toca tablas existentes ni datos.

CREATE TABLE IF NOT EXISTS hot_click_producto_oculto_foto_tb (
    id_oculto        BIGSERIAL PRIMARY KEY,
    fk_id_producto   BIGINT       NOT NULL,
    fk_id_imagen     BIGINT       NOT NULL,
    motivo           VARCHAR(200),
    oculto_en        TIMESTAMP    NOT NULL DEFAULT now(),
    restaurado_en    TIMESTAMP,
    restaurado_por   VARCHAR(40)
);

CREATE INDEX IF NOT EXISTS ix_producto_oculto_foto_producto
    ON hot_click_producto_oculto_foto_tb (fk_id_producto) WHERE restaurado_en IS NULL;
CREATE INDEX IF NOT EXISTS ix_producto_oculto_foto_imagen
    ON hot_click_producto_oculto_foto_tb (fk_id_imagen) WHERE restaurado_en IS NULL;
