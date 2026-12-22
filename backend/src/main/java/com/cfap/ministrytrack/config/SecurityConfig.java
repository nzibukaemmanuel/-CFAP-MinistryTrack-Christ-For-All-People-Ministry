package com.cfap.ministrytrack.config;

import com.cfap.ministrytrack.auth.TokenService;
import com.cfap.ministrytrack.common.api.ApiError;
import com.cfap.ministrytrack.security.PasswordChangeRequiredFilter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import tools.jackson.databind.json.JsonMapper;

/** Stateless, deny-by-default API protected by short-lived signed JWT access tokens. */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    private final JsonMapper json = JsonMapper.builder().build();

    @Bean
    SecurityFilterChain apiSecurity(HttpSecurity http, org.springframework.jdbc.core.JdbcTemplate jdbc) throws Exception {
        http
            .cors(Customizer.withDefaults())
            // No cookie-based authentication on regular endpoints (bearer header only), so CSRF does not apply there.
            // The cookie-authenticated endpoints (/auth/refresh, /auth/logout) require the X-CFAP-CSRF header
            // and the cookie is SameSite=Strict.
            .csrf(AbstractHttpConfigurer::disable)
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .headers(h -> h
                .contentTypeOptions(Customizer.withDefaults())
                .frameOptions(f -> f.deny())
                .httpStrictTransportSecurity(hsts -> hsts.includeSubDomains(true).maxAgeInSeconds(31536000))
                .contentSecurityPolicy(csp -> csp.policyDirectives("default-src 'none'; frame-ancestors 'none'")))
            .authorizeHttpRequests(a -> a
                .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                .requestMatchers("/api/v1/public/**").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/v1/auth/login", "/api/v1/auth/mfa/verify", "/api/v1/auth/refresh", "/api/v1/auth/logout",
                        "/api/v1/auth/forgot-password", "/api/v1/auth/reset-password").permitAll()
                .requestMatchers("/actuator/health", "/actuator/health/**", "/actuator/info").permitAll()
                .requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
                .anyRequest().authenticated())
            .oauth2ResourceServer(o -> o
                .jwt(j -> j.jwtAuthenticationConverter(jwtConverter()))
                .authenticationEntryPoint((req, res, ex) -> write(res, 401, "UNAUTHENTICATED", "Authentication is required", req.getRequestURI()))
                .accessDeniedHandler((req, res, ex) -> write(res, 403, "ACCESS_DENIED", "You do not have permission to perform this action", req.getRequestURI())))
            .addFilterAfter(new com.cfap.ministrytrack.security.ActiveAccountFilter(jdbc), BearerTokenAuthenticationFilter.class)
            .addFilterAfter(new PasswordChangeRequiredFilter(), com.cfap.ministrytrack.security.ActiveAccountFilter.class)
            .addFilterAfter(new com.cfap.ministrytrack.security.MfaSetupRequiredFilter(), PasswordChangeRequiredFilter.class)
            .exceptionHandling(e -> e
                .authenticationEntryPoint((req, res, ex) -> write(res, 401, "UNAUTHENTICATED", "Authentication is required", req.getRequestURI()))
                .accessDeniedHandler((req, res, ex) -> write(res, 403, "ACCESS_DENIED", "You do not have permission to perform this action", req.getRequestURI())));
        return http.build();
    }

    @Bean
    JwtDecoder jwtDecoder(TokenService tokens) {
        return tokens.decoder();
    }

    /** Permissions become authorities (e.g. USER_MANAGE); roles become ROLE_* authorities. */
    private Converter<Jwt, AbstractAuthenticationToken> jwtConverter() {
        JwtAuthenticationConverter c = new JwtAuthenticationConverter();
        c.setJwtGrantedAuthoritiesConverter(jwt -> {
            List<GrantedAuthority> out = new ArrayList<>();
            List<String> perms = jwt.getClaimAsStringList("perms");
            List<String> roles = jwt.getClaimAsStringList("roles");
            if (perms != null) perms.forEach(p -> out.add(new SimpleGrantedAuthority(p)));
            if (roles != null) roles.forEach(r -> out.add(new SimpleGrantedAuthority("ROLE_" + r)));
            return out;
        });
        return c;
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource(@org.springframework.beans.factory.annotation.Value("${cfap.cors.allowed-origins}") String origins) {
        CorsConfiguration c = new CorsConfiguration();
        c.setAllowedOrigins(Arrays.stream(origins.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList());
        c.setAllowedMethods(Arrays.asList("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        c.setAllowedHeaders(Arrays.asList("Authorization", "Content-Type", "Accept", "X-CFAP-CSRF"));
        c.setAllowCredentials(true);
        c.setMaxAge(3600L);
        UrlBasedCorsConfigurationSource src = new UrlBasedCorsConfigurationSource();
        src.registerCorsConfiguration("/api/**", c);
        return src;
    }

    private void write(jakarta.servlet.http.HttpServletResponse res, int status, String code, String msg, String path)
            throws java.io.IOException {
        res.setStatus(status);
        res.setContentType(MediaType.APPLICATION_JSON_VALUE);
        res.getWriter().write(json.writeValueAsString(ApiError.of(status, code, msg, path)));
    }
}
