# Monitoring

The Compose backend writes ECS JSON to standard output. Micrometer exposes Prometheus metrics on a separate loopback management listener. Prometheus scrapes that listener without publishing it on the Docker host. Grafana provisions a datasource and a bank-java dashboard with scrape availability, HTTP request rates and JVM heap. The operations role can query outbox backlog via the application API.
