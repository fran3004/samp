-- V7: Limpieza de precios corruptos en AliExpress (concatenación DOM 5050 USD, redirección aliexpress.us
-- con IDs desplazados 32568/22518, precios señuelo de bienvenida <= $3.00 USD / <= $6.000 COP y outliers),
-- retiro automático de semillas sintéticas DEMO en tiendas que ya poseen catálogo real,
-- y sincronización honesta de stores.data_kind.

-- 1. Desactivar ofertas vigentes de AliExpress contaminadas por aliexpress.us, bienvenida o concatenación DOM
UPDATE offers o
SET is_current = FALSE
FROM store_products sp
JOIN stores s ON s.id = sp.store_id
WHERE o.store_product_id = sp.id
  AND o.is_current = TRUE
  AND s.code = 'ALIEXPRESS_CO'
  AND (
      sp.url LIKE 'https://www.aliexpress.us/%'
      OR sp.external_id LIKE 'ALI-32568%'
      OR sp.external_id LIKE 'ALI-22518%'
      OR (o.currency_code = 'COP' AND (o.price_amount <= 6000 OR o.price_amount > 3500000))
      OR (o.currency_code = 'USD' AND (o.price_amount <= 3.00 OR o.price_amount > 1000.00))
  );

UPDATE store_products sp
SET active = FALSE
FROM stores s
WHERE s.id = sp.store_id
  AND s.code = 'ALIEXPRESS_CO'
  AND sp.active = TRUE
  AND (
      sp.url LIKE 'https://www.aliexpress.us/%'
      OR sp.external_id LIKE 'ALI-32568%'
      OR sp.external_id LIKE 'ALI-22518%'
      OR NOT EXISTS (
          SELECT 1 FROM offers o WHERE o.store_product_id = sp.id AND o.is_current = TRUE
      )
  );

-- 2. Retirar filas sintéticas de semilla DEMO únicamente en tiendas que ya cuentan con ofertas reales de scraper
WITH stores_with_real_offers AS (
    SELECT DISTINCT sp.store_id
    FROM store_products sp
    JOIN offers o ON o.store_product_id = sp.id AND o.is_current = TRUE
    JOIN store_product_images spi ON spi.store_product_id = sp.id AND spi.source = 'SCRAPER'
    WHERE sp.active = TRUE
      AND sp.external_id NOT IN (
          'MCO-XM5-01', 'FAL-XM5-01', 'MCO-G502-01', 'ALI-G502-01',
          'FAL-AIR-01', 'MCO-AIR-01', 'TEMU-HUB-01', 'ALI-HUB-01', 'MCO-NUT-01'
      )
)
UPDATE offers o
SET is_current = FALSE
FROM store_products sp
JOIN stores_with_real_offers r ON r.store_id = sp.store_id
WHERE o.store_product_id = sp.id
  AND o.is_current = TRUE
  AND sp.external_id IN (
      'MCO-XM5-01', 'FAL-XM5-01', 'MCO-G502-01', 'ALI-G502-01',
      'FAL-AIR-01', 'MCO-AIR-01', 'TEMU-HUB-01', 'ALI-HUB-01', 'MCO-NUT-01'
  );

WITH stores_with_real_offers AS (
    SELECT DISTINCT sp.store_id
    FROM store_products sp
    JOIN offers o ON o.store_product_id = sp.id AND o.is_current = TRUE
    JOIN store_product_images spi ON spi.store_product_id = sp.id AND spi.source = 'SCRAPER'
    WHERE sp.active = TRUE
      AND sp.external_id NOT IN (
          'MCO-XM5-01', 'FAL-XM5-01', 'MCO-G502-01', 'ALI-G502-01',
          'FAL-AIR-01', 'MCO-AIR-01', 'TEMU-HUB-01', 'ALI-HUB-01', 'MCO-NUT-01'
      )
)
UPDATE store_products sp
SET active = FALSE
FROM stores_with_real_offers r
WHERE sp.store_id = r.store_id
  AND sp.active = TRUE
  AND sp.external_id IN (
      'MCO-XM5-01', 'FAL-XM5-01', 'MCO-G502-01', 'ALI-G502-01',
      'FAL-AIR-01', 'MCO-AIR-01', 'TEMU-HUB-01', 'ALI-HUB-01', 'MCO-NUT-01'
  );

-- 3. Sincronizar honestamente stores.data_kind ('REAL' solo si tiene ofertas vigentes con evidencia SCRAPER)
UPDATE stores s
SET data_kind = CASE
    WHEN EXISTS (
        SELECT 1
        FROM store_products sp
        JOIN offers o ON o.store_product_id = sp.id AND o.is_current = TRUE
        JOIN store_product_images spi ON spi.store_product_id = sp.id AND spi.source = 'SCRAPER'
        WHERE sp.store_id = s.id AND sp.active = TRUE
    ) THEN 'REAL'
    ELSE 'DEMO'
END;
