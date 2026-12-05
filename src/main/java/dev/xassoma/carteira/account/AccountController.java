package dev.xassoma.carteira.account;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/accounts/me")
@Validated
@Tag(name = "Account", description = "Your wallet: balance, deposits and statement")
@SecurityRequirement(name = "bearer")
public class AccountController {

    public record AccountView(UUID id, String owner, long balanceCents) {
        static AccountView of(Account a) {
            return new AccountView(a.getId(), a.getOwner().getName(), a.getBalanceCents());
        }
    }

    public record DepositRequest(@Min(1) @Max(1_000_000) long amountCents) {}

    public record EntryView(UUID id, LedgerEntry.Kind kind, long amountCents, long balanceAfterCents,
                            String description, UUID transferId, Instant createdAt) {
        static EntryView of(LedgerEntry e) {
            return new EntryView(e.getId(), e.getKind(), e.getAmountCents(), e.getBalanceAfterCents(),
                    e.getDescription(), e.getTransferId(), e.getCreatedAt());
        }
    }

    public record StatementView(List<EntryView> entries, int page, int size, long totalEntries, boolean hasNext) {
        static StatementView of(Page<LedgerEntry> p) {
            return new StatementView(p.map(EntryView::of).getContent(), p.getNumber(), p.getSize(),
                    p.getTotalElements(), p.hasNext());
        }
    }

    private final AccountService service;

    public AccountController(AccountService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "Your wallet and current balance")
    public AccountView me(@AuthenticationPrincipal Jwt jwt) {
        return AccountView.of(service.ofUser(userId(jwt)));
    }

    @PostMapping("/deposits")
    @Operation(summary = "Add simulated funds (up to R$ 10.000,00 per deposit)")
    public AccountView deposit(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody DepositRequest req) {
        return AccountView.of(service.deposit(userId(jwt), req.amountCents()));
    }

    @GetMapping("/statement")
    @Operation(summary = "Ledger lines, newest first")
    public StatementView statement(@AuthenticationPrincipal Jwt jwt,
                                   @RequestParam(defaultValue = "0") @Min(0) int page,
                                   @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return StatementView.of(service.statement(userId(jwt), page, size));
    }

    static UUID userId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
