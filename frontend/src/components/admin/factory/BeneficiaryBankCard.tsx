import { useState, type FormEvent } from "react";
import { Modal } from "react-bootstrap";
import { FontAwesomeIcon } from "@fortawesome/react-fontawesome";
import { faCreditCard, faPenToSquare, faSpinner } from "@fortawesome/free-solid-svg-icons";
import { FactorySettlementService, type FactoryBankAccount } from "../../../api/factory/FactorySettlementService";
import type { FactorySettlementSummary } from "../../../api/admin/AdminSettlementService";
import { useToastContext } from "../../toasts/ToastContext";
import { toApiError } from "../../../utils/apiError";

interface Props {
    summary: FactorySettlementSummary;
    onUpdated: (account: FactoryBankAccount) => void;
}

const normalizedAccount = (account: FactoryBankAccount): FactoryBankAccount => ({
    bankName: account.bankName.trim().replace(/\s+/g, " "),
    accountNumber: account.accountNumber.trim(),
    accountHolder: account.accountHolder.normalize("NFD").replace(/\p{M}/gu, "").replace(/[đĐ]/g, "D")
        .trim().replace(/\s+/g, " ").toUpperCase(),
});

export default function BeneficiaryBankCard({ summary, onUpdated }: Props) {
    const { showToast } = useToastContext();
    const [open, setOpen] = useState(false);
    const [confirming, setConfirming] = useState(false);
    const [busy, setBusy] = useState(false);
    const [error, setError] = useState("");
    const [success, setSuccess] = useState(false);
    const [form, setForm] = useState<FactoryBankAccount>({ bankName: "", accountNumber: "", accountHolder: "" });
    const account = normalizedAccount(form);

    const openEditor = () => {
        setForm({ bankName: summary.bankName ?? "", accountNumber: summary.accountNumber ?? "", accountHolder: summary.accountHolder ?? "" });
        setError("");
        setSuccess(false);
        setConfirming(false);
        setOpen(true);
    };

    const submit = async (event: FormEvent<HTMLFormElement>) => {
        event.preventDefault();
        if (busy) return;
        if (account.bankName.length < 2 || account.bankName.length > 120 || /\p{Cc}/u.test(account.bankName)) {
            setError("Vui lòng nhập tên ngân hàng từ 2 đến 120 ký tự."); return;
        }
        if (!/^\d{4,30}$/.test(account.accountNumber)) {
            setError("Số tài khoản phải gồm 4–30 chữ số."); return;
        }
        if (!/^[A-Z][A-Z ]{1,119}$/.test(account.accountHolder)) {
            setError("Vui lòng nhập tên chủ tài khoản từ 2 đến 120 ký tự chữ và dấu cách."); return;
        }
        setError("");
        if (!confirming) { setConfirming(true); return; }
        setBusy(true);
        try {
            const saved = await FactorySettlementService.updateBankAccount(account, true);
            onUpdated(saved);
            setOpen(false);
            setSuccess(true);
            showToast("Đã cập nhật", "Tài khoản ngân hàng thụ hưởng đã được lưu thành công.", "success");
        } catch (caught) {
            setError(toApiError(caught).response?.data?.message ?? "Chưa lưu được tài khoản. Vui lòng thử lại.");
        } finally { setBusy(false); }
    };

    return <>
        <section className="card factory-bank-card">
            <div className="factory-bank-identity">
                <span className="factory-bank-icon"><FontAwesomeIcon icon={faCreditCard} /></span>
                <div>
                    <h3>Tài khoản thụ hưởng</h3>
                    <div className="factory-bank-details">
                        <strong>{summary.bankName || "Chưa cập nhật ngân hàng"}</strong>
                        <span className="font-monospace">{summary.accountNumber || "Chưa có số tài khoản"}</span>
                        <span>{summary.accountHolder || "Chưa có chủ tài khoản"}</span>
                    </div>
                </div>
            </div>
            {summary.canEditBankAccount && <button type="button" className="btn btn-outline-secondary" onClick={openEditor}>
                <FontAwesomeIcon icon={faPenToSquare} className="me-2" />Sửa tài khoản
            </button>}
            {success && <div className="factory-bank-success" role="status">Đã cập nhật tài khoản ngân hàng thụ hưởng thành công.</div>}
        </section>

        <Modal show={open} onHide={() => { if (!busy) setOpen(false); }} centered backdrop={busy ? "static" : true}
            keyboard={!busy} contentClassName="factory-bank-modal" aria-labelledby="factory-bank-title">
            <Modal.Header closeButton={!busy}>
                <Modal.Title id="factory-bank-title">{confirming ? "Xác nhận tài khoản thụ hưởng" : "Sửa tài khoản thụ hưởng"}</Modal.Title>
            </Modal.Header>
            <form onSubmit={submit} noValidate>
                <Modal.Body>
                    {error && <div className="alert alert-danger" role="alert">{error}</div>}
                    {confirming ? <>
                        <p className="text-secondary small">Kiểm tra thông tin tài khoản nhận các khoản giải ngân tiếp theo.</p>
                        <dl className="factory-bank-review">
                            <div><dt>Ngân hàng</dt><dd>{account.bankName}</dd></div>
                            <div><dt>Số tài khoản</dt><dd className="font-monospace">{account.accountNumber}</dd></div>
                            <div><dt>Chủ tài khoản</dt><dd>{account.accountHolder}</dd></div>
                        </dl>
                    </> : <div className="factory-bank-fields">
                        <div><label htmlFor="factory-bank-name" className="form-label">Ngân hàng thụ hưởng</label>
                            <input id="factory-bank-name" className="form-control" autoFocus maxLength={120} value={form.bankName}
                                placeholder="VD: Vietcombank" onChange={event => setForm({ ...form, bankName: event.target.value })} /></div>
                        <div><label htmlFor="factory-bank-number" className="form-label">Số tài khoản</label>
                            <input id="factory-bank-number" className="form-control" inputMode="numeric" maxLength={30} value={form.accountNumber}
                                placeholder="Nhập số tài khoản" onChange={event => setForm({ ...form, accountNumber: event.target.value })} /></div>
                        <div><label htmlFor="factory-bank-holder" className="form-label">Tên chủ tài khoản</label>
                            <input id="factory-bank-holder" className="form-control" maxLength={120} value={form.accountHolder}
                                placeholder="Tên chủ tài khoản tại ngân hàng" onChange={event => setForm({ ...form, accountHolder: event.target.value })} />
                            <div className="form-text">Tên sẽ được chuyển thành chữ in hoa không dấu khi xác nhận.</div></div>
                    </div>}
                </Modal.Body>
                <Modal.Footer>
                    <button type="button" className="btn btn-outline-secondary" disabled={busy}
                        onClick={() => { if (confirming) { setConfirming(false); setError(""); } else setOpen(false); }}>
                        {confirming ? "Quay lại" : "Hủy"}
                    </button>
                    <button type="submit" className="btn btn-danger" disabled={busy}>
                        {busy && <FontAwesomeIcon icon={faSpinner} spin className="me-2" />}
                        {busy ? "Đang lưu..." : confirming ? "Xác nhận và lưu" : "Tiếp tục"}
                    </button>
                </Modal.Footer>
            </form>
        </Modal>
    </>;
}
