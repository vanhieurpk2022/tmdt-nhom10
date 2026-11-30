package com.nhom10.tmdt.service.payment;

import com.nhom10.tmdt.model.*;
import com.nhom10.tmdt.repo.PaymentAllocationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import java.util.*;
import static com.nhom10.tmdt.service.payment.VnPayPaymentService.conflict;

@Service @RequiredArgsConstructor
public class PaymentAllocations {
    private final PaymentAllocationRepository allocations;

    public void record(PaymentAttempt attempt, List<Order> orders) {
        if (orders.stream().mapToLong(Order::getPayableAmountVnd).reduce(0L, Math::addExact) != attempt.getAmountVnd())
            throw conflict("Tổng phân bổ thanh toán không khớp");
        allocations.saveAllAndFlush(orders.stream().map(order -> PaymentAllocation.builder().attemptId(attempt.getId())
            .orderId(order.getId()).amountVnd(order.getPayableAmountVnd()).build()).toList());
    }
    public long amount(Order order, PaymentAttempt attempt) {
        if (attempt.getCheckoutGroupId() == null) {
            if (order.getCheckoutGroup() == null && order.getId().equals(attempt.getOrderId())) return attempt.getAmountVnd();
        } else if (order.getCheckoutGroup() != null && attempt.getCheckoutGroupId().equals(order.getCheckoutGroup().getId())) {
            var share = allocations.findByAttemptIdAndOrderId(attempt.getId(), order.getId());
            if (share.isPresent() && share.get().getAmountVnd() > 0
                && Objects.equals(order.getPayableAmountVnd(), share.get().getAmountVnd())) return share.get().getAmountVnd();
        }
        throw conflict("Giao dịch không có khoản thanh toán hợp lệ cho đơn hàng");
    }
    public List<Order> targets(PaymentAttempt attempt, List<Order> members) {
        if (attempt.getCheckoutGroupId() == null) {
            Order order = members.stream().filter(item -> item.getId().equals(attempt.getOrderId())).findFirst().orElseThrow();
            amount(order, attempt);
            if (!Objects.equals(order.getPayableAmountVnd(), attempt.getAmountVnd())) throw conflict("Số tiền đơn hàng không khớp giao dịch");
            return List.of(order);
        }
        var shares = allocations.findByAttemptIdOrderByOrderIdAsc(attempt.getId());
        if (shares.isEmpty() || shares.stream().mapToLong(PaymentAllocation::getAmountVnd).reduce(0L, Math::addExact) != attempt.getAmountVnd())
            throw conflict("Phân bổ giao dịch không khớp tổng thanh toán");
        return shares.stream().map(share -> {
            Order order = members.stream().filter(item -> item.getId().equals(share.getOrderId())).findFirst()
                .orElseThrow(() -> conflict("Đơn hàng không thuộc lượt thanh toán"));
            amount(order, attempt);
            return order;
        }).toList();
    }
    public boolean matches(PaymentAttempt attempt, List<Order> payable) {
        var shares = allocations.findByAttemptIdOrderByOrderIdAsc(attempt.getId());
        if (attempt.getCheckoutGroupId() == null) return payable.size() == 1 && payable.getFirst().getId().equals(attempt.getOrderId());
        return shares.size() == payable.size() && payable.stream().allMatch(order -> shares.stream().anyMatch(share ->
            share.getOrderId().equals(order.getId()) && Objects.equals(order.getPayableAmountVnd(), share.getAmountVnd())));
    }
}
