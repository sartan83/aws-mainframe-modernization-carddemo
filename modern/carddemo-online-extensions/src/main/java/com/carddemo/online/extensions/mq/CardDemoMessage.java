package com.carddemo.online.extensions.mq;

import java.util.UUID;

/**
 * Immutable transport-agnostic MQ message envelope mirroring IBM MQ MD fields
 * ({@code MQMD-MSGID}, {@code MQMD-CORRELID}, {@code MQMD-REPLYTOQ}) plus payload.
 */
public record CardDemoMessage(
        String queueName,
        String replyToQueue,
        String correlationId,
        String messageId,
        String payload) {

    public CardDemoMessage {
        queueName = queueName == null ? "" : queueName.trim();
        replyToQueue = replyToQueue == null ? "" : replyToQueue.trim();
        correlationId = correlationId == null ? "" : correlationId;
        messageId = (messageId == null || messageId.isBlank())
                ? UUID.randomUUID().toString().replace("-", "").substring(0, 24)
                : messageId;
        payload = payload == null ? "" : payload;
    }

    public static CardDemoMessage request(String queueName, String replyToQueue, String payload) {
        String id = UUID.randomUUID().toString().replace("-", "").substring(0, 24);
        return new CardDemoMessage(queueName, replyToQueue, id, id, payload);
    }

    public static CardDemoMessage reply(CardDemoMessage originalRequest, String defaultReplyQueue, String payload) {
        String targetQueue = (originalRequest != null && !originalRequest.replyToQueue().isBlank())
                ? originalRequest.replyToQueue()
                : defaultReplyQueue;
        String correlId = originalRequest != null ? originalRequest.correlationId() : "";
        String msgId = originalRequest != null ? originalRequest.messageId() : "";
        return new CardDemoMessage(targetQueue, "", correlId, msgId, payload);
    }
}
