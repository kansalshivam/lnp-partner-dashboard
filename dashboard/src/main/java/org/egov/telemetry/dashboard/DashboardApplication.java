package org.egov.telemetry.dashboard;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Dashboard service: the only reader of PostHog. Users log in through Keycloak; eGov users see every instance, a
 * partner user only the instances listed in their login. The PostHog key never leaves this service.
 */
@SpringBootApplication
public class DashboardApplication {

    public static void main(String[] args) {
        SpringApplication.run(DashboardApplication.class, args);
    }
}
