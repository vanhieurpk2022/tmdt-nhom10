import { FactoryStatus } from "../enums/FactoryStatus";

export const factoryStatusMeta: Record<FactoryStatus, { label: string; tone: string; action: string }> = {
    ACTIVE: { label: "Đang hoạt động", tone: "success", action: "Mở hoạt động" },
    PENDING: { label: "Chờ duyệt", tone: "warning", action: "Đưa về chờ duyệt" },
    INACTIVE: { label: "Tạm ngừng", tone: "secondary", action: "Tạm ngừng nhận đơn" },
    MAINTENANCE: { label: "Đang bảo trì", tone: "info", action: "Chuyển sang bảo trì" },
    SUSPENDED: { label: "Đình chỉ", tone: "danger", action: "Đình chỉ xưởng" },
    CLOSED: { label: "Đã đóng cửa", tone: "dark", action: "Đóng cửa xưởng" },
    REJECTED: { label: "Đã từ chối", tone: "danger", action: "Từ chối hồ sơ" },
};
