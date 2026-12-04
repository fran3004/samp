-- V8: Ampliación del catálogo DEMO a 15 productos canónicos reales (5 existentes en V5 + 10 nuevos)
-- para las tiendas sin scraping en vivo (MERCADOLIBRE_CO, AMAZON_CO y TEMU_CO),
-- incluyendo GTIN verificables, atributos técnicos completos en product_attributes (para ejercitar
-- las 10 CompatibilityRule del asistente IA), imágenes verificadas e historial de 30 días (RF-22).

-- 1. Nuevas marcas y categorías (idempotente)
INSERT INTO brands (name) VALUES
    ('AMD'), ('MSI'), ('Corsair'), ('ASUS'), ('Kingston'),
    ('NZXT'), ('DeepCool'), ('LG'), ('Keychron')
ON CONFLICT (name) DO NOTHING;

INSERT INTO categories (name)
SELECT v.name
FROM (VALUES ('Componentes PC'), ('Almacenamiento'), ('Monitores')) AS v(name)
WHERE NOT EXISTS (SELECT 1 FROM categories c WHERE c.name = v.name);

-- 2. Diez nuevos productos canónicos reales (total 15 productos DEMO junto con los 5 de V5)
INSERT INTO products (brand_id, category_id, name, model)
SELECT b.id, c.id, p.name, p.model
FROM (VALUES
    ('AMD',      'Componentes PC', 'Procesador AMD Ryzen 5 7600 6 Núcleos 5.1 GHz AM5',             'Ryzen 5 7600'),
    ('MSI',      'Componentes PC', 'Tarjeta Madre MSI PRO B650M-P Micro-ATX AM5 DDR5',               'PRO B650M-P'),
    ('Corsair',  'Componentes PC', 'Memoria RAM Corsair Vengeance 32GB (2x16GB) DDR5 6000MHz',       'Vengeance 32GB DDR5'),
    ('ASUS',     'Componentes PC', 'Tarjeta Gráfica ASUS Dual GeForce RTX 4060 OC 8GB GDDR6',        'Dual RTX 4060 OC 8GB'),
    ('Kingston', 'Almacenamiento', 'SSD Kingston NV3 1TB M.2 NVMe PCIe 4.0 6000 MB/s',               'NV3 1TB'),
    ('Corsair',  'Componentes PC', 'Fuente de Poder Corsair CX650 650W 80 Plus Bronze',              'CX650'),
    ('NZXT',     'Componentes PC', 'Gabinete NZXT H5 Flow Mid-Tower ATX Cristal Templado',           'H5 Flow'),
    ('DeepCool', 'Componentes PC', 'Disipador CPU DeepCool AK400 Torre Aire 120mm AM5',              'AK400'),
    ('LG',       'Monitores',      'Monitor LG UltraGear 24GN65R-B 24" IPS FHD 144Hz 1ms',           '24GN65R-B'),
    ('Keychron', 'Periféricos',    'Teclado Mecánico Keychron K2 V2 Inalámbrico Bluetooth RGB',      'K2 V2')
) AS p(brand_name, cat_name, name, model)
JOIN brands b ON b.name = p.brand_name
JOIN categories c ON c.name = p.cat_name
WHERE NOT EXISTS (SELECT 1 FROM products pr WHERE pr.model = p.model);

-- 3. Identificadores GTIN verificables para los 10 nuevos productos
INSERT INTO product_identifiers (product_id, type, value)
SELECT pr.id, 'GTIN', v.gtin
FROM (VALUES
    ('Ryzen 5 7600',         '0730143314572'),
    ('PRO B650M-P',          '0824142318546'),
    ('Vengeance 32GB DDR5',  '0840006667278'),
    ('Dual RTX 4060 OC 8GB', '0197105204614'),
    ('NV3 1TB',              '0740617344790'),
    ('CX650',                '0840006684787'),
    ('H5 Flow',              '0810074842396'),
    ('AK400',                '6933412727446'),
    ('24GN65R-B',            '0195174046845'),
    ('K2 V2',                '0697222749031')
) AS v(model, gtin)
JOIN products pr ON pr.model = v.model
ON CONFLICT (type, value) DO NOTHING;

