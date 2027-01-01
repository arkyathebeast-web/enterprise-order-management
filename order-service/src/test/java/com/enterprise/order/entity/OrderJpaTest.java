package com.enterprise.order.entity;

import java.math.BigDecimal;
import java.util.UUID;

import com.enterprise.order.repository.OrderRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.OptimisticLockException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest(properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@TestPropertySource(properties = "spring.sql.init.mode=never")
class OrderJpaTest {

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private EntityManager entityManager;

    @Test
    void newAssignedUuidOrderUsesPersistAndCascadesItems() {
        UUID customerId = UUID.randomUUID();
        Order order = new Order(customerId);
        order.addItem(new OrderItem(
                UUID.randomUUID(), "Keyboard", "SKU-1", new BigDecimal("99.99"), 2));

        assertThat(order.isNew()).isTrue();
        assertThat(order.getVersion()).isNull();

        Order saved = orderRepository.saveAndFlush(order);

        assertThat(saved.isNew()).isFalse();
        assertThat(saved.getVersion()).isEqualTo(0L);
        assertThat(saved.getItems()).hasSize(1);

        entityManager.clear();
        Order reloaded = orderRepository.findById(saved.getId()).orElseThrow();

        assertThat(reloaded.isNew()).isFalse();
        assertThat(reloaded.getVersion()).isEqualTo(0L);
        assertThat(reloaded.getItems()).hasSize(1);
        assertThat(reloaded.getItems().get(0).getProductName()).isEqualTo("Keyboard");
        assertThat(reloaded.getItems().get(0).getSku()).isEqualTo("SKU-1");
        assertThat(reloaded.getItems().get(0).getUnitPrice()).isEqualByComparingTo("99.99");
    }

    @Test
    void staleExistingOrderStillProducesOptimisticLockFailure() {
        Order order = new Order(UUID.randomUUID());
        order.addItem(new OrderItem(
                UUID.randomUUID(), "Keyboard", "SKU-1", new BigDecimal("10.00"), 1));
        orderRepository.saveAndFlush(order);

        entityManager.clear();
        Order firstCopy = orderRepository.findById(order.getId()).orElseThrow();
        entityManager.detach(firstCopy);
        Order staleCopy = orderRepository.findById(order.getId()).orElseThrow();

        entityManager.createNativeQuery(
                        "update orders set status = 'CANCELLED', version = version + 1 where id = ?1")
                .setParameter(1, order.getId())
                .executeUpdate();

        staleCopy.cancel();

        assertThatThrownBy(() -> orderRepository.saveAndFlush(staleCopy))
                .isInstanceOfAny(OptimisticLockingFailureException.class,
                        OptimisticLockException.class,
                        org.springframework.orm.ObjectOptimisticLockingFailureException.class);
    }
}