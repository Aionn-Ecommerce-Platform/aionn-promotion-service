package com.aionn.promotion.infrastructure.listener;

import com.aionn.contracts.event.identity.AccountDeletedIntegrationEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Instant;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountDeletionListenerTest {

    @Mock
    private JdbcTemplate jdbcTemplate;
    @InjectMocks
    private AccountDeletionListener listener;

    @Test
    void erasesVoucherClaimsOfTheDeletedUser() {
        when(jdbcTemplate.update(anyString(), any(Object[].class))).thenReturn(2);

        listener.onAccountDeleted(new AccountDeletedIntegrationEvent(
                "evt-1", "user-1", Instant.parse("2026-12-23T10:00:00Z")));

        verify(jdbcTemplate).update("DELETE FROM user_vouchers WHERE user_id = ?", "user-1");
    }
}
