package com.aionn.promotion.infrastructure.listener;

import com.aionn.contracts.event.identity.AccountDeletedIntegrationEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Erases voucher wallet claims (user_vouchers) of a deleted account. Issued vouchers and campaign
 * data are merchant/platform owned and remain untouched.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AccountDeletionListener {

    private final JdbcTemplate jdbcTemplate;

    @EventListener
    @Transactional
    public void onAccountDeleted(AccountDeletedIntegrationEvent event) {
        int claimed = jdbcTemplate.update("DELETE FROM user_vouchers WHERE user_id = ?", event.userId());
        log.info("Account {} deleted: erased {} voucher claims", event.userId(), claimed);
    }
}
