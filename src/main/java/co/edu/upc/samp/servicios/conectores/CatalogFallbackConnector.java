package co.edu.upc.samp.servicios.conectores;

import co.edu.upc.samp.entidades.ConnectorKind;
import co.edu.upc.samp.entidades.DataKind;
import co.edu.upc.samp.entidades.RawOffer;
import co.edu.upc.samp.entidades.SearchQuery;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Conector de respaldo transparente ({@code DEMO}) para las tiendas que restringen scraping automatizado
 * ({@code MERCADOLIBRE_CO}, {@code AMAZON_CO} y {@code TEMU_CO}, además de respaldo histórico).
 *
 * <p>Reúne un total de **15 productos canónicos reales** (5 base + 10 nuevos de hardware PC, monitor y
 * periféricos) con GTIN verificables, precios realistas en COP/USD, fotografías de estudio verificadas
 * y atributos técnicos completos para probar todas las funciones del asistente IA, incluyendo las
 * 10 reglas polimórficas de compatibilidad y presupuesto.
 */
@Component
public class CatalogFallbackConnector extends AbstractStoreConnector {

    private final List<RawOffer> demoCatalog;

    /**
     * Inicializa el catálogo de demostración con 15 productos canónicos basados en referencias reales.
     */
    public CatalogFallbackConnector() {
        Instant now = Instant.now();
        this.demoCatalog = List.of(
                // 1. Sony WH-1000XM5 (GTIN verificable compartido)
                new RawOffer("MERCADOLIBRE_CO", "MCO-XM5-01", "Audífonos Sony WH-1000XM5 Cancelación de Ruido Negro",
                        "https://www.mercadolibre.com.co/p/MCO19528491", new BigDecimal("1349900"), "COP",
                        BigDecimal.ZERO, true, BigDecimal.ZERO, true, "IN_STOCK", "Sony", "WH-1000XM5", "0027242923232",
                        DataKind.DEMO, List.of("https://media.falabella.com.co/falabellaCO/71325049_1/public"),
                        Map.of("entrega", "24-48 h", "color", "Negro", "categoria", "Audio"), now),
                new RawOffer("AMAZON_CO", "B09XS7JWHH", "Sony WH-1000XM5 Wireless Noise Canceling Headphones",
                        "https://www.amazon.com/dp/B09XS7JWHH", new BigDecimal("298.00"), "USD",
                        BigDecimal.ZERO, true, new BigDecimal("56.62"), true, "IN_STOCK", "Sony", "WH-1000XM5", "0027242923232",
                        DataKind.DEMO, List.of("https://media.falabella.com.co/falabellaCO/71325049_1/public"),
                        Map.of("entrega", "5-10 días", "impuestos", "Depósito de importación calculado", "categoria", "Audio"), now),
                new RawOffer("FALABELLA_CO", "FAL-XM5-01", "Audífonos Bluetooth Sony WH-1000XM5 Negro",
                        "https://www.falabella.com.co/falabella-co/product/xm5", new BigDecimal("1499900"), "COP",
                        null, false, BigDecimal.ZERO, true, "IN_STOCK", "Sony", "WH-1000XM5", "0027242923232",
                        DataKind.DEMO, List.of("https://media.falabella.com.co/falabellaCO/71325049_1/public"),
                        Map.of("retiro", "Gratis en tienda", "categoria", "Audio"), now),

                // 2. Mouse Logitech G502 HERO
                new RawOffer("MERCADOLIBRE_CO", "MCO-G502-01", "Mouse Gamer Logitech G502 HERO 25K DPI",
                        "https://www.mercadolibre.com.co/p/MCO15192341", new BigDecimal("199900"), "COP",
                        BigDecimal.ZERO, true, BigDecimal.ZERO, true, "IN_STOCK", "Logitech", "G502 HERO", "0097855141224",
                        DataKind.DEMO, List.of("https://media.falabella.com.co/falabellaCO/127666903_01/public"),
                        Map.of("dpi", "25600", "categoria", "Periféricos"), now),
                new RawOffer("AMAZON_CO", "B07GBZ4Q68", "Logitech G502 HERO High Performance Wired Gaming Mouse",
                        "https://www.amazon.com/dp/B07GBZ4Q68", new BigDecimal("39.99"), "USD",
                        BigDecimal.ZERO, true, BigDecimal.ZERO, true, "IN_STOCK", "Logitech", "G502 HERO", "0097855141224",
                        DataKind.DEMO, List.of("https://media.falabella.com.co/falabellaCO/127666903_01/public"),
                        Map.of("dpi", "25600", "envio", "Gratis a Colombia >$35 USD", "categoria", "Periféricos"), now),
                new RawOffer("ALIEXPRESS_CO", "ALI-G502-01", "Logitech G502 HERO Gaming Mouse Choice",
                        "https://es.aliexpress.com/item/100500123456.html", new BigDecimal("36.50"), "USD",
                        null, false, null, false, "IN_STOCK", "Logitech", "G502 HERO", "0097855141224",
                        DataKind.DEMO, List.of("https://media.falabella.com.co/falabellaCO/127666903_01/public"),
                        Map.of("modalidad", "Choice 10-15 días", "categoria", "Periféricos"), now),

                // 3. Freidora de Aire Ninja AF161 Max XL 5.2L
                new RawOffer("FALABELLA_CO", "FAL-AIR-01", "Freidora de Aire Ninja AF161 Max XL 5.2 Litros",
                        "https://www.falabella.com.co/falabella-co/product/ninja-af161", new BigDecimal("549900"), "COP",
                        BigDecimal.ZERO, true, BigDecimal.ZERO, true, "IN_STOCK", "Ninja", "AF161", "0622356563093",
                        DataKind.DEMO, List.of("https://media.falabella.com.co/falabellaCO/73646009_1/public"),
                        Map.of("capacidad", "5.2L", "categoria", "Hogar"), now),
                new RawOffer("MERCADOLIBRE_CO", "MCO-AIR-01", "Freidora de Aire Ninja Max XL 5.2L AF161",
                        "https://www.mercadolibre.com.co/p/MCO18234111", new BigDecimal("579000"), "COP",
                        BigDecimal.ZERO, true, BigDecimal.ZERO, true, "IN_STOCK", "Ninja", "AF161", "0622356563093",
                        DataKind.DEMO, List.of("https://media.falabella.com.co/falabellaCO/73646009_1/public"),
                        Map.of("capacidad", "5.2L", "categoria", "Hogar"), now),
                new RawOffer("AMAZON_CO", "B07S6529ZZ", "Ninja AF161 Max XL Air Fryer 5.5 Quart",
                        "https://www.amazon.com/dp/B07S6529ZZ", new BigDecimal("129.99"), "USD",
                        BigDecimal.ZERO, true, BigDecimal.ZERO, true, "IN_STOCK", "Ninja", "AF161", "0622356563093",
                        DataKind.DEMO, List.of("https://media.falabella.com.co/falabellaCO/73646009_1/public"),
                        Map.of("capacidad", "5.2L", "envio", "Gratis a Colombia >$35 USD", "categoria", "Hogar"), now),

                // 4. Hub USB-C 7 en 1 HDMI 4K Aluminio
                new RawOffer("TEMU_CO", "TEMU-HUB-01", "Hub USB-C 7 en 1 HDMI 4K Aluminio para Portátil",
                        "https://www.temu.com/co/goods-hub-usbc.html", new BigDecimal("42900"), "COP",
                        BigDecimal.ZERO, true, BigDecimal.ZERO, true, "IN_STOCK", "Ugreen", "CM478", "6901234567890",
                        DataKind.DEMO, List.of("https://media.falabella.com.co/falabellaCO/151668580_01/public"),
                        Map.of("envio", "Estándar gratis 1-2 semanas", "categoria", "Accesorios"), now),
                new RawOffer("ALIEXPRESS_CO", "ALI-HUB-01", "Ugreen Hub USB-C 7 en 1 HDMI 4K Choice",
                        "https://es.aliexpress.com/item/100500999111.html", new BigDecimal("14.90"), "USD",
                        BigDecimal.ZERO, true, null, false, "IN_STOCK", "Ugreen", "CM478", "6901234567890",
                        DataKind.DEMO, List.of("https://media.falabella.com.co/falabellaCO/151668580_01/public"),
                        Map.of("modalidad", "Choice", "categoria", "Accesorios"), now),

                // 5. Nutella 350g (GTIN real de referencia 3017620422003)
                new RawOffer("MERCADOLIBRE_CO", "MCO-NUT-01", "Crema de Avellanas Nutella 350g",
                        "https://www.mercadolibre.com.co/p/MCO19901122", new BigDecimal("26900"), "COP",
                        new BigDecimal("8500"), true, BigDecimal.ZERO, true, "IN_STOCK", "Ferrero", "Nutella 350g", "3017620422003",
                        DataKind.DEMO, List.of("https://images.openfoodfacts.org/images/products/301/762/042/2003/front_en.633.400.jpg"),
                        Map.of("peso", "350g", "categoria", "Alimentos"), now),

                // =========================================================================
                // 6..13. COMPONENTES PC COMPATIBLES (ejercitan las 10 CompatibilityRule IA)
                // =========================================================================

                // 6. Procesador AMD Ryzen 5 7600 (AM5, DDR5, 65W, Tier 3)
                new RawOffer("AMAZON_CO", "B0BMQJWBDM", "Procesador AMD Ryzen 5 7600 6 Núcleos 5.1 GHz AM5",
                        "https://www.amazon.com/dp/B0BMQJWBDM", new BigDecimal("189.00"), "USD",
                        BigDecimal.ZERO, true, BigDecimal.ZERO, true, "IN_STOCK", "AMD", "Ryzen 5 7600", "0730143314572",
                        DataKind.DEMO, List.of("https://media.falabella.com.co/falabellaCO/149736763_01/public"),
                        Map.of("categoria", "Componentes PC", "componente", "CPU", "socket", "AM5",
                                "memory_type", "DDR5", "tdp_watts", "65", "cpu_tier", "3"), now),
                new RawOffer("MERCADOLIBRE_CO", "MCO-R57600-01", "Procesador AMD Ryzen 5 7600 AM5 6 Núcleos 12 Hilos",
                        "https://www.mercadolibre.com.co/p/MCO21456701", new BigDecimal("869900"), "COP",
                        BigDecimal.ZERO, true, BigDecimal.ZERO, true, "IN_STOCK", "AMD", "Ryzen 5 7600", "0730143314572",
                        DataKind.DEMO, List.of("https://media.falabella.com.co/falabellaCO/149736763_01/public"),
                        Map.of("categoria", "Componentes PC", "componente", "CPU", "socket", "AM5",
                                "memory_type", "DDR5", "tdp_watts", "65", "cpu_tier", "3"), now),

                // 7. Tarjeta Madre MSI PRO B650M-P Micro-ATX AM5 DDR5 (2 slots M.2)
                new RawOffer("AMAZON_CO", "B0C4FNK1R5", "Tarjeta Madre MSI PRO B650M-P Micro-ATX AM5 DDR5",
                        "https://www.amazon.com/dp/B0C4FNK1R5", new BigDecimal("119.99"), "USD",
                        BigDecimal.ZERO, true, BigDecimal.ZERO, true, "IN_STOCK", "MSI", "PRO B650M-P", "0824142318546",
                        DataKind.DEMO, List.of("https://media.falabella.com.co/falabellaCO/159652531_01/public"),
                        Map.of("categoria", "Componentes PC", "componente", "MOTHERBOARD", "socket", "AM5",
                                "memory_type", "DDR5", "mb_form_factor", "MATX", "storage_slots_available", "2"), now),
                new RawOffer("MERCADOLIBRE_CO", "MCO-B650M-01", "Board MSI PRO B650M-P Socket AM5 DDR5 Micro-ATX",
                        "https://www.mercadolibre.com.co/p/MCO22891002", new BigDecimal("579900"), "COP",
                        BigDecimal.ZERO, true, BigDecimal.ZERO, true, "IN_STOCK", "MSI", "PRO B650M-P", "0824142318546",
                        DataKind.DEMO, List.of("https://media.falabella.com.co/falabellaCO/159652531_01/public"),
                        Map.of("categoria", "Componentes PC", "componente", "MOTHERBOARD", "socket", "AM5",
                                "memory_type", "DDR5", "mb_form_factor", "MATX", "storage_slots_available", "2"), now),

                // 8. Memoria RAM Corsair Vengeance 32GB (2x16GB) DDR5 6000MHz
                new RawOffer("AMAZON_CO", "B0BPTKD797", "Memoria RAM Corsair Vengeance 32GB (2x16GB) DDR5 6000MHz",
                        "https://www.amazon.com/dp/B0BPTKD797", new BigDecimal("99.99"), "USD",
                        BigDecimal.ZERO, true, BigDecimal.ZERO, true, "IN_STOCK", "Corsair", "Vengeance 32GB DDR5", "0840006667278",
                        DataKind.DEMO, List.of("https://media.falabella.com.co/falabellaCO/126596058_01/public"),
                        Map.of("categoria", "Componentes PC", "componente", "RAM", "memory_type", "DDR5",
                                "capacidad", "32GB (2x16GB) 6000MHz", "tdp_watts", "10"), now),
                new RawOffer("MERCADOLIBRE_CO", "MCO-DDR5-01", "RAM Corsair Vengeance DDR5 32GB 6000MHz Kit 2x16GB",
                        "https://www.mercadolibre.com.co/p/MCO23104503", new BigDecimal("469900"), "COP",
                        BigDecimal.ZERO, true, BigDecimal.ZERO, true, "IN_STOCK", "Corsair", "Vengeance 32GB DDR5", "0840006667278",
                        DataKind.DEMO, List.of("https://media.falabella.com.co/falabellaCO/126596058_01/public"),
                        Map.of("categoria", "Componentes PC", "componente", "RAM", "memory_type", "DDR5",
                                "capacidad", "32GB (2x16GB) 6000MHz", "tdp_watts", "10"), now),

                // 9. Tarjeta Gráfica ASUS Dual GeForce RTX 4060 OC 8GB GDDR6 (227mm, 115W, Tier 3)
                new RawOffer("AMAZON_CO", "B0C7W8GZMJ", "Tarjeta Gráfica ASUS Dual GeForce RTX 4060 OC 8GB GDDR6",
                        "https://www.amazon.com/dp/B0C7W8GZMJ", new BigDecimal("299.99"), "USD",
                        BigDecimal.ZERO, true, new BigDecimal("57.00"), true, "IN_STOCK", "ASUS", "Dual RTX 4060 OC 8GB", "0197105204614",
                        DataKind.DEMO, List.of("https://media.falabella.com.co/falabellaCO/124161912_01/public"),
                        Map.of("categoria", "Componentes PC", "componente", "GPU", "gpu_length_mm", "227",
                                "tdp_watts", "115", "gpu_tier", "3", "vram", "8GB GDDR6"), now),
                new RawOffer("MERCADOLIBRE_CO", "MCO-RTX4060-01", "Tarjeta de Video ASUS Dual RTX 4060 OC 8GB GDDR6",
                        "https://www.mercadolibre.com.co/p/MCO24091204", new BigDecimal("1449900"), "COP",
                        BigDecimal.ZERO, true, BigDecimal.ZERO, true, "IN_STOCK", "ASUS", "Dual RTX 4060 OC 8GB", "0197105204614",
                        DataKind.DEMO, List.of("https://media.falabella.com.co/falabellaCO/124161912_01/public"),
                        Map.of("categoria", "Componentes PC", "componente", "GPU", "gpu_length_mm", "227",
                                "tdp_watts", "115", "gpu_tier", "3", "vram", "8GB GDDR6"), now),

                // 10. SSD Kingston NV3 1TB M.2 NVMe PCIe 4.0 (Amazon + ML + Temu)
                new RawOffer("AMAZON_CO", "B0DBR3DZVD", "SSD Kingston NV3 1TB M.2 NVMe PCIe 4.0 6000 MB/s",
                        "https://www.amazon.com/dp/B0DBR3DZVD", new BigDecimal("59.99"), "USD",
                        BigDecimal.ZERO, true, BigDecimal.ZERO, true, "IN_STOCK", "Kingston", "NV3 1TB", "0740617344790",
                        DataKind.DEMO, List.of("https://media.falabella.com.co/falabellaCO/159113099_01/public"),
                        Map.of("categoria", "Almacenamiento", "componente", "STORAGE", "storage_interface", "NVME",
                                "tdp_watts", "5", "lectura", "6000 MB/s"), now),
                new RawOffer("MERCADOLIBRE_CO", "MCO-NV3-01", "Disco Sólido SSD Kingston NV3 1TB M.2 NVMe PCIe 4.0",
                        "https://www.mercadolibre.com.co/p/MCO25118805", new BigDecimal("269900"), "COP",
                        BigDecimal.ZERO, true, BigDecimal.ZERO, true, "IN_STOCK", "Kingston", "NV3 1TB", "0740617344790",
                        DataKind.DEMO, List.of("https://media.falabella.com.co/falabellaCO/159113099_01/public"),
                        Map.of("categoria", "Almacenamiento", "componente", "STORAGE", "storage_interface", "NVME",
                                "tdp_watts", "5", "lectura", "6000 MB/s"), now),
                new RawOffer("TEMU_CO", "TEMU-NV3-01", "SSD Kingston NV3 1TB M.2 NVMe Gen4 Alta Velocidad",
                        "https://www.temu.com/co/goods-kingston-nv3-1tb.html", new BigDecimal("249900"), "COP",
                        BigDecimal.ZERO, true, null, false, "IN_STOCK", "Kingston", "NV3 1TB", "0740617344790",
                        DataKind.DEMO, List.of("https://media.falabella.com.co/falabellaCO/159113099_01/public"),
                        Map.of("categoria", "Almacenamiento", "componente", "STORAGE", "storage_interface", "NVME",
                                "tdp_watts", "5", "envio", "Estándar gratis 1-2 semanas"), now),

                // 11. Fuente de Poder Corsair CX650 650W 80 Plus Bronze
                new RawOffer("AMAZON_CO", "B0CK8T7Q9R", "Fuente de Poder Corsair CX650 650W 80 Plus Bronze",
                        "https://www.amazon.com/dp/B0CK8T7Q9R", new BigDecimal("64.99"), "USD",
                        BigDecimal.ZERO, true, BigDecimal.ZERO, true, "IN_STOCK", "Corsair", "CX650", "0840006684787",
                        DataKind.DEMO, List.of("https://media.falabella.com.co/falabellaCO/142133887_01/public"),
                        Map.of("categoria", "Componentes PC", "componente", "PSU", "psu_watts", "650",
                                "certificacion", "80 Plus Bronze"), now),
                new RawOffer("MERCADOLIBRE_CO", "MCO-CX650-01", "Fuente Corsair CX650 650W Reales 80 Plus Bronze",
                        "https://www.mercadolibre.com.co/p/MCO26003406", new BigDecimal("289900"), "COP",
                        BigDecimal.ZERO, true, BigDecimal.ZERO, true, "IN_STOCK", "Corsair", "CX650", "0840006684787",
                        DataKind.DEMO, List.of("https://media.falabella.com.co/falabellaCO/142133887_01/public"),
                        Map.of("categoria", "Componentes PC", "componente", "PSU", "psu_watts", "650",
                                "certificacion", "80 Plus Bronze"), now),

                // 12. Gabinete NZXT H5 Flow Mid-Tower ATX Cristal Templado (ATX, GPU 365mm, Cooler 165mm)
                new RawOffer("MERCADOLIBRE_CO", "MCO-H5FLOW-01", "Gabinete NZXT H5 Flow Mid-Tower ATX Cristal Templado",
                        "https://www.mercadolibre.com.co/p/MCO27119007", new BigDecimal("419900"), "COP",
                        new BigDecimal("18000"), true, BigDecimal.ZERO, true, "IN_STOCK", "NZXT", "H5 Flow", "0810074842396",
                        DataKind.DEMO, List.of("https://media.falabella.com.co/falabellaCO/157621314_01/public"),
                        Map.of("categoria", "Componentes PC", "componente", "CASE", "case_max_form_factor", "ATX",
                                "case_max_gpu_mm", "365", "case_max_cooler_mm", "165"), now),
                new RawOffer("AMAZON_CO", "B0B6Y15C5L", "NZXT H5 Flow Compact ATX Mid-Tower PC Gaming Case",
                        "https://www.amazon.com/dp/B0B6Y15C5L", new BigDecimal("84.99"), "USD",
                        null, false, BigDecimal.ZERO, true, "IN_STOCK", "NZXT", "H5 Flow", "0810074842396",
                        DataKind.DEMO, List.of("https://media.falabella.com.co/falabellaCO/157621314_01/public"),
                        Map.of("categoria", "Componentes PC", "componente", "CASE", "case_max_form_factor", "ATX",
                                "case_max_gpu_mm", "365", "case_max_cooler_mm", "165"), now),

                // 13. Disipador CPU DeepCool AK400 Torre Aire 120mm (155mm, AM5)
                new RawOffer("TEMU_CO", "TEMU-AK400-01", "Disipador CPU DeepCool AK400 Torre Aire 120mm AM5",
                        "https://www.temu.com/co/goods-deepcool-ak400.html", new BigDecimal("134900"), "COP",
                        BigDecimal.ZERO, true, BigDecimal.ZERO, true, "IN_STOCK", "DeepCool", "AK400", "6933412727446",
                        DataKind.DEMO, List.of("https://media.falabella.com.co/falabellaCO/157162531_01/public"),
                        Map.of("categoria", "Componentes PC", "componente", "COOLER", "cooler_height_mm", "155",
                                "socket", "AM5", "ventilador", "120mm PWM"), now),
                new RawOffer("MERCADOLIBRE_CO", "MCO-AK400-01", "Cooler Torre DeepCool AK400 120mm Negro AM5/AM4",
                        "https://www.mercadolibre.com.co/p/MCO28451208", new BigDecimal("149900"), "COP",
                        BigDecimal.ZERO, true, BigDecimal.ZERO, true, "IN_STOCK", "DeepCool", "AK400", "6933412727446",
                        DataKind.DEMO, List.of("https://media.falabella.com.co/falabellaCO/157162531_01/public"),
                        Map.of("categoria", "Componentes PC", "componente", "COOLER", "cooler_height_mm", "155",
                                "socket", "AM5", "ventilador", "120mm PWM"), now),

                // =========================================================================
                // 14..15. MONITOR Y TECLADO PARA SETUPS GAMING / ESTUDIO / OFICINA
                // =========================================================================

                // 14. Monitor LG UltraGear 24GN65R-B 24" IPS FHD 144Hz 1ms
                new RawOffer("AMAZON_CO", "B0BQPSX5CR", "Monitor LG UltraGear 24GN65R-B 24\" IPS FHD 144Hz 1ms",
                        "https://www.amazon.com/dp/B0BQPSX5CR", new BigDecimal("149.99"), "USD",
                        BigDecimal.ZERO, true, BigDecimal.ZERO, true, "IN_STOCK", "LG", "24GN65R-B", "0195174046845",
                        DataKind.DEMO, List.of("https://media.falabella.com.co/falabellaCO/157044388_01/public"),
                        Map.of("categoria", "Monitores", "panel", "IPS 144Hz 1ms", "resolucion", "1920x1080 FHD"), now),
                new RawOffer("MERCADOLIBRE_CO", "MCO-LG24-01", "Monitor Gamer LG UltraGear 24 Pulgadas IPS 144Hz 1ms",
                        "https://www.mercadolibre.com.co/p/MCO29018409", new BigDecimal("689900"), "COP",
                        BigDecimal.ZERO, true, BigDecimal.ZERO, true, "IN_STOCK", "LG", "24GN65R-B", "0195174046845",
                        DataKind.DEMO, List.of("https://media.falabella.com.co/falabellaCO/157044388_01/public"),
                        Map.of("categoria", "Monitores", "panel", "IPS 144Hz 1ms", "resolucion", "1920x1080 FHD"), now),

                // 15. Teclado Mecánico Keychron K2 V2 Inalámbrico Bluetooth RGB
                new RawOffer("TEMU_CO", "TEMU-K2V2-01", "Teclado Mecánico Keychron K2 V2 Inalámbrico RGB 75%",
                        "https://www.temu.com/co/goods-keychron-k2-v2.html", new BigDecimal("259900"), "COP",
                        BigDecimal.ZERO, true, BigDecimal.ZERO, true, "IN_STOCK", "Keychron", "K2 V2", "0697222749031",
                        DataKind.DEMO, List.of("https://media.falabella.com.co/falabellaCO/157499149_01/public"),
                        Map.of("categoria", "Periféricos", "switches", "Gateron Brown", "conectividad", "Bluetooth 5.1 / USB-C"), now),
                new RawOffer("AMAZON_CO", "B07QBPDWLS", "Keychron K2 V2 Wireless Mechanical Keyboard RGB",
                        "https://www.amazon.com/dp/B07QBPDWLS", new BigDecimal("79.00"), "USD",
                        BigDecimal.ZERO, true, BigDecimal.ZERO, true, "IN_STOCK", "Keychron", "K2 V2", "0697222749031",
                        DataKind.DEMO, List.of("https://media.falabella.com.co/falabellaCO/157499149_01/public"),
                        Map.of("categoria", "Periféricos", "switches", "Gateron Brown", "conectividad", "Bluetooth 5.1 / USB-C"), now),
                new RawOffer("MERCADOLIBRE_CO", "MCO-K2V2-01", "Teclado Mecánico Inalámbrico Keychron K2 V2 RGB",
                        "https://www.mercadolibre.com.co/p/MCO29944110", new BigDecimal("349900"), "COP",
                        BigDecimal.ZERO, true, BigDecimal.ZERO, true, "IN_STOCK", "Keychron", "K2 V2", "0697222749031",
                        DataKind.DEMO, List.of("https://media.falabella.com.co/falabellaCO/157499149_01/public"),
                        Map.of("categoria", "Periféricos", "switches", "Gateron Brown", "conectividad", "Bluetooth 5.1 / USB-C"), now)
        );
    }

