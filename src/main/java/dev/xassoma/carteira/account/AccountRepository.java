package dev.xassoma.carteira.account;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface AccountRepository extends JpaRepository<Account, UUID> {

    @EntityGraph(attributePaths = "owner")
    Optional<Account> findByOwnerId(UUID ownerId);

    @Query("select a.id from Account a where a.owner.id = :ownerId")
    Optional<UUID> idOfOwner(UUID ownerId);

    @Query("select a.id from Account a where lower(a.owner.email) = lower(:email)")
    Optional<UUID> idOfOwnerEmail(String email);

    /** Row lock held until the transaction ends, so concurrent transfers serialize per account. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Account a where a.id = :id")
    Optional<Account> lockById(UUID id);
}
