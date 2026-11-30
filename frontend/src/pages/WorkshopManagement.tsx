import { useEffect, useState } from "react";
import { useSearchParams } from "react-router";
import { FontAwesomeIcon } from "@fortawesome/react-fontawesome";
import { faIndustry, faRotate, faMagnifyingGlass, faEye, faCircleCheck, faClock, faCirclePause } from "@fortawesome/free-solid-svg-icons";
import AdminWorkspace from "../components/admin/AdminWorkspace";
import AdminFactoryDetailDialog from "../components/admin/factory/AdminFactoryDetailDialog";
import Breadcrumb from "../components/layout/Breadcrumb";
import { AdminFactoryService, type AdminFactoryPage, type AdminFactoryDetail } from "../api/admin/AdminFactoryService";
import { FactoryStatus } from "../enums/FactoryStatus";
import { factoryStatusMeta } from "../utils/factoryStatus";
import { toApiError } from "../utils/apiError";
import { ROUTES } from "../routes/routes";
import "../css/pages/admin/factories.css";

const statuses = Object.values(FactoryStatus);
const count = (value?: number) => value == null ? "—" : value.toLocaleString("vi-VN");
const date = (value: string | null) => value ? new Date(value).toLocaleDateString("vi-VN") : "—";

export function WorkshopManagement() {
    const [searchParams] = useSearchParams();
    const initialStatus = searchParams.get("status") as FactoryStatus;
    const [filters, setFilters] = useState({ page: 0, size: 10, search: "", status: statuses.includes(initialStatus) ? initialStatus : undefined, sort: "newest" });
    const [search, setSearch] = useState("");
    const [version, setVersion] = useState(0);
    const [data, setData] = useState<AdminFactoryPage | null>(null);
    const [loading, setLoading] = useState(true);
    const [error, setError] = useState("");
    const [detail, setDetail] = useState<AdminFactoryDetail | null>(null);
    const [opening, setOpening] = useState<number | null>(null);
    const [notice, setNotice] = useState("");

    useEffect(() => {
        const controller = new AbortController();
        async function load() {
            setLoading(true); setError("");
            try {
                const result = await AdminFactoryService.list(filters, controller.signal);
                if (controller.signal.aborted) return;
                if (result.totalPages > 0 && filters.page >= result.totalPages) setFilters(previous => ({ ...previous, page: result.totalPages - 1 }));
                else setData(result);
            } catch (cause) {
                if (!controller.signal.aborted) {
                    setData(null);
                    setError(toApiError(cause).response?.data?.message || "Chưa tải được danh sách xưởng. Vui lòng thử lại.");
                }
            } finally { if (!controller.signal.aborted) setLoading(false); }
        }
        void load();
        return () => controller.abort();
    }, [filters, version]);

    async function open(id: number) {
        setOpening(id); setError("");
        try { setDetail(await AdminFactoryService.get(id)); }
        catch (cause) { setError(toApiError(cause).response?.data?.message || "Không tải được hồ sơ xưởng."); }
        finally { setOpening(null); }
    }
    function updated(result: AdminFactoryDetail, message: string) {
        setDetail(result); setNotice(message); setVersion(value => value + 1);
    }
    const stats = data?.stats;
    const cards = [
        { label: "Tổng xưởng", value: stats?.total, icon: faIndustry, tone: "primary", description: "Toàn bộ hồ sơ trên hệ thống" },
        { label: "Đang hoạt động", value: stats?.active, icon: faCircleCheck, tone: "success", description: "Đang mở bán và nhận đơn mới" },
        { label: "Chờ duyệt", value: stats?.pending, icon: faClock, tone: "warning", description: "Hồ sơ cần được kiểm tra" },
        { label: "Ngừng hoạt động", value: stats?.unavailable, icon: faCirclePause, tone: "secondary", description: "Tạm ngừng, bảo trì, đình chỉ hoặc đóng cửa" },
    ];
    return <AdminWorkspace active="factory"><div className="admin-factories">
        <Breadcrumb items={[{ label: "Quản trị hệ thống", to: ROUTES.ADMIN_DASHBOARD }, { label: "Quản lý xưởng" }]} />
        <header className="admin-page-header d-flex align-items-start justify-content-between flex-wrap">
            <div><h1 className="fw-bold mb-1">Quản lý xưởng</h1><p className="mb-0">Theo dõi đối tác, duyệt hồ sơ và quản lý trạng thái hoạt động.</p></div>
            <button className="btn btn-outline-secondary" disabled={loading} onClick={() => setVersion(value => value + 1)}><FontAwesomeIcon icon={faRotate} className="me-2" />Làm mới</button>
        </header>
        {notice && <div className="alert alert-success py-2 d-flex justify-content-between align-items-center" role="status">{notice}<button className="btn-close" aria-label="Đóng thông báo" onClick={() => setNotice("")} /></div>}
        {error && <div className="alert alert-danger py-2" role="alert">{error}</div>}
        <div className="row mb-4">{cards.map(card => <div className="col-6 col-xl-3" key={card.label}>
            <div className="metric-card bg-white h-100"><div className="metric-card-top"><span className="metric-card-label">{card.label}</span>
                <span className={`metric-card-icon rounded-circle d-flex align-items-center justify-content-center bg-${card.tone}-subtle text-${card.tone}`}><FontAwesomeIcon icon={card.icon} /></span></div>
                <div className="metric-card-value">{count(card.value)}</div><div className="metric-card-footer text-secondary">{card.description}</div>
            </div></div>)}</div>
        <section className="card bg-white">
            <form className="factory-admin-filters" onSubmit={event => { event.preventDefault(); setFilters(previous => ({ ...previous, page: 0, search: search.trim() })); }}>
                <div className="factory-admin-search input-group"><span className="input-group-text bg-white"><FontAwesomeIcon icon={faMagnifyingGlass} /></span>
                    <input className="form-control" value={search} maxLength={200} onChange={event => setSearch(event.target.value)} placeholder="Tên xưởng, người đại diện, email, điện thoại…" aria-label="Tìm xưởng" />
                    <button type="submit" className="btn btn-outline-secondary">Tìm</button></div>
                <select className="form-select" aria-label="Lọc trạng thái xưởng" value={filters.status ?? ""} onChange={event => setFilters(previous => ({ ...previous, page: 0, status: event.target.value ? event.target.value as FactoryStatus : undefined }))}>
                    <option value="">Tất cả trạng thái</option>{statuses.map(status => <option key={status} value={status}>{factoryStatusMeta[status].label}</option>)}
                </select>
                <select className="form-select" aria-label="Sắp xếp xưởng" value={filters.sort} onChange={event => setFilters(previous => ({ ...previous, page: 0, sort: event.target.value }))}>
                    <option value="newest">Mới đăng ký trước</option><option value="name">Tên xưởng A–Z</option>
                </select>
            </form>
            <div className="factory-admin-table-wrap" aria-busy={loading}>
                <table className="table factory-admin-table align-middle mb-0">
                    <thead><tr><th>Xưởng sản xuất</th><th>Đại diện / Liên hệ</th><th>Quy mô</th><th>Trạng thái</th><th>Ngày đăng ký</th><th>Thao tác</th></tr></thead>
                    <tbody>{loading ? <tr><td colSpan={6} className="text-center text-secondary py-5" role="status">Đang tải danh sách xưởng…</td></tr>
                        : !data?.content.length ? <tr><td colSpan={6} className="text-center text-secondary py-5">{error ? "Dữ liệu chưa sẵn sàng." : "Không có xưởng phù hợp với bộ lọc."}</td></tr>
                            : data.content.map(factory => <tr key={factory.id}>
                                <td><div className="d-flex align-items-center gap-2"><div className="factory-admin-avatar">{factory.avatarUrl ? <img src={factory.avatarUrl} alt="" /> : <FontAwesomeIcon icon={faIndustry} />}</div>
                                    <div className="min-w-0"><button className="factory-admin-name" onClick={() => void open(factory.id)} disabled={opening !== null}>{factory.name}</button>
                                        <small className="d-block text-secondary">#WS-{factory.id} · {factory.typeFactory === 1 ? "Doanh nghiệp" : "Cá nhân"}</small><small className="factory-admin-address text-secondary">{factory.address || "Chưa cập nhật địa chỉ"}</small></div></div></td>
                                <td><div className="fw-semibold">{factory.representative || factory.ownerName || "Chưa cập nhật"}</div><small className="d-block text-secondary">{factory.ownerEmail || "Chưa có tài khoản chủ xưởng"}</small><small className="text-secondary">{factory.phone || "Chưa cập nhật điện thoại"}</small></td>
                                <td><span className="d-block">{count(factory.productCount)} sản phẩm</span><small className="text-secondary">{count(factory.orderCount)} đơn hàng</small></td>
                                <td><span className={`badge rounded-pill bg-${factoryStatusMeta[factory.status].tone}-subtle text-${factoryStatusMeta[factory.status].tone}`}>{factoryStatusMeta[factory.status].label}</span></td>
                                <td className="text-secondary">{date(factory.createdAt)}</td>
                                <td><button className="btn btn-sm btn-outline-primary" onClick={() => void open(factory.id)} disabled={opening !== null} aria-label={`Xem hồ sơ ${factory.name}`}><FontAwesomeIcon icon={faEye} className="me-1" />{opening === factory.id ? "Đang tải…" : "Hồ sơ"}</button></td>
                            </tr>)}</tbody>
                </table>
            </div>
            <footer className="factory-admin-pagination">
                <span className="text-secondary">{count(data?.totalElements)} xưởng phù hợp</span>
                <div className="d-flex align-items-center gap-2"><label htmlFor="factory-page-size" className="text-secondary">Mỗi trang</label>
                    <select id="factory-page-size" className="form-select form-select-sm w-auto" value={filters.size} onChange={event => setFilters(previous => ({ ...previous, page: 0, size: Number(event.target.value) }))}>{[10,20,50].map(size => <option key={size}>{size}</option>)}</select>
                    <button className="btn btn-sm btn-outline-secondary" disabled={loading || filters.page === 0} onClick={() => setFilters(previous => ({ ...previous, page: previous.page - 1 }))}>Trước</button>
                    <span className="text-secondary">{data?.totalPages ? filters.page + 1 : 0} / {data?.totalPages || 0}</span>
                    <button className="btn btn-sm btn-outline-secondary" disabled={loading || !data || filters.page + 1 >= data.totalPages} onClick={() => setFilters(previous => ({ ...previous, page: previous.page + 1 }))}>Sau</button>
                </div>
            </footer>
        </section>
        {detail && <AdminFactoryDetailDialog key={detail.summary.id} detail={detail} onClose={() => setDetail(null)} onUpdated={updated} />}
    </div></AdminWorkspace>;
}

export default WorkshopManagement;
