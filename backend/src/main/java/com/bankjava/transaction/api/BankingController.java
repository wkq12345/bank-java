package com.bankjava.transaction.api;

import com.bankjava.account.AccountService;
import com.bankjava.account.AccountService.Account;
import com.bankjava.config.BankProblem;
import com.bankjava.customer.CustomerService;
import com.bankjava.transaction.TransactionHistory;
import com.bankjava.transaction.TransactionHistory.Posted;
import com.bankjava.transaction.IdempotentPosting;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.security.Principal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
class BankingController {
    private final CustomerService customers;
    private final AccountService accounts;
    private final IdempotentPosting transactions;
    private final TransactionHistory history;

    BankingController(CustomerService customers, AccountService accounts,
            IdempotentPosting transactions, TransactionHistory history) {
        this.customers = customers;
        this.accounts = accounts;
        this.transactions = transactions;
        this.history = history;
    }

    @GetMapping("/customers/me")
    CustomerService.Customer customer(Principal principal) {
        return customers.find(owner(principal)).orElseThrow(BankProblem::notFound);
    }

    @PutMapping("/customers/me")
    CustomerService.Customer saveCustomer(Principal principal, @Valid @RequestBody CustomerRequest request) {
        return customers.save(owner(principal), request.displayName());
    }

    @GetMapping("/accounts")
    List<AccountResponse> accounts(Principal principal) {
        return accounts.list(owner(principal)).stream().map(AccountResponse::from).toList();
    }

    @PostMapping("/accounts")
    ResponseEntity<AccountResponse> open(Principal principal) {
        Account account = accounts.open(owner(principal));
        return ResponseEntity.created(URI.create("/api/v1/accounts/" + account.id())).body(AccountResponse.from(account));
    }

    @GetMapping("/accounts/{accountId}")
    AccountResponse account(Principal principal, @PathVariable UUID accountId) {
        return AccountResponse.from(accounts.requireOwned(owner(principal), accountId));
    }

    @PostMapping("/accounts/{accountId}/freeze")
    AccountResponse freeze(Principal principal, @PathVariable UUID accountId) {
        return AccountResponse.from(accounts.freeze(owner(principal), accountId));
    }

    @PatchMapping("/accounts/{accountId}")
    AccountResponse rename(Principal principal, @PathVariable UUID accountId,
            @Valid @RequestBody AccountLabelRequest request) {
        return AccountResponse.from(accounts.rename(owner(principal), accountId, request.version(), request.label()));
    }

    @PostMapping("/accounts/{accountId}/deposits")
    ResponseEntity<TransactionResponse> deposit(Principal principal, @PathVariable UUID accountId,
            @RequestHeader("Idempotency-Key") String key,
            @Valid @RequestBody MovementRequest request) {
        return posted(transactions.post(owner(principal), TransactionHistory.Operation.DEPOSIT, key,
                accountId, null, request.operationReference(),
                decimal(request.amount()), request.currency()));
    }

    @PostMapping("/accounts/{accountId}/withdrawals")
    ResponseEntity<TransactionResponse> withdraw(Principal principal, @PathVariable UUID accountId,
            @RequestHeader("Idempotency-Key") String key,
            @Valid @RequestBody MovementRequest request) {
        return posted(transactions.post(owner(principal), TransactionHistory.Operation.WITHDRAWAL, key,
                accountId, null, request.operationReference(),
                decimal(request.amount()), request.currency()));
    }

    @PostMapping("/transfers")
    ResponseEntity<TransactionResponse> transfer(Principal principal, @RequestHeader("Idempotency-Key") String key,
            @Valid @RequestBody TransferRequest request) {
        return posted(transactions.post(owner(principal), TransactionHistory.Operation.TRANSFER, key,
                request.sourceAccountId(), request.destinationReference(),
                request.operationReference(), decimal(request.amount()), request.currency()));
    }

    @GetMapping("/transactions/{id}")
    TransactionResponse transaction(Principal principal, @PathVariable UUID id) {
        return TransactionResponse.from(history.requireVisible(owner(principal), id));
    }

    @GetMapping("/transactions")
    HistoryResponse history(Principal principal, @RequestParam(required = false) UUID account,
            @RequestParam(required = false) TransactionHistory.Operation type,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to,
            @RequestParam(defaultValue = "25") int limit, @RequestParam(required = false) String cursor) {
        TransactionHistory.Page page = history.list(owner(principal), account, type, from, to, limit, cursor);
        return new HistoryResponse(page.items().stream().map(TransactionResponse::from).toList(), page.nextCursor());
    }

    private static UUID owner(Principal principal) {
        try {
            return UUID.fromString(principal.getName());
        } catch (IllegalArgumentException invalid) {
            throw new BankProblem(HttpStatus.FORBIDDEN, "INVALID_PRINCIPAL", "This identity cannot access the simulation.");
        }
    }

    private static String decimal(Object amount) {
        if (amount instanceof String value) {
            return value;
        }
        throw new BankProblem(HttpStatus.BAD_REQUEST, "INVALID_MONEY", "Send the amount as a decimal string.");
    }

    private static ResponseEntity<TransactionResponse> posted(Posted transaction) {
        return ResponseEntity.created(URI.create("/api/v1/transactions/" + transaction.id()))
                .body(TransactionResponse.from(transaction));
    }

    record CustomerRequest(@NotBlank @Size(max = 100) String displayName) {
    }

    record AccountLabelRequest(@NotBlank @Size(max = 80) String label, @NotNull @PositiveOrZero Long version) {
    }

    record MovementRequest(@NotNull UUID operationReference,
            @NotNull @Schema(type = "string", example = "25.00") Object amount, @NotBlank String currency) {
    }

    record TransferRequest(@NotNull UUID operationReference, @NotNull UUID sourceAccountId,
            @NotNull UUID destinationReference, @NotNull @Schema(type = "string", example = "25.00") Object amount,
            @NotBlank String currency) {
    }

    record AccountResponse(UUID id, UUID transferReference, AccountService.Status status, String balance, String currency,
            String label, long version) {
        static AccountResponse from(Account account) {
            return new AccountResponse(account.id(), account.transferReference(), account.status(),
                    account.balance().toPlainString(), "MYR", account.label(), account.version());
        }
    }

    record TransactionResponse(UUID id, TransactionHistory.Operation type, String amount, String currency,
            OffsetDateTime postedAt, String status) {
        static TransactionResponse from(Posted posted) {
            return new TransactionResponse(posted.id(), posted.operation(), posted.amount().toPlainString(),
                    "MYR", posted.postedAt().withOffsetSameInstant(java.time.ZoneOffset.UTC), "POSTED");
        }
    }

    record HistoryResponse(List<TransactionResponse> items, String nextCursor) {
    }
}
