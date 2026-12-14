package com.carddemo.online.extensions.mq;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Registers the default in-memory {@link CardDemoMessageTransport} bean unless
 * an external JMS/IBM MQ transport bean is already provided.
 */
@Configuration
public class CardDemoOnlineExtensionsMessagingConfig {

    @Bean
    @ConditionalOnMissingBean(CardDemoMessageTransport.class)
    public CardDemoMessageTransport cardDemoMessageTransport() {
        return new InMemoryCardDemoMessageTransport();
    }
}
