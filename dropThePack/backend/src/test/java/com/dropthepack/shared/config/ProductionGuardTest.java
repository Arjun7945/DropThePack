package com.dropthepack.shared.config;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;

class ProductionGuardTest {

    private static DtpProperties props(boolean production, String sms) {
        DtpProperties p = mock(DtpProperties.class, RETURNS_DEEP_STUBS);
        when(p.production()).thenReturn(production);
        when(p.integrations().routes()).thenReturn("google");
        when(p.integrations().sms()).thenReturn(sms);
        when(p.integrations().payment()).thenReturn("razorpay");
        when(p.integrations().kyc()).thenReturn("setu");
        return p;
    }

    @Test
    void productionNeedsRealProviders() {
        assertThatThrownBy(() -> new ProductionGuard(props(true, "log"))).hasMessageContaining("DTP_SMS_PROVIDER=log");
        assertThatCode(() -> new ProductionGuard(props(true, "msg91"))).doesNotThrowAnyException();
        assertThatCode(() -> new ProductionGuard(props(false, "log"))).doesNotThrowAnyException();
    }
}
