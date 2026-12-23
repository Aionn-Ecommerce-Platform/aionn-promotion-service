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
        String userId = event.userId();
        // Reserved claims hold a slot in vouchers.reserved_count; release those slots first so
        // other buyers can still use the voucher after this account disappears.
        int releasedSlots = jdbcTemplate.update(
                "UPDATE vouchers v SET reserved_count = GREATEST(v.reserved_count - c.cnt, 0), "
                        + "version = v.version + 1, updated_at = NOW() FROM ("
                        + "SELECT voucher_code, COUNT(*)::int AS cnt FROM user_vouchers "
                        + "WHERE user_id = ? AND status = 'RESERVED' GROUP BY voucher_code) c "
                        + "WHERE v.voucher_code = c.voucher_code", userId);
        int claimed = jdbcTemplate.update("DELETE FROM user_vouchers WHERE user_id = ?", userId);
        log.info("Account {} deleted: erased {} voucher claims and released slots on {} vouchers",
                userId, claimed, releasedSlots);
    }
}
