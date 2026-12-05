package dev.xassoma.carteira.transfer;

import dev.xassoma.carteira.account.AccountRepository;
import dev.xassoma.carteira.account.AccountService;
import dev.xassoma.carteira.common.ApiException;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TransferService {

    /** The transfer, and whether this call created it (false means an idempotent replay). */
    public record Result(Transfer transfer, boolean created) {}

    private final TransferRepository transfers;
    private final AccountRepository accounts;
    private final AccountService accountService;

    public TransferService(TransferRepository transfers, AccountRepository accounts, AccountService accountService) {
        this.transfers = transfers;
        this.accounts = accounts;
        this.accountService = accountService;
    }

    @Transactional
    public Result send(UUID userId, String toEmail, long cents, String description, String idempotencyKey) {
        UUID fromId = accountService.accountIdOf(userId);
        UUID toId = accounts.idOfOwnerEmail(toEmail.strip()).orElseThrow(() -> new ApiException(
                HttpStatus.NOT_FOUND, "recipient-not-found", "Recipient not found",
                "No wallet is registered to " + toEmail + "."));
        if (fromId.equals(toId)) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "self-transfer", "Cannot pay yourself",
                    "Choose a recipient other than your own wallet.");
        }

        // Lock the payer first: two requests with the same key now run one after the other,
        // so the second one is guaranteed to see the transfer the first one created.
        accounts.lockById(fromId);
        Optional<Transfer> previous = transfers.findByFromAccountIdAndIdempotencyKey(fromId, idempotencyKey);
        if (previous.isPresent()) {
            if (!previous.get().sameRequestAs(toId, cents)) {
                throw new ApiException(HttpStatus.CONFLICT, "idempotency-key-reused", "Idempotency key already used",
                        "This Idempotency-Key was used for a different transfer. Send a new key for a new transfer.");
            }
            return new Result(previous.get(), false);
        }

        Transfer t = transfers.save(new Transfer(fromId, toId, cents, description, idempotencyKey));
        accountService.move(fromId, toId, t.getId(), cents, description);
        return new Result(t, true);
    }

    @Transactional(readOnly = true)
    public Transfer get(UUID userId, UUID transferId) {
        UUID mine = accountService.accountIdOf(userId);
        return transfers.findById(transferId)
                .filter(t -> t.getFromAccountId().equals(mine) || t.getToAccountId().equals(mine))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "transfer-not-found", "Transfer not found",
                        "No transfer with this id involves your wallet."));
    }
}
