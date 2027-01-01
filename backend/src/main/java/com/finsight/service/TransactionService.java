package com.finsight.service;

import com.finsight.exception.ForbiddenException;
import com.finsight.exception.InsufficientFundsException;
import com.finsight.exception.ResourceNotFoundException;
import com.finsight.model.dto.request.DepositRequest;
import com.finsight.model.dto.request.TransferRequest;
import com.finsight.model.dto.request.WithdrawRequest;
import com.finsight.model.dto.response.TransactionResponse;
import com.finsight.model.entity.Account;
import com.finsight.model.entity.Transaction;
import com.finsight.model.enums.TransactionType;
import com.finsight.repository.AccountRepository;
import com.finsight.repository.TransactionRepository;
import com.finsight.security.SecurityUtils;
import com.finsight.util.CurrencyUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class TransactionService {

    private final TransactionRepository transactionRepository;
    private final AccountRepository accountRepository;
    private final AccountService accountService;
    private final IdempotencyService idempotencyService;
    private final SecurityUtils securityUtils;

    @Transactional
    public TransactionResponse deposit(DepositRequest request, String idempotencyKey) {
        String fingerprint = fingerprint("deposit", request.getAccountId(), "", request.getAmount(),
                request.getDescription());

        return once(idempotencyKey, fingerprint, userId -> {
            requireOwnership(request.getAccountId(), userId);
            Account account = lock(request.getAccountId()).get(request.getAccountId());
            account.setBalance(account.getBalance().add(request.getAmount()));
            return record(account, TransactionType.DEPOSIT, request.getAmount(),
                    defaultDescription(request.getDescription(), "Deposit"), null);
        });
    }

    @Transactional
    public TransactionResponse withdraw(WithdrawRequest request, String idempotencyKey) {
        String fingerprint = fingerprint("withdraw", request.getAccountId(), "", request.getAmount(),
                request.getDescription());

        return once(idempotencyKey, fingerprint, userId -> {
            requireOwnership(request.getAccountId(), userId);
            Account account = lock(request.getAccountId()).get(request.getAccountId());
            debit(account, request.getAmount(), "Insufficient balance for withdrawal");
            return record(account, TransactionType.WITHDRAWAL, request.getAmount(),
                    defaultDescription(request.getDescription(), "Withdrawal"), null);
        });
    }

    @Transactional
    public TransactionResponse transfer(TransferRequest request, String idempotencyKey) {
        String fingerprint = fingerprint("transfer", request.getFromAccountId(), request.getToAccountNumber(),
                request.getAmount(), request.getDescription());

        return once(idempotencyKey, fingerprint, userId -> {
            UUID fromId = request.getFromAccountId();
            requireOwnership(fromId, userId);
            UUID toId = accountRepository.findIdByAccountNumber(request.getToAccountNumber())
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "Account not found: " + request.getToAccountNumber()));
            if (fromId.equals(toId)) {
                throw new IllegalArgumentException("Cannot transfer to the same account");
            }

            // Balances are only read after both rows are locked, so the funds check cannot go stale.
            Map<UUID, Account> accounts = lock(fromId, toId);
            Account from = accounts.get(fromId);
            Account to = accounts.get(toId);
            debit(from, request.getAmount(), "Insufficient balance for transfer");
            to.setBalance(to.getBalance().add(request.getAmount()));

            UUID transferId = UUID.randomUUID();
            String description = defaultDescription(request.getDescription(), "Transfer");
            record(to, TransactionType.TRANSFER_IN, request.getAmount(),
                    description + " from " + from.getAccountNumber(), transferId);
            return record(from, TransactionType.TRANSFER_OUT, request.getAmount(),
                    description + " to " + to.getAccountNumber(), transferId);
        });
    }

    private TransactionResponse once(String key, String fingerprint, Function<UUID, Transaction> operation) {
        UUID userId = securityUtils.getCurrentUserId();
        if (key == null) {
            return toTransactionResponse(operation.apply(userId));
        }

        Optional<UUID> earlier = idempotencyService.claim(userId, key, fingerprint);
        if (earlier.isPresent()) {
            return toTransactionResponse(transactionRepository.findById(earlier.get()).orElseThrow());
        }
        Transaction result = operation.apply(userId);
        transactionRepository.flush();
        idempotencyService.complete(userId, key, result.getId());
        return toTransactionResponse(result);
    }

    private void requireOwnership(UUID accountId, UUID userId) {
        if (!accountRepository.existsByIdAndUserId(accountId, userId)) {
            throw new ForbiddenException("You do not have access to this account");
        }
    }

    private Map<UUID, Account> lock(UUID... accountIds) {
        return accountRepository.findAllForUpdate(List.of(accountIds)).stream()
                .collect(Collectors.toMap(Account::getId, Function.identity()));
    }

    private void debit(Account account, BigDecimal amount, String failureMessage) {
        if (account.getBalance().compareTo(amount) < 0) {
            throw new InsufficientFundsException(failureMessage);
        }
        account.setBalance(account.getBalance().subtract(amount));
    }

    private Transaction record(Account account, TransactionType type, BigDecimal amount, String description,
                               UUID transferId) {
        return transactionRepository.save(Transaction.builder()
                .accountId(account.getId())
                .transferId(transferId)
                .type(type)
                .amount(amount)
                .description(description)
                .balanceAfter(account.getBalance())
                .build());
    }

    private String fingerprint(String operation, UUID accountId, String recipient, BigDecimal amount,
                               String description) {
        return String.join("\n", operation, accountId.toString(), recipient,
                amount.stripTrailingZeros().toPlainString(), description == null ? "" : description);
    }

    public Page<TransactionResponse> getAccountTransactions(UUID accountId, Pageable pageable) {
        accountService.getOwnedAccount(accountId);
        return transactionRepository.findByAccountIdOrderByCreatedAtDesc(accountId, pageable)
                .map(this::toTransactionResponse);
    }

    private String defaultDescription(String description, String fallback) {
        return description == null || description.isBlank() ? fallback : description;
    }

    private TransactionResponse toTransactionResponse(Transaction transaction) {
        return TransactionResponse.builder()
                .id(transaction.getId())
                .accountId(transaction.getAccountId())
                .type(transaction.getType())
                .amount(transaction.getAmount())
                .formattedAmount(CurrencyUtil.formatIndianRupee(transaction.getAmount()))
                .description(transaction.getDescription())
                .balanceAfter(transaction.getBalanceAfter())
                .formattedBalanceAfter(CurrencyUtil.formatIndianRupee(transaction.getBalanceAfter()))
                .createdAt(transaction.getCreatedAt())
                .build();
    }
}
