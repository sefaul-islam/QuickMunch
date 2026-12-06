package com.example.notification_service.service;

import com.example.notification_service.dto.DeliveryAddressDTO;
import com.example.notification_service.dto.OrderEvent;
import com.example.notification_service.dto.PaymentEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Service
@Slf4j
public class NotificationService {

    private final EmailService emailService;

    public NotificationService(EmailService emailService) {
        this.emailService = emailService;
    }

    public void processOrderCreated(OrderEvent event) {
        log.info("=== NEW ORDER NOTIFICATION === order={} user={}", event.orderNumber(), event.userId());
        if (isBlank(event.email())) {
            log.warn("Skipping ORDER_CREATED email for order {}: recipient email is missing", event.orderNumber());
            return;
        }

        String subject = "QuickMunch Order Placed - " + event.orderNumber();
        DeliveryAddressDTO address = event.deliveryAddress();

        String deliverySection = address == null ? "" : """

                Delivery Details
                ----------------
                Recipient: %s
                Phone Number: %s
                Street: %s
                City: %s
                Postal Code: %s
                """.formatted(
                nullSafe(address.recipientName()),
                nullSafe(address.recipientPhoneNumber()),
                nullSafe(address.street()),
                nullSafe(address.city()),
                nullSafe(address.postalCode())
        );

        String body = """
                Hello,

                Thank you for ordering from QuickMunch!

                Your order has been successfully created.

                Order Details
                -------------
                Order Number: %s
                Restaurant ID: %s
                Status: %s
                Total Amount: %s
                %s
                We will notify you when your order status changes.

                Thank you for using QuickMunch!

                QuickMunch Team
                """.formatted(
                event.orderNumber(),
                event.restaurantId(),
                event.status(),
                event.totalAmount(),
                deliverySection
        );

        emailService.sendEmail(event.email(), subject, body);
    }

    public void processOrderStatusUpdated(OrderEvent event) {
        log.info("=== ORDER STATUS UPDATE NOTIFICATION === order={} status={}", event.orderNumber(), event.status());
        if (isBlank(event.email())) {
            log.warn("Skipping ORDER_STATUS_UPDATED email for order {}: recipient email is missing", event.orderNumber());
            return;
        }

        String subject = "QuickMunch Order Update (" + event.status() + ") - " + event.orderNumber();
        String body = """
                Hello,

                Your QuickMunch order status has been updated.

                Order Details
                -------------
                Order Number: %s
                New Status: %s
                Total Amount: %s

                Thank you for ordering with QuickMunch!

                QuickMunch Team
                """.formatted(
                event.orderNumber(),
                event.status(),
                event.totalAmount()
        );

        emailService.sendEmail(event.email(), subject, body);
    }

    public void processOrderCancelled(OrderEvent event) {
        log.info("=== ORDER CANCELLED NOTIFICATION === order={} user={}", event.orderNumber(), event.userId());
        if (isBlank(event.email())) {
            log.warn("Skipping ORDER_CANCELLED email for order {}: recipient email is missing", event.orderNumber());
            return;
        }

        String subject = "QuickMunch Order Cancelled - " + event.orderNumber();
        String body = """
                Hello,

                Your QuickMunch order has been cancelled.

                Order Details
                -------------
                Order Number: %s
                Restaurant ID: %s
                Order Amount: %s

                If you already completed an online payment for this order, please contact support if a refund is required.

                QuickMunch Team
                """.formatted(
                event.orderNumber(),
                event.restaurantId(),
                event.totalAmount()
        );

        emailService.sendEmail(event.email(), subject, body);
    }

    public void processPaymentCompleted(PaymentEvent event) {
        log.info("=== PAYMENT COMPLETED NOTIFICATION === order={} tranId={} amount={} {}",
                event.orderNumber(), event.tranId(), event.amount(), event.currency());
        if (isBlank(event.customerEmail())) {
            log.warn("Skipping PAYMENT_COMPLETED email for order {} (tranId={}): customerEmail is missing",
                    event.orderNumber(), event.tranId());
            return;
        }

        String subject = "QuickMunch Payment Receipt - " + event.orderNumber();
        String body = """
                Hello,

                Your online payment has been verified and completed!

                Payment Receipt
                ---------------
                Order Number: %s
                Transaction ID: %s
                Amount Paid: %s %s
                Status: %s

                Thank you for ordering with QuickMunch!

                QuickMunch Team
                """.formatted(
                event.orderNumber(),
                event.tranId(),
                event.amount(),
                nullSafe(event.currency()),
                event.status()
        );

        emailService.sendEmail(event.customerEmail(), subject, body);
    }

    public void processPaymentFailed(PaymentEvent event) {
        log.info("=== PAYMENT FAILED NOTIFICATION === order={} tranId={} reason={}",
                event.orderNumber(), event.tranId(), event.failureReason());
        if (isBlank(event.customerEmail())) {
            log.warn("Skipping PAYMENT_FAILED email for order {} (tranId={}): customerEmail is missing",
                    event.orderNumber(), event.tranId());
            return;
        }

        String reason = isBlank(event.failureReason()) ? "Payment was not completed by the gateway" : event.failureReason();
        String subject = "QuickMunch Payment Failed - " + event.orderNumber();
        String body = """
                Hello,

                We could not complete your payment for order %s.

                Payment Details
                ---------------
                Order Number: %s
                Transaction ID: %s
                Amount: %s %s
                Reason: %s

                You can retry payment anytime from your QuickMunch customer dashboard.

                QuickMunch Team
                """.formatted(
                event.orderNumber(),
                event.orderNumber(),
                event.tranId(),
                event.amount(),
                nullSafe(event.currency()),
                reason
        );

        emailService.sendEmail(event.customerEmail(), subject, body);
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private String nullSafe(String value) {
        return value == null ? "" : value;
    }
}
