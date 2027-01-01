package com.finsight.service;

import com.finsight.exception.RateLimitExceededException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Caps AI chat requests per user in fixed one-hour windows, to bound provider cost.
 * Counts live in memory, so the limit applies per server instance and resets on restart.
 */
@Component
public class ChatRateLimiter {

    private static final long WINDOW_MILLIS = Duration.ofHours(1).toMillis();

    private record Window(long startedAt, int used) {
    }

    private final Map<UUID, Window> windows = new ConcurrentHashMap<>();
    private final int limitPerHour;

    public ChatRateLimiter(@Value("${ai.chat-limit-per-hour}") int limitPerHour) {
        this.limitPerHour = limitPerHour;
    }

    public void check(UUID userId) {
        long now = System.currentTimeMillis();
        windows.values().removeIf(window -> now - window.startedAt() >= WINDOW_MILLIS);
        Window window = windows.merge(userId, new Window(now, 1),
                (current, first) -> new Window(current.startedAt(), current.used() + 1));
        if (window.used() > limitPerHour) {
            throw new RateLimitExceededException("Chat limit reached. Please try again later.");
        }
    }
}
