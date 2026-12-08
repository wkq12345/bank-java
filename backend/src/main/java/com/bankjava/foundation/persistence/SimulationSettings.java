package com.bankjava.foundation.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

@Entity
@Immutable
@Table(name = "simulation_settings")
public class SimulationSettings {
    @Id
    private Short id;

    @Column(nullable = false, length = 3)
    private String currency;

    protected SimulationSettings() {
    }

    public String currency() {
        return currency;
    }
}
