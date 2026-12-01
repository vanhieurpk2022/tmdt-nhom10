import { useEffect, useMemo, useState } from 'react';
import { BarChart, Bar, CartesianGrid, XAxis, YAxis, Tooltip, ResponsiveContainer, PieChart, Pie, Cell } from 'recharts';
import { DashboardReportService, type DashboardReport, type DetailQuery, type ReportDetails, type ReportGrouping, type ReportMetric, type ReportQuery, type ReportScope, type ReportSlice } from '../../../api/DashboardReportService';
import { DateRangeFilter } from './DateRangeFilter';
import { formatDisplayDate, parseLocalDate, resolvePresetRange, type DateRangeValue } from '../../../utils/dateRanges';
import { formatVnd } from '../../format/FormatMoney';
import { OrderStatusBadge } from '../../../utils/orderBadges';
import type { OrderStatus } from '../../../enums/OrderStatus';
import { cancelReasonLabels } from '../../../data/orderDetailsData';
import { toApiError } from '../../../utils/apiError';
import { downloadReportCsv, downloadReportBlob } from '../../../utils/reportCsv';
import AdminDialog from '../AdminDialog';
import '../../../css/pages/admin/analytics.css';

const metricLabels: Record<ReportMetric, string> = { revenue: 'Tiền hàng sau hoàn', platformFee: 'Phí sàn', netRevenue: 'Xưởng được hưởng', orders: 'Đơn phát sinh', quantity: 'Chai hoàn tất', cashRefunds: 'Tiền đã hoàn khách', payouts: 'Giải ngân trong kỳ' };
const groupingLabels: Record<ReportGrouping, string> = { AUTO: 'Tự động', HOUR: 'Giờ', DAY: 'Ngày', WEEK: 'Tuần', MONTH: 'Tháng', QUARTER: 'Quý', YEAR: 'Năm' };
const eventLabels: Record<string, string> = { ORDER: 'Đặt hàng', REVENUE: 'Hoàn tất', REFUND: 'Hoàn tiền', PAYOUT: 'Giải ngân' };
const colors = ['#e11d48', '#2563eb', '#059669', '#d97706', '#7c3aed', '#0891b2', '#64748b'];
const isMoney = (metric: ReportMetric) => !['orders', 'quantity'].includes(metric);
const short = (value: number) => {
    const absolute = Math.abs(value), divisor = absolute >= 1e9 ? 1e9 : absolute >= 1e6 ? 1e6 : absolute >= 1e3 ? 1e3 : 1;
    return (value / divisor).toLocaleString('vi-VN', { maximumFractionDigits: 1 }) + (divisor === 1e9 ? ' tỷ' : divisor === 1e6 ? ' tr' : divisor === 1e3 ? ' nghìn' : '');
};
const label = (slice: ReportSlice) => OrderStatusBadge[slice.key as OrderStatus]?.label ?? cancelReasonLabels[slice.key as keyof typeof cancelReasonLabels] ?? (slice.key === 'UNSPECIFIED' ? 'Chưa ghi lý do' : slice.key === 'VNPAY' ? 'VNPay' : slice.key === 'COD' ? 'COD' : slice.label);
const color = (slice: ReportSlice) => ({ DELIVERED: '#059669', CANCELLED: '#e11d48', PENDING: '#d97706', PENDING_PAYMENT: '#94a3b8', PROCESSING: '#2563eb', CONFIRMED: '#0891b2', SHIPPED: '#7c3aed', DELIVERING: '#0891b2', REFUNDED: '#64748b', RETURNED: '#475569', NORMAL: '#2563eb', CUSTOM: '#7c3aed', COD: '#059669', VNPAY: '#2563eb' } as Record<string, string>)[slice.key] ?? colors[Array.from(slice.key).reduce((s, c) => s + c.charCodeAt(0), 0) % colors.length];
const errorText = (error: unknown) => toApiError(error).response?.data?.message || 'Không tải được báo cáo. Vui lòng thử lại.';

function change(current: number, previous: number) {
    if (previous === 0) return current === 0 ? 'Không đổi so với kỳ trước' : 'Phát sinh mới trong kỳ';
    const delta = (current - previous) / Math.abs(previous) * 100;
    return `${delta > 0 ? '+' : ''}${delta.toLocaleString('vi-VN', { maximumFractionDigits: 1 })}% so với kỳ trước`;
}

