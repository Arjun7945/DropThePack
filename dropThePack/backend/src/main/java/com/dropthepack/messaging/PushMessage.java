package com.dropthepack.messaging;

import java.util.Map;

/** A push notification. {@code data} carries ids and the screen to open; never personal details. */
public record PushMessage(String title, String body, Map<String, String> data, boolean highPriority) {}
