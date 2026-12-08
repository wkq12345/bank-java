package com.fincore.notification;

import com.fincore.risk.RiskReview;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.TopicPartition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.util.backoff.FixedBackOff;
import tools.jackson.databind.ObjectMapper;

@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "fincore.kafka.enabled", havingValue = "true")
class KafkaDelivery {
    static final String TOPIC = "fincore.transactions.v1";
    private static final Logger LOG = LoggerFactory.getLogger(KafkaDelivery.class);
    private final KafkaTemplate<String, String> kafka;
    private final Outbox outbox;
    private final NotificationInbox inbox;
    private final ObjectMapper json;
    private final RiskReview risk;

    KafkaDelivery(KafkaTemplate<String, String> kafka, Outbox outbox, NotificationInbox inbox, ObjectMapper json,
            RiskReview risk) {
        this.kafka = kafka;
        this.outbox = outbox;
        this.inbox = inbox;
        this.json = json;
        this.risk = risk;
    }

    @Bean
    KafkaAdmin.NewTopics transactionTopics() {
        return new KafkaAdmin.NewTopics(new NewTopic(TOPIC, 3, (short) 1),
                new NewTopic(TOPIC + ".DLT", 3, (short) 1));
    }

    @Bean
    DefaultErrorHandler notificationErrors() {
        var deadLetter = new DeadLetterPublishingRecoverer(kafka,
                (record, failure) -> new TopicPartition(record.topic() + ".DLT", record.partition()));
        deadLetter.setFailIfSendResultIsError(true);
        return new DefaultErrorHandler(deadLetter, new FixedBackOff(750, 2));
    }

    @Scheduled(fixedDelayString = "${fincore.kafka.relay-delay-ms:500}")
    void relay() {
        for (Outbox.Claim event : outbox.claim()) {
            try {
                kafka.send(TOPIC, event.aggregateId().toString(), event.payload()).get(5, TimeUnit.SECONDS);
                outbox.sent(event);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return;
            } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException | RuntimeException failure) {
                outbox.retry(event);
                LOG.warn("Outbox publish failed eventId={} attempt={}", event.eventId(), event.attempts());
            }
        }
    }

    @KafkaListener(id = "notification-inbox", topics = TOPIC)
    void consume(String payload) {
        inbox.accept(decode(payload));
    }

    @KafkaListener(id = "risk-monitor", topics = TOPIC)
    void assessRisk(String payload) {
        risk.evaluate(decode(payload));
    }

    private TransactionPostedEvent decode(String payload) {
        var event = json.readValue(payload, TransactionPostedEvent.class);
        if (event.schemaVersion() != 1 || !TransactionPostedEvent.TYPE.equals(event.type())
                || event.eventId() == null || event.transactionId() == null || event.correlationId() == null
                || event.occurredAt() == null || event.recipients() == null || event.recipients().isEmpty()
                || event.recipients().stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("Unsupported transaction event");
        }
        return event;
    }
}
