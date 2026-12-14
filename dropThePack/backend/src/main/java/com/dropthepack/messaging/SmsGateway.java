package com.dropthepack.messaging;

/** Sends transactional SMS through DLT-registered templates. Phone numbers are E.164 (+91...). */
public interface SmsGateway {

    void sendLoginOtp(String phoneE164, String otp);

    void sendDeliveryOtp(String phoneE164, String otp, String shipmentCode);

    void sendTrackingLink(String phoneE164, String receiverName, String senderName, String url);
}
