package org.example.estimator.core;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class CleanupScheduler {
    private final EstimatorService estimatorService;

    public CleanupScheduler(EstimatorService estimatorService) {
        this.estimatorService = estimatorService;
    }

    @Scheduled(fixedDelayString = "${estimator.cleanup-delay-ms:30000}")
    public void cleanup() {
        estimatorService.cleanupStaleData();
    }
}
