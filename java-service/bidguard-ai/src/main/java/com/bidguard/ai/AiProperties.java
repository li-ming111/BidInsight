package com.bidguard.ai;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Data
@ConfigurationProperties(prefix = "bidguard.internal")
public class AiProperties {

    private String secret;
    private String pythonBaseUrl;
}
