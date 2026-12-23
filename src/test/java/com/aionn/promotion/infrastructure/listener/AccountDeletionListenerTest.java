package com.aionn.promotion.infrastructure.listener;

import com.aionn.contracts.event.identity.AccountDeletedIntegrationEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountDeletionListenerTest {

    @Mock
    private JdbcTemplate jdbcTemplate;
    @InjectMocks
    private AccountDeletionListener listener;

    @Test
    void releasesReservedSlotsThenErasesVoucherClaimsOfTheDeletedUser() {
        when(jdbcTemplate.update(anyString(), any(Object[].class))).thenReturn(1);

        listener.onAccountDeleted(new AccountDeletedIntegrationEvent(
                "evt-1", "user-1", Instant.parse("2026-12-23T10:00:00Z")));

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Object[]> args = ArgumentCaptor.forClass(Object[].class);
        verify(jdbcTemplate, times(2)).update(sql.capture(), args.capture());
        assertThat(sql.getAllValues().get(0)).contains("UPDATE vouchers").contains("reserved_count")
                .contains("status = 'RESERVED'");
        assertThat(sql.getAllValues().get(1)).isEqualTo("DELETE FROM user_vouchers WHERE user_id = ?");
        assertThat(args.getAllValues().get(0)).containsExactly("user-1");
        assertThat(args.getAllValues().get(1)).containsExactly("user-1");
    }
}
