package com.bankjava.reconciliation;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.infrastructure.repeat.RepeatStatus;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.interceptor.DefaultTransactionAttribute;

import com.bankjava.audit.AuditLog;
import com.bankjava.config.BankProblem;

import tools.jackson.databind.ObjectMapper;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
public class ReconciliationBatch {
    @Bean
    Job accountReconciliationJob(JobRepository repository, PlatformTransactionManager transactions,
            ReconciliationService reconciliation, JdbcClient jdbc, ObjectMapper json, AuditLog audit) {
        var snapshot = new DefaultTransactionAttribute();
        snapshot.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        var step = new StepBuilder("compareBalances", repository)
                .tasklet((contribution, context) -> {
                    var parameters = context.getStepContext().getJobParameters();
                    UUID run = UUID.fromString(parameters.get("runId").toString());
                    String requestedBy = parameters.get("actor").toString();
                    var report = reconciliation.reconcile(run);
                    jdbc.sql("""
                            INSERT INTO reconciliation_run (id, started_at, balanced, accounts_checked, report)
                            VALUES (?, ?, ?, ?, CAST(? AS jsonb))
                            """).params(run, OffsetDateTime.ofInstant(report.startedAt(), ZoneOffset.UTC),
                            report.balanced(), report.accountsChecked(), json.writeValueAsString(report)).update();
                    audit.record(requestedBy.isEmpty() ? null : UUID.fromString(requestedBy), "RECONCILIATION_RUN", run);
                    return RepeatStatus.FINISHED;
                }, transactions).transactionAttribute(snapshot).build();
        return new JobBuilder("accountReconciliation", repository).start(step).build();
    }

    @Bean
    public Runs reconciliationRuns(JobOperator operator, Job accountReconciliationJob, JdbcClient jdbc, ObjectMapper json) {
        return new Runs(operator, accountReconciliationJob, jdbc, json);
    }

    public static class Runs {
        private final JobOperator operator;
        private final Job job;
        private final JdbcClient jdbc;
        private final ObjectMapper json;

        Runs(JobOperator operator, Job job, JdbcClient jdbc, ObjectMapper json) {
            this.operator = operator;
            this.job = job;
            this.jdbc = jdbc;
            this.json = json;
        }

        public synchronized UUID start(UUID actor) {
            UUID id = UUID.randomUUID();
            try {
                operator.start(job, new JobParametersBuilder().addString("runId", id.toString())
                        .addString("actor", actor == null ? "" : actor.toString(), false).toJobParameters());
            } catch (org.springframework.batch.core.job.JobExecutionException failure) {
                throw new IllegalStateException("Reconciliation did not start", failure);
            }
            if (jdbc.sql("SELECT id FROM reconciliation_run WHERE id = ?").param(id).query(UUID.class).optional().isEmpty()) {
                throw new BankProblem(HttpStatus.SERVICE_UNAVAILABLE, "RECONCILIATION_FAILED", "The reconciliation did not finish.");
            }
            return id;
        }

        @Scheduled(cron = "${bank-java.reconciliation.cron:-}", zone = "UTC")
        void scheduled() {
            start(null);
        }

        public List<Summary> list() {
            return jdbc.sql("""
                    SELECT id, started_at, balanced, accounts_checked FROM reconciliation_run
                    ORDER BY started_at DESC, id DESC LIMIT 100
                    """).query(Summary.class).list();
        }

        public ReconciliationService.Report report(UUID id) {
            return jdbc.sql("SELECT report::text FROM reconciliation_run WHERE id = ?")
                    .param(id).query(String.class).optional()
                    .map(value -> json.readValue(value, ReconciliationService.Report.class))
                    .orElseThrow(BankProblem::notFound);
        }
    }

    public record Summary(UUID id, OffsetDateTime startedAt, boolean balanced, int accountsChecked) {
    }
}
