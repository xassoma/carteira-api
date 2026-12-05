package dev.xassoma.carteira.transfer;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import java.time.Instant;
import java.util.UUID;

@Entity
public class Transfer {

    @Id
    private UUID id;

    @Column(name = "from_account_id", nullable = false)
    private UUID fromAccountId;

    @Column(name = "to_account_id", nullable = false)
    private UUID toAccountId;

    @Column(name = "amount_cents", nullable = false)
    private long amountCents;

    private String description;

    @Column(name = "idempotency_key", nullable = false)
    private String idempotencyKey;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected Transfer() {}

    public Transfer(UUID fromAccountId, UUID toAccountId, long amountCents, String description, String idempotencyKey) {
        this.id = UUID.randomUUID();
        this.fromAccountId = fromAccountId;
        this.toAccountId = toAccountId;
        this.amountCents = amountCents;
        this.description = description;
        this.idempotencyKey = idempotencyKey;
        this.createdAt = Instant.now();
    }

    boolean sameRequestAs(UUID toAccountId, long amountCents) {
        return this.toAccountId.equals(toAccountId) && this.amountCents == amountCents;
    }

    public UUID getId() { return id; }
    public UUID getFromAccountId() { return fromAccountId; }
    public UUID getToAccountId() { return toAccountId; }
    public long getAmountCents() { return amountCents; }
    public String getDescription() { return description; }
    public Instant getCreatedAt() { return createdAt; }
}
