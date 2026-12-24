package com.enterprise.product.service;

import java.sql.SQLException;
import java.util.Locale;

import com.enterprise.product.dto.CreateProductRequest;
import com.enterprise.product.dto.ProductResponse;
import com.enterprise.product.dto.UpdateProductRequest;
import com.enterprise.product.entity.Product;
import com.enterprise.product.exception.DuplicateSkuException;
import com.enterprise.product.exception.ProductNotFoundException;
import com.enterprise.product.repository.ProductRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProductService {

    private final ProductRepository productRepository;

    public ProductService(ProductRepository productRepository) {
        this.productRepository = productRepository;
    }

    @Transactional
    public ProductResponse createProduct(CreateProductRequest request) {
        String sku = request.sku().trim();
        if (productRepository.findBySku(sku).isPresent()) {
            throw new DuplicateSkuException("A product with this SKU already exists");
        }

        Product product = new Product(sku, request.name().trim(), normalizeDescription(request.description()),
                request.category().trim(), request.price());
        try {
            return toResponse(productRepository.saveAndFlush(product));
        } catch (DataIntegrityViolationException exception) {
            if (isSkuConstraintViolation(exception)) {
                throw new DuplicateSkuException("A product with this SKU already exists");
            }
            throw exception;
        }
    }

    @Transactional(readOnly = true)
    public ProductResponse getProductById(java.util.UUID id) {
        return productRepository.findByIdAndActiveTrue(id)
                .map(this::toResponse)
                .orElseThrow(() -> new ProductNotFoundException("Active product not found"));
    }

    @Transactional(readOnly = true)
    public Page<ProductResponse> getAllProducts(Pageable pageable) {
        return productRepository.findByActiveTrue(pageable).map(this::toResponse);
    }

    @Transactional
    public ProductResponse updateProduct(java.util.UUID id, UpdateProductRequest request) {
        Product product = productRepository.findByIdAndActiveTrue(id)
                .orElseThrow(() -> new ProductNotFoundException("Active product not found"));
        String sku = request.sku().trim();

        productRepository.findBySku(sku).ifPresent(existing -> {
            if (!existing.getId().equals(product.getId())) {
                throw new DuplicateSkuException("A product with this SKU already exists");
            }
        });

        product.update(sku, request.name().trim(), normalizeDescription(request.description()),
                request.category().trim(), request.price());
        try {
            return toResponse(productRepository.saveAndFlush(product));
        } catch (DataIntegrityViolationException exception) {
            if (isSkuConstraintViolation(exception)) {
                throw new DuplicateSkuException("A product with this SKU already exists");
            }
            throw exception;
        }
    }

    @Transactional
    public void deactivateProduct(java.util.UUID id) {
        Product product = productRepository.findByIdAndActiveTrue(id)
                .orElseThrow(() -> new ProductNotFoundException("Active product not found"));
        product.deactivate();
        productRepository.save(product);
    }

    private String normalizeDescription(String description) {
        return description == null || description.isBlank() ? null : description.trim();
    }

    private boolean isSkuConstraintViolation(DataIntegrityViolationException exception) {
        boolean hasPostgresUniqueViolation = false;
        boolean hasSkuConstraintName = false;

        Throwable current = exception;
        while (current != null) {
            String message = current.getMessage();
            if (message != null) {
                String normalizedMessage = message.toLowerCase(Locale.ROOT);
                if (normalizedMessage.contains("uk_products_sku")) {
                    hasSkuConstraintName = true;
                }

                // Preserve existing constraint-name detection independent of SQLState availability.
                if (normalizedMessage.contains("uk_products_sku")) {
                    return true;
                }
            }

            if (current instanceof SQLException sqlException
                    && "23505".equals(sqlException.getSQLState())) {
                hasPostgresUniqueViolation = true;
            }
            current = current.getCause();
        }

        return hasPostgresUniqueViolation && hasSkuConstraintName;
    }

    private ProductResponse toResponse(Product product) {
        return new ProductResponse(product.getId(), product.getSku(), product.getName(), product.getDescription(),
                product.getCategory(), product.getPrice(), product.isActive(), product.getCreatedAt(),
                product.getUpdatedAt());
    }
}