-- 4. Imágenes verificadas por URL para los 10 nuevos productos
INSERT INTO product_images (product_id, url, position)
SELECT pr.id, v.url, 0
FROM (VALUES
    ('Ryzen 5 7600',         'https://media.falabella.com.co/falabellaCO/149736763_01/public'),
    ('PRO B650M-P',          'https://media.falabella.com.co/falabellaCO/159652531_01/public'),
    ('Vengeance 32GB DDR5',  'https://media.falabella.com.co/falabellaCO/126596058_01/public'),
    ('Dual RTX 4060 OC 8GB', 'https://media.falabella.com.co/falabellaCO/124161912_01/public'),
    ('NV3 1TB',              'https://media.falabella.com.co/falabellaCO/159113099_01/public'),
    ('CX650',                'https://media.falabella.com.co/falabellaCO/142133887_01/public'),
    ('H5 Flow',              'https://media.falabella.com.co/falabellaCO/157621314_01/public'),
    ('AK400',                'https://media.falabella.com.co/falabellaCO/157162531_01/public'),
    ('24GN65R-B',            'https://media.falabella.com.co/falabellaCO/157044388_01/public'),
    ('K2 V2',                'https://media.falabella.com.co/falabellaCO/157499149_01/public')
) AS v(model, url)
JOIN products pr ON pr.model = v.model
WHERE NOT EXISTS (SELECT 1 FROM product_images pi WHERE pi.product_id = pr.id);

-- 5. Atributos técnicos en product_attributes (ejercitan las 10 CompatibilityRule de SAMP IA)
INSERT INTO product_attributes (product_id, name, value)
SELECT pr.id, a.attr_name, a.attr_value
FROM (VALUES
    -- 5 productos base de V5
    ('WH-1000XM5',           'color',                   'Negro'),
    ('WH-1000XM5',           'conectividad',            'Bluetooth 5.2 / ANC'),
    ('G502 HERO',            'dpi',                     '25600'),
    ('AF161',                'capacidad',               '5.2L'),
    ('CM478',                'puertos',                 '7 en 1 HDMI 4K / USB-C PD'),
    ('Nutella 350g',         'peso',                    '350g'),

    -- 6. CPU AMD Ryzen 5 7600
    ('Ryzen 5 7600',         'componente',              'CPU'),
    ('Ryzen 5 7600',         'socket',                  'AM5'),
    ('Ryzen 5 7600',         'memory_type',             'DDR5'),
    ('Ryzen 5 7600',         'tdp_watts',               '65'),
    ('Ryzen 5 7600',         'cpu_tier',                '3'),

    -- 7. Motherboard MSI PRO B650M-P
    ('PRO B650M-P',          'componente',              'MOTHERBOARD'),
    ('PRO B650M-P',          'socket',                  'AM5'),
    ('PRO B650M-P',          'memory_type',             'DDR5'),
    ('PRO B650M-P',          'mb_form_factor',          'MATX'),
    ('PRO B650M-P',          'storage_slots_available', '2'),

    -- 8. RAM Corsair Vengeance 32GB DDR5
    ('Vengeance 32GB DDR5',  'componente',              'RAM'),
    ('Vengeance 32GB DDR5',  'memory_type',             'DDR5'),
    ('Vengeance 32GB DDR5',  'capacidad',               '32GB (2x16GB) 6000MHz'),
    ('Vengeance 32GB DDR5',  'tdp_watts',               '10'),

    -- 9. GPU ASUS Dual RTX 4060 OC 8GB
    ('Dual RTX 4060 OC 8GB', 'componente',              'GPU'),
    ('Dual RTX 4060 OC 8GB', 'gpu_length_mm',           '227'),
    ('Dual RTX 4060 OC 8GB', 'tdp_watts',               '115'),
    ('Dual RTX 4060 OC 8GB', 'gpu_tier',                '3'),
    ('Dual RTX 4060 OC 8GB', 'vram',                    '8GB GDDR6'),

    -- 10. SSD Kingston NV3 1TB
    ('NV3 1TB',              'componente',              'STORAGE'),
    ('NV3 1TB',              'storage_interface',       'NVME'),
    ('NV3 1TB',              'tdp_watts',               '5'),
    ('NV3 1TB',              'lectura',                 '6000 MB/s'),

    -- 11. PSU Corsair CX650
    ('CX650',                'componente',              'PSU'),
    ('CX650',                'psu_watts',               '650'),
    ('CX650',                'certificacion',           '80 Plus Bronze'),

    -- 12. Case NZXT H5 Flow
    ('H5 Flow',              'componente',              'CASE'),
    ('H5 Flow',              'case_max_form_factor',    'ATX'),
    ('H5 Flow',              'case_max_gpu_mm',         '365'),
    ('H5 Flow',              'case_max_cooler_mm',      '165'),

    -- 13. Cooler DeepCool AK400
    ('AK400',                'componente',              'COOLER'),
    ('AK400',                'cooler_height_mm',        '155'),
    ('AK400',                'socket',                  'AM5'),
    ('AK400',                'ventilador',              '120mm PWM'),

    -- 14. Monitor LG UltraGear 24GN65R-B
    ('24GN65R-B',            'panel',                   'IPS 144Hz 1ms'),
    ('24GN65R-B',            'resolucion',              '1920x1080 FHD'),

    -- 15. Teclado Keychron K2 V2
    ('K2 V2',                'switches',                'Gateron Brown'),
    ('K2 V2',                'conectividad',            'Bluetooth 5.1 / USB-C')
) AS a(model, attr_name, attr_value)
JOIN products pr ON pr.model = a.model
ON CONFLICT (product_id, name) DO UPDATE SET value = EXCLUDED.value;

