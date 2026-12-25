package com.enterprise.order.service;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.Set;

import com.enterprise.order.dto.CreateOrderRequest;
import com.enterprise.order.dto.OrderItemResponse;
import com.enterprise.order.dto.OrderResponse;
import com.enterprise.order.entity.Order;
import com.enterprise.order.entity.OrderItem;
import com.enterprise.order.entity.OrderStatus;
import com.enterprise.order.exception.InvalidOrderException;
import com.enterprise.order.exception.OrderConflictException;
import com.enterprise.order.exception.OrderNotFoundException;
import com.enterprise.order.exception.ProductInformationUnavailableException;
import com.enterprise.order.provider.ProductInformation;
import com.enterprise.order.provider.ProductInformationProvider;
import com.enterprise.order.repository.OrderRepository;
import org.springframework.dao.OptimisticLockingFailureException;
import jakarta.persistence.OptimisticLockException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderService {

    private final OrderRepository orderRepository;
    private final ProductInformationProvider productInformationProvider;

    public OrderService(OrderRepository orderRepository, ProductInformationProvider productInformationProvider) {
        this.orderRepository = orderRepository;
        this.productInformationProvider = productInformationProvider;
    }

    @Transactional
    public OrderResponse createOrder(CreateOrderRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Request is required");
        }
        if (request.items() == null || request.items().isEmpty()) {
            throw new IllegalArgumentException("Order items must not be empty");
        }

        Order order = new Order(request.customerId());
        Set<java.util.UUID> productIds = new HashSet<>();
        for (var itemRequest : request.items()) {
            if (itemRequest == null) {
                throw new IllegalArgumentException("Order item must not be null");
            }
            if (itemRequest.productId() == null) {
                throw new IllegalArgumentException("Product ID is required");
            }
            if (itemRequest.quantity() == null || itemRequest.quantity() <= 0) {
                throw new IllegalArgumentException("Quantity must be greater than zero");
            }
            if (!productIds.add(itemRequest.productId())) {
                throw new IllegalArgumentException("Duplicate product ID: " + itemRequest.productId());
            }
        }

        productIds.clear();
        for (var itemRequest : request.items()) {
            ProductInformation product = productInformationProvider.resolve(itemRequest.productId())
                    .orElseThrow(() -> new ProductInformationUnavailableException(
                            "Product information is unavailable for product " + itemRequest.productId()));
            validateProductInformation(product, itemRequest.productId());

            try {
                order.addItem(new OrderItem(
                        product.productId(),
                        product.productName(),
                        product.sku(),
                        product.unitPrice(),
                        itemRequest.quantity()));
            } catch (IllegalArgumentException exception) {
                throw new InvalidOrderException(exception.getMessage());
            }
        }

        return toResponse(orderRepository.save(order));
    }

    @Transactional(readOnly = true)
    public OrderResponse getOrderById(java.util.UUID id) {
        Order order = orderRepository.findById(id)
                .orElseThrow(() -> new OrderNotFoundException("Order not found"));
        return toResponse(order);
    }

    @Transactional(readOnly = true)
    public Page<OrderResponse> getAllOrders(Pageable pageable) {
        return orderRepository.findAll(pageable).map(this::toResponse);
    }

    @Transactional
    public OrderResponse cancelOrder(java.util.UUID id) {
        Order order = orderRepository.findById(id)
                .orElseThrow(() -> new OrderNotFoundException("Order not found"));
        if (order.getStatus() != OrderStatus.CREATED) {
            throw new OrderConflictException("Order is already cancelled or cannot be cancelled");
        }
        order.cancel();
        try {
            return toResponse(orderRepository.saveAndFlush(order));
        } catch (OptimisticLockingFailureException | OptimisticLockException exception) {
            throw new OrderConflictException("The order was modified concurrently; reload and retry");
        }
    }

    private void validateProductInformation(ProductInformation product, java.util.UUID requestedProductId) {
        if (product == null || product.productId() == null
                || product.productName() == null || product.productName().isBlank()
                || product.sku() == null || product.sku().isBlank()
                || product.unitPrice() == null
                || product.unitPrice().compareTo(BigDecimal.ZERO) < 0) {
            throw new ProductInformationUnavailableException("Resolved product information is incomplete or unavailable");
        }
        if (!product.productId().equals(requestedProductId)) {
            throw new ProductInformationUnavailableException("Resolved product information does not match the requested product");
        }
        try {
            OrderItem.validateNumeric19Scale2(product.unitPrice(), "Unit price");
        } catch (IllegalArgumentException exception) {
            throw new ProductInformationUnavailableException("Resolved unit price is outside the supported NUMERIC(19,2) range");
        }
    }

    private OrderResponse toResponse(Order order) {
        var itemResponses = order.getItems().stream()
                .map(item -> new OrderItemResponse(
                        item.getId(), item.getProductId(), item.getProductName(), item.getSku(),
                        item.getUnitPrice(), item.getQuantity(), item.getLineTotal()))
                .toList();
        return new OrderResponse(order.getId(), order.getCustomerId(), order.getStatus(),
                order.getTotalAmount(), order.getCurrency(), order.getCreatedAt(),
                order.getUpdatedAt(), itemResponses);
    }
}