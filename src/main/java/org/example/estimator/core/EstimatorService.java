package org.example.estimator.core;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
public class EstimatorService {
    private static final List<String> SCALE = List.of("1", "2", "3", "5", "8", "13", "21", "?", "☕");
    private static final Pattern NON_ALNUM = Pattern.compile("[^a-z0-9]+", Pattern.CASE_INSENSITIVE);

    private final Map<String, RoomState> rooms = new ConcurrentHashMap<>();
    private final Duration participantTtl;
    private final Duration emptyRoomTtl;

    public EstimatorService(
            @Value("${estimator.participant-ttl-seconds:90}") long participantTtlSeconds,
            @Value("${estimator.empty-room-ttl-hours:8}") long emptyRoomTtlHours
    ) {
        this.participantTtl = Duration.ofSeconds(participantTtlSeconds);
        this.emptyRoomTtl = Duration.ofHours(emptyRoomTtlHours);
    }

    public synchronized JoinResult joinRoom(String roomId, String nickname) {
        String normalizedRoomId = normalizeRoomId(roomId);
        RoomState room = rooms.computeIfAbsent(normalizedRoomId, RoomState::new);
        Participant participant = new Participant(UUID.randomUUID().toString(), nickname.trim(), Instant.now());
        room.participants.put(participant.id(), participant);
        if (room.hostParticipantId == null) {
            room.hostParticipantId = participant.id();
        }
        room.emptySince = null;
        room.touch();
        autoRevealIfReady(room);
        return new JoinResult(participant.id(), toView(room));
    }

    public String canonicalRoomId(String roomId) {
        return normalizeRoomId(roomId);
    }

    public synchronized RoomStateView getRoomState(String roomId) {
        RoomState room = rooms.computeIfAbsent(normalizeRoomId(roomId), RoomState::new);
        room.touch();
        return toView(room);
    }

    public synchronized RoomStateView claimHost(String roomId, String participantId) {
        RoomState room = getExistingRoom(roomId);
        ensureParticipant(room, participantId);
        room.hostParticipantId = participantId;
        room.touch();
        return toView(room);
    }

    public synchronized RoomStateView addTask(String roomId, String participantId, String title, String description) {
        RoomState room = getExistingRoom(roomId);
        ensureParticipant(room, participantId);
        Task task = new Task(UUID.randomUUID().toString(), title.trim(), description == null ? "" : description.trim(), "PENDING", null);
        room.tasks.put(task.id(), task);
        if (room.activeTaskId == null) {
            room.activeTaskId = task.id();
            room.votes.clear();
            room.revealed = false;
            task.status = "ACTIVE";
        }
        room.touch();
        return toView(room);
    }

    public synchronized RoomStateView activateTask(String roomId, String participantId, String taskId) {
        RoomState room = getExistingRoom(roomId);
        ensureParticipant(room, participantId);
        Task task = room.tasks.get(taskId);
        if (task == null) {
            throw new IllegalArgumentException("Task not found");
        }
        if ("ESTIMATED".equals(task.status)) {
            throw new IllegalArgumentException("Task already estimated");
        }
        if (room.activeTaskId != null && room.tasks.containsKey(room.activeTaskId)) {
            Task current = room.tasks.get(room.activeTaskId);
            if (current != null && !"ESTIMATED".equals(current.status)) {
                current.status = "PENDING";
            }
        }
        room.activeTaskId = taskId;
        task.status = "ACTIVE";
        room.votes.clear();
        room.revealed = false;
        room.touch();
        return toView(room);
    }

    public synchronized RoomStateView submitVote(String roomId, String participantId, String value) {
        RoomState room = getExistingRoom(roomId);
        ensureParticipant(room, participantId);
        ensureActiveTask(room);
        if (!SCALE.contains(value)) {
            throw new IllegalArgumentException("Unsupported vote value");
        }
        room.votes.put(participantId, value);
        room.touch();
        autoRevealIfReady(room);
        return toView(room);
    }

    public synchronized RoomStateView reveal(String roomId, String participantId) {
        RoomState room = getExistingRoom(roomId);
        ensureParticipant(room, participantId);
        ensureActiveTask(room);
        room.revealed = true;
        room.touch();
        return toView(room);
    }

    public synchronized RoomStateView resetRound(String roomId, String participantId) {
        RoomState room = getExistingRoom(roomId);
        ensureParticipant(room, participantId);
        ensureActiveTask(room);
        room.votes.clear();
        room.revealed = false;
        room.touch();
        return toView(room);
    }

