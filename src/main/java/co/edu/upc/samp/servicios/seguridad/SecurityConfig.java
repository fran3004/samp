package co.edu.upc.samp.servicios.seguridad;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.security.web.header.writers.StaticHeadersWriter;

/**
 * Configuración de seguridad web de SAMP con control de acceso por roles:
 * acceso público para exploración unificada de tiendas, perfil {@code REGISTERED} para cuenta/favoritos/alertas
 * y perfil {@code ADMIN} para administración de tiendas, conectores y usuarios.
 */
@Configuration
public class SecurityConfig {

    /**
     * Provee el codificador BCrypt compartido por la capa web y el modo consola.
     *
     * @return instancia de {@link BCryptPasswordEncoder}
     */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /**
     * Configura las reglas HTTP para el perfil web (se omite en {@code consola} y {@code scraper}).
     *
     * @param http constructor de filtros de Spring Security
     * @return cadena de filtros configurada
     * @throws Exception si falla la construcción de seguridad
     */
    @Bean
    @Profile("!consola & !console & !scraper")
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(csrf -> csrf.ignoringRequestMatchers("/api/ai/**", "/api/search/**"))
                .headers(headers -> headers
                        .contentSecurityPolicy(csp -> csp.policyDirectives(
                                "default-src 'self'; "
                                        + "script-src 'self'; "
                                        + "style-src 'self' 'unsafe-inline' https://fonts.googleapis.com; "
                                        + "font-src 'self' https://fonts.gstatic.com; "
                                        + "img-src 'self' https: data:; "
                                        + "connect-src 'self'; "
                                        + "frame-ancestors 'none'; "
                                        + "base-uri 'self'; "
                                        + "form-action 'self'"
                        ))
                        .referrerPolicy(ref -> ref.policy(
                                ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN))
                        .addHeaderWriter(new StaticHeadersWriter(
                                "Permissions-Policy", "camera=(), microphone=(), geolocation=()"))
                )
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(
                                "/", "/index", "/resultados", "/producto/**",
                                "/asistente", "/estados",
                                "/entrar", "/registro", "/error",
                                "/api/search/**", "/api/ai/**", "/api/health", "/api/rates/**",
                                "/assets/**", "/css/**", "/js/**", "/images/**",
                                "/actuator/health", "/actuator/health/**"
                        ).permitAll()
                        .requestMatchers(
                                "/admin/**", "/api/admin/**",
                                "/actuator/**", "/swagger-ui/**", "/swagger-ui.html", "/v3/api-docs/**"
                        ).hasRole("ADMIN")
                        .requestMatchers(
                                "/cuenta/**", "/favoritos/**", "/alertas/**",
                                "/notificaciones/**", "/armados/**",
                                "/api/favoritos/**", "/api/alertas/**", "/api/armados/**"
                        ).hasAnyRole("REGISTERED", "ADMIN")
                        .anyRequest().permitAll()
                )
                .formLogin(form -> form
                        .loginPage("/entrar")
                        .loginProcessingUrl("/entrar")
                        .defaultSuccessUrl("/cuenta", false)
                        .failureUrl("/entrar?error=true")
                        .permitAll()
                )
                .logout(logout -> logout
                        .logoutUrl("/salir")
                        .logoutSuccessUrl("/?salir=true")
                        .permitAll()
                );
        return http.build();
    }
}
