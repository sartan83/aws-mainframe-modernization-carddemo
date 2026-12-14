package com.carddemo.online.extensions.mq;

import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;

/**
 * Thread-safe in-memory FIFO queue implementation of {@link CardDemoMessageTransport}.
 * Registered by default via {@code CardDemoOnlineExtensionsMessagingConfig} and backed off
 * automatically if a custom JMS/IBM MQ bean is registered.
 */
public class InMemoryCardDemoMessageTransport implements CardDemoMessageTransport {

    private final ConcurrentHashMap<String, Deque<CardDemoMessage>> queues = new ConcurrentHashMap<>();

    @Override
    public void send(String queueName, CardDemoMessage message) {
        String normalized = normalizeQueue(queueName);
        Objects.requireNonNull(message, "message must not be null");
        CardDemoMessage stored = message.queueName().equals(normalized)
                ? message
                : new CardDemoMessage(normalized, message.replyToQueue(), message.correlationId(),
                        message.messageId(), message.payload());
        queues.computeIfAbsent(normalized, k -> new ConcurrentLinkedDeque<>()).addLast(stored);
    }

    @Override
    public Optional<CardDemoMessage> receive(String queueName) {
        Deque<CardDemoMessage> queue = queues.get(normalizeQueue(queueName));
        if (queue == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(queue.pollFirst());
    }

    @Override
    public List<CardDemoMessage> drain(String queueName, int maxMessages) {
        if (maxMessages <= 0) {
            return List.of();
        }
        Deque<CardDemoMessage> queue = queues.get(normalizeQueue(queueName));
        if (queue == null) {
            return List.of();
        }
        List<CardDemoMessage> drained = new ArrayList<>();
        while (drained.size() < maxMessages) {
            CardDemoMessage msg = queue.pollFirst();
            if (msg == null) {
                break;
            }
            drained.add(msg);
        }
        return drained;
    }

    @Override
    public int depth(String queueName) {
        Deque<CardDemoMessage> queue = queues.get(normalizeQueue(queueName));
        return queue == null ? 0 : queue.size();
    }

    @Override
    public void clear(String queueName) {
        Deque<CardDemoMessage> queue = queues.get(normalizeQueue(queueName));
        if (queue != null) {
            queue.clear();
        }
    }

    private static String normalizeQueue(String queueName) {
        if (queueName == null || queueName.isBlank()) {
            throw new IllegalArgumentException("queueName must not be blank");
        }
        return queueName.trim();
    }
}
