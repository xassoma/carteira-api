package dev.xassoma.carteira;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import dev.xassoma.carteira.account.AccountRepository;
import dev.xassoma.carteira.account.LedgerEntryRepository;
import dev.xassoma.carteira.common.ApiException;
import dev.xassoma.carteira.transfer.TransferService;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
class WalletApiTest {

    @Autowired MockMvc mvc;
    @Autowired TransferService transfers;
    @Autowired AccountRepository accounts;
    @Autowired LedgerEntryRepository ledger;

    record User(String email, String token, UUID accountId, UUID userId) {}

    User register(String name) throws Exception {
        String email = name.toLowerCase() + "-" + UUID.randomUUID() + "@example.com";
        String body = mvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"%s","email":"%s","password":"correct-horse-battery"}""".formatted(name, email)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        UUID accountId = UUID.fromString(JsonPath.read(body, "$.accountId"));
        return new User(email, JsonPath.read(body, "$.accessToken"), accountId,
                accounts.findById(accountId).orElseThrow().getOwner().getId());
    }

    ResultActions deposit(User u, long cents) throws Exception {
        return mvc.perform(post("/accounts/me/deposits").header("Authorization", "Bearer " + u.token())
                .contentType(MediaType.APPLICATION_JSON).content("{\"amountCents\":" + cents + "}"));
    }

    ResultActions transfer(User from, User to, long cents, String key) throws Exception {
        return mvc.perform(post("/transfers").header("Authorization", "Bearer " + from.token())
                .header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON)
                .content("{\"toEmail\":\"%s\",\"amountCents\":%d,\"description\":\"Pizza\"}".formatted(to.email(), cents)));
    }

    long balance(User u) {
        return accounts.findById(u.accountId()).orElseThrow().getBalanceCents();
    }

    @Test
    void rejectsRequestsWithoutToken() throws Exception {
        mvc.perform(get("/accounts/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void wrongPasswordIsRejected() throws Exception {
        User ana = register("Ana");
        mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"nope-nope-nope\"}".formatted(ana.email())))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.title").value("Wrong email or password"));
    }

    @Test
    void depositTransferAndStatement() throws Exception {
        User ana = register("Ana");
        User bia = register("Bia");
        deposit(ana, 10_000).andExpect(status().isOk()).andExpect(jsonPath("$.balanceCents").value(10_000));

        transfer(ana, bia, 2_550, "k-1").andExpect(status().isCreated()).andExpect(header().exists("Location"));

        assertThat(balance(ana)).isEqualTo(7_450);
        assertThat(balance(bia)).isEqualTo(2_550);
        mvc.perform(get("/accounts/me/statement").header("Authorization", "Bearer " + ana.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalEntries").value(2))
                .andExpect(jsonPath("$.entries[0].kind").value("TRANSFER_OUT"))
                .andExpect(jsonPath("$.entries[0].amountCents").value(-2_550))
                .andExpect(jsonPath("$.entries[0].balanceAfterCents").value(7_450));
    }

    @Test
    void insufficientFundsLeavesBalancesUntouched() throws Exception {
        User ana = register("Ana");
        User bia = register("Bia");
        deposit(ana, 1_000);

        transfer(ana, bia, 1_001, "k-1")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.title").value("Insufficient funds"));

        assertThat(balance(ana)).isEqualTo(1_000);
        assertThat(balance(bia)).isZero();
    }

    @Test
    void sameIdempotencyKeyNeverPaysTwice() throws Exception {
        User ana = register("Ana");
        User bia = register("Bia");
        deposit(ana, 5_000);

        String first = transfer(ana, bia, 1_000, "order-42").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String replay = transfer(ana, bia, 1_000, "order-42").andExpect(status().isOk())
                .andExpect(header().string("Idempotent-Replay", "true"))
                .andReturn().getResponse().getContentAsString();

        assertThat((String) JsonPath.read(replay, "$.id")).isEqualTo(JsonPath.read(first, "$.id"));
        assertThat(balance(ana)).isEqualTo(4_000);

        transfer(ana, bia, 2_000, "order-42").andExpect(status().isConflict());
    }

    @Test
    void validationErrorsListTheFields() throws Exception {
        User ana = register("Ana");
        mvc.perform(post("/transfers").header("Authorization", "Bearer " + ana.token()).header("Idempotency-Key", "x")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"toEmail\":\"not-an-email\",\"amountCents\":0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.toEmail").exists())
                .andExpect(jsonPath("$.fields.amountCents").exists());
    }

    @Test
    void concurrentTransfersNeverOverdraw() throws Exception {
        User ana = register("Ana");
        User bia = register("Bia");
        deposit(ana, 100);

        int attempts = 20;
        ExecutorService pool = Executors.newFixedThreadPool(8);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> results = new ArrayList<>();
        for (int i = 0; i < attempts; i++) {
            String key = "race-" + i;
            results.add(pool.submit(() -> {
                start.await();
                try {
                    transfers.send(ana.userId(), bia.email(), 10, "race", key);
                    return true;
                } catch (ApiException insufficient) {
                    return false;
                }
            }));
        }
        start.countDown();
        int ok = 0;
        for (Future<Boolean> f : results) if (f.get()) ok++;
        pool.shutdown();

        assertThat(ok).isEqualTo(10);
        assertThat(balance(ana)).isZero();
        assertThat(balance(bia)).isEqualTo(100);
        // The ledger is the source of truth: the stored balance must equal the sum of its lines.
        assertThat(ledger.sumByAccountId(ana.accountId())).isEqualTo(balance(ana));
        assertThat(ledger.sumByAccountId(bia.accountId())).isEqualTo(balance(bia));
    }
}
