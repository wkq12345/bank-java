# Notification

M5 consumes committed financial events to create in-app notifications and owns each recipient's read state. Store the consumer receipt and notification in one transaction. Resolve event visibility without sending personal details in Kafka payloads. Test idempotent delivery, mark-read and restart recovery. Evaluate independent deployment at M7 only if evidence supports it.

The implemented relay uses PostgreSQL leases and Kafka acknowledgements. The consumer confirms transaction participation and de-duplicates by event UUID. See [event delivery](../m5-event-delivery.md) for configuration, retries, dead-letter handling and API routes.
