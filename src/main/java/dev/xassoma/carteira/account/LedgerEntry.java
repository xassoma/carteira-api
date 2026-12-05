package dev.xassoma.carteira.account;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** One immutable line of the ledger. Positive amounts are credits, negative are debits. */
@Entity
@Table(name = "ledger_entry")
public class LedgerEntry {

    public enum Kind { DEPOSIT, TRANSFER_IN, TRANSFER_OUT }

    @Id
    private UUID id;

    @Column(name = "account_id", nullable = false)
    private UUID accountId;

    @Column(name = "transfer_id")
    private UUID transferId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Kind kind;

    @Column(name = "amount_cents", nullable = false)
    private long amountCents;

    @Column(name = "balance_after_cents", nullable = false)
    private long balanceAfterCents;

    private String description;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected LedgerEntry() {}

    public LedgerEntry(Account account, UUID transferId, Kind kind, long amountCents, String description) {
        this.id = UUID.randomUUID();
        this.accountId = account.getId();
        this.transferId = transferId;
        this.kind = kind;
        this.amountCents = amountCents;
        this.balanceAfterCents = account.getBalanceCents();
        this.description = description;
        this.createdAt = Instant.now();
    }

    public UUID getId() { return id; }
    public UUID getTransferId() { return transferId; }
    public Kind getKind() { return kind; }
    public long getAmountCents() { return amountCents; }
    public long getBalanceAfterCents() { return balanceAfterCents; }
    public String getDescription() { return description; }
    public Instant getCreatedAt() { return createdAt; }
}
