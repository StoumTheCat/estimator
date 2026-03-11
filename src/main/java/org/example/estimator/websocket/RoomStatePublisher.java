package org.example.estimator.websocket;

import org.example.estimator.core.RoomStateView;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

@Component
public class RoomStatePublisher {
    private final SimpMessagingTemplate messagingTemplate;

    public RoomStatePublisher(SimpMessagingTemplate messagingTemplate) {
        this.messagingTemplate = messagingTemplate;
    }

    public void publish(String roomId, RoomStateView state) {
        messagingTemplate.convertAndSend("/topic/rooms/" + roomId, state);
    }
}
