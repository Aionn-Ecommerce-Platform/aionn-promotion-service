package com.aionn.promotion.infrastructure.persistence.adapter.flashsale;

import com.aionn.contracts.port.catalog.MerchantDirectoryQueryPort;
import com.aionn.contracts.port.catalog.ProductDirectoryQueryPort;
import com.aionn.promotion.domain.model.FlashSaleRegistration;
import com.aionn.promotion.domain.valueobject.FlashSaleRegistrationStatus;
import com.aionn.promotion.infrastructure.persistence.entity.FlashSaleRegistrationEntity;
import com.aionn.promotion.infrastructure.persistence.mapper.FlashSaleRegistrationDomainMapper;
import com.aionn.promotion.infrastructure.persistence.repository.FlashSaleRegistrationRepository;
import com.aionn.promotion.infrastructure.persistence.repository.PromotionCampaignRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FlashSaleRegistrationPersistenceAdapterTest {

    @Mock
    private FlashSaleRegistrationRepository jpa;
    @Mock
    private FlashSaleRegistrationDomainMapper mapper;
    @Mock
    private PromotionCampaignRepository campaignRepository;
    @Mock
    private MerchantDirectoryQueryPort merchantDirectoryQueryPort;
    @Mock
    private ProductDirectoryQueryPort productDirectoryQueryPort;

    private FlashSaleRegistrationPersistenceAdapter adapter;

    @BeforeEach
    void setUp() {
        adapter = new FlashSaleRegistrationPersistenceAdapter(jpa, mapper, campaignRepository,
                merchantDirectoryQueryPort, productDirectoryQueryPort);
    }

    @Test
    void savePersistsANewRegistration() {
        FlashSaleRegistration registration = mock(FlashSaleRegistration.class);
        FlashSaleRegistrationEntity entity = mock(FlashSaleRegistrationEntity.class);
        when(registration.getRegistrationId()).thenReturn("R1");
        when(jpa.findById("R1")).thenReturn(Optional.empty());
        when(mapper.toEntity(registration, null)).thenReturn(entity);
        when(jpa.save(entity)).thenReturn(entity);
        when(mapper.toDomain(entity)).thenReturn(registration);

        assertThat(adapter.save(registration)).isSameAs(registration);
    }

    @Test
    void simpleLookupsDelegateToTheRepository() {
        FlashSaleRegistrationEntity entity = mock(FlashSaleRegistrationEntity.class);
        FlashSaleRegistration registration = mock(FlashSaleRegistration.class);
        when(mapper.toDomain(entity)).thenReturn(registration);
        when(jpa.findById("R1")).thenReturn(Optional.of(entity));
        when(jpa.findActiveBySkuAndCampaign("C1", "S1")).thenReturn(Optional.of(entity));

        assertThat(adapter.findById("R1")).containsSame(registration);
        assertThat(adapter.findActiveBySkuAndCampaign("C1", "S1")).containsSame(registration);
    }

    @Test
    void findByMerchantAndCampaignMapRowsAndPassNullStatusThrough() {
        FlashSaleRegistrationEntity entity = mock(FlashSaleRegistrationEntity.class);
        FlashSaleRegistration registration = mock(FlashSaleRegistration.class);
        when(mapper.toDomain(entity)).thenReturn(registration);
        when(jpa.findByMerchant(eq("M1"), eq(null), eq("q"), any(Pageable.class))).thenReturn(List.of(entity));
        when(jpa.findByCampaign(eq("C1"), eq(null), any(Pageable.class))).thenReturn(List.of(entity));

        assertThat(adapter.findByMerchant("M1", null, "q", 0)).containsExactly(registration);
        assertThat(adapter.findByCampaign("C1", null, 5)).containsExactly(registration);
    }

    @Test
    void findByStatusWithoutSearchUsesThePlainQuery() {
        FlashSaleRegistrationEntity entity = mock(FlashSaleRegistrationEntity.class);
        FlashSaleRegistration registration = mock(FlashSaleRegistration.class);
        when(mapper.toDomain(entity)).thenReturn(registration);
        when(jpa.findByStatus(eq("APPROVED"), any(Pageable.class))).thenReturn(List.of(entity));

        assertThat(adapter.findByStatus(FlashSaleRegistrationStatus.APPROVED, "  ", 5)).containsExactly(registration);
    }

    @Test
    void findByStatusWithSearchResolvesProductMerchantAndCampaignIds() {
        FlashSaleRegistrationEntity entity = mock(FlashSaleRegistrationEntity.class);
        FlashSaleRegistration registration = mock(FlashSaleRegistration.class);
        when(mapper.toDomain(entity)).thenReturn(registration);
        when(productDirectoryQueryPort.findProductIdsByName("Shirt", 200)).thenReturn(List.of("P1"));
        when(merchantDirectoryQueryPort.findMerchantIdsByName("Shirt", 200)).thenReturn(List.of());
        when(campaignRepository.findIdsByName("%shirt%", PageRequest.of(0, 200))).thenReturn(List.of("C1"));
        when(jpa.findByStatusAndSearchIds(eq("APPROVED"), eq("Shirt"), eq(List.of("P1")), eq(List.of("__none__")),
                eq(List.of("C1")), any(Pageable.class))).thenReturn(List.of(entity));

        assertThat(adapter.findByStatus(FlashSaleRegistrationStatus.APPROVED, " Shirt ", 5))
                .containsExactly(registration);
    }

    @Test
    void approvedRunningQueriesReturnEmptyForNullOrEmptyInputs() {
        assertThat(adapter.findApprovedRunningBySkuIds(null)).isEmpty();
        assertThat(adapter.findApprovedRunningBySkuIds(List.of())).isEmpty();
        assertThat(adapter.findApprovedRunningByProductIds(null)).isEmpty();
        assertThat(adapter.findApprovedRunningByProductIds(List.of())).isEmpty();
        assertThat(adapter.findApprovedByCampaignIds(null)).isEmpty();
        assertThat(adapter.findApprovedByCampaignIds(List.of())).isEmpty();
    }

    @Test
    void approvedRunningQueriesMapRepositoryRows() {
        FlashSaleRegistrationEntity entity = mock(FlashSaleRegistrationEntity.class);
        FlashSaleRegistration registration = mock(FlashSaleRegistration.class);
        when(mapper.toDomain(entity)).thenReturn(registration);
        when(jpa.findApprovedRunningBySkuIds(List.of("S1"))).thenReturn(List.of(entity));
        when(jpa.findApprovedRunningByProductIds(List.of("P1"))).thenReturn(List.of(entity));
        when(jpa.findApprovedByCampaignIds(List.of("C1"))).thenReturn(List.of(entity));

        assertThat(adapter.findApprovedRunningBySkuIds(List.of("S1"))).containsExactly(registration);
        assertThat(adapter.findApprovedRunningByProductIds(List.of("P1"))).containsExactly(registration);
        assertThat(adapter.findApprovedByCampaignIds(List.of("C1"))).containsExactly(registration);
        verify(jpa).findApprovedByCampaignIds(List.of("C1"));
    }
}
