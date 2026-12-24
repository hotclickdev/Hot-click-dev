-- V306: Ocasiones (regalar, celebrar, antojo...). Catálogo chico de ocasiones y su relación con productos
-- (la fija el negocio a mano o la propone la IA). Solo aditiva e idempotente, sin DO $$ ni cambios de tipo.
CREATE TABLE IF NOT EXISTS hot_click_ocasion_tb (
    id_ocasion BIGSERIAL    PRIMARY KEY,
    slug       VARCHAR(60)  NOT NULL,
    nombre_es  VARCHAR(80)  NOT NULL,
    nombre_en  VARCHAR(80)  NOT NULL,
    nombre_pt  VARCHAR(80)  NOT NULL,
    icono      VARCHAR(40),
    orden      INTEGER      NOT NULL DEFAULT 0,
    activo     BOOLEAN      NOT NULL DEFAULT TRUE,
    CONSTRAINT uq_ocasion_slug UNIQUE (slug)
);

CREATE TABLE IF NOT EXISTS hot_click_producto_ocasion_tb (
    fk_id_producto BIGINT      NOT NULL REFERENCES hot_click_producto_tb (id_producto) ON DELETE CASCADE,
    fk_id_ocasion  BIGINT      NOT NULL REFERENCES hot_click_ocasion_tb (id_ocasion) ON DELETE CASCADE,
    origen         VARCHAR(10) NOT NULL DEFAULT 'MANUAL',
    creado_en      TIMESTAMP   NOT NULL DEFAULT NOW(),
    CONSTRAINT pk_producto_ocasion PRIMARY KEY (fk_id_producto, fk_id_ocasion),
    CONSTRAINT ck_producto_ocasion_origen CHECK (origen IN ('MANUAL', 'IA'))
);
CREATE INDEX IF NOT EXISTS ix_producto_ocasion_ocasion ON hot_click_producto_ocasion_tb (fk_id_ocasion, fk_id_producto);

INSERT INTO hot_click_ocasion_tb (slug, nombre_es, nombre_en, nombre_pt, icono, orden) VALUES
    ('regalar',         'Regalar',            'Gift ideas',        'Presentear',          'gift',      1),
    ('celebrar',        'Celebrar',           'Celebrate',         'Celebrar',            'party',     2),
    ('antojo',          'Antojo',             'Treat yourself',    'Desejo',              'cookie',    3),
    ('para-mama',       'Para mamá',          'For mom',           'Para a mãe',          'heart',     4),
    ('aventura',        'Aventura',           'Adventure',         'Aventura',            'compass',   5),
    ('fiesta',          'Fiesta',             'Party',             'Festa',               'music',     6),
    ('romantico',       'Romántico',          'Romantic',          'Romântico',           'rose',      7),
    ('hogar',           'Hogar',              'Home',              'Casa',                'home',      8),
    ('trabajo-estudio', 'Trabajo y estudio',  'Work and study',    'Trabalho e estudo',   'briefcase', 9),
    ('cuidarme',        'Cuidarme',           'Self-care',         'Cuidar de mim',       'sparkles',  10)
ON CONFLICT (slug) DO NOTHING;
