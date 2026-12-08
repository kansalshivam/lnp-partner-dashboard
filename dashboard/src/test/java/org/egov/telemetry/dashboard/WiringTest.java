package org.egov.telemetry.dashboard;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/**
 * The service's own beans created by Spring as at start-up (settings, figures, PostHog client, warm-up, API), with
 * test settings: catches what unit tests that build classes by hand cannot, such as a constructor Spring cannot pick.
 */
class WiringTest {

    @Test
    void theServiceBeansStartTogether() {
        new ApplicationContextRunner()
                .withUserConfiguration(DashboardSettings.class, Figures.class, PostHogQueries.class, Warmup.class, ApiController.class)
                .withPropertyValues("POSTHOG_PROJECT_ID=7", "POSTHOG_PERSONAL_API_KEY=test-key",
                        "KEYCLOAK_ISSUER_URI=http://127.0.0.1:1/realms/test", "KEYCLOAK_CLIENT_ID=dashboard",
                        "KEYCLOAK_CLIENT_SECRET=test-secret", "DASHBOARD_STALL_DAYS=10", "DASHBOARD_DORMANT_DAYS=30",
                        "DASHBOARD_TARGET_BUSINESS_DAYS=5", "DASHBOARD_FRESHNESS_WINDOW_MINUTES=15",
                        "DASHBOARD_FRESHNESS_TARGET_MINUTES=60",
                        "DASHBOARD_INSTANCES=sandbox|egov|sandbox|sandbox.example.org", "DASHBOARD_HEADLINE_ENVIRONMENT=sandbox")
                .run(ctx -> {
                    assertThat(ctx).hasNotFailed();
                    assertThat(ctx).hasSingleBean(PostHogQueries.class);
                    assertThat(ctx.getBean(PostHogQueries.class).status()).containsEntry("heldAnswers", 0);
                });
    }
}
