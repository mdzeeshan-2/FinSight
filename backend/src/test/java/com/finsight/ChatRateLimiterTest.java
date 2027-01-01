package com.finsight;

import com.finsight.exception.RateLimitExceededException;
import com.finsight.service.ChatRateLimiter;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ChatRateLimiterTest {

    @Test
    void limitsEachUserSeparately() {
        ChatRateLimiter limiter = new ChatRateLimiter(2);
        UUID user = UUID.randomUUID();
        limiter.check(user);
        limiter.check(user);

        assertThatThrownBy(() -> limiter.check(user)).isInstanceOf(RateLimitExceededException.class);
        assertThatCode(() -> limiter.check(UUID.randomUUID())).doesNotThrowAnyException();
    }
}
