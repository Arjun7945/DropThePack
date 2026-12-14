package com.dropthepack.shared.logging;

import java.security.Principal;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;

/**
 * Logs the live-update socket's lifecycle: CONNECT, SUBSCRIBE and DISCONNECT (INFO), and frames that were rejected,
 * such as an expired token or a subscription the user is not allowed (WARN). Register it first on the inbound
 * channel, so {@link #afterSendCompletion} also sees the rejections of the interceptors after it.
 */
public class StompLoggingInterceptor implements ChannelInterceptor {

    private static final Logger log = LoggerFactory.getLogger("ws");

    @Override
    public void afterSendCompletion(Message<?> message, MessageChannel channel, boolean sent, Exception ex) {
        StompHeaderAccessor acc = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (acc == null || acc.getCommand() == null) {
            return;
        }
        StompCommand command = acc.getCommand();
        if (command != StompCommand.CONNECT && command != StompCommand.SUBSCRIBE
                && command != StompCommand.DISCONNECT && ex == null) {
            return;
        }
        Principal user = acc.getUser();
        String who = user == null ? "anonymous" : user.getName();
        String destination = acc.getDestination();
        String session = acc.getSessionId();
        if (ex != null) {
            Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
            log.warn("WebSocket {} rejected: user={} session={} destination={} reason={}",
                    command, who, session, destination, cause.getMessage());
        } else if (!sent) {
            log.warn("WebSocket {} refused: user={} session={} destination={}", command, who, session, destination);
        } else if (destination != null) {
            log.info("WebSocket {} user={} session={} destination={}", command, who, session, destination);
        } else {
            log.info("WebSocket {} user={} session={}", command, who, session);
        }
    }
}
