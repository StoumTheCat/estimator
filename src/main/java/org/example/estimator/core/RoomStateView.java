package org.example.estimator.core;

import java.time.Instant;
import java.util.List;
import java.util.Map;

public record RoomStateView(
        String roomId,
        List<String> scale,
        String hostParticipantId,
        boolean revealed,
        ActiveTaskView activeTask,
        List<TaskView> tasks,
        List<ParticipantView> participants,
        Map<String, String> votes,
        Map<String, Long> histogram,
        List<ResultView> results,
        Instant updatedAt
) {

    public record ParticipantView(
            String participantId,
            String nickname,
            boolean host,
            boolean voted
    ) {
    }

    public record TaskView(
            String taskId,
            String title,
            String description,
            String status,
            String finalValue,
            boolean active
    ) {
    }

    public record ActiveTaskView(
            String taskId,
            String title,
            String description
    ) {
    }

    public record ResultView(
            String resultId,
            String taskId,
            String title,
            String description,
            String finalValue,
            Map<String, Long> histogram,
            Instant savedAt
    ) {
    }
}
