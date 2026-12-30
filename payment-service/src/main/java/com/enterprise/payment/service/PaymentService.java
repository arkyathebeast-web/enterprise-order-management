package com.enterprise.payment.service;

import java.sql.SQLException;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.enterprise.payment.dto.CreatePaymentRequest;
import com.enterprise.payment.dto.PaymentResponse;
import com.enterprise.payment.entity.Payment;
import com.enterprise.payment.entity.PaymentStatus;
import com.enterprise.payment.exception.DuplicatePaymentException;
import com.enterprise.payment.exception.InvalidPaymentException;
import com.enterprise.payment.exception.PaymentNotFoundException;
import com.enterprise.payment.provider.PaymentProvider;
import com.enterprise.payment.provider.PaymentProviderResult;
import com.enterprise.payment.repository.PaymentRepository;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PaymentService {

    private static final String ORDER_UNIQUE_CONSTRAINT = "uk_payments_order_id";
    private static final Pattern POSTGRESQL_UNIQUE_CONSTRAINT = Pattern.compile(
            "unique\\s+constraint\\s+\\\"([^\\\"]+)\\\"", Pattern.CASE_INSENSITIVE);

    private final PaymentRepository paymentRepository;
    private final PaymentProvider paymentProvider;

    public PaymentService(PaymentRepository paymentRepository, PaymentProvider paymentProvider) {
        this.paymentRepository = paymentRepository;
        this.paymentProvider = paymentProvider;
    }

    @Transactional
    public PaymentResponse createPayment(CreatePaymentRequest request) {
        if (request == null || request.orderId() == null) {
            throw new InvalidPaymentException("Order ID is required");
        }

        Payment newPayment = newPayment(request);
        if (paymentRepository.existsByOrderId(request.orderId())) {
            throw duplicatePayment();
        }

        Payment payment;
        try {
            payment = paymentRepository.saveAndFlush(newPayment);
        } catch (DataIntegrityViolationException exception) {
            if (isOrderUniqueConstraintViolation(exception)) {
                throw duplicatePayment();
            }
            throw exception;
        }

        PaymentProviderResult result = paymentProvider.process(payment.getOrderId(), payment.getAmount());
        if (result == null) {
            throw new IllegalStateException("Payment provider returned no result");
        }
        payment.complete(result.successful() ? PaymentStatus.SUCCESS : PaymentStatus.FAILED,
                result.providerReference(), result.failureReason());

        return toResponse(paymentRepository.saveAndFlush(payment));
    }

    @Transactional(readOnly = true)
    public PaymentResponse getPaymentById(UUID paymentId) {
        return paymentRepository.findById(paymentId)
                .map(this::toResponse)
                .orElseThrow(() -> new PaymentNotFoundException("Payment not found"));
    }

    @Transactional(readOnly = true)
    public PaymentResponse getPaymentByOrderId(UUID orderId) {
        return paymentRepository.findByOrderId(orderId)
                .map(this::toResponse)
                .orElseThrow(() -> new PaymentNotFoundException("Payment for this order was not found"));
    }

    private Payment newPayment(CreatePaymentRequest request) {
        try {
            return new Payment(request.orderId(), request.amount());
        } catch (IllegalArgumentException exception) {
            throw new InvalidPaymentException(exception.getMessage());
        }
    }

    private DuplicatePaymentException duplicatePayment() {
        return new DuplicatePaymentException("A payment for this order already exists");
    }

    private boolean isOrderUniqueConstraintViolation(DataIntegrityViolationException exception) {
        Throwable current = exception;

        while (current != null) {
            if (current instanceof ConstraintViolationException constraintViolation) {
                if (constraintViolation.getKind()
                        != ConstraintViolationException.ConstraintKind.UNIQUE) {
                    return false;
                }

                if (ORDER_UNIQUE_CONSTRAINT.equals(constraintViolation.getConstraintName())) {
                    return true;
                }
            }

            if (current instanceof SQLException sqlException
                    && "23505".equals(sqlException.getSQLState())
                    && hasExtractedOrderConstraintName(sqlException)) {
                return true;
            }

            current = current.getCause();
        }

        return false;
    }

    private boolean hasExtractedOrderConstraintName(SQLException sqlException) {
        SQLException current = sqlException;
        while (current != null) {
            String message = current.getMessage();
            if (message != null) {
                Matcher matcher = POSTGRESQL_UNIQUE_CONSTRAINT.matcher(message);
                while (matcher.find()) {
                    if (ORDER_UNIQUE_CONSTRAINT.equals(matcher.group(1))) {
                        return true;
                    }
                }
            }

            current = current.getNextException();
        }
        return false;
    }

    private PaymentResponse toResponse(Payment payment) {
        return new PaymentResponse(payment.getId(), payment.getOrderId(), payment.getAmount(), payment.getStatus(),
                payment.getProviderReference(), payment.getFailureReason(), payment.getCreatedAt(),
                payment.getUpdatedAt(), payment.getVersion());
    }
}