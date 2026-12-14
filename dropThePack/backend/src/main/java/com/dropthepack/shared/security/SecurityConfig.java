package com.dropthepack.shared.security;

import com.dropthepack.shared.config.DtpProperties;
import com.dropthepack.shared.logging.RequestIds;
import com.dropthepack.shared.logging.UserMdcFilter;
import com.dropthepack.shared.web.ErrorCode;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.nimbusds.jose.proc.SecurityContext;
import java.nio.charset.StandardCharsets;
import java.util.List;
import javax.crypto.SecretKey;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    /** Endpoints reachable without a JWT. Each one does its own check (OTP, signature, token). */
    static final String[] PUBLIC = {
            "/api/v1/auth/**",
            "/api/v1/track/**",
            "/api/v1/payments/razorpay/webhook",
            "/api/v1/kyc/digilocker/callback",
            "/api/v1/media/local/**",
            "/api/v1/client-logs",
            "/ws/**",
            "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html",
            "/actuator/health/**", "/actuator/info",
            "/error"
    };

    @Bean
    SecurityFilterChain api(HttpSecurity http, JwtAuthenticationConverter converter) throws Exception {
        http.csrf(c -> c.disable())
                .cors(c -> {})
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a
                        .requestMatchers(PUBLIC).permitAll()
                        .requestMatchers(HttpMethod.GET, "/", "/index.html", "/favicon.ico").permitAll()
                        .requestMatchers("/api/v1/admin/**").hasAnyRole(Roles.ADMIN, Roles.SUPPORT)
                        .anyRequest().authenticated())
                .addFilterAfter(new UserMdcFilter(), BearerTokenAuthenticationFilter.class)
                .oauth2ResourceServer(o -> o
                        .jwt(j -> j.jwtAuthenticationConverter(converter))
                        .authenticationEntryPoint((req, res, ex) -> {
                            req.setAttribute(RequestIds.ATTR_ERROR_CODE, ErrorCode.UNAUTHENTICATED.name());
                            res.setStatus(401);
                            res.setContentType(MediaType.APPLICATION_JSON_VALUE);
                            // the request id is validated by RequestIds ([A-Za-z0-9-] only), so it is safe in JSON as is
                            String requestId = RequestIds.current();
                            res.getOutputStream().write(("{\"code\":\"UNAUTHENTICATED\",\"message\":\"Sign in required\","
                                    + "\"details\":{}" + (requestId == null ? "" : ",\"requestId\":\"" + requestId + "\"") + "}")
                                    .getBytes(StandardCharsets.UTF_8));
                        }));
        return http.build();
    }

    @Bean
    JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtGrantedAuthoritiesConverter roles = new JwtGrantedAuthoritiesConverter();
        roles.setAuthoritiesClaimName("roles");
        roles.setAuthorityPrefix("ROLE_");
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(roles);
        return converter;
    }

    @Bean
    JwtEncoder jwtEncoder(DtpProperties props) {
        SecretKey key = JwtKeys.hmacKey(props);
        return new NimbusJwtEncoder(new ImmutableSecret<SecurityContext>(key));
    }

    @Bean
    JwtDecoder jwtDecoder(DtpProperties props) {
        return NimbusJwtDecoder.withSecretKey(JwtKeys.hmacKey(props)).macAlgorithm(MacAlgorithm.HS256).build();
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource(DtpProperties props) {
        CorsConfiguration cors = new CorsConfiguration();
        List<String> origins = props.security().corsAllowedOrigins();
        cors.setAllowedOriginPatterns(origins == null || origins.isEmpty() ? List.of("*") : origins);
        cors.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        cors.setAllowedHeaders(List.of("*"));
        cors.setExposedHeaders(List.of("Location", RequestIds.HEADER));
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", cors);
        return source;
    }
}
