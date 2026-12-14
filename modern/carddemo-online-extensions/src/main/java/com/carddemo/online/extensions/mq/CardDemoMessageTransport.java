package com.carddemo.online.extensions.mq;

import java.util.List;
import java.util.Optional;

/**
 * Pluggable Spring messaging transport abstraction for CardDemo MQ programs
 * ({@code COPAUA0C}, {@code COACCT01}, {@code CODATE01}).
 *
 * <p>Default implementation is {@link InMemoryCardDemoMessageTransport}; external
 * adapters (JMS, IBM MQ, RabbitMQ) can be plugged in by registering a Spring bean
 * implementing this interface.
 */
public interface CardDemoMessageTransport {

    String QUEUE_AUTH_REQUEST = "CARD.DEMO.REQ.AUTH";
    String QUEUE_AUTH_REPLY = "CARD.DEMO.REPLY.AUTH";
    String QUEUE_ACCT_REQUEST = "CARD.DEMO.REQ.ACCT";
    String QUEUE_ACCT_REPLY = "CARD.DEMO.REPLY.ACCT";
    String QUEUE_DATE_REQUEST = "CARD.DEMO.REQ.DATE";
    String QUEUE_DATE_REPLY = "CARD.DEMO.REPLY.DATE";
    String QUEUE_ERROR = "CARD.DEMO.ERROR";

    void send(String queueName, CardDemoMessage message);

    Optional<CardDemoMessage> receive(String queueName);

    List<CardDemoMessage> drain(String queueName, int maxMessages);

    int depth(String queueName);

    void clear(String queueName);
}
