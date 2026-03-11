package org.example.estimator.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class EstimatorServiceTest {

    private final EstimatorService service = new EstimatorService(90, 8);

    @Test
    void roomsAreIsolatedByRoomId() {
        EstimatorService.JoinResult alpha = service.joinRoom("Team Alpha", "alice");
        EstimatorService.JoinResult beta = service.joinRoom("team-beta", "bob");

        service.addTask("Team Alpha", alpha.participantId(), "Task A", "A");
        service.addTask("team-beta", beta.participantId(), "Task B", "B");

        service.submitVote("Team Alpha", alpha.participantId(), "5");
        service.submitVote("team-beta", beta.participantId(), "13");

        RoomStateView alphaState = service.getRoomState("team-alpha");
        RoomStateView betaState = service.getRoomState("team-beta");

        assertEquals("team-alpha", alphaState.roomId());
        assertEquals("team-beta", betaState.roomId());
        assertNotEquals(alphaState.activeTask().taskId(), betaState.activeTask().taskId());
        assertEquals(1, alphaState.participants().size());
        assertEquals(1, betaState.participants().size());
        assertEquals(1, alphaState.tasks().size());
        assertEquals(1, betaState.tasks().size());
    }

    @Test
    void roomNameIsNormalizedToSlug() {
        EstimatorService.JoinResult join = service.joinRoom("  Team Alpha !!  ", "alice");
        assertEquals("team-alpha", join.state().roomId());
    }

    @Test
    void tooLongRoomNameFailsValidation() {
        String veryLong = "a".repeat(70);
        assertThrows(IllegalArgumentException.class, () -> service.joinRoom(veryLong, "alice"));
    }
}
