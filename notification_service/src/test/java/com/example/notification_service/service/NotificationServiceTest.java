package com.example.notification_service.service;

import com.example.notification_service.dto.OrderEvent;
import com.example.notification_service.dto.PaymentEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

    @Mock
    private EmailService emailService;

    @InjectMocks
    private NotificationService notificationService;

    @Test
    void processOrderCancelled_sendsCancellationEmail() {
        OrderEvent event = new OrderEvent(
                "QM-CAN-1", "kc-user-1", 10L, "alice@example.com",
                "CANCELLED", new BigDecimal("29.99"), null, "ORDER_CANCELLED", LocalDateTime.now()
        );

        notificationService.processOrderCancelled(event);

        verify(emailService).sendEmail(
                eq("alice@example.com"),
                eq("QuickMunch Order Cancelled - QM-CAN-1"),
                contains("QM-CAN-1")
        );
    }

    @Test
    void processOrderStatusUpdated_sendsStatusEmail() {
        OrderEvent event = new OrderEvent(
                "QM-UPD-1", "kc-user-1", 10L, "alice@example.com",
                "PREPARING", new BigDecimal("29.99"), null, "ORDER_STATUS_UPDATED", LocalDateTime.now()
        );

        notificationService.processOrderStatusUpdated(event);

        verify(emailService).sendEmail(
                eq("alice@example.com"),
                eq("QuickMunch Order Update (PREPARING) - QM-UPD-1"),
                contains("PREPARING")
        );
    }

    @Test
    void processPaymentCompleted_sendsReceiptEmail() {
        PaymentEvent event = new PaymentEvent(
                UUID.randomUUID(), 1L, 100L, "QM-PAY-1", "kc-user-1", "alice@example.com",
                "QMP123456", new BigDecimal("450.00"), "BDT", "PAID", "PAYMENT_COMPLETED",
                null, LocalDateTime.now()
        );

        notificationService.processPaymentCompleted(event);

        verify(emailService).sendEmail(
                eq("alice@example.com"),
                eq("QuickMunch Payment Receipt - QM-PAY-1"),
                contains("QMP123456")
        );
    }

    @Test
    void processPaymentFailed_sendsFailureEmailWithReason() {
        PaymentEvent event = new PaymentEvent(
                UUID.randomUUID(), 2L, 100L, "QM-PAY-1", "kc-user-1", "alice@example.com",
                "QMP999999", new BigDecimal("450.00"), "BDT", "FAILED", "PAYMENT_FAILED",
                "Card declined", LocalDateTime.now()
        );

        notificationService.processPaymentFailed(event);

        verify(emailService).sendEmail(
                eq("alice@example.com"),
                eq("QuickMunch Payment Failed - QM-PAY-1"),
                contains("Card declined")
        );
    }

    @Test
    void processPaymentCompleted_skipsGracefullyWhenCustomerEmailIsMissing() {
        PaymentEvent event = new PaymentEvent(
                UUID.randomUUID(), 3L, 100L, "QM-PAY-2", "kc-user-1", null,
                "QMP000001", new BigDecimal("100.00"), "BDT", "PAID", "PAYMENT_COMPLETED",
                null, LocalDateTime.now()
        );

        notificationService.processPaymentCompleted(event);

        verifyNoInteractions(emailService);
    }
}