    public synchronized RoomStateView finalizeRound(String roomId, String participantId, String finalValue) {
        RoomState room = getExistingRoom(roomId);
        ensureParticipant(room, participantId);
        if (!Objects.equals(room.hostParticipantId, participantId)) {
            throw new IllegalArgumentException("Only host can finalize the round");
        }
        ensureActiveTask(room);
        if (!room.revealed) {
            throw new IllegalArgumentException("Round is not revealed yet");
        }
        if (!SCALE.contains(finalValue)) {
            throw new IllegalArgumentException("Unsupported final value");
        }

        Task task = room.tasks.get(room.activeTaskId);
        task.status = "ESTIMATED";
        task.finalValue = finalValue;

        Map<String, Long> histogram = buildHistogram(room.votes);
        Result result = new Result(
                UUID.randomUUID().toString(),
                task.id(),
                task.title(),
                task.description(),
                finalValue,
                histogram,
                Instant.now()
        );
        room.results.add(0, result);

        room.votes.clear();
        room.revealed = false;
        room.activeTaskId = room.tasks.values().stream()
                .filter(t -> "PENDING".equals(t.status))
                .map(Task::id)
                .findFirst()
                .orElse(null);
        if (room.activeTaskId != null) {
            room.tasks.get(room.activeTaskId).status = "ACTIVE";
        }

        room.touch();
        return toView(room);
    }

    public synchronized RoomStateView leaveRoom(String roomId, String participantId) {
        RoomState room = getExistingRoom(roomId);
        room.participants.remove(participantId);
        room.votes.remove(participantId);
        if (Objects.equals(room.hostParticipantId, participantId)) {
            room.hostParticipantId = room.participants.keySet().stream().findFirst().orElse(null);
        }
        if (room.participants.isEmpty()) {
            room.emptySince = Instant.now();
        }
        autoRevealIfReady(room);
        room.touch();
        return toView(room);
    }

    public synchronized RoomStateView ping(String roomId, String participantId) {
        RoomState room = getExistingRoom(roomId);
        Participant participant = ensureParticipant(room, participantId);
        participant.lastSeen = Instant.now();
        room.touch();
        return toView(room);
    }

    public synchronized List<RoomStateView.ResultView> getResults(String roomId) {
        RoomState room = getExistingRoom(roomId);
        return room.results.stream()
                .map(r -> new RoomStateView.ResultView(
                        r.id(),
                        r.taskId(),
                        r.title(),
                        r.description(),
                        r.finalValue(),
                        r.histogram(),
                        r.savedAt()
                ))
                .toList();
    }

    public synchronized void cleanupStaleData() {
        Instant now = Instant.now();

        for (RoomState room : rooms.values()) {
            List<String> staleIds = room.participants.values().stream()
                    .filter(p -> Duration.between(p.lastSeen, now).compareTo(participantTtl) > 0)
                    .map(Participant::id)
                    .toList();

            staleIds.forEach(id -> {
                room.participants.remove(id);
                room.votes.remove(id);
                if (Objects.equals(room.hostParticipantId, id)) {
                    room.hostParticipantId = room.participants.keySet().stream().findFirst().orElse(null);
                }
            });

            if (room.participants.isEmpty() && room.emptySince == null) {
                room.emptySince = now;
            }

            autoRevealIfReady(room);
        }

        List<String> toDelete = rooms.values().stream()
                .filter(r -> r.participants.isEmpty())
                .filter(r -> r.emptySince != null && Duration.between(r.emptySince, now).compareTo(emptyRoomTtl) > 0)
                .map(RoomState::roomId)
                .toList();
        toDelete.forEach(rooms::remove);
    }

    private void autoRevealIfReady(RoomState room) {
        if (room.activeTaskId == null || room.revealed) {
            return;
        }
        if (room.participants.isEmpty()) {
            return;
        }

        boolean allVoted = room.participants.keySet().stream().allMatch(room.votes::containsKey);
        if (allVoted) {
            room.revealed = true;
        }
    }

    private RoomState getExistingRoom(String roomId) {
        RoomState room = rooms.get(normalizeRoomId(roomId));
        if (room == null) {
            throw new IllegalArgumentException("Room not found");
        }
        return room;
    }

    private Participant ensureParticipant(RoomState room, String participantId) {
        Participant participant = room.participants.get(participantId);
        if (participant == null) {
            throw new IllegalArgumentException("Participant not found in room");
        }
        return participant;
    }

    private void ensureActiveTask(RoomState room) {
        if (room.activeTaskId == null || !room.tasks.containsKey(room.activeTaskId)) {
            throw new IllegalArgumentException("No active task selected");
        }
    }

