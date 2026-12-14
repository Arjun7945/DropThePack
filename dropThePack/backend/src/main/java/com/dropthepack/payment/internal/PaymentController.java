package com.dropthepack.payment.internal;

import com.dropthepack.shared.security.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
class PaymentController {

    private final PaymentService payments;
    private final WalletService wallets;

    PaymentController(PaymentService payments, WalletService wallets) {
        this.payments = payments;
        this.wallets = wallets;
    }

    record CheckoutRequest(@NotNull UUID shipmentId, @NotBlank @Pattern(regexp = "DELIVERY|RETURN_FEE") String kind) {}

    record VerifyRequest(@NotNull UUID paymentId, @NotBlank @Size(max = 60) String providerPaymentId,
                         @NotBlank @Size(max = 200) String signature) {}

    record AccountRequest(@NotBlank @Pattern(regexp = "UPI|BANK") String method, @Size(max = 300) String upiId,
                          @Size(max = 18) String accountNumber, @Size(max = 11) String ifsc) {}

    record PayoutRequest(@Min(1) long amountPaise) {}

    // ---------------------------------------------------------------- sender

    @PostMapping("/api/v1/payments/checkout")
    PaymentService.Checkout checkout(@Valid @RequestBody CheckoutRequest req) {
        return payments.checkout(CurrentUser.id(), req.shipmentId(), req.kind());
    }

    @PostMapping("/api/v1/payments/verify")
    PaymentService.PaymentView verify(@Valid @RequestBody VerifyRequest req) {
        return payments.verify(CurrentUser.id(), req.paymentId(), req.providerPaymentId(), req.signature());
    }

    @GetMapping("/api/v1/payments")
    List<PaymentService.PaymentView> forShipment(@RequestParam UUID shipmentId) {
        return payments.forShipment(CurrentUser.id(), shipmentId, false);
    }

    /** Razorpay calls this; the raw body is needed for the signature check. */
    @PostMapping("/api/v1/payments/razorpay/webhook")
    ResponseEntity<Void> webhook(@RequestBody String body,
                                 @RequestHeader(value = "X-Razorpay-Signature", required = false) String signature) {
        payments.webhook(body, signature);
        return ResponseEntity.ok().build();
    }

    // ---------------------------------------------------------------- partner

    @GetMapping("/api/v1/partner/wallet")
    WalletService.Wallet wallet() {
        return wallets.wallet(CurrentUser.id());
    }

    @PutMapping("/api/v1/partner/payout-account")
    WalletService.AccountView setAccount(@Valid @RequestBody AccountRequest req) {
        return wallets.setAccount(CurrentUser.id(), req.method(), req.upiId(), req.accountNumber(), req.ifsc());
    }

    @PostMapping("/api/v1/partner/payouts")
    WalletService.PayoutView payout(@Valid @RequestBody PayoutRequest req) {
        return wallets.requestPayout(CurrentUser.id(), req.amountPaise());
    }

    // ---------------------------------------------------------------- support

    @GetMapping("/api/v1/admin/payments")
    List<PaymentService.PaymentView> adminPayments(@RequestParam UUID shipmentId) {
        return payments.forShipment(CurrentUser.id(), shipmentId, true);
    }

    @GetMapping("/api/v1/admin/payouts")
    List<WalletService.PayoutView> adminPayouts(@RequestParam(defaultValue = "PROCESSING") String status) {
        return wallets.byStatus(status);
    }
}
