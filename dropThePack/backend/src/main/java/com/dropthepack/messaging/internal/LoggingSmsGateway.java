package com.dropthepack.messaging.internal;

import com.dropthepack.messaging.SmsGateway;
import com.dropthepack.shared.crypto.PhoneNumbers;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Development gateway: writes the SMS to the log instead of sending it. Never enable in production. */
@Component
@ConditionalOnProperty(name = "dtp.integrations.sms", havingValue = "log", matchIfMissing = true)
class LoggingSmsGateway implements SmsGateway {

    private static final Logger log = LoggerFactory.getLogger(LoggingSmsGateway.class);

    @Override
    public void sendLoginOtp(String phone, String otp) {
        log.info("[DEV SMS] login OTP for {} is {}", PhoneNumbers.mask(phone), otp);
    }

    @Override
    public void sendDeliveryOtp(String phone, String otp, String shipmentCode) {
        log.info("[DEV SMS] delivery OTP for {} ({}) is {}", PhoneNumbers.mask(phone), shipmentCode, otp);
    }

    @Override
    public void sendTrackingLink(String phone, String receiverName, String senderName, String url) {
        log.info("[DEV SMS] tracking link for {}: {}", PhoneNumbers.mask(phone), url);
    }
}
