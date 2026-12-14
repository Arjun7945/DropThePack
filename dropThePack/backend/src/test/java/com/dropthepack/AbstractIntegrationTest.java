package com.dropthepack;

import java.util.Base64;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Boots the whole application against a real PostGIS database: the one in {@code DTP_TEST_DB_URL}
 * (with {@code DTP_TEST_DB_USER}/{@code DTP_TEST_DB_PASSWORD}) when set, otherwise a Testcontainers
 * PostGIS container (needs Docker). Integrations run in their offline modes.
 */
@SpringBootTest
public abstract class AbstractIntegrationTest {

    private static PostgreSQLContainer container;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry r) {
        String url = System.getenv("DTP_TEST_DB_URL");
        if (url != null && !url.isBlank()) {
            r.add("spring.datasource.url", () -> url);
            r.add("spring.datasource.username", () -> env("DTP_TEST_DB_USER", "dtp"));
            r.add("spring.datasource.password", () -> env("DTP_TEST_DB_PASSWORD", "dtp"));
        } else {
            if (container == null) {
                container = new PostgreSQLContainer(DockerImageName.parse("postgis/postgis:16-3.4")
                        .asCompatibleSubstituteFor("postgres"));
                container.start();
            }
            r.add("spring.datasource.url", container::getJdbcUrl);
            r.add("spring.datasource.username", container::getUsername);
            r.add("spring.datasource.password", container::getPassword);
        }
        r.add("dtp.security.jwt-secret", () -> key(48, 1));
        r.add("dtp.security.encryption-key", () -> key(32, 2));
        r.add("dtp.security.hmac-key", () -> key(32, 3));
        r.add("dtp.storage.local-dir", () -> System.getProperty("java.io.tmpdir") + "/dtp-test-media");
    }

    private static String env(String name, String fallback) {
        String v = System.getenv(name);
        return v == null || v.isBlank() ? fallback : v;
    }

    /** Fixed, test-only keys (never used outside tests). */
    private static String key(int length, int seed) {
        byte[] b = new byte[length];
        for (int i = 0; i < length; i++) {
            b[i] = (byte) (i * 31 + seed);
        }
        return Base64.getEncoder().encodeToString(b);
    }
}
