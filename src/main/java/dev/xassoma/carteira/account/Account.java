package dev.xassoma.carteira.account;

import dev.xassoma.carteira.auth.AppUser;
import dev.xassoma.carteira.common.ApiException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.HttpStatus;

@Entity
public class Account {

    @Id
    private UUID id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "owner_id", nullable = false, unique = true)
    private AppUser owner;

    @Column(name = "balance_cents", nullable = false)
    private long balanceCents;

    @Version
    private long version;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected Account() {}

    public Account(AppUser owner) {
        this.id = UUID.randomUUID();
        this.owner = owner;
        this.createdAt = Instant.now();
    }

    void credit(long cents) {
        balanceCents = Math.addExact(balanceCents, cents);
    }

    void debit(long cents) {
        if (cents > balanceCents) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "insufficient-funds",
                    "Insufficient funds", "The balance is lower than the amount of this transfer.");
        }
        balanceCents -= cents;
    }

    public UUID getId() { return id; }
    public AppUser getOwner() { return owner; }
    public long getBalanceCents() { return balanceCents; }
}
