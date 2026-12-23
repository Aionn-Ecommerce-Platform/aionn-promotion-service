package com.aionn.promotion.infrastructure.persistence.adapter.voucher;

import com.aionn.promotion.application.port.out.VoucherPersistencePort;
import com.aionn.promotion.domain.model.Voucher;
import com.aionn.promotion.domain.valueobject.VoucherScope;
import com.aionn.promotion.domain.valueobject.VoucherType;
import com.aionn.promotion.infrastructure.persistence.entity.VoucherEntity;
import com.aionn.promotion.infrastructure.persistence.mapper.VoucherDomainMapper;
import com.aionn.promotion.infrastructure.persistence.repository.VoucherRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageRequest;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class VoucherPersistenceAdapterTest {

    private static final Instant NOW = Instant.parse("2026-12-23T10:00:00Z");

    @Mock
    private VoucherRepository jpa;
    @Mock
    private VoucherDomainMapper mapper;

    private VoucherPersistenceAdapter adapter;

    @BeforeEach
    void setUp() {
        adapter = new VoucherPersistenceAdapter(jpa, mapper);
    }

    private Voucher voucherMock() {
        Voucher voucher = mock(Voucher.class);
        when(voucher.getVoucherCode()).thenReturn("V1");
        return voucher;
    }

    @Test
    void saveCreatesANewEntityWhenTheVoucherDoesNotExistYet() {
        Voucher voucher = voucherMock();
        VoucherEntity entity = mock(VoucherEntity.class);
        when(jpa.findById("V1")).thenReturn(Optional.empty());
        when(mapper.toEntity(voucher, null)).thenReturn(entity);
        when(jpa.save(entity)).thenReturn(entity);
        when(mapper.toDomain(entity)).thenReturn(voucher);

        assertThat(adapter.save(voucher)).isSameAs(voucher);
    }

    @Test
    void saveUpdatesTheExistingEntityWhenTheVoucherAlreadyExists() {
        Voucher voucher = voucherMock();
        VoucherEntity existing = mock(VoucherEntity.class);
        when(jpa.findById("V1")).thenReturn(Optional.of(existing));
        when(mapper.toEntity(voucher, existing)).thenReturn(existing);
        when(jpa.save(existing)).thenReturn(existing);
        when(mapper.toDomain(existing)).thenReturn(voucher);

        assertThat(adapter.save(voucher)).isSameAs(voucher);
    }

    @Test
    void findByCodeMapsTheEntityToTheDomainModel() {
        VoucherEntity entity = mock(VoucherEntity.class);
        Voucher voucher = mock(Voucher.class);
        when(jpa.findById("V1")).thenReturn(Optional.of(entity));
        when(mapper.toDomain(entity)).thenReturn(voucher);

        assertThat(adapter.findByCode("V1")).containsSame(voucher);
    }

    @Test
    void lockByCodeUsesTheForUpdateQuery() {
        VoucherEntity entity = mock(VoucherEntity.class);
        Voucher voucher = mock(Voucher.class);
        when(jpa.findForUpdate("V1")).thenReturn(Optional.of(entity));
        when(mapper.toDomain(entity)).thenReturn(voucher);

        assertThat(adapter.lockByCode("V1")).containsSame(voucher);
    }

    @Test
    void listQueriesMapEveryEntityAndClampTheLimit() {
        VoucherEntity entity = mock(VoucherEntity.class);
        Voucher voucher = mock(Voucher.class);
        when(mapper.toDomain(entity)).thenReturn(voucher);
        when(jpa.findByCampaignId(eq("C1"), eq(PageRequest.of(0, 1)))).thenReturn(List.of(entity));
        when(jpa.findByCampaignIdAndType(eq("C1"), eq(VoucherType.ORDER_DISCOUNT), eq(PageRequest.of(0, 5))))
                .thenReturn(List.of(entity));
        when(jpa.findByMerchantIdOrderByCreatedAtDesc(eq("M1"), eq(PageRequest.of(0, 5)))).thenReturn(List.of(entity));
        when(jpa.findByMerchantIdAndType(eq("M1"), eq(VoucherType.FREE_SHIPPING), eq(PageRequest.of(0, 5))))
                .thenReturn(List.of(entity));
        when(jpa.searchByMerchantId(eq("M1"), eq("sale"), eq(true), eq(BigDecimal.ONE), eq(BigDecimal.TEN), eq(PageRequest.of(0, 5))))
                .thenReturn(List.of(entity));
        when(jpa.findAvailableByCampaignId(eq("C1"), eq(VoucherType.ORDER_DISCOUNT), eq(NOW), eq(PageRequest.of(0, 5))))
                .thenReturn(List.of(entity));
        when(jpa.findAvailableByMerchantId(eq("M1"), eq(VoucherType.ORDER_DISCOUNT), eq(NOW), eq(PageRequest.of(0, 5))))
                .thenReturn(List.of(entity));

        assertThat(adapter.findByCampaignId("C1", 0)).containsExactly(voucher);
        assertThat(adapter.findByCampaignId("C1", VoucherType.ORDER_DISCOUNT, 5)).containsExactly(voucher);
        assertThat(adapter.findByMerchantId("M1", 5)).containsExactly(voucher);
        assertThat(adapter.findByMerchantId("M1", VoucherType.FREE_SHIPPING, 5)).containsExactly(voucher);
        assertThat(adapter.searchByMerchantId("M1", "sale", true, BigDecimal.ONE, BigDecimal.TEN, 5))
                .containsExactly(voucher);
        assertThat(adapter.findAvailableByCampaignId("C1", VoucherType.ORDER_DISCOUNT, NOW, 5))
                .containsExactly(voucher);
        assertThat(adapter.findAvailableByMerchantId("M1", VoucherType.ORDER_DISCOUNT, NOW, 5))
                .containsExactly(voucher);
    }

    @Test
    void countAvailableBucketsRowsIntoShippingShopAndPlatform() {
        when(jpa.countAvailable(NOW)).thenReturn(List.of(
                new Object[] {VoucherType.FREE_SHIPPING, VoucherScope.PLATFORM, 2L},
                new Object[] {VoucherType.ORDER_DISCOUNT, VoucherScope.SHOP, 3L},
                new Object[] {VoucherType.ORDER_DISCOUNT, VoucherScope.PLATFORM, 5}));

        VoucherPersistencePort.VoucherSummary summary = adapter.countAvailable(NOW);

        assertThat(summary.platform()).isEqualTo(5L);
        assertThat(summary.shop()).isEqualTo(3L);
        assertThat(summary.shipping()).isEqualTo(2L);
    }

    @Test
    void findMerchantVoucherRowsTreatsNullCountersAsZero() {
        VoucherRepository.MerchantVoucherProjection row = mock(VoucherRepository.MerchantVoucherProjection.class);
        when(row.getVoucherCode()).thenReturn("V1");
        when(row.getCampaignId()).thenReturn("C1");
        when(row.getUsageLimit()).thenReturn(null);
        when(row.getUsedCount()).thenReturn(4);
        when(row.getDiscountAmount()).thenReturn(BigDecimal.TEN);
        when(jpa.findMerchantVoucherRows("M1")).thenReturn(List.of(row));

        List<VoucherPersistencePort.MerchantVoucherRow> rows = adapter.findMerchantVoucherRows("M1");

        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).voucherCode()).isEqualTo("V1");
        assertThat(rows.get(0).campaignId()).isEqualTo("C1");
        assertThat(rows.get(0).usageLimit()).isZero();
        assertThat(rows.get(0).usedCount()).isEqualTo(4);
        assertThat(rows.get(0).discountAmount()).isEqualByComparingTo(BigDecimal.TEN);
        verify(jpa).findMerchantVoucherRows("M1");
    }
}
