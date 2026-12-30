package com.enterprise.payment.service;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.Optional;
import java.util.UUID;

import com.enterprise.payment.dto.CreatePaymentRequest;
import com.enterprise.payment.entity.Payment;
import com.enterprise.payment.entity.PaymentStatus;
import com.enterprise.payment.exception.DuplicatePaymentException;
import com.enterprise.payment.exception.InvalidPaymentException;
import com.enterprise.payment.exception.PaymentNotFoundException;
import com.enterprise.payment.provider.PaymentProvider;
import com.enterprise.payment.provider.PaymentProviderResult;
import com.enterprise.payment.repository.PaymentRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import org.hibernate.exception.ConstraintViolationException;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private PaymentProvider paymentProvider;

    @InjectMocks
    private PaymentService paymentService;

    @Test
    void createsSuccessfulPayment() {
        UUID orderId = UUID.randomUUID();
        when(paymentRepository.existsByOrderId(orderId)).thenReturn(false);
        when(paymentRepository.saveAndFlush(any(Payment.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(paymentProvider.process(orderId, new BigDecimal("25.50")))
                .thenReturn(new PaymentProviderResult(true, "MOCK-REF", null));

        var response = paymentService.createPayment(new CreatePaymentRequest(orderId, new BigDecimal("25.50")));

        assertEquals(orderId, response.orderId());
        assertEquals(new BigDecimal("25.50"), response.amount());
        assertEquals(PaymentStatus.SUCCESS, response.status());
        assertEquals("MOCK-REF", response.providerReference());
        verify(paymentProvider).process(orderId, new BigDecimal("25.50"));
        verify(paymentRepository, org.mockito.Mockito.times(2)).saveAndFlush(any(Payment.class));
    }

    @Test
    void persistsFailedProviderOutcome() {
        UUID orderId = UUID.randomUUID();
        when(paymentRepository.existsByOrderId(orderId)).thenReturn(false);
        when(paymentRepository.saveAndFlush(any(Payment.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(paymentProvider.process(orderId, new BigDecimal("12.00")))
                .thenReturn(new PaymentProviderResult(false, null, "Mock payment processing failed"));

        var response = paymentService.createPayment(new CreatePaymentRequest(orderId, new BigDecimal("12.00")));

        assertEquals(PaymentStatus.FAILED, response.status());
        assertEquals("Mock payment processing failed", response.failureReason());
        verify(paymentProvider).process(orderId, new BigDecimal("12.00"));
    }

    @Test
    void rejectsZeroAmountWithoutCallingProvider() {
        UUID orderId = UUID.randomUUID();

        assertThrows(InvalidPaymentException.class, () -> paymentService.createPayment(
                new CreatePaymentRequest(orderId, BigDecimal.ZERO)));
        verify(paymentProvider, never()).process(any(), any());
        verify(paymentRepository, never()).existsByOrderId(any());
        verify(paymentRepository, never()).saveAndFlush(any());
    }

    @Test
    void rejectsExcessiveScaleWithoutRounding() {
        UUID orderId = UUID.randomUUID();

        assertThrows(InvalidPaymentException.class, () -> paymentService.createPayment(
                new CreatePaymentRequest(orderId, new BigDecimal("1.001"))));
        verify(paymentProvider, never()).process(any(), any());
        verify(paymentRepository, never()).existsByOrderId(any());
    }

    @Test
    void rejectsMoreThan17IntegerDigits() {
        UUID orderId = UUID.randomUUID();

        assertThrows(InvalidPaymentException.class, () -> paymentService.createPayment(
                new CreatePaymentRequest(orderId, new BigDecimal("100000000000000000.00"))));
        verify(paymentProvider, never()).process(any(), any());
        verify(paymentRepository, never()).existsByOrderId(any());
    }

    @Test
    void duplicateOrderDoesNotInvokeProvider() {
        UUID orderId = UUID.randomUUID();
        when(paymentRepository.existsByOrderId(orderId)).thenReturn(true);

        assertThrows(DuplicatePaymentException.class, () -> paymentService.createPayment(
                new CreatePaymentRequest(orderId, new BigDecimal("25.00"))));
        verify(paymentProvider, never()).process(any(), any());
        verify(paymentRepository, never()).saveAndFlush(any());
    }

    @Test
    void databaseUniqueRaceBecomesDuplicateConflictWithoutProviderCall() {
        UUID orderId = UUID.randomUUID();
        when(paymentRepository.existsByOrderId(orderId)).thenReturn(false);
        SQLException sqlCause = new SQLException(
                "duplicate key value violates unique constraint \"uk_payments_order_id\"", "23505");
        ConstraintViolationException constraintCause = new ConstraintViolationException(
                "could not execute JDBC insert",
                sqlCause,
                "uk_payments_order_id",
                ConstraintViolationException.ConstraintKind.UNIQUE,
                "payments");
        DataIntegrityViolationException persistenceFailure =
                new DataIntegrityViolationException("unique order id", constraintCause);
        when(paymentRepository.saveAndFlush(any(Payment.class))).thenThrow(persistenceFailure);

        assertThrows(DuplicatePaymentException.class, () -> paymentService.createPayment(
                new CreatePaymentRequest(orderId, new BigDecimal("25.00"))));
        verify(paymentProvider, never()).process(any(), any());
    }

    @Test
    void postgresqlFallbackRecognizesExactQuotedConstraintName() {
        UUID orderId = UUID.randomUUID();
        when(paymentRepository.existsByOrderId(orderId)).thenReturn(false);
        SQLException sqlCause = new SQLException(
                "duplicate key value violates unique constraint \"uk_payments_order_id\"", "23505");
        DataIntegrityViolationException persistenceFailure =
                new DataIntegrityViolationException("unique order id", sqlCause);
        when(paymentRepository.saveAndFlush(any(Payment.class))).thenThrow(persistenceFailure);

        assertThrows(DuplicatePaymentException.class, () -> paymentService.createPayment(
                new CreatePaymentRequest(orderId, new BigDecimal("25.00"))));
        verify(paymentProvider, never()).process(any(), any());
    }

    @Test
    void backupConstraintNameIsNotRecognized() {
        assertUnrelatedConstraintIsPreserved("uk_payments_order_id_backup",
                ConstraintViolationException.ConstraintKind.UNIQUE);
    }

    @Test
    void archiveConstraintNameIsNotRecognized() {
        assertUnrelatedConstraintIsPreserved("uk_payments_order_id_archive",
                ConstraintViolationException.ConstraintKind.UNIQUE);
    }

    @Test
    void paymentsPrimaryKeyConstraintIsNotRecognized() {
        assertUnrelatedConstraintIsPreserved("payments_pkey",
                ConstraintViolationException.ConstraintKind.UNIQUE);
    }

    @Test
    void exactNameWithNonUniqueKindIsNotRecognized() {
        UUID orderId = UUID.randomUUID();
        when(paymentRepository.existsByOrderId(orderId)).thenReturn(false);
        SQLException sqlCause = new SQLException(
                "duplicate key value violates unique constraint \"uk_payments_order_id\"", "23505");
        ConstraintViolationException constraintCause = new ConstraintViolationException(
                "could not execute JDBC operation",
                sqlCause,
                "uk_payments_order_id",
                ConstraintViolationException.ConstraintKind.OTHER,
                "payments");
        DataIntegrityViolationException persistenceFailure =
                new DataIntegrityViolationException("primary-key metadata", constraintCause);
        when(paymentRepository.saveAndFlush(any(Payment.class))).thenThrow(persistenceFailure);

        DataIntegrityViolationException thrown = assertThrows(DataIntegrityViolationException.class,
                () -> paymentService.createPayment(new CreatePaymentRequest(orderId, new BigDecimal("25.00"))));

        assertSame(persistenceFailure, thrown);
        verify(paymentProvider, never()).process(any(), any());
    }

    @Test
    void sqlStateWithoutIdentifiableConstraintIsNotRecognized() {
        UUID orderId = UUID.randomUUID();
        when(paymentRepository.existsByOrderId(orderId)).thenReturn(false);
        SQLException sqlCause = new SQLException("duplicate key violation", "23505");
        DataIntegrityViolationException persistenceFailure =
                new DataIntegrityViolationException("unique constraint collision", sqlCause);
        when(paymentRepository.saveAndFlush(any(Payment.class))).thenThrow(persistenceFailure);

        DataIntegrityViolationException thrown = assertThrows(DataIntegrityViolationException.class,
                () -> paymentService.createPayment(new CreatePaymentRequest(orderId, new BigDecimal("25.00"))));

        assertSame(persistenceFailure, thrown);
        verify(paymentProvider, never()).process(any(), any());
    }

    private void assertUnrelatedConstraintIsPreserved(String constraintName,
            ConstraintViolationException.ConstraintKind kind) {
        UUID orderId = UUID.randomUUID();
        when(paymentRepository.existsByOrderId(orderId)).thenReturn(false);
        SQLException sqlCause = new SQLException(
                "duplicate key value violates unique constraint \"" + constraintName + "\"", "23505");
        ConstraintViolationException constraintCause = new ConstraintViolationException(
                "could not execute JDBC insert",
                sqlCause,
                constraintName,
                kind,
                "payments");
        DataIntegrityViolationException persistenceFailure =
                new DataIntegrityViolationException("unrelated unique constraint", constraintCause);
        when(paymentRepository.saveAndFlush(any(Payment.class))).thenThrow(persistenceFailure);

        DataIntegrityViolationException thrown = assertThrows(DataIntegrityViolationException.class,
                () -> paymentService.createPayment(new CreatePaymentRequest(orderId, new BigDecimal("25.00"))));

        assertSame(persistenceFailure, thrown);
        verify(paymentProvider, never()).process(any(), any());
    }

    @Test
    void retrievesPaymentById() {
        Payment payment = new Payment(UUID.randomUUID(), new BigDecimal("25.00"));
        when(paymentRepository.findById(payment.getId())).thenReturn(Optional.of(payment));

        var response = paymentService.getPaymentById(payment.getId());

        assertEquals(payment.getId(), response.id());
        assertEquals(payment.getOrderId(), response.orderId());
    }

    @Test
    void retrievesPaymentByOrderId() {
        Payment payment = new Payment(UUID.randomUUID(), new BigDecimal("25.00"));
        when(paymentRepository.findByOrderId(payment.getOrderId())).thenReturn(Optional.of(payment));

        var response = paymentService.getPaymentByOrderId(payment.getOrderId());

        assertEquals(payment.getOrderId(), response.orderId());
        assertEquals(PaymentStatus.PENDING, response.status());
    }

    @Test
    void missingPaymentLookupsReturnNotFound() {
        UUID id = UUID.randomUUID();
        when(paymentRepository.findById(id)).thenReturn(Optional.empty());
        when(paymentRepository.findByOrderId(id)).thenReturn(Optional.empty());

        assertThrows(PaymentNotFoundException.class, () -> paymentService.getPaymentById(id));
        assertThrows(PaymentNotFoundException.class, () -> paymentService.getPaymentByOrderId(id));
    }
}
