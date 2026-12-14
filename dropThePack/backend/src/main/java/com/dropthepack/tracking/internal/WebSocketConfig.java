package com.dropthepack.tracking.internal;

import com.dropthepack.delivery.DeliveryFacade;
import com.dropthepack.partner.PartnerFacade;
import com.dropthepack.partner.PartnerSnapshot;
import com.dropthepack.shared.config.DtpProperties;
import com.dropthepack.shared.logging.StompLoggingInterceptor;
import java.security.Principal;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

/**
 * STOMP over WebSocket at {@code /ws}. The app sends its access token in the CONNECT frame
 * ({@code Authorization: Bearer ...}); a client may subscribe only to shipments it is part of
 * ({@code /topic/shipments/{id}}), to its own queue ({@code /user/queue/...}) and, for partners, to the
 * open package board ({@code /topic/board}).
 */
@Configuration
@EnableWebSocketMessageBroker
class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    private static final Pattern SHIPMENT_TOPIC = Pattern.compile("^/topic/shipments/([0-9a-fA-F-]{36})$");

    private final JwtDecoder jwtDecoder;
    private final DeliveryFacade delivery;
    private final PartnerFacade partners;
    private final DtpProperties props;

    WebSocketConfig(JwtDecoder jwtDecoder, DeliveryFacade delivery, PartnerFacade partners, DtpProperties props) {
        this.partners = partners;
        this.jwtDecoder = jwtDecoder;
        this.delivery = delivery;
        this.props = props;
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        List<String> origins = props.security().corsAllowedOrigins();
        String[] patterns = origins == null || origins.isEmpty() ? new String[] {"*"} : origins.toArray(String[]::new);
        registry.addEndpoint("/ws").setAllowedOriginPatterns(patterns);
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.enableSimpleBroker("/topic", "/queue")
                .setHeartbeatValue(new long[] {10_000, 10_000})
                .setTaskScheduler(heartbeatScheduler());
        registry.setApplicationDestinationPrefixes("/app");
        registry.setUserDestinationPrefix("/user");
    }

    private org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler heartbeatScheduler() {
        var scheduler = new org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler();
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("ws-heartbeat-");
        scheduler.initialize();
        return scheduler;
    }

    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        // the logger goes first, so it also records the frames the auth interceptor below rejects
        registration.interceptors(new StompLoggingInterceptor(), new ChannelInterceptor() {
            @Override
            public Message<?> preSend(Message<?> message, MessageChannel channel) {
                StompHeaderAccessor acc = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
                if (acc == null || acc.getCommand() == null) {
                    return message;
                }
                if (acc.getCommand() == StompCommand.CONNECT) {
                    acc.setUser(authenticate(acc.getFirstNativeHeader("Authorization")));
                } else if (acc.getCommand() == StompCommand.SUBSCRIBE) {
                    if (!allowed(acc.getUser(), acc.getDestination())) {
                        // Drop only this subscription. Throwing would close the whole connection, and the app would
                        // reconnect, resubscribe and be thrown out again, losing every other live update.
                        return null;
                    }
                } else if (acc.getCommand() == StompCommand.SEND) {
                    throw new MessageDeliveryException("Sending over the socket is not supported; use the REST API");
                }
                return message;
            }
        });
    }

    private Principal authenticate(String header) {
        if (header == null || !header.startsWith("Bearer ")) {
            throw new MessageDeliveryException("Missing access token");
        }
        try {
            Jwt jwt = jwtDecoder.decode(header.substring(7));
            List<String> roles = jwt.getClaimAsStringList("roles");
            List<SimpleGrantedAuthority> authorities = roles == null ? List.of()
                    : roles.stream().map(r -> new SimpleGrantedAuthority("ROLE_" + r)).toList();
            return new UsernamePasswordAuthenticationToken(jwt.getSubject(), null, authorities);
        } catch (JwtException e) {
            throw new MessageDeliveryException("Invalid access token");
        }
    }

    private boolean allowed(Principal user, String destination) {
        if (user == null || destination == null) {
            throw new MessageDeliveryException("Not connected");
        }
        if (destination.startsWith("/user/queue/")) {
            return true;
        }
        UUID userId = UUID.fromString(user.getName());
        if (BoardBroadcaster.TOPIC.equals(destination)) {
            // Ask for the current approval, like GET /partner/board does. The roles in the token are up to 15 minutes
            // old, so a partner approved a moment ago does not have PARTNER in theirs yet.
            return partners.find(userId).filter(PartnerSnapshot::approved).isPresent();
        }
        Matcher m = SHIPMENT_TOPIC.matcher(destination);
        return m.matches() && delivery.relation(UUID.fromString(m.group(1)), userId) != DeliveryFacade.Relation.NONE;
    }
}
