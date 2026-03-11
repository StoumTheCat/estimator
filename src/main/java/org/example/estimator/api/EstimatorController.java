package org.example.estimator.api;

import jakarta.validation.Valid;
import org.example.estimator.core.EstimatorService;
import org.example.estimator.core.RoomStateView;
import org.example.estimator.websocket.RoomStatePublisher;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/rooms/{roomId}")
public class EstimatorController {

    private final EstimatorService service;
    private final RoomStatePublisher publisher;

    public EstimatorController(EstimatorService service, RoomStatePublisher publisher) {
        this.service = service;
        this.publisher = publisher;
    }

    @PostMapping("/join")
    public JoinResponse join(
            @PathVariable String roomId,
            @Valid @RequestBody JoinRequest request
    ) {
        EstimatorService.JoinResult joinResult = service.joinRoom(roomId, request.nickname());
        publisher.publish(joinResult.state().roomId(), joinResult.state());
        return new JoinResponse(joinResult.participantId(), joinResult.state());
    }

    @PostMapping("/leave")
    public RoomStateView leave(
            @PathVariable String roomId,
            @Valid @RequestBody ParticipantRequest request
    ) {
        RoomStateView state = service.leaveRoom(roomId, request.participantId());
        publisher.publish(state.roomId(), state);
        return state;
    }

    @PostMapping("/ping")
    public RoomStateView ping(
            @PathVariable String roomId,
            @Valid @RequestBody ParticipantRequest request
    ) {
        RoomStateView state = service.ping(roomId, request.participantId());
        publisher.publish(state.roomId(), state);
        return state;
    }

    @GetMapping("/state")
    public RoomStateView getState(@PathVariable String roomId) {
        return service.getRoomState(roomId);
    }

    @PostMapping("/host/claim")
    public RoomStateView claimHost(
            @PathVariable String roomId,
            @Valid @RequestBody ParticipantRequest request
    ) {
        RoomStateView state = service.claimHost(roomId, request.participantId());
        publisher.publish(state.roomId(), state);
        return state;
    }

    @PostMapping("/tasks")
    public RoomStateView addTask(
            @PathVariable String roomId,
            @Valid @RequestBody AddTaskRequest request
    ) {
        RoomStateView state = service.addTask(roomId, request.participantId(), request.title(), request.description());
        publisher.publish(state.roomId(), state);
        return state;
    }

    @PostMapping("/tasks/activate")
    public RoomStateView activateTask(
            @PathVariable String roomId,
            @Valid @RequestBody ActivateTaskRequest request
    ) {
        RoomStateView state = service.activateTask(roomId, request.participantId(), request.taskId());
        publisher.publish(state.roomId(), state);
        return state;
    }

    @PostMapping("/vote")
    public RoomStateView vote(
            @PathVariable String roomId,
            @Valid @RequestBody VoteRequest request
    ) {
        RoomStateView state = service.submitVote(roomId, request.participantId(), request.value());
        publisher.publish(state.roomId(), state);
        return state;
    }

    @PostMapping("/reveal")
    public RoomStateView reveal(
            @PathVariable String roomId,
            @Valid @RequestBody ParticipantRequest request
    ) {
        RoomStateView state = service.reveal(roomId, request.participantId());
        publisher.publish(state.roomId(), state);
        return state;
    }

    @PostMapping("/reset")
    public RoomStateView reset(
            @PathVariable String roomId,
            @Valid @RequestBody ParticipantRequest request
    ) {
        RoomStateView state = service.resetRound(roomId, request.participantId());
        publisher.publish(state.roomId(), state);
        return state;
    }

    @PostMapping("/round/finalize")
    public RoomStateView finalizeRound(
            @PathVariable String roomId,
            @Valid @RequestBody FinalizeRoundRequest request
    ) {
        RoomStateView state = service.finalizeRound(roomId, request.participantId(), request.finalValue());
        publisher.publish(state.roomId(), state);
        return state;
    }

    @GetMapping("/results")
    public List<RoomStateView.ResultView> results(@PathVariable String roomId) {
        return service.getResults(roomId);
    }

    public record JoinResponse(String participantId, RoomStateView state) {
    }
}
