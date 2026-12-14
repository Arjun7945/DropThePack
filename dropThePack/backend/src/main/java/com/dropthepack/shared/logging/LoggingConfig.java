package com.dropthepack.shared.logging;

import org.springframework.boot.restclient.RestClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Wires the outbound-call logger into every {@code RestClient} built from Spring Boot's {@code RestClient.Builder}
 * (Google Routes and Places, Razorpay, MSG91, Setu). The request filter, the async executor and the job scheduler
 * are wired in {@code RequestLoggingFilter}, {@code SecurityConfig} and {@code CoreConfig}.
 */
@Configuration
class LoggingConfig {

    @Bean
    RestClientCustomizer outboundLogging() {
        return builder -> builder.requestInterceptor(new OutboundLoggingInterceptor());
    }
}
