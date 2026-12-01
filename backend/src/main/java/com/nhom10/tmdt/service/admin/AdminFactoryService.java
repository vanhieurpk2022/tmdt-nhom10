package com.nhom10.tmdt.service.admin;

import com.nhom10.tmdt.dto.admin.*;
import com.nhom10.tmdt.dto.admin.AdminFactoryResponse.*;
import com.nhom10.tmdt.enums.*;
import com.nhom10.tmdt.model.*;
import com.nhom10.tmdt.repo.*;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.time.Clock;
import java.util.*;

@Service @RequiredArgsConstructor @Transactional(readOnly = true)
public class AdminFactoryService {
    private final FactoryRepository factories;
    private final UserRepository users;
    private final RoleRepository roles;
    private final FactoryStatusHistoryRepository history;
    private final EntityManager entityManager;
    private final Clock clock;

    public Page list(int page, int size, String search, FactoryStatus status, String sort) {
        String keyword = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);
        Specification<Factory> spec = (root,query,cb) -> {
            var matchStatus = status == null ? cb.conjunction() : status == FactoryStatus.ACTIVE
                ? cb.or(cb.isNull(root.get("factoryStatus")),cb.equal(root.get("factoryStatus"),status))
                : cb.equal(root.get("factoryStatus"),status);
            if (keyword.isBlank()) return matchStatus;
            String pattern = "%" + keyword.replace("\\","\\\\").replace("%","\\%").replace("_","\\_") + "%";
            var name = cb.like(cb.lower(root.get("name")),pattern,'\\');
            var address = cb.like(cb.lower(root.get("address")),pattern,'\\');
            var representative = cb.like(cb.lower(root.get("fullNameRepre")),pattern,'\\');
            var phone = cb.like(root.get("shopPhone"),pattern,'\\');
            var owner = query.subquery(Long.class); var user = owner.from(User.class);
            owner.select(user.get("id")).where(cb.equal(user.get("factory"),root),cb.like(cb.lower(user.get("email")),pattern,'\\'));
            return cb.and(matchStatus,cb.or(name,address,representative,phone,cb.exists(owner)));
        };
        Sort sorting = "name".equals(sort) ? Sort.by("name").ascending().and(Sort.by("id")) : Sort.by("createdAt","id").descending();
        var result = factories.findAll(spec,PageRequest.of(Math.max(0,page),Math.max(1,Math.min(size,50)),sorting));
        var ids = result.getContent().stream().map(Factory::getId).toList();
        Map<Long,Long> products = counts("select p.factory.id,count(p.id) from Product p where p.factory.id in :ids group by p.factory.id",ids);
        Map<Long,Long> orders = counts("""
            select coalesce(o.factory.id,p.factory.id),count(distinct o.id) from Order o
            left join o.orderItems i left join i.product p
            where coalesce(o.factory.id,p.factory.id) in :ids group by coalesce(o.factory.id,p.factory.id)
            """,ids);
        return new Page(result.getContent().stream().map(factory -> summary(factory,products.getOrDefault(factory.getId(),0L),
            orders.getOrDefault(factory.getId(),0L))).toList(),result.getNumber(),result.getSize(),result.getTotalElements(),result.getTotalPages(),stats());
    }

    private Map<Long,Long> counts(String jpql, List<Long> ids) {
        if (ids.isEmpty()) return Map.of();
        Map<Long,Long> result = new HashMap<>();
        for (Object[] row : entityManager.createQuery(jpql,Object[].class).setParameter("ids",ids).getResultList()) {
            result.put((Long)row[0],((Number)row[1]).longValue());
        }
        return result;
    }

    private Stats stats() {
        long total = 0, active = 0, pending = 0, unavailable = 0;
        for (Object[] row : factories.countStatuses()) {
            var status = (FactoryStatus)row[0]; long count = ((Number)row[1]).longValue(); total += count;
            if (status == null || status == FactoryStatus.ACTIVE) active += count;
            else if (status == FactoryStatus.PENDING) pending += count;
            else if (status != FactoryStatus.REJECTED) unavailable += count;
        }
        return new Stats(total,active,pending,unavailable);
    }

    public Detail get(Long id) { return detail(find(id)); }

    @Transactional
    public Detail update(Long id, AdminFactoryUpdateRequest request) {
        Factory factory = locked(id);
        if (!Objects.equals(factory.getUpdatedAt(),request.expectedUpdatedAt())) throw conflict("Hồ sơ vừa được thay đổi. Vui lòng tải lại trước khi lưu");
        factory.setName(request.name().trim()); factory.setAddress(request.address().trim()); factory.setShopPhone(clean(request.phone()));
        factory.setFullNameRepre(clean(request.representative())); factory.setIdentity(clean(request.identity()));
        factory.setDescription(clean(request.description())); factory.setTypeFactory(request.typeFactory());
        factories.saveAndFlush(factory);
        return detail(factory);
    }

    @Transactional
    public Detail changeStatus(Long id, AdminFactoryStatusRequest request, String actor) {
        Factory factory = locked(id);
        FactoryStatus current = status(factory);
        if (current != request.expectedStatus()) throw conflict("Trạng thái xưởng đã thay đổi. Vui lòng tải lại danh sách");
        if (!nextStatuses(current).contains(request.status())) throw conflict("Không thể chuyển sang trạng thái xưởng đã chọn");
        String reason = clean(request.reason());
        if (reason == null || reason.length() < 5 || reason.length() > 500) throw bad("Lý do phải có từ 5 đến 500 ký tự");
        // Chỉ cấp quyền khi duyệt thành công; từ chối không được biến người đăng ký thành chủ xưởng.
        if (current == FactoryStatus.PENDING && request.status() == FactoryStatus.ACTIVE) approveOwner(factory);
        factory.setFactoryStatus(request.status());
        factories.saveAndFlush(factory);
        history.save(FactoryStatusHistory.builder().factory(factory).previousStatus(current).status(request.status())
            .reason(reason).changedBy(actor).createdAt(clock.instant()).build());
        // Giữ nguyên trạng thái tài khoản riêng. Quyền đăng nhập/thao tác được kiểm tra theo
        // trạng thái xưởng ở mỗi yêu cầu, nên mở lại xưởng không vô tình mở khóa nhân viên bị cấm.
        return detail(factory);
    }

    private void approveOwner(Factory factory) {
        var candidates = users.findByFactoryIdOrderByIdDesc(factory.getId());
        User owner = candidates.stream().filter(user -> user.getFactoryRole() == FactoryRole.OWNER).findFirst().orElse(null);
        if (owner == null && candidates.size() == 1) owner = candidates.getFirst();
        if (owner == null || owner.getStatus() != UserStatus.ACTIVE) throw conflict("Chưa xác định được tài khoản chủ xưởng đang hoạt động để duyệt hồ sơ");
        Role role = roles.findByName(RoleName.FACTORY.name()).orElseThrow(() -> conflict("Hệ thống chưa cấu hình quyền xưởng"));
        owner.setFactoryRole(FactoryRole.OWNER); owner.getRoles().add(role); users.save(owner);
    }

    public static List<FactoryStatus> nextStatuses(FactoryStatus status) {
        return switch (status) {
            case PENDING -> List.of(FactoryStatus.ACTIVE,FactoryStatus.REJECTED);
            case REJECTED -> List.of(FactoryStatus.PENDING);
            case ACTIVE -> List.of(FactoryStatus.INACTIVE,FactoryStatus.MAINTENANCE,FactoryStatus.SUSPENDED,FactoryStatus.CLOSED);
            case INACTIVE, MAINTENANCE, SUSPENDED -> List.of(FactoryStatus.ACTIVE,FactoryStatus.CLOSED);
            case CLOSED -> List.of(FactoryStatus.ACTIVE);
        };
    }

    private Summary summary(Factory factory, long productCount, long orderCount) {
        var accounts = users.findByFactoryIdOrderByIdDesc(factory.getId());
        User owner = accounts.stream().filter(user -> user.getFactoryRole() == FactoryRole.OWNER).findFirst()
            .orElse(accounts.size() == 1 ? accounts.getFirst() : null);
        String avatar = factory.getFactoryImages() == null ? null : factory.getFactoryImages().stream()
            .filter(FactoryImage::isAvatar).map(FactoryImage::getImageUrl).filter(Objects::nonNull).findFirst().orElse(null);
        return new Summary(factory.getId(),factory.getName(),factory.getAddress(),factory.getFullNameRepre(),factory.getShopPhone(),
            owner == null ? null : owner.getFullname(),owner == null ? null : owner.getEmail(),avatar,factory.getTypeFactory(),status(factory),
            productCount,orderCount,factory.getCreatedAt());
    }

    private Detail detail(Factory factory) {
        var id = factory.getId(); var ids = List.of(id);
        long products = counts("select p.factory.id,count(p.id) from Product p where p.factory.id in :ids group by p.factory.id",ids).getOrDefault(id,0L);
        long orders = counts("""
            select coalesce(o.factory.id,p.factory.id),count(distinct o.id) from Order o
            left join o.orderItems i left join i.product p
            where coalesce(o.factory.id,p.factory.id) in :ids group by coalesce(o.factory.id,p.factory.id)
            """,ids).getOrDefault(id,0L);
        List<Document> documents = new ArrayList<>();
        document(documents,"Giấy phép kinh doanh",factory.getLicenseUrl());
        document(documents,"Giấy phép mỹ phẩm",factory.getCosmeticLicenseUrl());
        document(documents,"Tiêu chuẩn cơ sở",factory.getTccsDocUrl());
        document(documents,"Hóa đơn nguồn gốc",factory.getOriginInvoiceUrl());
        document(documents,"Ủy quyền thương hiệu",factory.getBrandAuthorizationUrl());
        var changes = history.findTop20ByFactoryIdOrderByIdDesc(id).stream().map(change -> new History(change.getId(),change.getPreviousStatus(),
            change.getStatus(),change.getReason(),change.getChangedBy(),change.getCreatedAt())).toList();
        return new Detail(summary(factory,products,orders),factory.getDescription(),factory.getIdentity(),factory.getBankName(),
            factory.getAccountNumber(),factory.getAccountHolder(),users.findByFactoryIdOrderByIdDesc(id).size(),factory.getCustomServiceFee(),
            factory.getUpdatedAt(),List.copyOf(documents),nextStatuses(status(factory)),changes);
    }

    private void document(List<Document> documents, String label, String url) { if (url != null && !url.isBlank()) documents.add(new Document(label,url)); }
    private Factory find(Long id) { return factories.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,"Không tìm thấy xưởng")); }
    private Factory locked(Long id) { return factories.lockById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,"Không tìm thấy xưởng")); }
    private FactoryStatus status(Factory factory) { return factory.getFactoryStatus() == null ? FactoryStatus.ACTIVE : factory.getFactoryStatus(); }
    private static String clean(String value) { return value == null || value.isBlank() ? null : value.trim(); }
    private static ResponseStatusException conflict(String message) { return new ResponseStatusException(HttpStatus.CONFLICT,message); }
    private static ResponseStatusException bad(String message) { return new ResponseStatusException(HttpStatus.BAD_REQUEST,message); }
}
