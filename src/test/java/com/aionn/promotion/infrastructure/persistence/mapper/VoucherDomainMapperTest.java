package com.aionn.promotion.infrastructure.persistence.mapper;

import com.aionn.promotion.domain.model.Voucher;
import com.aionn.promotion.domain.valueobject.VoucherScope;
import com.aionn.promotion.domain.valueobject.VoucherType;
import com.aionn.promotion.infrastructure.persistence.entity.VoucherEntity;
import com.aionn.sharedkernel.domain.vo.Money;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class VoucherDomainMapperTest {

    private static final Instant NOW = Instant.parse("2026-07-01T10:00:00Z");

    private final VoucherDomainMapper mapper = new VoucherDomainMapper();

    @Test
    void toEntityPersistsMinOrderValue() {
        Voucher voucher = Voucher.issue("V-MIN", "camp-1", VoucherType.ORDER_DISCOUNT,
                Money.of(new BigDecimal("50000"), "VND"), new BigDecimal("300000"),
                10, NOW, NOW.plusSeconds(3600), java.time.Clock.fixed(NOW, java.time.ZoneOffset.UTC));

        VoucherEntity entity = mapper.toEntity(voucher, null);

        assertThat(entity.getMinOrderValue()).isEqualByComparingTo("300000");
    }

    @Test
    void toDomainRestoresMinOrderValue() {
        VoucherEntity entity = VoucherEntity.builder()
                .voucherCode("V-MIN")
                .campaignId("camp-1")
                .scope(VoucherScope.PLATFORM)
                .type(VoucherType.ORDER_DISCOUNT)
                .active(true)
                .discountAmount(new BigDecimal("50000"))
                .currency("VND")
                .minOrderValue(new BigDecimal("300000"))
                .usageLimit(10)
                .validFrom(NOW)
                .validUntil(NOW.plusSeconds(3600))
                .build();

        Voucher voucher = mapper.toDomain(entity);

        assertThat(voucher.getMinOrderValue()).isEqualByComparingTo("300000");
        assertThat(voucher.meetsMinimum(new BigDecimal("299999"))).isFalse();
        assertThat(voucher.meetsMinimum(new BigDecimal("300000"))).isTrue();
    }
}
