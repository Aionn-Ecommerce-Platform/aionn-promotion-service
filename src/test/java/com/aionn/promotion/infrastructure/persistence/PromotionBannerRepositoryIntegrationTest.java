package com.aionn.promotion.infrastructure.persistence;

import com.aionn.contracts.event.IntegrationEvent;
import com.aionn.platform.infrastructure.outbox.OutboxEventStore;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.aionn.promotion.infrastructure.persistence.entity.PromotionBannerEntity;
import jakarta.persistence.EntityManager;
import org.springframework.data.domain.PageRequest;
import java.time.Instant;
import java.util.List;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs the JPA repository against real PostgreSQL with the production Flyway migrations, and
 * checks that the shared outbox/inbox tables are migrated on this service's own database.
 */
@DataJpaTest
@Testcontainers
@EntityScan("com.aionn.promotion.infrastructure.persistence.entity")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class PromotionBannerRepositoryIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-24T10:00:00Z");

    @SuppressWarnings("resource")
    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("promotion_it")
            .withUsername("test")
            .withPassword("test");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "none");
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.flyway.locations", () -> "classpath:db");
    }

    @Autowired
    private com.aionn.promotion.infrastructure.persistence.repository.JpaPromotionBannerRepository repository;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private EntityManager entityManager;

    @Test
    void savesBannersAndUsesTheDisplayOrderSequenceOnMigratedPostgres() {
        PromotionBannerEntity second = PromotionBannerEntity.builder()
                .bannerId("ban-1").title("Second banner").imageUrl("https://img.example.test/1.png")
                .imagePublicId("legacy/promotion/banners/1")
                .displayOrder(2).active(true).version(0L).build();
        PromotionBannerEntity first = PromotionBannerEntity.builder()
                .bannerId("ban-2").title("First banner").imageUrl("https://img.example.test/2.png")
                .imagePublicId("legacy/promotion/banners/2")
                .displayOrder(1).active(true).version(0L).build();
        PromotionBannerEntity inactive = PromotionBannerEntity.builder()
                .bannerId("ban-3").title("Hidden banner").imageUrl("https://img.example.test/3.png")
                .imagePublicId("legacy/promotion/banners/3")
                .displayOrder(0).active(false).version(0L).build();

        repository.saveAllAndFlush(List.of(second, first, inactive));
        entityManager.clear();

        PromotionBannerEntity reloaded = repository.findById("ban-1").orElseThrow();
        assertThat(reloaded.getTitle()).isEqualTo("Second banner");
        assertThat(reloaded.getImageUrl()).isEqualTo("https://img.example.test/1.png");
        assertThat(reloaded.getImagePublicId()).isEqualTo("legacy/promotion/banners/1");
        assertThat(reloaded.getDisplayOrder()).isEqualTo(2);
        assertThat(reloaded.isActive()).isTrue();
        assertThat(repository.findAllActiveOrderByDisplayOrder(PageRequest.of(0, 10))
                .getContent()).extracting(PromotionBannerEntity::getBannerId)
                .containsExactly("ban-2", "ban-1");
        int firstOrder = repository.nextDisplayOrder();
        int secondOrder = repository.nextDisplayOrder();
        assertThat(firstOrder).isPositive();
        assertThat(secondOrder).isGreaterThan(firstOrder);
    }

    @Test
    void outboxAndInboxTablesAreMigratedOnThisServiceDatabase() {
        ObjectMapper mapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        OutboxEventStore store = new OutboxEventStore(jdbcTemplate, mapper);
        SmokeEvent event = new SmokeEvent("evt-smoke", NOW);
        store.append(event);
        store.append(event);

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM outbox_events WHERE event_id = ?", Long.class, "evt-smoke"))
                .isEqualTo(1);
        assertThat(insertInbox("consumer-1", "evt-smoke")).isEqualTo(1);
        assertThat(insertInbox("consumer-1", "evt-smoke")).isZero();
    }

    private int insertInbox(String consumerId, String eventId) {
        return jdbcTemplate.update(
                "INSERT INTO event_inbox (consumer_id, event_id) VALUES (?, ?) "
                        + "ON CONFLICT (consumer_id, event_id) DO NOTHING", consumerId, eventId);
    }

    private record SmokeEvent(String eventId, Instant occurredAt) implements IntegrationEvent {
    }
}
