-- V6: Limpieza de publicaciones de AliExpress contaminadas con GTIN ajeno (AUD-003),
-- actualización de fotografías DEMO verificadas (AUD-011) y persistencia de show_demo (AUD-013).

-- 1. Columna show_demo en user_preferences (idempotente)
ALTER TABLE user_preferences
    ADD COLUMN IF NOT EXISTS show_demo BOOLEAN NOT NULL DEFAULT TRUE;

-- 2. Desactivar ofertas y publicaciones de AliExpress mal vinculadas al GTIN de Nutella (3017620422003)
UPDATE offers
SET is_current = FALSE
WHERE is_current = TRUE
  AND store_product_id IN (
      SELECT sp.id
      FROM store_products sp
      JOIN stores s ON s.id = sp.store_id
      WHERE s.code = 'ALIEXPRESS_CO'
        AND sp.gtin_raw = '3017620422003'
        AND LOWER(sp.title) NOT LIKE '%nutella%'
        AND LOWER(sp.title) NOT LIKE '%avellana%'
  );

UPDATE store_products sp
SET active = FALSE,
    product_id = NULL,
    gtin_raw = NULL,
    match_method = 'UNVERIFIED_CLEANED'
FROM stores s
WHERE s.id = sp.store_id
  AND s.code = 'ALIEXPRESS_CO'
  AND sp.gtin_raw = '3017620422003'
  AND LOWER(sp.title) NOT LIKE '%nutella%'
  AND LOWER(sp.title) NOT LIKE '%avellana%';

-- 3. Reemplazar URLs de fotografías DEMO erróneas (licuadora, monitor gamer, etc.) por fotos verificadas
UPDATE product_images
SET url = 'https://media.falabella.com.co/falabellaCO/71325049_1/public'
WHERE url = 'https://images.unsplash.com/photo-1618366712010-f4ae9c647dcb?w=600';

UPDATE product_images
SET url = 'https://media.falabella.com.co/falabellaCO/127666903_01/public'
WHERE url = 'https://images.unsplash.com/photo-1527814050087-3793815479db?w=600';

UPDATE product_images
SET url = 'https://media.falabella.com.co/falabellaCO/73646009_1/public'
WHERE url = 'https://images.unsplash.com/photo-1585515320310-259814833e62?w=600';

UPDATE product_images
SET url = 'https://media.falabella.com.co/falabellaCO/151668580_01/public'
WHERE url = 'https://images.unsplash.com/photo-1625842268584-8f3296236761?w=600';

UPDATE store_product_images
SET url = 'https://media.falabella.com.co/falabellaCO/71325049_1/public'
WHERE url = 'https://images.unsplash.com/photo-1618366712010-f4ae9c647dcb?w=600';

UPDATE store_product_images
SET url = 'https://media.falabella.com.co/falabellaCO/127666903_01/public'
WHERE url = 'https://images.unsplash.com/photo-1527814050087-3793815479db?w=600';

UPDATE store_product_images
SET url = 'https://media.falabella.com.co/falabellaCO/73646009_1/public'
WHERE url = 'https://images.unsplash.com/photo-1585515320310-259814833e62?w=600';

UPDATE store_product_images
SET url = 'https://media.falabella.com.co/falabellaCO/151668580_01/public'
WHERE url = 'https://images.unsplash.com/photo-1625842268584-8f3296236761?w=600';
