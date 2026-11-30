package com.nhom10.tmdt.service.order;

import com.nhom10.tmdt.model.Order;
import com.nhom10.tmdt.repo.*;
import jakarta.persistence.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;

@Service @RequiredArgsConstructor
public class OrderLocks {
    private final OrderRepository orders;
    private final CheckoutGroupRepository groups;
    private final EntityManager entityManager;

    // Mọi thao tác tiền/kho khóa nhóm trước, rồi khóa các đơn theo id để tránh đảo thứ tự khóa.
    public Order lock(Long id) {
        Order found = orders.findById(id).orElseThrow(OrderLocks::notFound);
        if (found.getCheckoutGroup() == null) {
            Order order = orders.lockById(id).orElseThrow(OrderLocks::notFound);
            entityManager.refresh(order, LockModeType.PESSIMISTIC_WRITE);
            return order;
        }
        var group = groups.lockById(found.getCheckoutGroup().getId()).orElseThrow(OrderLocks::notFound);
        entityManager.refresh(group, LockModeType.PESSIMISTIC_WRITE);
        List<Order> members = orders.lockCheckoutGroup(group.getId());
        members.forEach(order -> entityManager.refresh(order, LockModeType.PESSIMISTIC_WRITE));
        return members.stream().filter(order -> order.getId().equals(id)).findFirst().orElseThrow(OrderLocks::notFound);
    }
    public List<Order> members(Order order) {
        return order.getCheckoutGroup() == null ? List.of(order)
            : orders.findByCheckoutGroupIdOrderByIdAsc(order.getCheckoutGroup().getId());
    }
    private static ResponseStatusException notFound() { return new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy đơn hàng"); }
}
