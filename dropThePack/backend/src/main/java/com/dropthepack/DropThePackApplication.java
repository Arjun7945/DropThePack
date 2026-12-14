package com.dropthepack;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Drop the Pack: community-powered parcel relay platform.
 *
 * <p>A Spring Modulith modular monolith. Each top-level package below {@code com.dropthepack}
 * is an application module; only types in a module's base package (facades, events, DTOs)
 * may be used by other modules. See {@code ModularityTests}.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class DropThePackApplication {

    public static void main(String[] args) {
        SpringApplication.run(DropThePackApplication.class, args);
    }
}
