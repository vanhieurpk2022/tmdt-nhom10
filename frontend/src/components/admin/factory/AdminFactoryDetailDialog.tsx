import { useState, type FormEvent } from "react";
import { FontAwesomeIcon } from "@fortawesome/react-fontawesome";
import { faIndustry, faPenToSquare, faArrowUpRightFromSquare, faClockRotateLeft } from "@fortawesome/free-solid-svg-icons";
import AdminDialog from "../AdminDialog";
import { AdminFactoryService, type AdminFactoryDetail, type AdminFactoryUpdate } from "../../../api/admin/AdminFactoryService";
import { FactoryStatus } from "../../../enums/FactoryStatus";
import { factoryStatusMeta } from "../../../utils/factoryStatus";
import { toApiError } from "../../../utils/apiError";

const formatDate = (value: string | null) => value ? new Date(value).toLocaleString("vi-VN") : "Chưa cập nhật";
function externalUrl(value: string) { try { const url = new URL(value); return ["http:","https:"].includes(url.protocol) ? url.href : null; } catch { return null; } }
function initialForm(detail: AdminFactoryDetail): AdminFactoryUpdate {
    const factory = detail.summary;
    return { name: factory.name, address: factory.address || "", phone: factory.phone || "", representative: factory.representative || "",
        identity: detail.identity || "", description: detail.description || "", typeFactory: factory.typeFactory ?? 0, expectedUpdatedAt: detail.updatedAt };
}
export default function AdminFactoryDetailDialog({ detail, onClose, onUpdated }: {
    detail: AdminFactoryDetail; onClose: () => void; onUpdated: (detail: AdminFactoryDetail, message: string) => void;
}) {
    const [tab, setTab] = useState<"profile" | "history">("profile");
    const [editing, setEditing] = useState(false);
    const [form, setForm] = useState(() => initialForm(detail));
    const [pendingStatus, setPendingStatus] = useState<FactoryStatus | null>(null);
    const [reason, setReason] = useState("");
    const [busy, setBusy] = useState(false);
    const [error, setError] = useState("");
    const [success, setSuccess] = useState("");
    const factory = detail.summary;
    const status = factoryStatusMeta[factory.status];

    function chooseStatus(value: FactoryStatus) {
        setPendingStatus(value); setError(""); setSuccess("");
        setReason(factory.status === FactoryStatus.PENDING && value === FactoryStatus.ACTIVE ? "Hồ sơ đã được kiểm tra và đủ điều kiện hoạt động" : "");
    }
    async function saveProfile(event: FormEvent) {
        event.preventDefault(); if (busy) return; setBusy(true); setError(""); setSuccess("");
        try {
            const result = await AdminFactoryService.update(factory.id, form);
            setEditing(false); setSuccess("Đã lưu thông tin xưởng."); onUpdated(result, `Đã cập nhật hồ sơ ${result.summary.name}.`);
        } catch (cause) { setError(toApiError(cause).response?.data?.message || "Không lưu được hồ sơ. Vui lòng thử lại."); }
        finally { setBusy(false); }
    }
    async function confirmStatus(event: FormEvent) {
        event.preventDefault(); if (!pendingStatus || busy) return; setBusy(true); setError(""); setSuccess("");
        try {
            const result = await AdminFactoryService.changeStatus(factory.id,pendingStatus,factory.status,reason.trim());
            const message = `Đã cập nhật trạng thái xưởng: ${factoryStatusMeta[result.summary.status].label}.`;
            setPendingStatus(null); setReason(""); setSuccess(message); onUpdated(result,message);
        } catch (cause) { setError(toApiError(cause).response?.data?.message || "Không cập nhật được trạng thái. Vui lòng tải lại hồ sơ."); }
        finally { setBusy(false); }
    }
    return <AdminDialog titleId="admin-factory-title" onClose={onClose} busy={busy} className="admin-factory-dialog">
        <div className="modal-header"><div className="d-flex align-items-center gap-3"><span className="admin-dialog-icon"><FontAwesomeIcon icon={faIndustry} /></span>
            <div><h2 className="modal-title" id="admin-factory-title">{factory.name}</h2><div className="d-flex align-items-center gap-2 mt-1"><span className="text-secondary small">#WS-{factory.id}</span><span className={`badge bg-${status.tone}-subtle text-${status.tone}`}>{status.label}</span></div></div></div>
            <button className="btn-close" aria-label="Đóng hồ sơ" onClick={onClose} disabled={busy} />
        </div>
        <div className="admin-dialog-toolbar"><div className="nav gap-1"><button className={`btn btn-sm ${tab === "profile" ? "btn-primary" : "btn-light"}`} onClick={() => setTab("profile")} disabled={editing || pendingStatus !== null || busy}>Hồ sơ xưởng</button>
            <button className={`btn btn-sm ${tab === "history" ? "btn-primary" : "btn-light"}`} onClick={() => setTab("history")} disabled={editing || pendingStatus !== null || busy}><FontAwesomeIcon icon={faClockRotateLeft} className="me-1" />Lịch sử trạng thái</button></div>
            <small className="text-secondary">Đăng ký: {formatDate(factory.createdAt)}</small></div>
        <div className="modal-body">
            {error && <div className="alert alert-danger py-2" role="alert">{error}</div>}
            {success && <div className="alert alert-success py-2" role="status">{success}</div>}
            {pendingStatus && <form className="factory-admin-confirm" onSubmit={event => void confirmStatus(event)}>
                <h3>Xác nhận {factoryStatusMeta[pendingStatus].action.toLowerCase()}</h3><p>{status.label} → <strong>{factoryStatusMeta[pendingStatus].label}</strong></p>
                <p className="small text-secondary">{pendingStatus === FactoryStatus.ACTIVE ? "Xưởng sẽ được hiển thị, mở bán và được phép đăng nhập trở lại." : pendingStatus === FactoryStatus.REJECTED ? "Hồ sơ bị từ chối sẽ không được cấp quyền xưởng." : pendingStatus === FactoryStatus.PENDING ? "Hồ sơ sẽ được đưa về danh sách cần kiểm tra lại." : pendingStatus === FactoryStatus.SUSPENDED || pendingStatus === FactoryStatus.CLOSED ? "Xưởng và sản phẩm sẽ được ẩn khỏi trang công khai. Chủ xưởng và nhân viên không thể đăng nhập hoặc tiếp tục thao tác, kể cả phiên đang mở. Dữ liệu đơn hàng và đối soát được giữ nguyên để admin xử lý." : "Xưởng sẽ được ẩn và ngừng nhận đơn mới. Chủ xưởng và nhân viên vẫn được đăng nhập để xử lý đơn cũ và đối soát."}</p>
                <label htmlFor="factory-change-reason" className="form-label">Lý do / Kết quả kiểm tra <span className="text-danger">*</span></label>
                <textarea id="factory-change-reason" className="form-control mb-2" rows={2} value={reason} onChange={event => setReason(event.target.value)} required minLength={5} maxLength={500} autoFocus disabled={busy} />
                <div className="d-flex justify-content-end gap-2"><button type="button" className="btn btn-sm btn-outline-secondary" disabled={busy} onClick={() => setPendingStatus(null)}>Quay lại</button>
                    <button type="submit" className="btn btn-sm btn-primary" disabled={busy || reason.trim().length < 5}>{busy ? "Đang cập nhật…" : "Xác nhận thay đổi"}</button></div>
            </form>}
            {tab === "history" ? <section><h3 className="h6 mb-3">20 thay đổi trạng thái gần nhất</h3>
                {!detail.history.length ? <p className="text-secondary py-4 text-center">Chưa có lịch sử thay đổi trạng thái được ghi nhận.</p> : <ol className="factory-admin-history">{detail.history.map(change => <li key={change.id}>
                    <div className="d-flex justify-content-between flex-wrap gap-1"><strong>{factoryStatusMeta[change.previousStatus]?.label || "Chưa cập nhật"} → {factoryStatusMeta[change.status].label}</strong><small className="text-secondary">{formatDate(change.createdAt)}</small></div>
                    <p className="mb-1">{change.reason}</p><small className="text-secondary">Người cập nhật: {change.changedBy}</small></li>)}</ol>}
            </section> : <>
                <div className="factory-admin-detail-stats">{[["Sản phẩm",factory.productCount],["Đơn hàng",factory.orderCount],["Tài khoản xưởng",detail.staffCount]].map(([label,value]) => <div key={label}><span>{label}</span><strong>{Number(value).toLocaleString("vi-VN")}</strong></div>)}</div>
                <form id="factory-profile-form" onSubmit={event => void saveProfile(event)}>
                    <section className="factory-admin-section"><div className="d-flex justify-content-between align-items-center mb-3"><h3>Thông tin xưởng</h3>
                        {!editing && <button type="button" className="btn btn-sm btn-outline-secondary" disabled={busy || pendingStatus !== null} onClick={() => { setForm(initialForm(detail)); setEditing(true); setError(""); setSuccess(""); }}><FontAwesomeIcon icon={faPenToSquare} className="me-1" />Chỉnh sửa</button>}</div>
                        {editing ? <div className="row g-3">
                            <div className="col-md-6"><label className="form-label" htmlFor="admin-factory-name">Tên xưởng *</label><input id="admin-factory-name" className="form-control" required maxLength={255} value={form.name} disabled={busy} onChange={event => setForm({ ...form, name: event.target.value })} /></div>
                            <div className="col-md-6"><label className="form-label" htmlFor="admin-factory-type">Loại đối tác</label><select id="admin-factory-type" className="form-select" value={form.typeFactory} disabled={busy} onChange={event => setForm({ ...form, typeFactory: Number(event.target.value) })}><option value={0}>Cá nhân</option><option value={1}>Doanh nghiệp</option></select></div>
                            <div className="col-md-6"><label className="form-label" htmlFor="admin-factory-representative">Người đại diện</label><input id="admin-factory-representative" className="form-control" maxLength={255} value={form.representative} disabled={busy} onChange={event => setForm({ ...form, representative: event.target.value })} /></div>
                            <div className="col-md-6"><label className="form-label" htmlFor="admin-factory-phone">Điện thoại</label><input id="admin-factory-phone" className="form-control" type="tel" inputMode="tel" pattern="0[0-9]{9,10}" maxLength={11} value={form.phone} disabled={busy} onChange={event => setForm({ ...form, phone: event.target.value })} /></div>
                            <div className="col-12"><label className="form-label" htmlFor="admin-factory-address">Địa chỉ *</label><input id="admin-factory-address" className="form-control" required maxLength={255} value={form.address} disabled={busy} onChange={event => setForm({ ...form, address: event.target.value })} /></div>
                            <div className="col-12"><label className="form-label" htmlFor="admin-factory-identity">Mã số thuế / CCCD đăng ký</label><input id="admin-factory-identity" className="form-control" maxLength={255} value={form.identity} disabled={busy} onChange={event => setForm({ ...form, identity: event.target.value })} /></div>
                            <div className="col-12"><label className="form-label" htmlFor="admin-factory-description">Giới thiệu xưởng</label><textarea id="admin-factory-description" className="form-control" rows={3} maxLength={255} value={form.description} disabled={busy} onChange={event => setForm({ ...form, description: event.target.value })} /></div>
                        </div> : <dl className="factory-admin-fields">
                            <div><dt>Người đại diện</dt><dd>{factory.representative || "Chưa cập nhật"}</dd></div><div><dt>Điện thoại xưởng</dt><dd>{factory.phone || "Chưa cập nhật"}</dd></div>
                            <div><dt>Chủ tài khoản xưởng</dt><dd>{factory.ownerName || "Chưa xác định"}<small className="d-block text-secondary">{factory.ownerEmail}</small></dd></div><div><dt>Loại đối tác</dt><dd>{factory.typeFactory === 1 ? "Doanh nghiệp" : "Cá nhân"}</dd></div>
                            <div className="factory-admin-field-wide"><dt>Địa chỉ</dt><dd>{factory.address || "Chưa cập nhật"}</dd></div><div><dt>Mã số thuế / CCCD đăng ký</dt><dd>{detail.identity || "Chưa cập nhật"}</dd></div><div><dt>Cập nhật gần nhất</dt><dd>{formatDate(detail.updatedAt)}</dd></div>
                            <div className="factory-admin-field-wide"><dt>Giới thiệu</dt><dd>{detail.description || "Chưa có giới thiệu"}</dd></div>
                        </dl>}
                    </section>
                </form>
                <div className="factory-admin-detail-columns"><section className="factory-admin-section"><h3>Hồ sơ pháp lý</h3>
                    {!detail.documents.length ? <p className="text-secondary small mb-0">Xưởng chưa bổ sung tài liệu.</p> : <ul className="factory-admin-documents">{detail.documents.map(document => {
                        const href = externalUrl(document.url);
                        return <li key={document.label}>{href ? <a href={href} target="_blank" rel="noopener noreferrer">{document.label}<FontAwesomeIcon icon={faArrowUpRightFromSquare} /></a> : <span>{document.label} <small className="text-secondary">(Đường dẫn không hợp lệ)</small></span>}</li>;
                    })}</ul>}
                </section><section className="factory-admin-section"><h3>Tài khoản nhận giải ngân</h3><dl className="factory-admin-fields factory-admin-fields-single">
                    <div><dt>Ngân hàng</dt><dd>{detail.bankName || "Chưa cập nhật"}</dd></div><div><dt>Số tài khoản</dt><dd>{detail.accountNumber || "Chưa cập nhật"}</dd></div><div><dt>Chủ tài khoản</dt><dd>{detail.accountHolder || "Chưa cập nhật"}</dd></div></dl>
                    <p className="small text-secondary mt-2 mb-0">Chủ xưởng cập nhật tài khoản thụ hưởng tại trang quản lý giải ngân của xưởng.</p></section></div>
            </>}
        </div>
        <div className="modal-footer factory-admin-dialog-footer">
            {editing ? <><button className="btn btn-outline-secondary" disabled={busy} onClick={() => setEditing(false)}>Hủy chỉnh sửa</button><button type="submit" form="factory-profile-form" className="btn btn-primary" disabled={busy}>{busy ? "Đang lưu…" : "Lưu thông tin xưởng"}</button></>
                : <><div className="d-flex flex-wrap gap-2 me-auto">{tab === "profile" && detail.nextStatuses.map(next => <button key={next} className={`btn btn-sm ${next === FactoryStatus.ACTIVE ? "btn-success" : next === FactoryStatus.REJECTED || next === FactoryStatus.SUSPENDED ? "btn-outline-danger" : "btn-outline-secondary"}`} disabled={busy || pendingStatus !== null} onClick={() => chooseStatus(next)}>{factory.status === FactoryStatus.PENDING && next === FactoryStatus.ACTIVE ? "Duyệt hồ sơ" : factoryStatusMeta[next].action}</button>)}</div>
                    <button className="btn btn-outline-secondary" onClick={onClose} disabled={busy}>Đóng</button></>}
        </div>
    </AdminDialog>;
}
