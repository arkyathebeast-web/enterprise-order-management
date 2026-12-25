package com.enterprise.inventory.entity;

import java.util.Collections;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.PersistenceUnitUtil;
import jakarta.persistence.metamodel.EntityType;
import jakarta.persistence.metamodel.Metamodel;
import jakarta.persistence.metamodel.SingularAttribute;
import jakarta.persistence.metamodel.Type;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.support.JpaEntityInformation;
import org.springframework.data.jpa.repository.support.JpaEntityInformationSupport;
import org.springframework.data.jpa.repository.support.JpaPersistableEntityInformation;
import org.springframework.data.jpa.repository.support.SimpleJpaRepository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class InventoryJpaStateTest {

    private EntityManager entityManager;
    private EntityType<Inventory> entityType;
    private JpaEntityInformation<Inventory, ?> entityInformation;
    private SimpleJpaRepository<Inventory, UUID> springDataRepository;

    @BeforeEach
    @SuppressWarnings({"unchecked", "rawtypes"})
    void setUp() {
        entityManager = mock(EntityManager.class);
        EntityManagerFactory entityManagerFactory = mock(EntityManagerFactory.class);
        PersistenceUnitUtil persistenceUnitUtil = mock(PersistenceUnitUtil.class);
        Metamodel metamodel = mock(Metamodel.class);
        entityType = mock(EntityType.class);
        Type<UUID> idType = mock(Type.class);
        SingularAttribute<Inventory, UUID> idAttribute = mock(SingularAttribute.class);

        when(entityManager.getMetamodel()).thenReturn(metamodel);
        when(entityManager.getEntityManagerFactory()).thenReturn(entityManagerFactory);
        when(entityManagerFactory.getPersistenceUnitUtil()).thenReturn(persistenceUnitUtil);
        when(metamodel.managedType(Inventory.class)).thenReturn(entityType);
        when(entityType.getName()).thenReturn("Inventory");
        when(entityType.hasSingleIdAttribute()).thenReturn(true);
        doReturn(idType).when(entityType).getIdType();
        when(idType.getJavaType()).thenReturn(UUID.class);
        doReturn(idAttribute).when(entityType).getId(UUID.class);
        when(entityType.getIdClassAttributes()).thenReturn(Collections.emptySet());
        when(entityType.getVersion(Object.class)).thenReturn(null);
        when(entityType.getSingularAttributes()).thenReturn(Collections.emptySet());

        entityInformation = JpaEntityInformationSupport.getEntityInformation(Inventory.class, entityManager);
        springDataRepository = new SimpleJpaRepository<>(entityInformation, entityManager);
    }

    @Test
    void applicationAssignedIdStillReportsNewAndLeavesVersionForJpa() {
        Inventory inventory = new Inventory(UUID.randomUUID(), 7, 2);

        assertTrue(inventory.isNew());
        assertTrue(inventory.getId() != null);
        assertNull(inventory.getVersion());
        assertInstanceOf(JpaPersistableEntityInformation.class, entityInformation);
        assertTrue(entityInformation.isNew(inventory));
    }

    @Test
    void springDataSaveAndFlushUsesPersistForNewInventory() {
        Inventory inventory = new Inventory(UUID.randomUUID(), 7, 2);
        doAnswer(invocation -> {
            inventory.onPersist();
            return null;
        }).when(entityManager).persist(same(inventory));

        Inventory saved = springDataRepository.saveAndFlush(inventory);

        assertEquals(inventory, saved);
        assertFalse(inventory.isNew());
        verify(entityManager).persist(same(inventory));
        verify(entityManager, never()).merge(any());
        verify(entityManager).flush();
    }

    @Test
    void loadedInventoryUsesMergeForUpdates() {
        Inventory inventory = new Inventory(UUID.randomUUID(), 7, 2);
        inventory.onLoad();
        when(entityManager.merge(same(inventory))).thenReturn(inventory);

        Inventory saved = springDataRepository.saveAndFlush(inventory);

        assertEquals(inventory, saved);
        assertFalse(entityInformation.isNew(inventory));
        verify(entityManager).merge(same(inventory));
        verify(entityManager, never()).persist(any());
        verify(entityManager).flush();
    }
}