export default function DashboardAnalytics({ scope, refreshVersion = 0 }: { scope: ReportScope; refreshVersion?: number }) {
    const [range, setRange] = useState<DateRangeValue>(() => resolvePresetRange('30days'));
    const [groupBy, setGroupBy] = useState<ReportGrouping>('AUTO');
    const [factoryId, setFactoryId] = useState<number | undefined>();
    const [factoryOptions, setFactoryOptions] = useState<{ id: number; name: string }[]>([]);
    const [version, setVersion] = useState(0);
    const [report, setReport] = useState<DashboardReport | null>(null);
    const [loading, setLoading] = useState(false);
    const [error, setError] = useState('');
    const [metric, setMetric] = useState<ReportMetric>(scope === 'admin' ? 'platformFee' : 'netRevenue');
    const [composition, setComposition] = useState('productType');
    const [detail, setDetail] = useState<(DetailQuery & { title: string }) | null>(null);
    const [page, setPage] = useState(0);
    const [details, setDetails] = useState<ReportDetails | null>(null);
    const [detailLoading, setDetailLoading] = useState(false);
    const [detailError, setDetailError] = useState('');
    const [exporting, setExporting] = useState(false);
    const [showAllRanks, setShowAllRanks] = useState(false);
    const query = useMemo<ReportQuery>(() => ({ ...(range.preset === 'all' ? { period: 'all' } : { from: range.fromDate, to: range.toDate }), groupBy, factoryId }), [range, groupBy, factoryId]);
    const from = parseLocalDate(range.fromDate), to = parseLocalDate(range.toDate);
    const valid = range.preset === 'all' || !!(from && to && from <= to && to <= new Date());

    useEffect(() => {
        const controller = new AbortController();
        async function load() {
            setLoading(true); setReport(null); setError('');
            if (!valid) { setError('Chọn đủ ngày hợp lệ, ngày kết thúc không sau hôm nay.'); setLoading(false); return; }
            try {
                const data = await DashboardReportService.report(scope, query, controller.signal);
                if (!controller.signal.aborted) { setReport(data); if (data.factories.length) setFactoryOptions(data.factories); }
            } catch (e) { if (!controller.signal.aborted) setError(errorText(e)); }
            finally { if (!controller.signal.aborted) setLoading(false); }
        }
        void load(); return () => controller.abort();
    }, [scope, query, version, refreshVersion, valid]);

    useEffect(() => {
        if (!detail) return;
        const controller = new AbortController();
        async function load() {
            setDetailLoading(true); setDetails(null); setDetailError('');
            try {
                const data = await DashboardReportService.details(scope, { ...query, ...detail, page, size: 20 }, controller.signal);
                if (!controller.signal.aborted) setDetails(data);
            } catch (e) { if (!controller.signal.aborted) setDetailError(errorText(e)); }
            finally { if (!controller.signal.aborted) setDetailLoading(false); }
        }
        void load(); return () => controller.abort();
    }, [detail, page, query, scope]);

    const open = (selection: DetailQuery & { title: string }) => { setPage(0); setDetail(selection); };
    const exportSummary = () => {
        if (!report) return;
        downloadReportCsv(`bao-cao-${scope}-${report.from}-${report.to}.csv`, [
            ['Báo cáo doanh thu', formatDisplayDate(report.from), formatDisplayDate(report.to)],
            ['Múi giờ', report.timezone], ['Phạm vi', scope === 'factory' ? 'Xưởng đang đăng nhập' : factoryOptions.find(f => f.id === factoryId)?.name ?? 'Toàn sàn'],
            ['Cách tính', 'Tiền hàng sau giảm giá, không gồm vận chuyển. Doanh thu theo ngày hoàn tất; hoàn thành công giảm doanh thu ở kỳ xử lý.'],
            ['Mốc thời gian', 'Từ ngày', 'Đến ngày', 'Đơn phát sinh', 'Đơn hoàn tất', 'Chai hoàn tất', 'Tiền hàng hoàn tất trước hoàn', 'Điều chỉnh hoàn hàng', 'Tiền hàng sau hoàn', 'Phí sàn', 'Xưởng được hưởng', 'Hoàn khách gồm vận chuyển', 'Giải ngân'],
            ...report.buckets.map(b => [b.label, b.from, b.to, b.metrics.orders, b.metrics.completedOrders, b.metrics.quantity, b.metrics.grossSales, b.metrics.refunds, b.metrics.revenue, b.metrics.platformFee, b.metrics.netRevenue, b.metrics.cashRefunds, b.metrics.payouts]),
            ['TỔNG KỲ', '', '', report.current.orders, report.current.completedOrders, report.current.quantity, report.current.grossSales, report.current.refunds, report.current.revenue, report.current.platformFee, report.current.netRevenue, report.current.cashRefunds, report.current.payouts],
            ['Số dư đến', report.balances.asOf], ['Đã giải ngân lũy kế', report.balances.disbursed], ['Còn phải giải ngân', report.balances.pending], ['Cần thu hồi/đối soát', report.balances.recoverable],
            ...report.warnings.map(w => ['Lưu ý dữ liệu', w]),
        ]);
    };
    const exportDetails = async () => {
        if (!detail) return;
        setExporting(true); setDetailError('');
        try {
            const blob = await DashboardReportService.exportDetails(scope, { ...query, ...detail });
            downloadReportBlob(`chi-tiet-${scope}-${report?.from}-${report?.to}.csv`, blob);
        } catch (e) { setDetailError(errorText(e)); }
        finally { setExporting(false); }
    };
    const cardMetrics: ReportMetric[] = ['revenue', 'platformFee', 'netRevenue', 'orders', 'quantity', 'cashRefunds'];
    const chartRows = report?.buckets.map(b => ({ ...b, ...b.metrics })) ?? [];
    const axisDateLabel = (value: string) => {
        if (!report || !['DAY', 'WEEK'].includes(report.groupBy)) return value;
        return report.from.slice(0, 4) === report.to.slice(0, 4)
            ? value.slice(0, 5)
            : `${value.slice(0, 6)}${value.slice(-2)}`;
    };
    const chartColumnWidth = Math.max(42, ...chartRows.map(row => axisDateLabel(row.label).length * 6 + 12));
    const rankDimension = scope === 'admin' ? 'factory' : 'product';
    const ranking = report?.breakdowns[rankDimension] ?? [];
    const countComposition = ['method', 'cancelReason'].includes(composition);
    const compositionTitle = composition === 'method' ? 'Phương thức thanh toán' : composition === 'cancelReason' ? 'Nguyên nhân hủy đơn' : 'Tiền hàng hoàn tất';

    return <section className="dashboard-analytics" data-scope={scope} aria-label="Báo cáo doanh thu và vận hành">
        <div className="analytics-toolbar">
            <div><h2>Doanh thu & đối soát</h2><p>Cùng một kỳ xem cho các chỉ số và biểu đồ · Giờ Việt Nam</p></div>
            <div className="analytics-actions"><button className="btn btn-outline-secondary" disabled={loading} onClick={() => setVersion(v => v + 1)}>Làm mới</button><button className="btn btn-outline-danger" disabled={!report || loading} onClick={exportSummary}>Xuất báo cáo CSV</button></div>
        </div>
        <div className="analytics-filters">
            <DateRangeFilter idPrefix={`report-${scope}`} value={range} onChange={setRange} isLoading={loading} />
            <div className="analytics-selects"><label>Chia theo<select className="form-select" value={groupBy} onChange={e => setGroupBy(e.target.value as ReportGrouping)}>{Object.entries(groupingLabels).map(([key, name]) => <option key={key} value={key}>{name}</option>)}</select></label>
                {scope === 'admin' && <label>Xưởng sản xuất<select className="form-select" value={factoryId ?? ''} onChange={e => setFactoryId(e.target.value ? Number(e.target.value) : undefined)}><option value="">Toàn sàn</option>{factoryOptions.map(f => <option key={f.id} value={f.id}>{f.name}</option>)}</select></label>}</div>
        </div>
        {loading && <div className="analytics-state" role="status"><span className="spinner-border spinner-border-sm me-2" />Đang tải báo cáo…</div>}
        {error && <div className="alert alert-danger" role="alert">{error} <button className="btn btn-sm btn-outline-danger ms-2" onClick={() => setVersion(v => v + 1)}>Thử lại</button></div>}
        {report && !loading && <>
            <div className="analytics-period"><strong>{formatDisplayDate(report.from)} – {formatDisplayDate(report.to)}</strong><span>Mỗi cột: {groupingLabels[report.groupBy].toLowerCase()} · So sánh: {formatDisplayDate(report.previousFrom)} – {formatDisplayDate(report.previousTo)}</span></div>
            <div className="analytics-kpis">{cardMetrics.map(key => <button key={key} className={`analytics-kpi ${key === metric ? 'selected' : ''}`} onClick={() => { setMetric(key); open({ metric: key, title: metricLabels[key] }); }}><span>{metricLabels[key]}</span><strong>{isMoney(key) ? formatVnd(report.current[key]) : report.current[key].toLocaleString('vi-VN')}</strong><small>{change(report.current[key], report.previous[key])}</small></button>)}</div>
            <div className="analytics-balances"><div><strong>Số dư đến {formatDisplayDate(report.balances.asOf)}</strong><small>Lũy kế đến cuối ngày, gồm các kỳ trước</small></div><dl><div><dt>Đã giải ngân</dt><dd>{formatVnd(report.balances.disbursed)}</dd></div><div><dt>Còn phải giải ngân</dt><dd>{formatVnd(report.balances.pending)}</dd></div>{report.balances.recoverable > 0 && <div><dt>Cần thu hồi / đối soát</dt><dd className="text-danger">{formatVnd(report.balances.recoverable)}</dd></div>}</dl><button className="btn btn-light border" onClick={() => open({ metric: 'payouts', title: 'Giải ngân trong kỳ' })}>Trong kỳ: {formatVnd(report.current.payouts)}</button></div>
            <div className="analytics-chart-card">
                <div className="analytics-card-heading"><div><h3>Xu hướng theo thời gian</h3><p>{formatDisplayDate(report.from)} – {formatDisplayDate(report.to)} · Mỗi cột: {groupingLabels[report.groupBy].toLowerCase()} · Bấm cột để xem chi tiết.</p></div><select className="form-select" aria-label="Chỉ số biểu đồ" value={metric} onChange={e => setMetric(e.target.value as ReportMetric)}>{(Object.keys(metricLabels) as ReportMetric[]).map(key => <option key={key} value={key}>{metricLabels[key]}</option>)}</select></div>
                <div className="analytics-chart-scroll"><div style={{ minWidth: Math.max(500, chartRows.length * chartColumnWidth + 100), height: 280 }}><ResponsiveContainer width="100%" height="100%"><BarChart data={chartRows} margin={{ top: 12, right: 20, bottom: 8, left: 12 }} onClick={state => { const index = Number(state.activeTooltipIndex); if (state.activeTooltipIndex != null && chartRows[index]) open({ metric, bucket: chartRows[index].key, title: `${metricLabels[metric]} · ${chartRows[index].label}` }); }}>
                    <CartesianGrid strokeDasharray="3 3" vertical={false} stroke="#e2e8f0" /><XAxis dataKey="label" tick={{ fontSize: 11 }} tickFormatter={axisDateLabel} interval={0} axisLine={false} tickLine={false} /><YAxis allowDecimals={isMoney(metric)} tickFormatter={short} width={70} tick={{ fontSize: 11 }} axisLine={false} tickLine={false} /><Tooltip formatter={value => [isMoney(metric) ? formatVnd(Number(value)) : Number(value).toLocaleString('vi-VN'), metricLabels[metric]]} /><Bar dataKey={metric} name={metricLabels[metric]} fill={scope === 'admin' ? '#e11d48' : '#168157'} maxBarSize={40} radius={[4, 4, 0, 0]} isAnimationActive={false} cursor="pointer" />
                </BarChart></ResponsiveContainer></div></div>
                {!chartRows.some(b => b[metric] !== 0) && <p className="analytics-empty">Chưa có phát sinh cho chỉ số này trong kỳ.</p>}
                <details className="analytics-data"><summary>Xem bảng số liệu</summary><div className="table-responsive"><table className="table table-sm"><thead><tr><th>Mốc thời gian</th><th>{metricLabels[metric]}</th><th /></tr></thead><tbody>{chartRows.map(b => <tr key={b.key}><td>{b.label}</td><td>{isMoney(metric) ? formatVnd(b[metric]) : b[metric]}</td><td><button className="btn btn-sm btn-link" onClick={() => open({ metric, bucket: b.key, title: `${metricLabels[metric]} · ${b.label}` })}>Xem chi tiết</button></td></tr>)}</tbody></table></div></details>
            </div>
            <div className="analytics-compositions">
                <Composition title="Trạng thái đơn phát sinh" subtitle="Theo số đơn đặt trong kỳ, gồm mọi trạng thái" slices={report.breakdowns.status} money={false} onSelect={s => open({ metric: 'orders', dimension: 'status', key: s.key, title: label(s) })} />
                <div className="analytics-chart-card"><label className="analytics-composition-select">Cơ cấu<select className="form-select" value={composition} onChange={e => setComposition(e.target.value)}><option value="productType">Doanh thu theo loại sản phẩm</option><option value="category">Doanh thu theo danh mục</option><option value="cancelReason">Nguyên nhân hủy (số đơn)</option><option value="method">Phương thức theo số đơn</option></select></label><Composition nested title={compositionTitle} subtitle={countComposition ? 'Số đơn và phần trăm cùng một mẫu số' : 'Sau giảm giá, trước điều chỉnh hoàn; theo ngày hoàn tất'} slices={report.breakdowns[composition]} money={composition !== 'method'} onSelect={s => open({ metric: countComposition ? 'orders' : 'quantity', dimension: composition, key: s.key, title: label(s) })} /></div>
            </div>
            <div className="analytics-chart-card"><div className="analytics-card-heading"><div><h3>{scope === 'admin' ? 'Đóng góp doanh thu theo xưởng' : 'Sản phẩm đóng góp doanh thu'}</h3><p>Tiền hàng hoàn tất sau giảm giá, trước điều chỉnh hoàn.</p></div>{ranking.length > 5 && <button className="btn btn-light border" onClick={() => setShowAllRanks(v => !v)}>{showAllRanks ? 'Thu gọn' : `Xem tất cả (${ranking.length})`}</button>}</div>
                {ranking.length === 0 && <p className="analytics-empty">Chưa có doanh thu hoàn tất trong kỳ.</p>}
                {(showAllRanks ? ranking : ranking.slice(0, 5)).map((s, i) => <button className="analytics-rank" key={s.key} onClick={() => open({ metric: 'quantity', dimension: rankDimension, key: s.key, title: s.label })}><span>{i + 1}. {s.label}</span><span className="analytics-rank-track"><span style={{ width: `${ranking[0].value ? s.value / ranking[0].value * 100 : 0}%` }} /></span><strong>{formatVnd(s.value)} <small>({s.percentage}%)</small></strong></button>)}
            </div>
            <details className="analytics-definitions">
                <summary>Cách tính và phạm vi dữ liệu</summary>
                <p>Tiền hàng tính từ các dòng sản phẩm, phân bổ giảm giá theo giá trị từng dòng và loại phí vận chuyển. Chỉ ghi nhận đơn hoàn tất đủ điều kiện thanh toán. Phí sàn dùng mức lưu trên đơn.</p>
                <p>Đơn phát sinh theo ngày đặt; tiền hàng theo ngày hoàn tất; tiền hoàn theo ngày xử lý thành công; giải ngân theo ngày biên nhận. Tiền đã hoàn khách gồm cả vận chuyển và khoản thu dư, nên có thể khác phần giảm doanh thu. Các yêu cầu hoàn chưa thành công không giảm doanh thu.</p>
                <p>Chai hoàn tất và cơ cấu doanh thu hiển thị trước điều chỉnh hoàn. Số dư lũy kế = xưởng được hưởng − giải ngân; chênh lệch âm được hiển thị riêng để đối soát. Số liệu cập nhật {new Date(report.generatedAt).toLocaleString('vi-VN')}.</p>
                {report.warnings.length > 0 && <div className="small text-secondary">
                    <strong>Ghi chú dữ liệu</strong>
                    {report.warnings.map(w => <p key={w}>{w}</p>)}
                </div>}
            </details>
        </>}
        {detail && <AdminDialog onClose={() => setDetail(null)} titleId="report-details-title" className="analytics-detail-dialog" busy={exporting}>
            <div className="modal-header"><div><h5 id="report-details-title" className="modal-title">{detail.title}</h5><small className="text-secondary">{report && `${formatDisplayDate(report.from)} – ${formatDisplayDate(report.to)}`} · Chi tiết các dòng ghi nhận</small></div><button className="btn-close" disabled={exporting} aria-label="Đóng" onClick={() => setDetail(null)} /></div>
            <div className="modal-body">{detailError && <div className="alert alert-danger">{detailError}</div>}{detailLoading ? <div role="status" className="analytics-state">Đang tải chi tiết…</div> : details && <><div className="analytics-detail-totals"><span>{details.totalElements} bản ghi</span><strong>Tiền hàng: {formatVnd(details.totals.revenue)}</strong><strong>Phí sàn: {formatVnd(details.totals.platformFee)}</strong><strong>Xưởng hưởng: {formatVnd(details.totals.netRevenue)}</strong></div><div className="table-responsive"><table className="table"><thead><tr><th>Mã / ngày</th><th>Nghiệp vụ</th><th>Xưởng / sản phẩm</th><th>Tiền hàng</th><th>Phí sàn</th><th>Xưởng hưởng</th><th>Hoàn / giải ngân</th></tr></thead><tbody>{details.content.map((e, i) => <tr key={`${e.id}-${i}`}><td><strong>{e.code}</strong><small>{new Date(e.time).toLocaleString('vi-VN')}</small></td><td>{eventLabels[e.event]}<small>{OrderStatusBadge[e.status as OrderStatus]?.label ?? e.status}</small></td><td>{e.factory}<small>{e.product}{e.quantity ? ` · ${e.quantity} chai` : ''}</small></td><td>{formatVnd(e.revenue)}</td><td>{formatVnd(e.platformFee)}</td><td>{formatVnd(e.netRevenue)}</td><td>{e.cashRefunds ? formatVnd(e.cashRefunds) : e.payouts ? formatVnd(e.payouts) : '—'}</td></tr>)}{!details.content.length && <tr><td colSpan={7} className="text-center py-4 text-secondary">Không có phát sinh phù hợp.</td></tr>}</tbody></table></div></>}</div>
            <div className="modal-footer"><button className="btn btn-outline-secondary me-auto" onClick={exportDetails} disabled={exporting || !details?.totalElements}>{exporting ? 'Đang xuất…' : 'Xuất chi tiết CSV'}</button><button className="btn btn-light border" disabled={page === 0 || detailLoading || exporting} onClick={() => setPage(p => p - 1)}>Trước</button><span className="small">Trang {page + 1} / {Math.max(1, details?.totalPages ?? 1)}</span><button className="btn btn-light border" disabled={!details || page + 1 >= details.totalPages || detailLoading || exporting} onClick={() => setPage(p => p + 1)}>Sau</button><button className="btn btn-secondary" disabled={exporting} onClick={() => setDetail(null)}>Đóng</button></div>
        </AdminDialog>}
    </section>;
}