-- 6. Publicaciones en MERCADOLIBRE_CO, AMAZON_CO y TEMU_CO (23 nuevas publicaciones DEMO)
INSERT INTO store_products (store_id, product_id, external_id, title, url, match_level, match_confidence, match_method, brand_raw, model_raw, gtin_raw)
SELECT s.id, pr.id, v.ext_id, v.title, v.url, 1, 1.0000, 'GTIN_EXACT', b.name, pr.model, v.gtin
FROM (VALUES
    -- Oferta adicional Amazon para Ninja AF161 existente
    ('AMAZON_CO',       'AF161',                'B07S6529ZZ',     'Ninja AF161 Max XL Air Fryer 5.5 Quart',                          'https://www.amazon.com/dp/B07S6529ZZ',                 '0622356563093'),

    -- 6. AMD Ryzen 5 7600
    ('AMAZON_CO',       'Ryzen 5 7600',         'B0BMQJWBDM',     'Procesador AMD Ryzen 5 7600 6 Núcleos 5.1 GHz AM5',               'https://www.amazon.com/dp/B0BMQJWBDM',                 '0730143314572'),
    ('MERCADOLIBRE_CO', 'Ryzen 5 7600',         'MCO-R57600-01',  'Procesador AMD Ryzen 5 7600 AM5 6 Núcleos 12 Hilos',              'https://www.mercadolibre.com.co/p/MCO21456701',        '0730143314572'),

    -- 7. MSI PRO B650M-P
    ('AMAZON_CO',       'PRO B650M-P',          'B0C4FNK1R5',     'Tarjeta Madre MSI PRO B650M-P Micro-ATX AM5 DDR5',                'https://www.amazon.com/dp/B0C4FNK1R5',                 '0824142318546'),
    ('MERCADOLIBRE_CO', 'PRO B650M-P',          'MCO-B650M-01',   'Board MSI PRO B650M-P Socket AM5 DDR5 Micro-ATX',                 'https://www.mercadolibre.com.co/p/MCO22891002',        '0824142318546'),

    -- 8. Corsair Vengeance 32GB DDR5
    ('AMAZON_CO',       'Vengeance 32GB DDR5',  'B0BPTKD797',     'Memoria RAM Corsair Vengeance 32GB (2x16GB) DDR5 6000MHz',        'https://www.amazon.com/dp/B0BPTKD797',                 '0840006667278'),
    ('MERCADOLIBRE_CO', 'Vengeance 32GB DDR5',  'MCO-DDR5-01',    'RAM Corsair Vengeance DDR5 32GB 6000MHz Kit 2x16GB',              'https://www.mercadolibre.com.co/p/MCO23104503',        '0840006667278'),

    -- 9. ASUS Dual RTX 4060 OC 8GB
    ('AMAZON_CO',       'Dual RTX 4060 OC 8GB', 'B0C7W8GZMJ',     'Tarjeta Gráfica ASUS Dual GeForce RTX 4060 OC 8GB GDDR6',         'https://www.amazon.com/dp/B0C7W8GZMJ',                 '0197105204614'),
    ('MERCADOLIBRE_CO', 'Dual RTX 4060 OC 8GB', 'MCO-RTX4060-01', 'Tarjeta de Video ASUS Dual RTX 4060 OC 8GB GDDR6',                'https://www.mercadolibre.com.co/p/MCO24091204',        '0197105204614'),

    -- 10. Kingston NV3 1TB
    ('AMAZON_CO',       'NV3 1TB',              'B0DBR3DZVD',     'SSD Kingston NV3 1TB M.2 NVMe PCIe 4.0 6000 MB/s',                'https://www.amazon.com/dp/B0DBR3DZVD',                 '0740617344790'),
    ('MERCADOLIBRE_CO', 'NV3 1TB',              'MCO-NV3-01',     'Disco Sólido SSD Kingston NV3 1TB M.2 NVMe PCIe 4.0',             'https://www.mercadolibre.com.co/p/MCO25118805',        '0740617344790'),
    ('TEMU_CO',         'NV3 1TB',              'TEMU-NV3-01',    'SSD Kingston NV3 1TB M.2 NVMe Gen4 Alta Velocidad',               'https://www.temu.com/co/goods-kingston-nv3-1tb.html',  '0740617344790'),

    -- 11. Corsair CX650
    ('AMAZON_CO',       'CX650',                'B0CK8T7Q9R',     'Fuente de Poder Corsair CX650 650W 80 Plus Bronze',               'https://www.amazon.com/dp/B0CK8T7Q9R',                 '0840006684787'),
    ('MERCADOLIBRE_CO', 'CX650',                'MCO-CX650-01',   'Fuente Corsair CX650 650W Reales 80 Plus Bronze',                 'https://www.mercadolibre.com.co/p/MCO26003406',        '0840006684787'),

    -- 12. NZXT H5 Flow
    ('MERCADOLIBRE_CO', 'H5 Flow',              'MCO-H5FLOW-01',  'Gabinete NZXT H5 Flow Mid-Tower ATX Cristal Templado',            'https://www.mercadolibre.com.co/p/MCO27119007',        '0810074842396'),
    ('AMAZON_CO',       'H5 Flow',              'B0B6Y15C5L',     'NZXT H5 Flow Compact ATX Mid-Tower PC Gaming Case',               'https://www.amazon.com/dp/B0B6Y15C5L',                 '0810074842396'),

    -- 13. DeepCool AK400
    ('TEMU_CO',         'AK400',                'TEMU-AK400-01',  'Disipador CPU DeepCool AK400 Torre Aire 120mm AM5',               'https://www.temu.com/co/goods-deepcool-ak400.html',    '6933412727446'),
    ('MERCADOLIBRE_CO', 'AK400',                'MCO-AK400-01',   'Cooler Torre DeepCool AK400 120mm Negro AM5/AM4',                 'https://www.mercadolibre.com.co/p/MCO28451208',        '6933412727446'),

    -- 14. LG UltraGear 24GN65R-B
    ('AMAZON_CO',       '24GN65R-B',            'B0BQPSX5CR',     'Monitor LG UltraGear 24GN65R-B 24" IPS FHD 144Hz 1ms',            'https://www.amazon.com/dp/B0BQPSX5CR',                 '0195174046845'),
    ('MERCADOLIBRE_CO', '24GN65R-B',            'MCO-LG24-01',    'Monitor Gamer LG UltraGear 24 Pulgadas IPS 144Hz 1ms',            'https://www.mercadolibre.com.co/p/MCO29018409',        '0195174046845'),

    -- 15. Keychron K2 V2
    ('TEMU_CO',         'K2 V2',                'TEMU-K2V2-01',   'Teclado Mecánico Keychron K2 V2 Inalámbrico RGB 75%',             'https://www.temu.com/co/goods-keychron-k2-v2.html',    '0697222749031'),
    ('AMAZON_CO',       'K2 V2',                'B07QBPDWLS',     'Keychron K2 V2 Wireless Mechanical Keyboard RGB',                 'https://www.amazon.com/dp/B07QBPDWLS',                 '0697222749031'),
    ('MERCADOLIBRE_CO', 'K2 V2',                'MCO-K2V2-01',    'Teclado Mecánico Inalámbrico Keychron K2 V2 RGB',                 'https://www.mercadolibre.com.co/p/MCO29944110',        '0697222749031')
) AS v(store_code, model, ext_id, title, url, gtin)
JOIN stores s ON s.code = v.store_code
JOIN products pr ON pr.model = v.model
LEFT JOIN brands b ON b.id = pr.brand_id
ON CONFLICT (store_id, external_id) DO NOTHING;

