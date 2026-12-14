package com.dropthepack.payment.internal;

import com.dropthepack.identity.IdentityFacade;
import com.dropthepack.partner.PartnerFacade;
import com.dropthepack.payment.PaymentEvents;
import com.dropthepack.payment.internal.Ledger.Account;
import com.dropthepack.payment.internal.Ledger.Line;
import com.dropthepack.shared.crypto.FieldCipher;
import com.dropthepack.shared.persistence.RowLocks;
import com.dropthepack.shared.web.ApiException;
import com.dropthepack.shared.web.ErrorCode;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Partner earnings: wallet balance and history, payout account, and payouts. */
@Service
class WalletService {

    static final long MIN_PAYOUT_PAISE = 10_000;
    private static final Pattern UPI = Pattern.compile("^[a-zA-Z0-9._-]{2,256}@[a-zA-Z]{2,64}$");
    private static final Pattern IFSC = Pattern.compile("^[A-Z]{4}0[A-Z0-9]{6}$");
    private static final Pattern ACCOUNT = Pattern.compile("^\\d{9,18}$");
    private static final Logger log = LoggerFactory.getLogger(WalletService.class);

    private final Ledger ledger;
    private final PayoutRepository payouts;
    private final PayoutAccountRepository accounts;
    private final PaymentGateway gateway;
    private final PartnerFacade partners;
    private final IdentityFacade identity;
    private final FieldCipher cipher;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    private final RowLocks rowLocks;

    WalletService(Ledger ledger, PayoutRepository payouts, PayoutAccountRepository accounts, PaymentGateway gateway,
                  PartnerFacade partners, IdentityFacade identity, FieldCipher cipher, ApplicationEventPublisher events,
                  Clock clock, RowLocks rowLocks) {
        this.ledger = ledger;
        this.payouts = payouts;
        this.accounts = accounts;
        this.gateway = gateway;
        this.partners = partners;
        this.identity = identity;
        this.cipher = cipher;
        this.events = events;
        this.clock = clock;
        this.rowLocks = rowLocks;
    }

    record AccountView(String method, String maskedDisplay, boolean verified) {}

    record PayoutView(UUID id, long amountPaise, String status, Instant requestedAt, Instant paidAt) {}

    /** {@code testMode}: the offline gateway is in use, so payouts are simulated and no money reaches anyone. */
    record Wallet(long balancePaise, long minPayoutPaise, AccountView account, List<Ledger.Entry> entries,
                  List<PayoutView> payouts, boolean testMode) {}

    /** Asks the gateway to send a payout after the request committed. */
    record PayoutRequested(UUID payoutId) {}

    @Transactional(readOnly = true)
    public Wallet wallet(UUID partnerId) {
        return new Wallet(ledger.balance(Account.PARTNER_WALLET, partnerId), MIN_PAYOUT_PAISE,
                accounts.findById(partnerId).map(WalletService::view).orElse(null),
                ledger.entries(Account.PARTNER_WALLET, partnerId, 50),
                payouts.findTop50ByPartnerIdOrderByRequestedAtDesc(partnerId).stream().map(WalletService::view).toList(),
                "FAKE".equals(gateway.name()));
    }

    @Transactional
    public AccountView setAccount(UUID partnerId, String method, String upiId, String accountNumber, String ifsc) {
        if (partners.find(partnerId).isEmpty()) {
            throw ApiException.forbidden("Register as a delivery partner first");
        }
        PayoutAccount acc = accounts.findById(partnerId).orElseGet(() -> new PayoutAccount(partnerId));
        if ("UPI".equals(method)) {
            String vpa = upiId == null ? "" : upiId.strip();
            if (!UPI.matcher(vpa).matches()) {
                throw ApiException.badRequest("Enter a valid UPI id, like name@okbank");
            }
            int at = vpa.indexOf('@');
            String masked = vpa.substring(0, Math.min(2, at)) + "***" + vpa.substring(at);
            acc.set("UPI", cipher.encrypt(vpa), null, masked);
        } else if ("BANK".equals(method)) {
            String number = accountNumber == null ? "" : accountNumber.strip();
            String code = ifsc == null ? "" : ifsc.strip().toUpperCase();
            if (!ACCOUNT.matcher(number).matches() || !IFSC.matcher(code).matches()) {
                throw ApiException.badRequest("Enter a valid account number and IFSC");
            }
            acc.set("BANK", cipher.encrypt(number), code, "XXXX" + number.substring(number.length() - 4) + " · " + code);
        } else {
            throw ApiException.badRequest("Choose UPI or BANK");
        }
        accounts.save(acc);
        return view(acc);
    }