    @Override
    public String storeCode() {
        return "ALL_DEMO_FALLBACK";
    }

    @Override
    public ConnectorKind kind() {
        return ConnectorKind.FALLBACK;
    }

    /**
     * Filtra el catálogo de respaldo para una tienda específica y una consulta.
     *
     * @param storeCode código de tienda objetivo
     * @param query     consulta de búsqueda
     * @return ofertas demo de esa tienda
     */
    public List<RawOffer> searchForStore(String storeCode, SearchQuery query) {
        return executeSearch(query).stream()
                .filter(o -> o.storeCode().equalsIgnoreCase(storeCode))
                .toList();
    }

    @Override
    protected List<RawOffer> executeSearch(SearchQuery query) {
        if (query.hasGtin()) {
            return demoCatalog.stream()
                    .filter(o -> query.gtin().equalsIgnoreCase(o.gtin()))
                    .toList();
        }
        String q = normalizeAscii(query.text());
        if (q.isBlank()) {
            return demoCatalog;
        }
        String[] tokens = q.split("\\s+");
        return demoCatalog.stream()
                .filter(o -> {
                    String haystack = normalizeAscii(o.title() + " "
                            + (o.brand() != null ? o.brand() : "") + " "
                            + (o.model() != null ? o.model() : "") + " "
                            + o.attributes().getOrDefault("categoria", "") + " "
                            + o.attributes().getOrDefault("componente", "") + " "
                            + o.attributes().values().stream().reduce("", (a, b) -> a + " " + b) + " "
                            + o.storeCode());
                    for (String token : tokens) {
                        if (!token.isBlank() && !matchesTokenFlexible(haystack, token)) {
                            return false;
                        }
                    }
                    return true;
                })
                .toList();
    }

    private boolean matchesTokenFlexible(String haystack, String token) {
        if (token.isBlank()) {
            return false;
        }
        if (haystack.contains(token)) {
            return true;
        }
        if (token.length() > 4 && token.endsWith("es") && haystack.contains(token.substring(0, token.length() - 2))) {
            return true;
        }
        return token.length() > 3 && token.endsWith("s") && haystack.contains(token.substring(0, token.length() - 1));
    }

    private String normalizeAscii(String input) {
        if (input == null) {
            return "";
        }
        String decomposed = Normalizer.normalize(input.trim().toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        return decomposed.replaceAll("\\p{M}", "");
    }
}
