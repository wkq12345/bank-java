package com.bankjava;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;

abstract class DisposablePostgresTest {
    private static final String OWNER = "bank_java_m2_test";
    private static final String APP = "bank_java_app";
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

    private record Database(String url, String ownerPassword, String appPassword) {
    }
}
