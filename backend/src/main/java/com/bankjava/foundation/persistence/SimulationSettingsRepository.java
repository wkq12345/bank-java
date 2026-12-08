package com.bankjava.foundation.persistence;

import java.util.Optional;
import org.springframework.data.repository.Repository;

public interface SimulationSettingsRepository extends Repository<SimulationSettings, Short> {
    Optional<SimulationSettings> findById(Short id);
}