function Composition({ title, subtitle, slices = [], money, onSelect, nested = false }: { title: string; subtitle: string; slices?: ReportSlice[]; money: boolean; onSelect: (slice: ReportSlice) => void; nested?: boolean }) {
    const total = slices.reduce((sum, s) => sum + s.value, 0);
    return <div className={nested ? '' : 'analytics-chart-card'}><h3>{title}</h3><p>{subtitle}</p>{!total ? <div className="analytics-empty">Chưa có phát sinh trong kỳ.</div> : <div className="analytics-donut"><div style={{ width: 176, height: 176 }}><ResponsiveContainer width="100%" height="100%"><PieChart><Pie data={slices.map(s => ({ ...s, label: label(s) }))} dataKey="value" nameKey="label" innerRadius={52} outerRadius={78} paddingAngle={2} isAnimationActive={false} onClick={(_, index) => onSelect(slices[index])}>{slices.map(s => <Cell key={s.key} fill={color(s)} cursor="pointer" />)}</Pie><Tooltip formatter={value => money ? formatVnd(Number(value)) : `${value} đơn`} /></PieChart></ResponsiveContainer></div><ul>{slices.map(s => <li key={s.key}><button onClick={() => onSelect(s)}><span className="analytics-dot" style={{ background: color(s) }} /><span>{label(s)}</span><strong>{money ? formatVnd(s.value) : `${s.value} đơn`}<small>{s.percentage}%</small></strong></button></li>)}</ul></div>}</div>;
}
