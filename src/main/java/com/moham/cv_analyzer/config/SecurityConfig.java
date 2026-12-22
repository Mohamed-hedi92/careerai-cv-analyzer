
package com.moham.cv_analyzer.config;

import org.springframework.http.HttpMethod;
import org.springframework.security.web.header.writers.CrossOriginOpenerPolicyHeaderWriter.CrossOriginOpenerPolicy;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;
import com.moham.cv_analyzer.i18n.ApiMessages;
import com.moham.cv_analyzer.ratelimit.RateLimitFilter;
import com.moham.cv_analyzer.ratelimit.TokenBucketRateLimiter;
import com.moham.cv_analyzer.service.CustomUserDetailsService;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.Customizer;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.authentication.session.CompositeSessionAuthenticationStrategy;
import org.springframework.security.web.csrf.CsrfAuthenticationStrategy;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;

@Configuration
public class SecurityConfig {

    /** Only this site's own scripts, styles, fonts and API; images also as data: URLs. */
    public static final String CONTENT_SECURITY_POLICY = "default-src 'self'; script-src 'self'; style-src 'self'; "
            + "img-src 'self' data:; font-src 'self'; connect-src 'self'; object-src 'none'; "
            + "base-uri 'none'; form-action 'self'; frame-ancestors 'none'";


    private final CustomUserDetailsService userDetailsService;

    public SecurityConfig(CustomUserDetailsService userDetailsService) {
        this.userDetailsService = userDetailsService;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            SecurityContextRepository securityContextRepository,
            CsrfTokenRepository csrfTokenRepository,
            @Qualifier("llmRateLimiter") TokenBucketRateLimiter llmRateLimiter,
            @Qualifier("authRateLimiter") TokenBucketRateLimiter authRateLimiter,
            @Qualifier("exportRateLimiter") TokenBucketRateLimiter exportRateLimiter,
            @Value("${cover-letter.fact-check.enabled:true}") boolean factCheckEnabled,
            @Value("${cover-letter.revision.enabled:true}") boolean revisionEnabled
    ) throws Exception {

        // A cover letter makes up to three AI calls: the draft, the fact check
        // and the revision. Each counts against the user's quota.
        int coverLetterCost = 1 + (factCheckEnabled ? 1 : 0) + (revisionEnabled ? 1 : 0);

        http
                // After authorization: the user is known, and unauthenticated
                // calls to protected endpoints are already rejected.
                .addFilterAfter(
                        new RateLimitFilter(llmRateLimiter, authRateLimiter, exportRateLimiter, coverLetterCost),
                        AuthorizationFilter.class
                )
                .cors(Customizer.withDefaults())
                // Same rules as nginx sets for the page (frontend/nginx-app.conf),
                // for when the backend serves the page itself. Spring adds
                // nosniff, X-Frame-Options DENY and HSTS (on HTTPS) by default.
                .headers(headers -> headers
                        .contentSecurityPolicy(csp -> csp.policyDirectives(CONTENT_SECURITY_POLICY))
                        .referrerPolicy(referrer -> referrer.policy(ReferrerPolicy.NO_REFERRER))
                        .crossOriginOpenerPolicy(coop -> coop.policy(CrossOriginOpenerPolicy.SAME_ORIGIN))
                )

                .csrf(csrf -> csrf
                        .csrfTokenRepository(csrfTokenRepository)
                        .ignoringRequestMatchers("/api/auth/csrf")
                )

                .securityContext(context -> context
                        .securityContextRepository(securityContextRepository)
                )
                .logout(logout -> logout
                        .logoutUrl("/api/auth/logout")
                        .logoutSuccessHandler((request, response, authentication) ->
                                response.setStatus(HttpServletResponse.SC_NO_CONTENT)
                        )
                )
                // JSON instead of an empty 403: 401 when the session is missing
                // or expired (the frontend then shows the login), 403 when a
                // logged-in request is refused (e.g. missing CSRF token).
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint((request, response, exception) ->
                                writeError(response, HttpServletResponse.SC_UNAUTHORIZED,
                                        ApiMessages.forRequest("Bitte melde dich an.", request)))
                        .accessDeniedHandler((request, response, exception) ->
                                writeError(response, HttpServletResponse.SC_FORBIDDEN,
                                        ApiMessages.forRequest("Zugriff verweigert.", request)))
                )
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(
                                "/api/auth/register",
                                "/api/auth/login",
                                "/api/auth/csrf",
                                "/api/auth/password-reset/request",
                                "/api/auth/password-reset/confirm",
                                "/api/health",
                                "/error"
                        ).permitAll()
                        .requestMatchers("/api/**").authenticated()
                        // The page itself, when the backend serves it (Dockerfile.fly).
                        // Behind nginx these files never reach the backend.
                        .requestMatchers(HttpMethod.GET,
                                "/", "/index.html", "/assets/**", "/favicon.svg", "/icons.svg"
                        ).permitAll()
                        .anyRequest().denyAll()
                );

        return http.build();
    }

    private static void writeError(HttpServletResponse response, int status, String message)
            throws java.io.IOException {
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        // Fixed messages without quotes or backslashes: no escaping needed.
        response.getWriter().write("{\"error\":\"" + message + "\"}");
    }

    @Bean
    public AuthenticationProvider authenticationProvider() {

        DaoAuthenticationProvider provider =
                new DaoAuthenticationProvider(userDetailsService);

        provider.setPasswordEncoder(passwordEncoder());

        return provider;
    }

    @Bean
    public AuthenticationManager authenticationManager(
            AuthenticationConfiguration configuration
    ) throws Exception {
        return configuration.getAuthenticationManager();
    }

    @Bean
    public SecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    /** Where the CSRF token lives: in the session, shared by the filter and the login. */
    @Bean
    public CsrfTokenRepository csrfTokenRepository() {
        return new HttpSessionCsrfTokenRepository();
    }

    /**
     * What the login does with the session: a new session id (against
     * session fixation) and a new CSRF token. Spring's own form login does
     * both; AuthController logs in by hand and needs them spelled out, or a
     * token read before the login would stay valid afterwards.
     */
    @Bean
    public SessionAuthenticationStrategy sessionAuthenticationStrategy(CsrfTokenRepository csrfTokenRepository) {
        return new CompositeSessionAuthenticationStrategy(List.of(
                new ChangeSessionIdAuthenticationStrategy(),
                new CsrfAuthenticationStrategy(csrfTokenRepository)
        ));
    }

    /**
     * Only needed when the frontend runs on another origin than the API.
     * With the Vite proxy (development) and nginx (Docker) the browser sees
     * one origin and CORS does not apply.
     */
    @Bean
    public CorsConfigurationSource corsConfigurationSource(
            @Value("${app.cors.allowed-origins:http://localhost:5173}") List<String> allowedOrigins
    ) {

        CorsConfiguration configuration = new CorsConfiguration();

        configuration.setAllowedOrigins(allowedOrigins);

        configuration.setAllowedMethods(
                List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
        );

        configuration.setAllowedHeaders(
                List.of("Content-Type", "X-CSRF-TOKEN")
        );

        configuration.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source =
                new UrlBasedCorsConfigurationSource();

        source.registerCorsConfiguration("/api/**", configuration);

        return source;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
