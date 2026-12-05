package dev.xassoma.carteira.transfer;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TransferRepository extends JpaRepository<Transfer, UUID> {
    Optional<Transfer> findByFromAccountIdAndIdempotencyKey(UUID fromAccountId, String idempotencyKey);
}
