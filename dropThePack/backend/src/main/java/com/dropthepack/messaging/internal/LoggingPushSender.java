package com.dropthepack.messaging.internal;

import com.dropthepack.messaging.PushMessage;
import com.dropthepack.messaging.PushSender;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "dtp.integrations.push", havingValue = "log", matchIfMissing = true)
class LoggingPushSender implements PushSender {

    private static final Logger log = LoggerFactory.getLogger(LoggingPushSender.class);

    @Override
    public PushResult send(List<String> tokens, PushMessage message) {
        log.info("[DEV PUSH] to {} device(s): {} | {} {}", tokens.size(), message.title(), message.body(), message.data());
        return new PushResult(tokens.size(), List.of());
    }
}