-- 7. Ofertas vigentes para las 23 nuevas publicaciones (con envío/impuestos transparentes y final_price_ref USD)
INSERT INTO offers (store_product_id, price_amount, currency_code, shipping_amount, shipping_known, tax_amount, tax_known, final_price_ref, availability, source_url, is_current)
SELECT sp.id, v.price, v.cur, v.ship, v.ship_ok, v.tax, v.tax_ok, v.ref_usd, 'IN_STOCK', sp.url, TRUE
FROM (VALUES
    ('B07S6529ZZ',      129.99, 'USD',     0.00, TRUE,   0.00, TRUE,  129.99),
    ('B0BMQJWBDM',      189.00, 'USD',     0.00, TRUE,   0.00, TRUE,  189.00),
    ('MCO-R57600-01', 869900.00, 'COP',    0.00, TRUE,   0.00, TRUE,  204.68),
    ('B0C4FNK1R5',      119.99, 'USD',     0.00, TRUE,   0.00, TRUE,  119.99),
    ('MCO-B650M-01',  579900.00, 'COP',    0.00, TRUE,   0.00, TRUE,  136.45),
    ('B0BPTKD797',       99.99, 'USD',     0.00, TRUE,   0.00, TRUE,   99.99),
    ('MCO-DDR5-01',   469900.00, 'COP',    0.00, TRUE,   0.00, TRUE,  110.56),
    ('B0C7W8GZMJ',      299.99, 'USD',     0.00, TRUE,  57.00, TRUE,  356.99),
    ('MCO-RTX4060-01',1449900.00,'COP',    0.00, TRUE,   0.00, TRUE,  341.15),
    ('B0DBR3DZVD',       59.99, 'USD',     0.00, TRUE,   0.00, TRUE,   59.99),
    ('MCO-NV3-01',    269900.00, 'COP',    0.00, TRUE,   0.00, TRUE,   63.51),
    ('TEMU-NV3-01',   249900.00, 'COP',    0.00, TRUE,   NULL, FALSE,  58.80),
    ('B0CK8T7Q9R',       64.99, 'USD',     0.00, TRUE,   0.00, TRUE,   64.99),
    ('MCO-CX650-01',  289900.00, 'COP',    0.00, TRUE,   0.00, TRUE,   68.21),
    ('MCO-H5FLOW-01', 419900.00, 'COP',18000.00, TRUE,   0.00, TRUE,  103.04),
    ('B0B6Y15C5L',       84.99, 'USD',     NULL, FALSE,  0.00, TRUE,   84.99),
    ('TEMU-AK400-01', 134900.00, 'COP',    0.00, TRUE,   0.00, TRUE,   31.74),
    ('MCO-AK400-01',  149900.00, 'COP',    0.00, TRUE,   0.00, TRUE,   35.27),
    ('B0BQPSX5CR',      149.99, 'USD',     0.00, TRUE,   0.00, TRUE,  149.99),
    ('MCO-LG24-01',   689900.00, 'COP',    0.00, TRUE,   0.00, TRUE,  162.33),
    ('TEMU-K2V2-01',  259900.00, 'COP',    0.00, TRUE,   0.00, TRUE,   61.15),
    ('B07QBPDWLS',       79.00, 'USD',     0.00, TRUE,   0.00, TRUE,   79.00),
    ('MCO-K2V2-01',   349900.00, 'COP',    0.00, TRUE,   0.00, TRUE,   82.33)
) AS v(ext_id, price, cur, ship, ship_ok, tax, tax_ok, ref_usd)
JOIN store_products sp ON sp.external_id = v.ext_id
WHERE NOT EXISTS (SELECT 1 FROM offers o WHERE o.store_product_id = sp.id AND o.is_current = TRUE);

-- 8. Historial de 30 días (RF-22) para todas las ofertas vigentes que aún no tienen serie
INSERT INTO price_history (offer_id, store_product_id, price, currency, shipping, final_price_ref, availability, recorded_at)
SELECT o.id,
       o.store_product_id,
       ROUND((o.price_amount * (1 + (SIN((d.day_offset + o.id) * 0.45) * 0.05)))::numeric, 2),
       o.currency_code,
       o.shipping_amount,
       ROUND((o.final_price_ref * (1 + (SIN((d.day_offset + o.id) * 0.45) * 0.05)))::numeric, 2),
       o.availability,
       NOW() - (d.day_offset || ' days')::interval
FROM offers o
CROSS JOIN generate_series(0, 29) AS d(day_offset)
WHERE o.is_current = TRUE
  AND NOT EXISTS (SELECT 1 FROM price_history ph WHERE ph.offer_id = o.id);
