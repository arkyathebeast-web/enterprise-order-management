package com.enterprise.order.service;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.enterprise.order.dto.CreateOrderRequest;
import com.enterprise.order.dto.OrderItemRequest;
import com.enterprise.order.entity.Order;
import com.enterprise.order.entity.OrderStatus;
import com.enterprise.order.exception.InvalidOrderException;
import com.enterprise.order.exception.OrderConflictException;
import com.enterprise.order.exception.OrderNotFoundException;
import com.enterprise.order.exception.ProductInformationUnavailableException;
import com.enterprise.order.provider.ProductInformation;
import com.enterprise.order.provider.ProductInformationProvider;
import com.enterprise.order.repository.OrderRepository;
import jakarta.persistence.Version;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private ProductInformationProvider productInformationProvider;

    @InjectMocks
    private OrderService orderService;

    @Test
    void createsOrderSuccessfully() {
        UUID customerId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        CreateOrderRequest request = new CreateOrderRequest(customerId,
                List.of(new OrderItemRequest(productId, 2)));
        when(productInformationProvider.resolve(productId)).thenReturn(Optional.of(
                new ProductInformation(productId, "Keyboard", "SKU-1", new BigDecimal("99.99"))));
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var response = orderService.createOrder(request);

        assertEquals(customerId, response.customerId());
        assertEquals(OrderStatus.CREATED, response.status());
        assertEquals("INR", response.currency());
        assertEquals(new BigDecimal("199.98"), response.totalAmount());
        assertEquals(new BigDecimal("199.98"), response.items().get(0).lineTotal());
    }

    @Test
    void createsOrderWithMultipleItemsAndCalculatesBigDecimalTotals() {
        UUID customerId = UUID.randomUUID();
        UUID product1 = UUID.randomUUID();
        UUID product2 = UUID.randomUUID();
        CreateOrderRequest request = new CreateOrderRequest(customerId, List.of(
                new OrderItemRequest(product1, 2),
                new OrderItemRequest(product2, 3)));
        when(productInformationProvider.resolve(product1)).thenReturn(Optional.of(
                new ProductInformation(product1, "Keyboard", "SKU-1", new BigDecimal("10.50"))));
        when(productInformationProvider.resolve(product2)).thenReturn(Optional.of(
                new ProductInformation(product2, "Mouse", "SKU-2", new BigDecimal("4.25"))));
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var response = orderService.createOrder(request);

        assertEquals(2, response.items().size());
        assertEquals(new BigDecimal("21.00"), response.items().get(0).lineTotal());
        assertEquals(new BigDecimal("12.75"), response.items().get(1).lineTotal());
        assertEquals(new BigDecimal("33.75"), response.totalAmount());
    }

    @Test
    void rejectsEmptyOrInvalidOrderItems() {
        UUID customerId = UUID.randomUUID();
        assertThrows(IllegalArgumentException.class,
                () -> orderService.createOrder(new CreateOrderRequest(customerId, List.of())));
        assertThrows(IllegalArgumentException.class,
                () -> orderService.createOrder(new CreateOrderRequest(customerId,
                        List.of(new OrderItemRequest(UUID.randomUUID(), 0)))));
        assertThrows(IllegalArgumentException.class,
                () -> orderService.createOrder(new CreateOrderRequest(customerId,
                        List.of(new OrderItemRequest(null, 1)))));
    }

    @Test
    void rejectsNullOrderItemElement() {
        CreateOrderRequest request = new CreateOrderRequest(UUID.randomUUID(),
                java.util.Arrays.asList((OrderItemRequest) null));

        assertThrows(IllegalArgumentException.class, () -> orderService.createOrder(request));
    }

    @Test
    void rejectsDuplicateProductIds() {
        UUID productId = UUID.randomUUID();
        CreateOrderRequest request = new CreateOrderRequest(UUID.randomUUID(), List.of(
                new OrderItemRequest(productId, 1),
                new OrderItemRequest(productId, 2)));

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> orderService.createOrder(request));

        assertTrue(exception.getMessage().contains("Duplicate product ID"));
    }

    @Test
    void rejectsUnavailableProductInformation() {
        UUID customerId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        CreateOrderRequest request = new CreateOrderRequest(customerId,
                List.of(new OrderItemRequest(productId, 1)));
        when(productInformationProvider.resolve(productId)).thenReturn(Optional.empty());

        assertThrows(ProductInformationUnavailableException.class,
                () -> orderService.createOrder(request));
    }

    @Test
    void rejectsMismatchedProviderProductId() {
        UUID requestedProductId = UUID.randomUUID();
        UUID differentProductId = UUID.randomUUID();
        CreateOrderRequest request = new CreateOrderRequest(UUID.randomUUID(),
                List.of(new OrderItemRequest(requestedProductId, 1)));
        when(productInformationProvider.resolve(requestedProductId)).thenReturn(Optional.of(
                new ProductInformation(differentProductId, "Keyboard", "SKU-1", new BigDecimal("10.00"))));

        assertThrows(ProductInformationUnavailableException.class,
                () -> orderService.createOrder(request));
    }

    @Test
    void rejectsIncompleteResolvedProductInformation() {
        UUID customerId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        CreateOrderRequest request = new CreateOrderRequest(customerId,
                List.of(new OrderItemRequest(productId, 1)));
        when(productInformationProvider.resolve(productId)).thenReturn(Optional.of(
                new ProductInformation(productId, "", "", new BigDecimal("10.00"))));

        assertThrows(ProductInformationUnavailableException.class,
                () -> orderService.createOrder(request));
    }

    @Test
    void rejectsOversizedUnitPrice() {
        UUID productId = UUID.randomUUID();
        CreateOrderRequest request = new CreateOrderRequest(UUID.randomUUID(),
                List.of(new OrderItemRequest(productId, 1)));
        when(productInformationProvider.resolve(productId)).thenReturn(Optional.of(
                new ProductInformation(productId, "Keyboard", "SKU-1",
                        new BigDecimal("100000000000000000.00"))));

        assertThrows(ProductInformationUnavailableException.class,
                () -> orderService.createOrder(request));
    }

    @Test
    void rejectsOversizedLineTotal() {
        UUID productId = UUID.randomUUID();
        CreateOrderRequest request = new CreateOrderRequest(UUID.randomUUID(),
                List.of(new OrderItemRequest(productId, 2_147_483_647)));
        when(productInformationProvider.resolve(productId)).thenReturn(Optional.of(
                new ProductInformation(productId, "Keyboard", "SKU-1",
                        new BigDecimal("1000000000000.00"))));

        assertThrows(InvalidOrderException.class,
                () -> orderService.createOrder(request));
    }

    @Test
    void rejectsOversizedOrderTotal() {
        UUID product1 = UUID.randomUUID();
        UUID product2 = UUID.randomUUID();
        CreateOrderRequest request = new CreateOrderRequest(UUID.randomUUID(), List.of(
                new OrderItemRequest(product1, 1),
                new OrderItemRequest(product2, 1)));
        when(productInformationProvider.resolve(product1)).thenReturn(Optional.of(
                new ProductInformation(product1, "Keyboard", "SKU-1",
                        new BigDecimal("60000000000000000.00"))));
        when(productInformationProvider.resolve(product2)).thenReturn(Optional.of(
                new ProductInformation(product2, "Mouse", "SKU-2",
                        new BigDecimal("60000000000000000.00"))));

        assertThrows(InvalidOrderException.class,
                () -> orderService.createOrder(request));
    }

    @Test
    void retrievesOrderById() {
        UUID customerId = UUID.randomUUID();
        Order order = new Order(customerId);
        when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));

        var response = orderService.getOrderById(order.getId());

        assertEquals(order.getId(), response.id());
        assertEquals(customerId, response.customerId());
    }

    @Test
    void returnsNotFoundForMissingOrder() {
        UUID id = UUID.randomUUID();
        when(orderRepository.findById(id)).thenReturn(Optional.empty());

        assertThrows(OrderNotFoundException.class, () -> orderService.getOrderById(id));
    }

    @Test
    void listsOrdersWithPagination() {
        UUID customerId = UUID.randomUUID();
        Order order = new Order(customerId);
        PageRequest pageable = PageRequest.of(1, 10);
        when(orderRepository.findAll(pageable)).thenReturn(new PageImpl<>(List.of(order), pageable, 11));

        var page = orderService.getAllOrders(pageable);

        assertEquals(11, page.getTotalElements());
        assertEquals(customerId, page.getContent().get(0).customerId());
        verify(orderRepository).findAll(pageable);
    }

    @Test
    void cancelsCreatedOrderSuccessfully() {
        Order order = new Order(UUID.randomUUID());
        when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));
        when(orderRepository.saveAndFlush(order)).thenReturn(order);

        var response = orderService.cancelOrder(order.getId());

        assertEquals(OrderStatus.CANCELLED, response.status());
        verify(orderRepository).saveAndFlush(order);
    }

    @Test
    void repeatedCancellationReturnsConflict() {
        Order order = new Order(UUID.randomUUID());
        order.cancel();
        when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));

        assertThrows(OrderConflictException.class, () -> orderService.cancelOrder(order.getId()));
    }

    @Test
    void optimisticLockFailureReturnsControlledConflict() {
        Order order = new Order(UUID.randomUUID());
        when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));
        when(orderRepository.saveAndFlush(order)).thenThrow(new OptimisticLockingFailureException("stale version"));

        assertThrows(OrderConflictException.class, () -> orderService.cancelOrder(order.getId()));
    }

    @Test
    void orderVersionFieldIsMappedForOptimisticLocking() throws ReflectiveOperationException {
        Field versionField = Order.class.getDeclaredField("version");

        assertTrue(versionField.isAnnotationPresent(Version.class));
        assertEquals(Long.class, versionField.getType());
    }

    @Test
    void newAssignedUuidOrderIsMarkedAsNewBeforePersist() {
        Order order = new Order(UUID.randomUUID());

        assertTrue(order.isNew());
        assertEquals(null, order.getVersion());
    }
}