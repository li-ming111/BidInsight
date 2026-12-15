package com.bidguard.ai;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(AiProperties.class)
public class AiConfig {

    @Bean
    public HmacSigner hmacSigner(AiProperties properties) {
        return new HmacSigner(properties.getSecret());
    }
}
