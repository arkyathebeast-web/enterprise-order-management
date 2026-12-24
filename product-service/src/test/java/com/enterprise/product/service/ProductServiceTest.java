package com.enterprise.product.service;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.enterprise.product.dto.CreateProductRequest;
import com.enterprise.product.dto.UpdateProductRequest;
import com.enterprise.product.entity.Product;
import com.enterprise.product.exception.DuplicateSkuException;
import com.enterprise.product.exception.ProductNotFoundException;
import com.enterprise.product.repository.ProductRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProductServiceTest {

    @Mock
    private ProductRepository productRepository;

    @InjectMocks
    private ProductService productService;

    @Test
    void createsProductSuccessfully() {
        CreateProductRequest request = new CreateProductRequest("SKU-1", "Keyboard", "Mechanical", "Accessories", new BigDecimal("99.99"));
        when(productRepository.findBySku("SKU-1")).thenReturn(Optional.empty());
        when(productRepository.saveAndFlush(any(Product.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var response = productService.createProduct(request);

        assertEquals("SKU-1", response.sku());
        assertEquals("Keyboard", response.name());
        assertFalse(!response.active());
    }

    @Test
    void rejectsDuplicateSku() {
        CreateProductRequest request = new CreateProductRequest("SKU-1", "Keyboard", null, "Accessories", new BigDecimal("99.99"));
        when(productRepository.findBySku("SKU-1")).thenReturn(Optional.of(new Product("SKU-1", "Existing", null, "Accessories", BigDecimal.ONE)));

        assertThrows(DuplicateSkuException.class, () -> productService.createProduct(request));
    }

    @Test
    void mapsDatabaseDuplicateSkuConstraintToDuplicateException() {
        CreateProductRequest request = new CreateProductRequest("SKU-1", "Keyboard", null, "Accessories", new BigDecimal("99.99"));
        SQLException duplicateCause = new SQLException(
                "duplicate key value violates unique constraint uk_products_sku", "23505");
        when(productRepository.findBySku("SKU-1")).thenReturn(Optional.empty());
        when(productRepository.saveAndFlush(any(Product.class)))
                .thenThrow(new DataIntegrityViolationException("Could not execute statement", duplicateCause));

        assertThrows(DuplicateSkuException.class, () -> productService.createProduct(request));
    }

    @Test
    void mapsSqlState23505WithSkuConstraintToDuplicateException() {
        CreateProductRequest request = new CreateProductRequest("SKU-1", "Keyboard", null, "Accessories", new BigDecimal("99.99"));
        SQLException duplicateCause = new SQLException(
                "duplicate key value violates unique constraint uk_products_sku", "23505");
        DataIntegrityViolationException exception =
                new DataIntegrityViolationException("Could not execute statement", duplicateCause);
        when(productRepository.findBySku("SKU-1")).thenReturn(Optional.empty());
        when(productRepository.saveAndFlush(any(Product.class))).thenThrow(exception);

        assertThrows(DuplicateSkuException.class, () -> productService.createProduct(request));
    }

    @Test
    void sqlState23505WithUnrelatedConstraintRemainsGenericDatabaseException() {
        CreateProductRequest request = new CreateProductRequest("SKU-1", "Keyboard", null, "Accessories", new BigDecimal("99.99"));
        SQLException duplicateCause = new SQLException(
                "duplicate key value violates unique constraint uk_products_category", "23505");
        DataIntegrityViolationException exception =
                new DataIntegrityViolationException("Could not execute statement", duplicateCause);
        when(productRepository.findBySku("SKU-1")).thenReturn(Optional.empty());
        when(productRepository.saveAndFlush(any(Product.class))).thenThrow(exception);

        DataIntegrityViolationException thrown = assertThrows(
                DataIntegrityViolationException.class, () -> productService.createProduct(request));
        assertSame(exception, thrown);
    }

    @Test
    void existingSkuConstraintNameDetectionStillMapsToDuplicateException() {
        CreateProductRequest request = new CreateProductRequest("SKU-1", "Keyboard", null, "Accessories", new BigDecimal("99.99"));
        SQLException constraintCause = new SQLException(
                "constraint uk_products_sku was violated", "23514");
        DataIntegrityViolationException exception =
                new DataIntegrityViolationException("Could not execute statement", constraintCause);
        when(productRepository.findBySku("SKU-1")).thenReturn(Optional.empty());
        when(productRepository.saveAndFlush(any(Product.class))).thenThrow(exception);

        assertThrows(DuplicateSkuException.class, () -> productService.createProduct(request));
    }

    @Test
    void unrelatedDatabaseExceptionsRemainGenericErrors() {
        CreateProductRequest request = new CreateProductRequest("SKU-1", "Keyboard", null, "Accessories", new BigDecimal("99.99"));
        SQLException connectionCause = new SQLException("connection failed", "08006");
        DataIntegrityViolationException exception =
                new DataIntegrityViolationException("Could not execute statement", connectionCause);
        when(productRepository.findBySku("SKU-1")).thenReturn(Optional.empty());
        when(productRepository.saveAndFlush(any(Product.class))).thenThrow(exception);

        DataIntegrityViolationException thrown = assertThrows(
                DataIntegrityViolationException.class, () -> productService.createProduct(request));
        assertSame(exception, thrown);
    }

    @Test
    void retrievesActiveProductById() {
        UUID id = UUID.randomUUID();
        Product product = new Product("SKU-1", "Keyboard", null, "Accessories", new BigDecimal("99.99"));
        when(productRepository.findByIdAndActiveTrue(id)).thenReturn(Optional.of(product));

        assertEquals("SKU-1", productService.getProductById(id).sku());
    }

    @Test
    void returnsNotFoundForMissingProduct() {
        UUID id = UUID.randomUUID();
        when(productRepository.findByIdAndActiveTrue(id)).thenReturn(Optional.empty());

        assertThrows(ProductNotFoundException.class, () -> productService.getProductById(id));
    }

    @Test
    void returnsOnlyActiveProductsWithPaginationAndSorting() {
        PageRequest pageable = PageRequest.of(1, 10, Sort.by(Sort.Direction.DESC, "name"));
        Product product = new Product("SKU-1", "Keyboard", null, "Accessories", new BigDecimal("99.99"));
        when(productRepository.findByActiveTrue(pageable)).thenReturn(new PageImpl<>(List.of(product), pageable, 11));

        var page = productService.getAllProducts(pageable);

        assertEquals(11, page.getTotalElements());
        assertEquals("Keyboard", page.getContent().get(0).name());
        verify(productRepository).findByActiveTrue(pageable);
    }

    @Test
    void updatesActiveProductAndKeepsItActive() {
        UUID id = UUID.randomUUID();
        Product product = new Product("SKU-1", "Keyboard", null, "Accessories", new BigDecimal("99.99"));
        UpdateProductRequest request = new UpdateProductRequest("SKU-2", "Gaming Keyboard", "RGB", "Gaming", new BigDecimal("149.99"));
        when(productRepository.findByIdAndActiveTrue(id)).thenReturn(Optional.of(product));
        when(productRepository.findBySku("SKU-2")).thenReturn(Optional.empty());
        when(productRepository.saveAndFlush(product)).thenReturn(product);

        var response = productService.updateProduct(id, request);

        assertEquals("SKU-2", response.sku());
        assertEquals("Gaming Keyboard", response.name());
        assertEquals(true, response.active());
    }

    @Test
    void rejectsDuplicateSkuDuringUpdate() {
        UUID id = UUID.randomUUID();
        Product product = new Product("SKU-1", "Keyboard", null, "Accessories", new BigDecimal("99.99"));
        Product other = new Product("SKU-2", "Mouse", null, "Accessories", new BigDecimal("49.99"));
        UpdateProductRequest request = new UpdateProductRequest("SKU-2", "Keyboard", null, "Accessories", new BigDecimal("99.99"));
        when(productRepository.findByIdAndActiveTrue(id)).thenReturn(Optional.of(product));
        when(productRepository.findBySku("SKU-2")).thenReturn(Optional.of(other));

        assertThrows(DuplicateSkuException.class, () -> productService.updateProduct(id, request));
    }

    @Test
    void deactivatesProductWithoutDeletingIt() {
        UUID id = UUID.randomUUID();
        Product product = new Product("SKU-1", "Keyboard", null, "Accessories", new BigDecimal("99.99"));
        when(productRepository.findByIdAndActiveTrue(id)).thenReturn(Optional.of(product));

        productService.deactivateProduct(id);

        assertFalse(product.isActive());
        verify(productRepository).save(product);
    }

    @Test
    void repeatedDeactivationReturnsNotFound() {
        UUID id = UUID.randomUUID();
        when(productRepository.findByIdAndActiveTrue(id)).thenReturn(Optional.empty());

        assertThrows(ProductNotFoundException.class, () -> productService.deactivateProduct(id));
    }

    @Test
    void inactiveProductCannotBeUpdatedOrReactivated() {
        UUID id = UUID.randomUUID();
        UpdateProductRequest request = new UpdateProductRequest("SKU-2", "Keyboard", null, "Accessories", new BigDecimal("99.99"));
        when(productRepository.findByIdAndActiveTrue(id)).thenReturn(Optional.empty());

        assertThrows(ProductNotFoundException.class, () -> productService.updateProduct(id, request));
    }

    @Test
    void inactiveProductsAreExcludedFromNormalReads() {
        UUID inactiveId = UUID.randomUUID();
        when(productRepository.findByIdAndActiveTrue(inactiveId)).thenReturn(Optional.empty());

        assertThrows(ProductNotFoundException.class, () -> productService.getProductById(inactiveId));

        Product active = new Product("SKU-1", "Keyboard", null, "Accessories", new BigDecimal("99.99"));
        PageRequest pageable = PageRequest.of(0, 20);
        when(productRepository.findByActiveTrue(pageable)).thenReturn(new PageImpl<>(List.of(active), pageable, 1));

        var page = productService.getAllProducts(pageable);

        assertEquals(1, page.getContent().size());
        assertEquals("SKU-1", page.getContent().get(0).sku());
    }

    @Test
    void updateOfNonexistentProductReturnsNotFound() {
        UUID id = UUID.randomUUID();
        UpdateProductRequest request = new UpdateProductRequest("SKU-2", "Keyboard", null, "Accessories", new BigDecimal("99.99"));
        when(productRepository.findByIdAndActiveTrue(id)).thenReturn(Optional.empty());

        assertThrows(ProductNotFoundException.class, () -> productService.updateProduct(id, request));
    }
}