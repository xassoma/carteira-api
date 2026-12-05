package dev.xassoma.carteira.account;

import dev.xassoma.carteira.common.ApiException;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountService {

    private final AccountRepository accounts;
    private final LedgerEntryRepository ledger;

    public AccountService(AccountRepository accounts, LedgerEntryRepository ledger) {
        this.accounts = accounts;
        this.ledger = ledger;
    }

    @Transactional(readOnly = true)
    public Account ofUser(UUID userId) {
        return accounts.findByOwnerId(userId).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND,
                "account-not-found", "Account not found", "This user has no wallet."));
    }

    /** Only the id, so the row can then be loaded fresh under a lock. */
    @Transactional(readOnly = true)
    public UUID accountIdOf(UUID userId) {
        return accounts.idOfOwner(userId).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND,
                "account-not-found", "Account not found", "This user has no wallet."));
    }

    /** Simulated funding (in a real system this would come from a bank or card processor). */
    @Transactional
    public Account deposit(UUID userId, long cents) {
        Account account = accounts.lockById(accountIdOf(userId)).orElseThrow();
        account.getOwner().getName(); // initialise for the response view
        account.credit(cents);
        ledger.save(new LedgerEntry(account, null, LedgerEntry.Kind.DEPOSIT, cents, "Deposit"));
        return account;
    }

    /** Moves money between two accounts, writing one debit and one credit line. */
    @Transactional
    public void move(UUID fromId, UUID toId, UUID transferId, long cents, String description) {
        // Lock both rows in a fixed order so two opposite transfers can never deadlock.
        boolean fromFirst = fromId.compareTo(toId) < 0;
        Account first = accounts.lockById(fromFirst ? fromId : toId).orElseThrow();
        Account second = accounts.lockById(fromFirst ? toId : fromId).orElseThrow();
        Account from = fromFirst ? first : second;
        Account to = fromFirst ? second : first;

        from.debit(cents);
        to.credit(cents);
        ledger.save(new LedgerEntry(from, transferId, LedgerEntry.Kind.TRANSFER_OUT, -cents, description));
        ledger.save(new LedgerEntry(to, transferId, LedgerEntry.Kind.TRANSFER_IN, cents, description));
    }

    @Transactional(readOnly = true)
    public Page<LedgerEntry> statement(UUID userId, int page, int size) {
        return ledger.findByAccountIdOrderByCreatedAtDesc(accountIdOf(userId), PageRequest.of(page, size));
    }
}
