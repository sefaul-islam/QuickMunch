package org.example.delivery_service.service;

import lombok.extern.slf4j.Slf4j;
import org.example.delivery_service.dto.DeliveryTrackingResponse;
import org.example.delivery_service.dto.LiveTrackingUpdate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

@Component
@Slf4j
public class DeliveryTrackingBroadcaster {

    private final ConcurrentHashMap<Long, CopyOnWriteArrayList<SseEmitter>> emittersByDelivery =
            new ConcurrentHashMap<>();

    @Value("${delivery.sse.timeout-ms:1800000}")
    private long sseTimeoutMs;

    public SseEmitter subscribe(Long deliveryId, DeliveryTrackingResponse initialSnapshot) {
        SseEmitter emitter = new SseEmitter(sseTimeoutMs);
        CopyOnWriteArrayList<SseEmitter> list =
                emittersByDelivery.computeIfAbsent(deliveryId, id -> new CopyOnWriteArrayList<>());
        list.add(emitter);

        Runnable cleanup = () -> removeEmitter(deliveryId, emitter);
        emitter.onCompletion(cleanup);
        emitter.onTimeout(cleanup);
        emitter.onError(ex -> cleanup.run());

        try {
            emitter.send(SseEmitter.event()
                    .name("tracking-snapshot")
                    .data(initialSnapshot, MediaType.APPLICATION_JSON));
        } catch (IOException | IllegalStateException ex) {
            cleanup.run();
        }
        return emitter;
    }

    public void broadcastUpdate(LiveTrackingUpdate update) {
        List<SseEmitter> emitters = emittersByDelivery.get(update.deliveryId());
        if (emitters == null || emitters.isEmpty()) {
            return;
        }
        String eventName = "STATUS_UPDATED".equals(update.eventType()) ? "status-update" : "location-update";
        for (SseEmitter emitter : emitters) {
            try {
                emitter.send(SseEmitter.event()
                        .name(eventName)
                        .data(update, MediaType.APPLICATION_JSON));
            } catch (IOException | IllegalStateException ex) {
                removeEmitter(update.deliveryId(), emitter);
            }
        }
    }

    public int subscriberCount(Long deliveryId) {
        List<SseEmitter> emitters = emittersByDelivery.get(deliveryId);
        return emitters == null ? 0 : emitters.size();
    }

    private void removeEmitter(Long deliveryId, SseEmitter emitter) {
        CopyOnWriteArrayList<SseEmitter> list = emittersByDelivery.get(deliveryId);
        if (list != null) {
            list.remove(emitter);
            if (list.isEmpty()) {
                emittersByDelivery.remove(deliveryId, list);
            }
        }
    }
}
