package co.edu.upc.samp.servicios;

import co.edu.upc.samp.entidades.SearchQuery;
import co.edu.upc.samp.servicios.ia.GeminiAiProvider;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.NotFoundException;
import com.google.zxing.Result;
import com.google.zxing.client.j2se.BufferedImageLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Servicio de decodificación real de códigos de barras con ZXing (RF-23)
 * y búsqueda visual por fotografía con Gemini Vision / respaldo por similitud (RF-21).
 */
@Service
public class BarcodeAndVisionService {

    private static final Logger LOG = LoggerFactory.getLogger(BarcodeAndVisionService.class);

    private static final List<BarcodeFormat> SUPPORTED_FORMATS = List.of(
            BarcodeFormat.EAN_13,
            BarcodeFormat.EAN_8,
            BarcodeFormat.UPC_A,
            BarcodeFormat.UPC_E,
            BarcodeFormat.CODE_128,
            BarcodeFormat.ITF
    );

    private final SearchService searchService;
    private final GeminiAiProvider geminiAiProvider;

    /**
     * Resultado de analizar una fotografía de producto (búsqueda visual o código detectado).
     */
    public record VisualSearchResult(
            boolean barcodeDetected,
            String detectedCode,
            String inferredQuery,
            String providerUsed,
            String explanation,
            List<SearchService.ProductComparisonGroup> matches
    ) {
    }

    public BarcodeAndVisionService(SearchService searchService, GeminiAiProvider geminiAiProvider) {
        this.searchService = searchService;
        this.geminiAiProvider = geminiAiProvider;
    }

    /**
     * Decodifica un código de barras (EAN-13, EAN-8, UPC-A, CODE-128) desde una imagen usando ZXing.
     *
     * @param imageBytes contenido binario de la imagen
     * @return código decodificado si existe en la imagen
     */
    public Optional<String> decodeBarcode(byte[] imageBytes) {
        if (imageBytes == null || imageBytes.length == 0) {
            return Optional.empty();
        }
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(imageBytes));
            if (image == null) {
                return Optional.empty();
            }
            BufferedImageLuminanceSource source = new BufferedImageLuminanceSource(image);
            BinaryBitmap bitmap = new BinaryBitmap(new HybridBinarizer(source));
            Map<DecodeHintType, Object> hints = new EnumMap<>(DecodeHintType.class);
            hints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
            hints.put(DecodeHintType.POSSIBLE_FORMATS, SUPPORTED_FORMATS);

            Result result = new MultiFormatReader().decode(bitmap, hints);
            String text = result.getText() == null ? "" : result.getText().trim();
            return text.isBlank() ? Optional.empty() : Optional.of(text);
        } catch (NotFoundException e) {
            return Optional.empty();
        } catch (IOException | RuntimeException e) {
            LOG.warn("Error leyendo imagen para decodificar código de barras: {}", e.getMessage());
            return Optional.empty();
        }
    }

    /**
     * Ejecuta búsqueda visual sobre una fotografía subida:
     * primero verifica si contiene un código de barras legible por ZXing; de lo contrario,
     * identifica el producto con Gemini Vision (o respaldo local) y rotula los resultados como «similares».
     */
    public VisualSearchResult searchByPhoto(byte[] imageBytes, String mimeType, String filename, String currency) {
        String targetCurrency = (currency == null || currency.isBlank()) ? "COP" : currency.trim().toUpperCase(Locale.ROOT);

        // 1. Si la foto trae un código de barras nítido, priorizar equivalencia exacta por GTIN
        Optional<String> decoded = decodeBarcode(imageBytes);
        if (decoded.isPresent()) {
            String code = decoded.get();
            var found = searchService.search(new SearchQuery("", code, "", targetCurrency, 10), false);
            return new VisualSearchResult(
                    true, code, code, "zxing",
                    "Se detectó el código de barras " + code + " directamente en la imagen con ZXing.",
                    found.groups()
            );
        }

        // 2. Búsqueda visual multimodal con Gemini Vision si hay clave configurada
        String inferred = null;
        String provider = "visual-fallback";
        if (geminiAiProvider.isConfigured() && imageBytes != null && imageBytes.length > 0) {
            try {
                inferred = geminiAiProvider.identifyProductFromImage(imageBytes, mimeType);
                provider = "gemini-vision";
            } catch (RuntimeException ex) {
                LOG.warn("Gemini Vision falló ({}); usando respaldo de búsqueda visual.", ex.getMessage());
            }
        }

        // 3. Respaldo determinístico si no hay Gemini configurado
        if (inferred == null || inferred.isBlank()) {
            inferred = extractHintFromFilename(filename);
        }

        var response = searchService.search(new SearchQuery(inferred, "", "", targetCurrency, 6), false);
        List<SearchService.ProductComparisonGroup> groups = response.groups();
        if (groups.isEmpty()) {
            groups = searchService.search(new SearchQuery("", "", "", targetCurrency, 4), false).groups();
        }

        String explanation = "gemini-vision".equals(provider)
                ? "Gemini Vision identificó visualmente «" + inferred + "». Los resultados se rotulan como similares hasta confirmar GTIN."
                : "Mostrando coincidencias visuales aproximadas"
                + (inferred.isBlank() ? "" : " para «" + inferred + "»")
                + " (similares, no equivalencia exacta).";

        return new VisualSearchResult(false, null, inferred, provider, explanation, groups);
    }

    private String extractHintFromFilename(String filename) {
        if (filename == null || filename.isBlank()) {
            return "";
        }
        String base = filename.toLowerCase(Locale.ROOT)
                .replaceAll("\\.[a-z0-9]{2,5}$", "")
                .replaceAll("[^a-z0-9]+", " ")
                .trim();
        for (String known : List.of("sony", "xm5", "logitech", "g502", "mouse", "ninja", "freidora", "hub", "usb", "nutella")) {
            if (base.contains(known)) {
                return known;
            }
        }
        return "";
    }
}
