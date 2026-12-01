package com.nhom10.tmdt.service.payment;

import com.nhom10.tmdt.config.VnPayProperties;
import com.nhom10.tmdt.dto.order.*;
import com.nhom10.tmdt.enums.*;
import com.nhom10.tmdt.model.*;
import com.nhom10.tmdt.repo.*;
import com.nhom10.tmdt.service.imp.OrderService;
import com.nhom10.tmdt.service.order.CheckoutIdentity;
import com.nhom10.tmdt.service.order.OrderLocks;
import lombok.RequiredArgsConstructor;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;

import static com.nhom10.tmdt.service.order.CheckoutIdentity.digest;
import static com.nhom10.tmdt.service.order.CheckoutIdentity.validateKey;

@Service
@RequiredArgsConstructor
public class VnPayPaymentService {
    private final OrderRepository orders;
    private final PaymentAttemptRepository attempts;
    private final PaymentEventRepository events;
    private final UserRepository users;
    private final PaymentRetryKeyRepository retryKeys;
    private final OrderService orderService;
    private final InventoryReservationService inventory;
    private final RefundService refunds;
    private final VnPayGatewayProvider gateways;
    private final VnPayProperties properties;
    private final Clock clock;
    private final EntityManager entityManager;
    private final OrderLocks orderLocks;
    private final PaymentAllocations allocations;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PaymentResponse checkout(String email, CreateOrderRequest request, String key, String ip) {
        CheckoutIdentity identity = CheckoutIdentity.from(key, request);
        if (request.paymentMethod() != PaymentMethod.VNPAY) throw bad("Vui lòng chọn phương thức VNPay");
        users.lockByEmail(email).orElseThrow(VnPayPaymentService::notFound);
        var existing = orders.findByUserEmailAndCheckoutKey(email, key);
        if (existing.isPresent()) {
            Order order = lockOrder(existing.get().getId());
            identity.verify(order);
            // Same checkout key never creates a new attempt, even after payment/expiry.
            PaymentAttempt attempt = history(order).stream()
                    .findFirst().orElseThrow(() -> conflict("Đơn hàng cần được kiểm tra"));
            return response(order, attempt);
        }
        VnPayGateway gateway = gateways.gateway();
        Instant holdUntil = now().plusSeconds(1800);
        Order order = orderService.createVnpayOrder(email, request, key, identity.fingerprint(), holdUntil);
        return response(order, createAttempt(order, ip, gateway));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PaymentResponse retry(String email, Long orderId, String key, String ip) {
        VnPayGateway gateway = gateways.gateway();
        validateKey(key);
        Order order = ownedLocked(email, orderId);
        List<PaymentAttempt> history = history(order);
        if (history.stream().anyMatch(attempt -> "NEEDS_REVIEW".equals(attempt.getStatus()))) {
            throw conflict("Giao dịch đang được đối soát, chưa thể thanh toán lại");
        }
        var previous = retryKeys.findByOrderIdAndRequestKey(order.getId(), key);
        if (previous.isPresent()) return response(order, attempts.findById(previous.get().getAttemptId()).orElseThrow(VnPayPaymentService::notFound));
        if (!payable(order)) throw conflict("Đơn hàng không còn đủ điều kiện thanh toán");
        for (PaymentAttempt attempt : history) {
            if ("INITIATED".equals(attempt.getStatus())) {
                if (attempt.getExpiresAt().isAfter(now()) && allocations.matches(attempt, payableOrders(order))) return retryResponse(order, attempt, key);
                attempt.setStatus("EXPIRED");
                event(order, attempt, "MISSING_IPN", "OPEN", "missing:" + attempt.getId());
            }
        }
        return retryResponse(order, createAttempt(order, ip, gateway), key);
    }

    private PaymentResponse retryResponse(Order order, PaymentAttempt attempt, String key) {
        retryKeys.save(PaymentRetryKey.builder().orderId(order.getId()).requestKey(key).attemptId(attempt.getId()).build());
        return response(order, attempt);
    }

    private PaymentAttempt createAttempt(Order order, String ip, VnPayGateway gateway) {
        List<Order> targets = payableOrders(order);
        if (targets.isEmpty()) throw conflict("Đơn hàng không thể thanh toán");
        long total = targets.stream().mapToLong(Order::getPayableAmountVnd).reduce(0L, Math::addExact);
        Instant created = now();
        Instant holdUntil = targets.stream().map(Order::getReservationExpiresAt).min(Comparator.naturalOrder()).orElseThrow();
        Instant expires = created.plusSeconds(900).isBefore(holdUntil) ? created.plusSeconds(900) : holdUntil;
        String ref = VnPayGateway.newTxnRef();
        String url = gateway.buildPaymentUrl(new VnPayGateway.PaymentRequest(ref, total,
            "Thanh toan don hang " + order.getId(), ip, "vn", null, expires));
        PaymentAttempt attempt = attempts.saveAndFlush(PaymentAttempt.builder().orderId(order.getId())
            .checkoutGroupId(order.getCheckoutGroup() == null ? null : order.getCheckoutGroup().getId())
            .provider("VNPAY").merchantCode(properties.getTmnCode()).txnRef(ref).amountVnd(total)
            .currency("VND").status("INITIATED").createdAt(created).expiresAt(expires).paymentUrl(url).build());
        allocations.record(attempt, targets);
        targets.forEach(target -> target.setPaymentStatus(PaymentStatus.PENDING));
        return attempt;
    }
    /** Called only after protocol validation, or by the audited ADMIN reconciliation endpoint. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public String apply(VnPayGateway.Callback callback) {
        PaymentAttempt found = attempts.findByTxnRef(callback.txnRef()).orElse(null);
        if (found == null) return "01";
        Order order = lockOrder(found.getOrderId()); // Always order before attempt.
        PaymentAttempt attempt = attempts.lockById(found.getId()).orElseThrow(VnPayPaymentService::notFound);
        entityManager.refresh(attempt, LockModeType.PESSIMISTIC_WRITE);
        if (!Objects.equals(order.getId(), attempt.getOrderId())
                || !Objects.equals(attempt.getCheckoutGroupId(), order.getCheckoutGroup() == null ? null : order.getCheckoutGroup().getId())
                || !"VNPAY".equals(attempt.getProvider())
                || !"VND".equals(attempt.getCurrency()) || !callback.merchantCode().equals(attempt.getMerchantCode())
                || !callback.merchantCode().equals(properties.getTmnCode()) || order.getPaymentMethod() != PaymentMethod.VNPAY) return "97";
        List<Order> targets;
        try { targets = allocations.targets(attempt, orderLocks.members(order)); }
        catch (ResponseStatusException | ArithmeticException ex) {
            event(order, attempt, "AMOUNT_MISMATCH", "OPEN", "allocation:" + attempt.getId());
            return "04";
        }
        if (callback.amountVnd() != attempt.getAmountVnd()) {
            event(order, attempt, "AMOUNT_MISMATCH", "OPEN", "amount:" + attempt.getId() + ":" + callback.amountVnd());
            return "04";
        }
        String fingerprint = digest(callback.toString());
        if (fingerprint.equals(attempt.getCallbackFingerprint())) return "02";
        if ("SUCCESS".equals(attempt.getStatus())) {
            event(order, attempt, "CONFLICTING_CALLBACK", "OPEN", "conflict:" + attempt.getId() + ":" + fingerprint);
            return "00"; // Never overwrite a receipt with a later failure or conflicting receipt.
        }
        if (attempt.getCallbackFingerprint() != null) {
            event(order, attempt, "CONFLICTING_CALLBACK", "OPEN", "conflict:" + attempt.getId() + ":" + fingerprint);
        }
        attempt.setCallbackFingerprint(fingerprint);
        attempt.setReceivedAt(now());
        attempt.setResponseCode(callback.responseCode());
        attempt.setProviderTransactionStatus(callback.transactionStatus());
        attempt.setTransactionNo(callback.transactionNo());
        attempt.setBankCode(callback.bankCode());
        attempt.setPayDate(callback.payDate());

        if (callback.successful()) {
            attempt.setStatus("SUCCESS");
            boolean reusedReceipt = attempts.existsByMerchantCodeAndReceiptNoAndIdNot(
                    attempt.getMerchantCode(), callback.transactionNo(), attempt.getId());
            if (reusedReceipt) {
                event(order, attempt, "DUPLICATE_RECEIPT_NUMBER", "OPEN", "receipt:" + attempt.getId());
                // Keep the signed claim, but do not fulfill twice for one provider receipt.
                targets.stream().filter(target -> target.getPaidAttemptId() == null)
                    .forEach(target -> target.setPaymentStatus(PaymentStatus.REFUND_PENDING));
            } else {
                attempt.setReceiptNo(callback.transactionNo());
                for (Order target : targets) {
                    if (target.getPaidAttemptId() != null) {
                        event(target, attempt, "OVERPAYMENT", "OPEN", "overpaid:" + attempt.getId() + ":" + target.getId());
                        refunds.enqueue(target, attempt, "Hoàn khoản thanh toán thu dư", "SYSTEM");
                    } else if (!orderPayable(target)) {
                        target.setPaymentStatus(PaymentStatus.REFUND_PENDING);
                        event(target, attempt, "LATE_PAYMENT", "OPEN", "late:" + attempt.getId() + ":" + target.getId());
                        refunds.enqueue(target, attempt, "Hoàn khoản thanh toán đến muộn", "SYSTEM");
                    } else {
                        target.setPaidAttemptId(attempt.getId());
                        target.setPaymentStatus(PaymentStatus.PAID);
                        target.setStatus(OrderStatus.PENDING);
                        target.setStockHeld(false);
                        event(target, attempt, "ORDER_PAID", "RECORDED", "paid:" + target.getId());
                    }
                }
            }
        } else if (callback.failed()) {
            attempt.setStatus("FAILED");
            for (Order target : targets) if (target.getPaidAttemptId() == null && target.getPaymentStatus() != PaymentStatus.REFUND_PENDING
                    && target.getStatus() == OrderStatus.PENDING_PAYMENT
                    && attempts.findByOrderIdOrderByIdDesc(target.getId()).stream().noneMatch(a ->
                    !a.getId().equals(attempt.getId()) && ("SUCCESS".equals(a.getStatus())
                    || "NEEDS_REVIEW".equals(a.getStatus()) || ("INITIATED".equals(a.getStatus()) && a.getExpiresAt().isAfter(now()))))) {
                target.setPaymentStatus(PaymentStatus.FAILED);
            }
        } else {
            attempt.setStatus("NEEDS_REVIEW");
            event(order, attempt, "UNKNOWN_RESULT", "OPEN", "unknown:" + attempt.getId());
        }
        return "00"; // Spring commits before the controller can acknowledge.
    }

    @Transactional(readOnly = true)
    public PaymentStatusResponse status(String email, Long orderId, String ref) {
        PaymentAttempt requested = ref == null ? null : attempts.findByTxnRef(ref).orElseThrow(VnPayPaymentService::notFound);
        Order order = orders.findByIdAndUserEmail(requested == null ? orderId : requested.getOrderId(), email)
            .orElseThrow(VnPayPaymentService::notFound);
        List<Order> members = orderLocks.members(order);
        Order anchor = members.getFirst();
        List<PaymentAttempt> list = history(anchor);
        PaymentAttempt current = requested != null ? requested : list.isEmpty() ? null : list.getFirst();
        boolean unknown = list.stream().anyMatch(attempt -> "NEEDS_REVIEW".equals(attempt.getStatus()));
        PaymentStatus paymentStatus = order.getCheckoutGroup() == null ? order.getPaymentStatus() : groupPaymentStatus(members);
        OrderStatus orderStatus = order.getCheckoutGroup() == null ? order.getStatus()
            : members.stream().allMatch(item -> item.getStatus() == OrderStatus.CANCELLED) ? OrderStatus.CANCELLED
            : members.stream().anyMatch(item -> item.getStatus() == OrderStatus.PENDING_PAYMENT) ? OrderStatus.PENDING_PAYMENT : OrderStatus.PENDING;
        long amount = current == null ? VndMoney.exact(order.getTotalPrice()) : current.getAmountVnd();
        return new PaymentStatusResponse(anchor.getId(), orderStatus, paymentStatus, current == null ? null : current.getStatus(),
            payable(anchor) && !unknown, unknown || members.stream().anyMatch(item -> item.getPaymentStatus() == PaymentStatus.REFUND_PENDING),
            anchor.getReservationExpiresAt(), current == null ? null : current.getTxnRef(),
            anchor.getCheckoutGroup() == null ? null : anchor.getCheckoutGroup().getId(), amount);
    }
    private PaymentStatus groupPaymentStatus(List<Order> members) {
        if (members.stream().anyMatch(item -> item.getPaymentStatus() == PaymentStatus.PAID && item.getStatus() != OrderStatus.CANCELLED)) return PaymentStatus.PAID;
        if (members.stream().anyMatch(item -> item.getPaymentStatus() == PaymentStatus.REFUND_PENDING)) return PaymentStatus.REFUND_PENDING;
        var pending = members.stream().filter(item -> item.getStatus() == OrderStatus.PENDING_PAYMENT).toList();
        if (!pending.isEmpty()) return pending.stream().allMatch(item -> item.getPaymentStatus() == PaymentStatus.FAILED) ? PaymentStatus.FAILED : PaymentStatus.PENDING;
        if (members.stream().anyMatch(item -> item.getPaymentStatus() == PaymentStatus.REFUNDED)) return PaymentStatus.REFUNDED;
        return PaymentStatus.PENDING;
    }
    @Transactional(readOnly = true)
    public PaymentResponse recoverCheckout(String email, String key) {
        validateKey(key);
        Order order = orders.findByUserEmailAndCheckoutKey(email, key).orElseThrow(VnPayPaymentService::notFound);
        PaymentAttempt attempt = history(order).stream()
                .findFirst().orElseThrow(VnPayPaymentService::notFound);
        return response(order, attempt);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void expireOrder(Long id) {
        Order order = lockOrder(id);
        if (order.getStatus() != OrderStatus.PENDING_PAYMENT || order.getPaidAttemptId() != null
                || order.getReservationExpiresAt() == null || order.getReservationExpiresAt().isAfter(now())) return;
        List<PaymentAttempt> list = attempts.findByOrderIdOrderByIdDesc(id);
        // Unknown money outcome: preserve stock for an operator, never silently ship or release.
        if (list.stream().anyMatch(a -> "NEEDS_REVIEW".equals(a.getStatus()))) return;
        inventory.release(order);
        order.setStatus(OrderStatus.CANCELLED);
        order.setCancelledAt(now());
        order.setCancelledBy("SYSTEM");
        order.setCancellationNote("Hết thời hạn thanh toán");
        for (PaymentAttempt attempt : list) {
            if ("INITIATED".equals(attempt.getStatus())) {
                attempt.setStatus("EXPIRED");
                event(order, attempt, "MISSING_IPN", "OPEN", "missing:" + attempt.getId());
            }
        }
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void expireAttempt(Long id) {
        PaymentAttempt found = attempts.findById(id).orElseThrow(VnPayPaymentService::notFound);
        Order order = lockOrder(found.getOrderId());
        PaymentAttempt attempt = attempts.lockById(id).orElseThrow(VnPayPaymentService::notFound);
        entityManager.refresh(attempt, LockModeType.PESSIMISTIC_WRITE);
        if ("INITIATED".equals(attempt.getStatus()) && !attempt.getExpiresAt().isAfter(now())) {
            attempt.setStatus("EXPIRED");
            event(order, attempt, "MISSING_IPN", "OPEN", "missing:" + attempt.getId());
        }
    }

    void event(Order order, PaymentAttempt attempt, String type, String status, String key) {
        if (events.findLockedByEventKey(key).isEmpty()) events.save(PaymentEvent.builder().eventKey(key).orderId(order.getId())
                .attemptId(attempt == null ? null : attempt.getId()).type(type).status(status).createdAt(now()).build());
    }

    private PaymentResponse response(Order order, PaymentAttempt attempt) {
        boolean unknown = history(order).stream()
                .anyMatch(item -> "NEEDS_REVIEW".equals(item.getStatus()));
        String url = payable(order) && "INITIATED".equals(attempt.getStatus()) && attempt.getExpiresAt().isAfter(now())
                && !unknown && allocations.matches(attempt, payableOrders(order))
                ? attempt.getPaymentUrl() : null;
        return new PaymentResponse(orderService.response(order), attempt.getTxnRef(), url, attempt.getExpiresAt(),
            order.getCheckoutGroup() == null ? null : orderService.getCheckout(order.getUser().getEmail(), order.getCheckoutGroup().getId()));
    }
    private boolean payable(Order order) {
        return !payableOrders(order).isEmpty();
    }
    private List<Order> payableOrders(Order order) { return orderLocks.members(order).stream().filter(this::orderPayable).toList(); }
    private List<PaymentAttempt> history(Order order) {
        return order.getCheckoutGroup() == null ? attempts.findByOrderIdOrderByIdDesc(order.getId())
            : attempts.findByCheckoutGroupIdOrderByIdDesc(order.getCheckoutGroup().getId());
    }
    private boolean orderPayable(Order order) {
        return order.getPaymentMethod() == PaymentMethod.VNPAY && order.getStatus() == OrderStatus.PENDING_PAYMENT
                && order.getPaidAttemptId() == null && order.getPaymentStatus() != PaymentStatus.REFUND_PENDING
                && order.isStockHeld() && order.getStockRestoredAt() == null
                && order.getReservationExpiresAt() != null && order.getReservationExpiresAt().isAfter(now());
    }
    private Order lockOrder(Long id) {
        return orderLocks.lock(id);
    }
    private Order ownedLocked(String email, Long id) {
        Order order = lockOrder(id);
        if (!email.equals(order.getUser().getEmail())) throw notFound();
        return orderLocks.members(order).getFirst();
    }
    private Instant now() { return clock.instant().truncatedTo(ChronoUnit.SECONDS); }
    static ResponseStatusException notFound() { return new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy giao dịch/đơn hàng"); }
    static ResponseStatusException conflict(String message) { return new ResponseStatusException(HttpStatus.CONFLICT, message); }
    static ResponseStatusException bad(String message) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, message); }
}
