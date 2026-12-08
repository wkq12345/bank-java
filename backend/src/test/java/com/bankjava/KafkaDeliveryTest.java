package com.bankjava;

import com.bankjava.account.AccountService;
import com.bankjava.customer.CustomerService;
import com.bankjava.notification.NotificationInbox;
import com.bankjava.transaction.TransactionService;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "bank-java.kafka.enabled=true")
@EnabledIfEnvironmentVariable(named = "BANK_JAVA_TEST_KAFKA", matches = "true")
class KafkaDeliveryTest extends DisposablePostgresTest {
    private static final String TOPIC = "bank-java.transactions.v1";
    @Autowired CustomerService customers;
    @Autowired AccountService accounts;
    @Autowired TransactionService transactions;
    @Autowired NotificationInbox notifications;
    @Autowired KafkaTemplate<String, String> kafka;
    @Autowired JdbcTemplate jdbc;
    @Autowired TransactionTemplate tx;

    @Test
    void deliversOutboxThroughKafkaAndRoutesInvalidEventsToDeadLetter() throws Exception {
        UUID owner = UUID.randomUUID();
        customers.save(owner, "Kafka test");
        var account = accounts.open(owner);
        UUID reference = UUID.randomUUID();
        tx.executeWithoutResult(status -> {
            transactions.deposit(owner, account.id(), reference, "10.00", "MYR");
            // Simulate a relay process that exited after claiming this record.
            assertThat(jdbc.update("""
                    UPDATE outbox_event SET claim_token = gen_random_uuid(), attempts = 1,
                        claim_expires_at = clock_timestamp() - interval '1 second'
                    WHERE aggregate_id = ?
                    """, reference)).isEqualTo(1);
        });
        await(() -> notifications.list(owner).stream().anyMatch(item -> item.transactionId().equals(reference)));
        await(() -> Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT published_at IS NOT NULL AND attempts >= 2 AND claim_token IS NULL
                FROM outbox_event WHERE aggregate_id = ?
                """, Boolean.class, reference)));
        String payload = jdbc.queryForObject("SELECT payload::text FROM outbox_event WHERE aggregate_id = ?",
                String.class, reference);
        kafka.send(TOPIC, reference.toString(), payload).get(8, TimeUnit.SECONDS);

        String marker = UUID.randomUUID().toString();
        kafka.send(TOPIC, marker, "{\"schemaVersion\":99}").get(8, TimeUnit.SECONDS);
        Map<String, Object> properties = Map.of(
                "bootstrap.servers", System.getenv().getOrDefault("BANK_JAVA_KAFKA_BOOTSTRAP", "127.0.0.1:9092"),
                "group.id", "bank-java-dlt-test-" + marker, "auto.offset.reset", "earliest");
        try (var consumer = new KafkaConsumer<>(properties, new StringDeserializer(), new StringDeserializer())) {
            consumer.subscribe(List.of(TOPIC + ".DLT"));
            Instant deadline = Instant.now().plusSeconds(25);
            boolean seen = false;
            while (!seen && Instant.now().isBefore(deadline)) {
                for (var record : consumer.poll(Duration.ofMillis(500))) {
                    seen |= marker.equals(record.key());
                }
            }
            assertThat(seen).as("unsupported event reached the dead-letter topic").isTrue();
        }
        assertThat(notifications.list(owner)).hasSize(1);
    }

    private static void await(BooleanSupplier condition) throws InterruptedException {
        Instant deadline = Instant.now().plusSeconds(25);
        while (!condition.getAsBoolean() && Instant.now().isBefore(deadline)) {
            Thread.sleep(200);
        }
        assertThat(condition.getAsBoolean()).as("delivery completed within 25 seconds").isTrue();
    }
}