    @Transactional
    public PayoutView requestPayout(UUID partnerId, long amountPaise) {
        if (amountPaise < MIN_PAYOUT_PAISE) {
            throw ApiException.badRequest("The minimum payout is ₹" + MIN_PAYOUT_PAISE / 100);
        }
        PayoutAccount acc = accounts.findById(partnerId)
                .orElseThrow(() -> ApiException.badRequest("Add a UPI id or bank account first"));
        ledger.lockWallet(partnerId);
        long balance = ledger.balance(Account.PARTNER_WALLET, partnerId);
        if (balance < amountPaise) {
            throw new ApiException(ErrorCode.INSUFFICIENT_BALANCE, "Your wallet has less than that",
                    Map.of("balancePaise", balance));
        }
        Payout p = payouts.saveAndFlush(new Payout(acc.getPartnerId(), amountPaise));
        ledger.post("PAYOUT", null, null, "Payout " + p.getId(), List.of(
                new Line(Account.PARTNER_WALLET, partnerId, -amountPaise),
                new Line(Account.PAYOUT_CLEARING, partnerId, amountPaise)));
        events.publishEvent(new PayoutRequested(p.getId()));
        return view(p);
    }

    /** Sends a requested payout to the provider. Failures put the money back in the wallet. */
    @Transactional
    public void sendPayout(UUID payoutId) {
        Payout p = rowLocks.lock(Payout.class, payoutId).orElseThrow();
        if (p.getStatus() != Payout.Status.REQUESTED) {
            return;
        }
        PayoutAccount acc = accounts.findById(p.getPartnerId()).orElseThrow();
        try {
            if (acc.getProviderAccountId() == null) {
                String name = identity.find(p.getPartnerId()).map(u -> u.fullName()).orElse("Delivery partner");
                acc.linked(gateway.linkPayoutAccount(name, identity.phone(p.getPartnerId()), acc.getMethod(),
                        cipher.decrypt(acc.getAccountEnc()), acc.getIfsc()));
            }
            PaymentGateway.PayoutStart start = gateway.payout(acc.getProviderAccountId(), acc.getMethod(),
                    p.getAmountPaise(), p.getId().toString().replace("-", "").substring(0, 30));
            p.processing(start.reference());
            if (start.paidAlready()) {
                p.paid(clock.instant());
            }
        } catch (ApiException e) {
            log.warn("Payout {} failed: {}", payoutId, e.getMessage());
            p.failed();
            ledger.post("PAYOUT_REVERSAL", null, null, "Payout " + p.getId() + " failed", List.of(
                    new Line(Account.PAYOUT_CLEARING, p.getPartnerId(), -p.getAmountPaise()),
                    new Line(Account.PARTNER_WALLET, p.getPartnerId(), p.getAmountPaise())));
        }
        events.publishEvent(new PaymentEvents.PayoutStatusChanged(p.getId(), p.getPartnerId(), p.getAmountPaise(),
                p.getStatus().name()));
    }

    @Transactional(readOnly = true)
    public List<PayoutView> byStatus(String status) {
        Payout.Status st;
        try {
            st = Payout.Status.valueOf(status);
        } catch (IllegalArgumentException e) {
            throw ApiException.badRequest("Unknown status " + status);
        }
        return payouts.findByStatusOrderByRequestedAtAsc(st).stream().map(WalletService::view).toList();
    }

    private static AccountView view(PayoutAccount a) {
        return new AccountView(a.getMethod(), a.getMaskedDisplay(), a.isVerified());
    }

    private static PayoutView view(Payout p) {
        return new PayoutView(p.getId(), p.getAmountPaise(), p.getStatus().name(), p.getRequestedAt(), p.getPaidAt());
    }
}
