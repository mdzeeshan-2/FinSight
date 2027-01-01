package com.finsight.service;

import com.finsight.exception.IdempotencyConflictException;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Makes a retried money operation return its first result instead of running again.
 *
 * <p>The key is claimed in the same database transaction as the money movement. A concurrent request with the
 * same key waits on the primary key until the first one commits, then replays its result. If the first one
 * rolls back, the claim disappears with it and the key can be used again.
 */
@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class IdempotencyService {

    private static final int MAX_KEY_LENGTH = 100;

    private final JdbcTemplate jdbc;

    /** Returns the earlier transaction id if this request already ran, or empty if the caller should proceed. */
    public Optional<UUID> claim(UUID userId, String key, String fingerprint) {
        if (key.isBlank() || key.length() > MAX_KEY_LENGTH) {
            throw new IllegalArgumentException("Idempotency-Key must be 1 to 100 characters");
        }
        String hash = sha256(fingerprint);
        int inserted = jdbc.update("""
                INSERT INTO idempotency_records (user_id, idempotency_key, request_hash)
                VALUES (?, ?, ?) ON CONFLICT DO NOTHING
                """, userId, key, hash);
        if (inserted == 1) {
            return Optional.empty();
        }

        Map<String, Object> earlier = jdbc.queryForMap("""
                SELECT request_hash, transaction_id FROM idempotency_records
                WHERE user_id = ? AND idempotency_key = ?
                """, userId, key);
        if (!hash.equals(earlier.get("request_hash"))) {
            throw new IdempotencyConflictException("This Idempotency-Key was already used for a different request");
        }
        return Optional.of((UUID) earlier.get("transaction_id"));
    }

    public void complete(UUID userId, String key, UUID transactionId) {
        jdbc.update("""
                UPDATE idempotency_records SET transaction_id = ?
                WHERE user_id = ? AND idempotency_key = ?
                """, transactionId, userId, key);
    }

    private static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
