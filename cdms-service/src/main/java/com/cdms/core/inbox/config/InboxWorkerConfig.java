package com.cdms.core.inbox.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties({
        InboxWorkerProperties.class,
        InboxRetryProperties.class
})
public class InboxWorkerConfig {
}