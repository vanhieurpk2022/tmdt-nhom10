import api from './api';
import type { ApiResponse } from './api';

export type ReportScope = 'admin' | 'factory';
export type ReportMetric = 'revenue' | 'platformFee' | 'netRevenue' | 'orders' | 'quantity' | 'cashRefunds' | 'payouts';
export type ReportGrouping = 'AUTO' | 'HOUR' | 'DAY' | 'WEEK' | 'MONTH' | 'QUARTER' | 'YEAR';
export interface ReportMetrics {
    grossSales: number; refunds: number; revenue: number; platformFee: number; netRevenue: number;
    discounts: number; quantity: number; orders: number; completedOrders: number; cancelledOrders: number;
    payouts: number; cashRefunds: number;
}
export interface ReportSlice { key: string; label: string; value: number; percentage: number; count: number }
export interface ReportBucket { key: string; label: string; from: string; to: string; metrics: ReportMetrics }
export interface DashboardReport {
    from: string; to: string; previousFrom: string; previousTo: string; groupBy: ReportGrouping;
    timezone: string; generatedAt: string; current: ReportMetrics; previous: ReportMetrics;
    balances: { asOf: string; revenue: number; platformFee: number; netRevenue: number; disbursed: number; pending: number; recoverable: number };
    buckets: ReportBucket[]; breakdowns: Record<string, ReportSlice[]>;
    factories: { id: number; name: string }[]; warnings: string[];
}
export interface ReportEntry {
    id: string; orderId: number | null; code: string; time: string; event: string; status: string; method: string;
    factoryId: number; factory: string; productId: number | null; product: string; cancelReason: string; category: string; productType: string;
    grossSales: number; refunds: number; revenue: number; platformFee: number; netRevenue: number;
    discounts: number; quantity: number; payouts: number; cashRefunds: number;
}
export interface ReportDetails { content: ReportEntry[]; page: number; size: number; totalElements: number; totalPages: number; totals: ReportMetrics }
export interface ReportQuery { from?: string; to?: string; period?: string; groupBy?: ReportGrouping; factoryId?: number }
export interface DetailQuery { metric?: ReportMetric | 'all'; dimension?: string; key?: string; bucket?: string }
const base = (scope: ReportScope) => scope === 'admin' ? '/admin/dashboard/report' : '/manager/dashboard/report';
export const DashboardReportService = {
    report: async (scope: ReportScope, params: ReportQuery, signal?: AbortSignal) =>
        (await api.get<ApiResponse<DashboardReport>>(base(scope), { params, signal, timeout: 30_000 })).data.data,
    details: async (scope: ReportScope, params: ReportQuery & DetailQuery & { page?: number; size?: number }, signal?: AbortSignal) =>
        (await api.get<ApiResponse<ReportDetails>>(base(scope) + '/details', { params, signal, timeout: 30_000 })).data.data,
    exportDetails: async (scope: ReportScope, params: ReportQuery & DetailQuery) =>
        (await api.get<Blob>(base(scope) + '/export', { params, responseType: 'blob', timeout: 30_000 })).data,
};