    private RoomStateView toView(RoomState room) {
        List<RoomStateView.ParticipantView> participants = room.participants.values().stream()
                .sorted(Comparator.comparing(Participant::nickname, String.CASE_INSENSITIVE_ORDER))
                .map(p -> new RoomStateView.ParticipantView(
                        p.id(),
                        p.nickname(),
                        Objects.equals(room.hostParticipantId, p.id()),
                        room.votes.containsKey(p.id())
                ))
                .toList();

        List<RoomStateView.TaskView> tasks = room.tasks.values().stream()
                .map(t -> new RoomStateView.TaskView(
                        t.id(),
                        t.title(),
                        t.description(),
                        t.status,
                        t.finalValue,
                        Objects.equals(room.activeTaskId, t.id())
                ))
                .toList();

        RoomStateView.ActiveTaskView activeTask = null;
        if (room.activeTaskId != null && room.tasks.containsKey(room.activeTaskId)) {
            Task t = room.tasks.get(room.activeTaskId);
            activeTask = new RoomStateView.ActiveTaskView(t.id(), t.title(), t.description());
        }

        Map<String, String> votes = room.revealed
                ? new LinkedHashMap<>(room.votes)
                : Map.of();
        Map<String, Long> histogram = room.revealed ? buildHistogram(room.votes) : Map.of();

        List<RoomStateView.ResultView> results = room.results.stream()
                .map(r -> new RoomStateView.ResultView(
                        r.id(),
                        r.taskId(),
                        r.title(),
                        r.description(),
                        r.finalValue(),
                        r.histogram(),
                        r.savedAt()
                ))
                .toList();

        return new RoomStateView(
                room.roomId,
                SCALE,
                room.hostParticipantId,
                room.revealed,
                activeTask,
                tasks,
                participants,
                votes,
                histogram,
                results,
                room.updatedAt
        );
    }

    private Map<String, Long> buildHistogram(Map<String, String> votes) {
        Map<String, Long> grouped = votes.values().stream()
                .collect(Collectors.groupingBy(v -> v, LinkedHashMap::new, Collectors.counting()));

        LinkedHashMap<String, Long> ordered = new LinkedHashMap<>();
        SCALE.forEach(value -> {
            if (grouped.containsKey(value)) {
                ordered.put(value, grouped.get(value));
            }
        });
        grouped.forEach(ordered::putIfAbsent);
        return ordered;
    }

    private String normalizeRoomId(String roomId) {
        if (roomId == null || roomId.isBlank()) {
            return "default";
        }
        String normalized = NON_ALNUM.matcher(roomId.trim().toLowerCase()).replaceAll("-")
                .replaceAll("^-+", "")
                .replaceAll("-+$", "");
        if (normalized.isBlank()) {
            return "default";
        }
        if (normalized.length() > 64) {
            throw new IllegalArgumentException("Room name is too long");
        }
        return normalized;
    }

    public record JoinResult(String participantId, RoomStateView state) {
    }

    private static final class RoomState {
        private final String roomId;
        private final Map<String, Participant> participants = new LinkedHashMap<>();
        private final Map<String, Task> tasks = new LinkedHashMap<>();
        private final Map<String, String> votes = new LinkedHashMap<>();
        private final List<Result> results = new ArrayList<>();

        private String hostParticipantId;
        private String activeTaskId;
        private boolean revealed;
        private Instant updatedAt;
        private Instant emptySince;

        private RoomState(String roomId) {
            this.roomId = roomId;
            touch();
        }

        private String roomId() {
            return roomId;
        }

        private void touch() {
            this.updatedAt = Instant.now();
        }
    }

    private static final class Participant {
        private final String id;
        private final String nickname;
        private final Instant createdAt;
        private Instant lastSeen;

        private Participant(String id, String nickname, Instant now) {
            this(id, nickname, now, now);
        }

        private Participant(String id, String nickname, Instant createdAt, Instant lastSeen) {
            this.id = id;
            this.nickname = nickname;
            this.createdAt = createdAt;
            this.lastSeen = lastSeen;
        }

        private String id() {
            return id;
        }

        private String nickname() {
            return nickname;
        }

        private Instant createdAt() {
            return createdAt;
        }
    }

    private static final class Task {
        private final String id;
        private final String title;
        private final String description;
        private String status;
        private String finalValue;

        private Task(String id, String title, String description, String status, String finalValue) {
            this.id = id;
            this.title = title;
            this.description = description;
            this.status = status;
            this.finalValue = finalValue;
        }

        private String id() {
            return id;
        }

        private String title() {
            return title;
        }

        private String description() {
            return description;
        }
    }

    private record Result(
            String id,
            String taskId,
            String title,
            String description,
            String finalValue,
            Map<String, Long> histogram,
            Instant savedAt
    ) {
    }
}
