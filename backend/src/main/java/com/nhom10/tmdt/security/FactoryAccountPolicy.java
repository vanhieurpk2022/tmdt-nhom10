package com.nhom10.tmdt.security;

import com.nhom10.tmdt.enums.FactoryStatus;
import com.nhom10.tmdt.model.Factory;
import com.nhom10.tmdt.model.User;

public final class FactoryAccountPolicy {
    private FactoryAccountPolicy() {}

    public static boolean isPublic(Factory factory) {
        return factory != null && (factory.getFactoryStatus() == null || factory.getFactoryStatus() == FactoryStatus.ACTIVE);
    }

    public static void requireLoginAllowed(User user) {
        // Người đang đăng ký xưởng vẫn được dùng tài khoản khách hàng trong khi chờ duyệt.
        // Admin vẫn cần truy cập trang quản trị để mở khóa xưởng.
        boolean admin = user.getRoles().stream().anyMatch(role -> "ADMIN".equals(role.getName()));
        boolean factoryAccount = user.getFactoryRole() != null || user.getRoles().stream()
                .anyMatch(role -> "FACTORY".equals(role.getName()) || "STAFF".equals(role.getName()));
        if (!admin && factoryAccount) requireWorkspaceAllowed(user.getFactory());
    }

    public static void requireWorkspaceAllowed(Factory factory) {
        if (factory == null) return;
        String message = switch (factory.getFactoryStatus() == null ? FactoryStatus.ACTIVE : factory.getFactoryStatus()) {
            case SUSPENDED -> "Xưởng của bạn đã bị khóa. Vui lòng liên hệ quản trị viên để được hỗ trợ.";
            case CLOSED -> "Xưởng của bạn đã đóng cửa. Vui lòng liên hệ quản trị viên để được hỗ trợ.";
            case PENDING -> "Hồ sơ xưởng đang chờ duyệt. Bạn chưa thể truy cập khu vực quản lý xưởng.";
            case REJECTED -> "Hồ sơ xưởng đã bị từ chối. Vui lòng liên hệ quản trị viên để được hỗ trợ.";
            // Tạm ngừng/bảo trì chỉ dừng nhận đơn mới, vẫn được xử lý các đơn đã đặt.
            case ACTIVE, INACTIVE, MAINTENANCE -> null;
        };
        if (message != null) throw new FactoryAccountBlockedException(message);
    }
}
