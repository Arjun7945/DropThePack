/**
 * Outbound messaging gateways: SMS (OTP, tracking links) and push (FCM).
 * Low-level transport only; templates and "who gets what" live in the notification module.
 */
@org.springframework.modulith.ApplicationModule(displayName = "Messaging")
package com.dropthepack.messaging;
