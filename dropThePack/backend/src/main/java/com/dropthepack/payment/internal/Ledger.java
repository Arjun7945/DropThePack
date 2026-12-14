package com.dropthepack.payment.internal;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Double-entry ledger. Every posting is a transaction whose lines sum to zero, so money is never
 * created or lost: a sender's payment moves into ESCROW, escrow moves to partner wallets as legs are
 * completed and to platform revenue when the shipment closes, wallets move to PAYOUT_CLEARING when
 * paid out.
 */
@Component
class Ledger {

    enum Account { SENDER_PAYMENT, PARTNER_WALLET, PLATFORM_REVENUE, ESCROW, PAYOUT_CLEARING }

    /** One side of a posting. {@code shipmentId}, when set, overrides the transaction's shipment for this line. */
    record Line(Account account, UUID accountId, long amountPaise, UUID shipmentId) {

        Line(Account account, UUID accountId, long amountPaise) {
            this(account, accountId, amountPaise, null);
        }
    }

    record Entry(long id, UUID txnId, String entryType, long amountPaise, UUID shipmentId, UUID segmentId, String memo,
                 Instant at) {}

    private final JdbcTemplate jdbc;

    Ledger(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    UUID post(String entryType, UUID shipmentId, UUID segmentId, String memo, List<Line> lines) {
        long sum = lines.stream().mapToLong(Line::amountPaise).sum();
        if (sum != 0) {
            throw new IllegalArgumentException("Ledger transaction does not balance: " + sum);
        }
        UUID txn = UUID.randomUUID();
        for (Line l : lines) {
            if (l.amountPaise() == 0) {
                continue;
            }
            jdbc.update("""
                    INSERT INTO ledger_entry (txn_id, account_type, account_id, shipment_id, segment_id, amount_paise, entry_type, memo)
                    VALUES (?,?,?,?,?,?,?,?)
                    """, txn, l.account().name(), l.accountId(), l.shipmentId() != null ? l.shipmentId() : shipmentId,
                    segmentId, l.amountPaise(), entryType, memo);
        }
        return txn;
    }

    boolean segmentCredited(UUID segmentId, String entryType) {
        Integer n = jdbc.queryForObject("""
                SELECT count(*) FROM ledger_entry
                WHERE segment_id = ? AND entry_type = ? AND account_type = 'PARTNER_WALLET'
                """, Integer.class, segmentId, entryType);
        return n != null && n > 0;
    }

    long balance(Account account, UUID accountId) {
        Long v = jdbc.queryForObject("SELECT COALESCE(SUM(amount_paise),0) FROM ledger_entry WHERE account_type = ? AND account_id = ?",
                Long.class, account.name(), accountId);
        return v == null ? 0 : v;
    }

    long escrowOf(UUID shipmentId) {
        Long v = jdbc.queryForObject("SELECT COALESCE(SUM(amount_paise),0) FROM ledger_entry WHERE account_type = 'ESCROW' AND shipment_id = ?",
                Long.class, shipmentId);
        return v == null ? 0 : v;
    }

    List<Entry> entries(Account account, UUID accountId, int limit) {
        return jdbc.query("""
                SELECT id, txn_id, entry_type, amount_paise, shipment_id, segment_id, memo, created_at
                FROM ledger_entry WHERE account_type = ? AND account_id = ? ORDER BY id DESC LIMIT ?
                """, (rs, i) -> {
            Timestamp ts = rs.getTimestamp("created_at");
            return new Entry(rs.getLong("id"), rs.getObject("txn_id", UUID.class), rs.getString("entry_type"),
                    rs.getLong("amount_paise"), rs.getObject("shipment_id", UUID.class),
                    rs.getObject("segment_id", UUID.class), rs.getString("memo"), ts.toInstant());
        }, account.name(), accountId, limit);
    }

    /** Serialises wallet changes for one partner within the current transaction. */
    void lockWallet(UUID partnerId) {
        jdbc.queryForObject("SELECT 1 FROM (SELECT pg_advisory_xact_lock(hashtextextended(?, 11))) x", Integer.class,
                partnerId.toString());
    }
}
