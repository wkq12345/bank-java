package com.fincore;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;

abstract class DisposablePostgresTest {
    private static final String OWNER = "fincore_m2_test";
    private static final String APP = "fincore_app";
    // Cached Spring test contexts share this container until Testcontainers cleans up the test JVM.
    private static PostgreSQLContainer container;
    private static Database database;

    @DynamicPropertySource
    static void configureDatabase(DynamicPropertyRegistry registry) {
        Database settings = database();
        registry.add("spring.datasource.url", settings::url);
        registry.add("spring.datasource.username", () -> APP);
        registry.add("spring.datasource.password", settings::appPassword);
        registry.add("spring.flyway.url", settings::url);
        registry.add("spring.flyway.user", () -> OWNER);
        registry.add("spring.flyway.password", settings::ownerPassword);
    }

    protected static JdbcTemplate ownerJdbc() {
        Database settings = database();
        return new JdbcTemplate(new DriverManagerDataSource(settings.url(), OWNER, settings.ownerPassword()));
    }

    private static synchronized Database database() {
        if (database != null) {
            return database;
        }
        String nativePort = System.getenv("FINCORE_TEST_POSTGRES_PORT");
        if (nativePort != null) {
            int port = Integer.parseInt(nativePort);
            if (port != 55435) {
                throw new IllegalArgumentException("Use the designated disposable M2 PostgreSQL port 55435");
            }
            database = new Database("jdbc:postgresql://127.0.0.1:" + port + "/" + OWNER,
                    password("FINCORE_TEST_POSTGRES_OWNER_PASSWORD"), password("FINCORE_TEST_POSTGRES_APP_PASSWORD"));
            return database;
        }
        container = new PostgreSQLContainer("postgres:17.12");
        container.withDatabaseName(OWNER).withUsername(OWNER);
        container.start();
        String appPassword = UUID.randomUUID().toString();
        JdbcTemplate bootstrap = new JdbcTemplate(new DriverManagerDataSource(
                container.getJdbcUrl(), OWNER, container.getPassword()));
        bootstrap.execute("CREATE ROLE fincore_app LOGIN PASSWORD '" + appPassword + "'");
        database = new Database(container.getJdbcUrl(), container.getPassword(), appPassword);
        return database;
    }

    private static String password(String variable) {
        String value = System.getenv(variable);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Set " + variable + " for the disposable PostgreSQL cluster");
        }
        return value;
    }

    private record Database(String url, String ownerPassword, String appPassword) {
    }
}
