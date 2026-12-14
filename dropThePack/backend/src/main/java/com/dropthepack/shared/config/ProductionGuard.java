package com.dropthepack.shared.config;

import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Refuses to start a production server that still has an offline integration: it would lose one-time codes, take no
 * real money, or verify nobody. Production is {@code DTP_ENVIRONMENT=production}.
 */
@Component
class ProductionGuard {

    ProductionGuard(DtpProperties props) {
        if (!props.production()) {
            return;
        }
        DtpProperties.Integrations i = props.integrations();
        List<String> wrong = new ArrayList<>();
        require(wrong, "DTP_ROUTES_PROVIDER", i.routes(), "fake");
        require(wrong, "DTP_SMS_PROVIDER", i.sms(), "log");
        require(wrong, "DTP_PAYMENT_PROVIDER", i.payment(), "fake");
        require(wrong, "DTP_KYC_PROVIDER", i.kyc(), "fake");
        if (!wrong.isEmpty()) {
            throw new IllegalStateException("DTP_ENVIRONMENT=production needs real providers. Still offline: "
                    + String.join(", ", wrong));
        }
    }

    private static void require(List<String> wrong, String variable, String value, String offline) {
        if (value == null || value.equals(offline)) {
            wrong.add(variable + "=" + value);
        }
    }
}
