package com.bankjava.customer;

import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

@Service
public class CustomerService {
    private final JdbcClient jdbc;

    public CustomerService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Customer> find(UUID id) {
        return jdbc.sql("SELECT id, display_name FROM customer WHERE id = ?")
                .param(id).query(Customer.class).optional();
    }

    public Customer save(UUID id, String displayName) {
        return jdbc.sql("""
                INSERT INTO customer (id, display_name) VALUES (?, ?)
                ON CONFLICT (id) DO UPDATE SET display_name = EXCLUDED.display_name
                RETURNING id, display_name
                """).params(id, displayName.strip()).query(Customer.class).single();
    }

    public record Customer(UUID id, String displayName) {
    }
}
