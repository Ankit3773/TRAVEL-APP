package com.travel.travelapp.config;

import com.travel.travelapp.security.CustomOAuth2UserService;
import com.travel.travelapp.security.HttpCookieOAuth2AuthorizationRequestRepository;
import com.travel.travelapp.security.JwtAuthFilter;
import com.travel.travelapp.security.OAuth2AuthenticationFailureHandler;
import com.travel.travelapp.security.OAuth2AuthenticationSuccessHandler;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtAuthFilter jwtAuthFilter;
    private final CustomOAuth2UserService customOAuth2UserService;
    private final OAuth2AuthenticationSuccessHandler oAuth2SuccessHandler;
    private final OAuth2AuthenticationFailureHandler oAuth2FailureHandler;
    private final HttpCookieOAuth2AuthorizationRequestRepository cookieAuthRequestRepository;

    @Value("#{'${app.frontend.allowed-origins:http://localhost:8080,http://127.0.0.1:8080}'.split(',')}")
    private List<String> allowedOrigins;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
            .csrf(csrf -> csrf.disable())
            .cors(Customizer.withDefaults())
            // IF_REQUIRED: session is created only for the OAuth2 redirect handshake.
            // All API calls remain stateless via JWT.
            .sessionManagement(session -> session
                    .sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
            .headers(headers -> headers
                    .frameOptions(frame -> frame.deny())
                    .contentTypeOptions(Customizer.withDefaults())
                    .httpStrictTransportSecurity(hsts -> hsts
                            .includeSubDomains(true)
                            .maxAgeInSeconds(31536000))
                    .referrerPolicy(referrer -> referrer
                            .policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN))
                    // Third-party sources are exactly those listed in the official docs:
                    // Google Identity Services: developers.google.com/identity/gsi/web/guides/get-google-api-clientid
                    // Cloudflare Turnstile: developers.cloudflare.com/turnstile/reference/content-security-policy/
                    .contentSecurityPolicy(csp -> csp
                            .policyDirectives(
                                    "default-src 'self'; " +
                                    "script-src 'self' 'unsafe-inline' https://accounts.google.com/gsi/client https://challenges.cloudflare.com; " +
                                    "style-src 'self' 'unsafe-inline' https://accounts.google.com/gsi/style; " +
                                    // Google profile picture CDN
                                    "img-src 'self' data: https://lh3.googleusercontent.com; " +
                                    "font-src 'self'; " +
                                    "connect-src 'self' https://accounts.google.com/gsi/; " +
                                    "frame-src https://accounts.google.com/gsi/ https://challenges.cloudflare.com; " +
                                    "object-src 'none'; " +
                                    "base-uri 'self';")))
            .authorizeHttpRequests(auth -> auth
                    .requestMatchers(
                            "/",
                            "/index.html",
                            "/results.html",
                            "/login.html",
                            "/admin.html",
                            "/routes-guide.html",
                            "/experience.html",
                            "/help-center.html",
                            "/terms.html",
                            "/privacy.html",
                            "/ticket.html",
                            "/styles.css",
                            "/auth-ui.css",
                            "/app.js",
                            "/auth-ui.js",
                            "/admin.js",
                            "/routes-guide.js",
                            "/config.js",
                            "/ticket.js",
                            "/logo-narayan-travels.png",
                            "/img/tourism/**",
                            "/error")
                    .permitAll()
                    // Spring OAuth2 redirect endpoints — must be public
                    .requestMatchers("/oauth2/**", "/login/oauth2/**").permitAll()
                    .requestMatchers("/actuator/health", "/actuator/health/**", "/actuator/info").permitAll()
                    .requestMatchers("/actuator/**").hasRole("ADMIN")
                    .requestMatchers("/v3/api-docs/**", "/swagger-ui.html", "/swagger-ui/**").permitAll()
                    // Must come before the /api/auth/** permitAll below.
                    .requestMatchers(HttpMethod.PATCH, "/api/auth/profile").authenticated()
                    .requestMatchers("/api/auth/**").permitAll()
                    .requestMatchers(
                            "/api/routes",
                            "/api/routes/tourism",
                            "/api/buses",
                            "/api/schedules",
                            "/api/schedules/*/seats",
                            "/api/schedules/*/cancellation-policy", "/api/schedules/*/stops",
                            "/api/marriage/inquiries",
                            "/api/tourism/inquiries",
                            "/api/reviews/highlights",
                            "/api/reviews/summary",
                            "/api/reviews/route/**")
                    .permitAll()
                    // Guest checkout: ownership is proven by the X-Guest-Token header, not a login.
                    .requestMatchers("/api/guest/**").permitAll()
                    // Ticket lookup / cancel: ownership is proven by PNR + mobile number.
                    .requestMatchers(HttpMethod.POST,
                            "/api/tickets/lookup", "/api/tickets/refund-quote", "/api/tickets/cancel").permitAll()
                    .requestMatchers("/api/admin/**").hasRole("ADMIN")
                    .requestMatchers("/api/bookings/**").hasAnyRole("ADMIN", "CUSTOMER")
                    .anyRequest().authenticated())

            // Return 401 (not a redirect to Google) for unauthenticated API
            // calls so the SPA's fetch() handling works. The browser OAuth2
            // login is triggered explicitly via the public /oauth2/authorization
            // endpoint, so it does not rely on this entry point.
            .exceptionHandling(ex -> ex
                    .defaultAuthenticationEntryPointFor(
                            new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED),
                            PathPatternRequestMatcher.withDefaults().matcher("/api/**")))

            // ── Spring OAuth2 Login (Google redirect flow) ───────────────────
            .oauth2Login(oauth2 -> oauth2
                    .authorizationEndpoint(ep -> ep
                            .baseUri("/oauth2/authorization")
                            .authorizationRequestRepository(cookieAuthRequestRepository))
                    .redirectionEndpoint(ep -> ep
                            .baseUri("/login/oauth2/code/*"))
                    .userInfoEndpoint(ui -> ui
                            .userService(customOAuth2UserService))
                    .successHandler(oAuth2SuccessHandler)
                    .failureHandler(oAuth2FailureHandler))

            // ── JWT filter runs before every request (stateless API auth) ────
            .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(allowedOrigins.stream().map(String::trim).toList());
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("Authorization", "Content-Type", "X-Request-Id", "X-Guest-Token"));
        configuration.setExposedHeaders(List.of("X-Request-Id"));
        configuration.setAllowCredentials(true);
        configuration.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }
}
