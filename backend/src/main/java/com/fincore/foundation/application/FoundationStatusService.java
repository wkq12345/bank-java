package com.fincore.foundation.application;

import com.fincore.foundation.persistence.SimulationSettings;
import com.fincore.foundation.persistence.SimulationSettingsRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class FoundationStatusService {
    private static final short SETTINGS_ID = 1;

    private final SimulationSettingsRepository settings;

    public FoundationStatusService(SimulationSettingsRepository settings) {
        this.settings = settings;
    }

    @Transactional(readOnly = true)
    public String currency() {
        return settings.findById(SETTINGS_ID)
                .map(SimulationSettings::currency)
                .orElseThrow(FoundationUnavailableException::new);
    }
}
