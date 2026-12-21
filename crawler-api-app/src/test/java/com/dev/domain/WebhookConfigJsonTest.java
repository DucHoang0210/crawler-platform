package com.dev.domain;

import com.fasterxml.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;

class WebhookConfigJsonTest {

    @Test
    void secretKeyIsNeverSerialized() throws Exception {
        WebhookConfig config = new WebhookConfig();
        config.setSecretKey("bot-token");

        String json = JsonMapper.builder().findAndAddModules().build().writeValueAsString(config);

        assertFalse(json.contains("bot-token"));
        assertFalse(json.contains("secretKey"));
    }
}
