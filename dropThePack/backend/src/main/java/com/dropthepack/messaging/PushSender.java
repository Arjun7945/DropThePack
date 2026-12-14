package com.dropthepack.messaging;

import java.util.List;

public interface PushSender {

    /** Sends to every token and returns the tokens the provider reported as no longer valid. */
    PushResult send(List<String> deviceTokens, PushMessage message);

    record PushResult(int delivered, List<String> invalidTokens) {}
}
