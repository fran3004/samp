package co.edu.upc.samp.presentacion;

import co.edu.upc.samp.servicios.ExchangeRateService;
import co.edu.upc.samp.servicios.UserAccountService;
import co.edu.upc.samp.servicios.seguridad.AuthService;
import org.springframework.security.core.Authentication;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import java.util.Set;

/**
 * Inyecta información de sesión, rol autenticado, tasa de cambio fechada, preferencias y favoritos
 * en todas las vistas Thymeleaf para adaptar dinámicamente la navegación y la transparencia.
 */
@ControllerAdvice
public class GlobalViewModelAdvice {

    private final AuthService authService;
    private final UserAccountService userAccountService;
    private final ExchangeRateService exchangeRateService;

    /**
     * Crea el asesor global de vista comunicándose únicamente con la capa {@code servicios}.
     *
     * @param authService         servicio de autenticación
     * @param userAccountService  servicio de cuenta, favoritos y preferencias
     * @param exchangeRateService servicio de tasas de cambio fechadas
     */
    public GlobalViewModelAdvice(
            AuthService authService,
            UserAccountService userAccountService,
            ExchangeRateService exchangeRateService
    ) {
        this.authService = authService;
        this.userAccountService = userAccountService;
        this.exchangeRateService = exchangeRateService;
    }

    /**
     * Pobla atributos de usuario autenticado, preferencias, tasa vigente y favoritos en el modelo de cada vista.
     *
     * @param authentication contexto de seguridad actual
     * @param model          modelo de Thymeleaf
     */
    @ModelAttribute
    public void populateUserContext(Authentication authentication, Model model) {
        model.addAttribute("usdCopRate", exchangeRateService.getUsdToCop());
        boolean authenticated = authentication != null
                && authentication.isAuthenticated()
                && !"anonymousUser".equals(authentication.getName());

        model.addAttribute("isAuthenticated", authenticated);
        if (!authenticated) {
            model.addAttribute("isAdmin", false);
            model.addAttribute("currentUserName", "Visitante");
            model.addAttribute("currentUserEmail", "");
            model.addAttribute("currentUserInitials", "VI");
            model.addAttribute("preferredCurrency", "COP");
            model.addAttribute("preferredLocale", "es-CO");
            model.addAttribute("showDemoPreference", true);
            model.addAttribute("favoriteKeys", Set.of());
            model.addAttribute("unreadNotificationsCount", 0L);
            return;
        }

        String email = authentication.getName();
        boolean isAdmin = authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        String displayName = authService.findByEmail(email)
                .map(u -> u.getDisplayName())
                .orElse(email);

        UserAccountService.PreferenceView prefs = userAccountService.getPreferences(email);
        Set<String> favKeys = userAccountService.listFavoriteKeys(email);
        long unread = authService.findByEmail(email)
                .map(u -> userAccountService.listNotifications(email).stream().filter(n -> !n.read()).count())
                .orElse(0L);

        model.addAttribute("isAdmin", isAdmin);
        model.addAttribute("currentUserName", displayName);
        model.addAttribute("currentUserEmail", email);
        model.addAttribute("currentUserInitials", computeInitials(displayName));
        model.addAttribute("preferredCurrency", "COP");
        model.addAttribute("preferredLocale", "es-CO");
        model.addAttribute("showDemoPreference", prefs.showDemo());
        model.addAttribute("favoriteKeys", favKeys);
        model.addAttribute("unreadNotificationsCount", unread);
    }

    private String computeInitials(String name) {
        String[] parts = name.trim().split("\\s+");
        if (parts.length >= 2) {
            return ("" + parts[0].charAt(0) + parts[1].charAt(0)).toUpperCase();
        }
        return name.length() >= 2 ? name.substring(0, 2).toUpperCase() : name.toUpperCase();
    }
}
