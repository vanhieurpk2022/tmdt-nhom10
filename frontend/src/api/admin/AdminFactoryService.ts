import api, { type ApiResponse } from "../api";
import type { FactoryStatus } from "../../enums/FactoryStatus";

export interface AdminFactorySummary {
    id: number;
    name: string;
    address: string | null;
    representative: string | null;
    phone: string | null;
    ownerName: string | null;
    ownerEmail: string | null;
    avatarUrl: string | null;
    typeFactory: number | null;
    status: FactoryStatus;
    productCount: number;
    orderCount: number;
    createdAt: string | null;
}
export interface AdminFactoryDetail {
    summary: AdminFactorySummary;
    description: string | null;
    identity: string | null;
    bankName: string | null;
    accountNumber: string | null;
    accountHolder: string | null;
    staffCount: number;
    customServiceFee: number | null;
    updatedAt: string | null;
    documents: { label: string; url: string }[];
    nextStatuses: FactoryStatus[];
    history: { id: number; previousStatus: FactoryStatus; status: FactoryStatus; reason: string; changedBy: string; createdAt: string }[];
}
export interface AdminFactoryPage {
    content: AdminFactorySummary[];
    page: number;
    size: number;
    totalElements: number;
    totalPages: number;
    stats: { total: number; active: number; pending: number; unavailable: number };
}
export interface AdminFactoryUpdate {
    name: string;
    address: string;
    phone: string;
    representative: string;
    identity: string;
    description: string;
    typeFactory: number;
    expectedUpdatedAt: string | null;
}
export const AdminFactoryService = {
    async list(params: { page: number; size: number; search: string; status?: FactoryStatus; sort: string }, signal?: AbortSignal) {
        const result = await api.get<ApiResponse<AdminFactoryPage>>("/admin/factories", { params, signal });
        return result.data.data;
    },
    async get(id: number, signal?: AbortSignal) {
        const result = await api.get<ApiResponse<AdminFactoryDetail>>(`/admin/factories/${id}`, { signal });
        return result.data.data;
    },
    async update(id: number, data: AdminFactoryUpdate) {
        const result = await api.put<ApiResponse<AdminFactoryDetail>>(`/admin/factories/${id}`, data);
        return result.data.data;
    },
    async changeStatus(id: number, status: FactoryStatus, expectedStatus: FactoryStatus, reason: string) {
        const result = await api.patch<ApiResponse<AdminFactoryDetail>>(`/admin/factories/${id}/status`, { status, expectedStatus, reason });
        return result.data.data;
    },
};
