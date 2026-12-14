package com.dropthepack.messaging.internal;

import com.dropthepack.messaging.PushMessage;
import com.dropthepack.messaging.PushSender;
import com.dropthepack.shared.config.DtpProperties;
import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.messaging.AndroidConfig;
import com.google.firebase.messaging.ApnsConfig;
import com.google.firebase.messaging.Aps;
import com.google.firebase.messaging.BatchResponse;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.MessagingErrorCode;
import com.google.firebase.messaging.MulticastMessage;
import com.google.firebase.messaging.Notification;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Firebase Cloud Messaging via the Admin SDK, using a service-account JSON file. */
@Component
@ConditionalOnProperty(name = "dtp.integrations.push", havingValue = "fcm")
class FcmPushSender implements PushSender {

    private static final Logger log = LoggerFactory.getLogger(FcmPushSender.class);
    private static final int MAX_TOKENS_PER_CALL = 500;

    private final FirebaseMessaging messaging;

    FcmPushSender(DtpProperties props) throws IOException {
        String file = props.firebase().credentialsFile();
        if (file == null || file.isBlank()) {
            throw new IllegalStateException("FIREBASE_CREDENTIALS_FILE is required when DTP_PUSH_PROVIDER=fcm");
        }
        try (InputStream in = new FileInputStream(file)) {
            FirebaseOptions.Builder options = FirebaseOptions.builder().setCredentials(GoogleCredentials.fromStream(in));
            if (props.firebase().projectId() != null && !props.firebase().projectId().isBlank()) {
                options.setProjectId(props.firebase().projectId());
            }
            FirebaseApp app = FirebaseApp.getApps().isEmpty()
                    ? FirebaseApp.initializeApp(options.build())
                    : FirebaseApp.getInstance();
            this.messaging = FirebaseMessaging.getInstance(app);
        }
    }

    @Override
    public PushResult send(List<String> tokens, PushMessage message) {
        int delivered = 0;
        List<String> invalid = new ArrayList<>();
        for (int i = 0; i < tokens.size(); i += MAX_TOKENS_PER_CALL) {
            List<String> batch = tokens.subList(i, Math.min(tokens.size(), i + MAX_TOKENS_PER_CALL));
            MulticastMessage multicast = MulticastMessage.builder()
                    .addAllTokens(batch)
                    .setNotification(Notification.builder().setTitle(message.title()).setBody(message.body()).build())
                    .putAllData(message.data())
                    .setAndroidConfig(AndroidConfig.builder()
                            .setPriority(message.highPriority() ? AndroidConfig.Priority.HIGH : AndroidConfig.Priority.NORMAL)
                            .build())
                    .setApnsConfig(ApnsConfig.builder().setAps(Aps.builder().setSound("default").build()).build())
                    .build();
            try {
                BatchResponse response = messaging.sendEachForMulticast(multicast);
                delivered += response.getSuccessCount();
                for (int j = 0; j < response.getResponses().size(); j++) {
                    var r = response.getResponses().get(j);
                    if (!r.isSuccessful() && r.getException() != null
                            && (r.getException().getMessagingErrorCode() == MessagingErrorCode.UNREGISTERED
                            || r.getException().getMessagingErrorCode() == MessagingErrorCode.INVALID_ARGUMENT)) {
                        invalid.add(batch.get(j));
                    }
                }
            } catch (FirebaseMessagingException e) {
                log.warn("FCM send failed: {}", e.getMessage());
            }
        }
        return new PushResult(delivered, invalid);
    }
}
