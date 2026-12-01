package co.edu.upc.samp.entidades.excepciones;

/**
 * Excepción lanzada cuando los datos ingresados por el usuario incumplen reglas de validación.
 */
public class ValidationException extends SampException {

    /**
     * Construye una excepción de validación con mensaje claro para el usuario.
     *
     * @param message detalle del campo inválido
     */
    public ValidationException(String message) {
        super(message, "Corrige los campos señalados antes de guardar.");
    }

    /**
     * Construye una excepción de validación con mensaje y sugerencia personalizada.
     *
     * @param message  detalle del campo inválido
     * @param userHint recomendación accionable para el usuario
     */
    public ValidationException(String message, String userHint) {
        super(message, userHint);
    }
}
