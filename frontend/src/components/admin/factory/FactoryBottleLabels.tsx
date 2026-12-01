import { useCallback, useEffect, useRef, useState, type ChangeEvent, type FormEvent } from "react";
import { FontAwesomeIcon } from "@fortawesome/react-fontawesome";
import { faImage, faPlus, faRotate, faMagnifyingGlass, faEye, faTrash, faArrowUpFromBracket } from "@fortawesome/free-solid-svg-icons";
import AdminDialog from "../AdminDialog";
import { FactoryServiceManager } from "../../../api/factory/FactoryService";
import { cloudinaryService, type UploadedAsset } from "../../../api/UploadApi";
import type { CustomBottleSampleItem } from "../../../dto/factory/FactoryProductRes";
import { useToastContext } from "../../toasts/ToastContext";
import { toApiError } from "../../../utils/apiError";
import "../../../css/pages/factory/bottle-labels.css";

function imageUrl(value: string) {
    try { const url = new URL(value.trim()); return ["https:","http:"].includes(url.protocol) ? url.href : ""; }
    catch { return ""; }
}
function SampleImage({ src, alt }: { src: string; alt: string }) {
    const [broken, setBroken] = useState(false);
    return broken ? <span className="factory-label-image-fallback"><FontAwesomeIcon icon={faImage} /><span>Không tải được ảnh</span></span>
        : <img src={src} alt={alt} loading="lazy" onError={() => setBroken(true)} />;
}

export default function FactoryBottleLabels({ onCountChange }: { onCountChange: (count: number) => void }) {
    const { showToast } = useToastContext();
    const [samples, setSamples] = useState<CustomBottleSampleItem[]>([]);
    const [loading, setLoading] = useState(true);
    const [error, setError] = useState("");
    const [search, setSearch] = useState("");
    const [adding, setAdding] = useState(false);
    const [preview, setPreview] = useState<CustomBottleSampleItem | null>(null);
    const [deleting, setDeleting] = useState<CustomBottleSampleItem | null>(null);
    const [deleteError, setDeleteError] = useState("");
    const [busy, setBusy] = useState(false);
    const request = useRef(0);

    const load = useCallback(() => {
        const requestId = ++request.current;
        return FactoryServiceManager.getDefaultBottleLabels()
            .then(result => {
                if (requestId !== request.current) return;
                const items = result.data || [];
                setSamples(items);
                onCountChange(items.length);
            })
            .catch(cause => {
                if (requestId !== request.current) return;
                setError(toApiError(cause).response?.data?.message || "Không tải được ảnh mẫu. Vui lòng thử lại.");
            })
            .finally(() => {
                if (requestId === request.current) setLoading(false);
            });
    }, [onCountChange]);
    useEffect(() => {
        void load();
        return () => { request.current += 1; };
    }, [load]);

    function reload() {
        setLoading(true);
        setError("");
        void load();
    }

    const keyword = search.trim().toLocaleLowerCase("vi-VN");
    const filtered = samples.filter(sample => !keyword || [String(sample.id),sample.productName || "",sample.imageUrl]
        .some(value => value.toLocaleLowerCase("vi-VN").includes(keyword))).sort((a,b) => b.id-a.id);

    function saved(sample: CustomBottleSampleItem) {
        const next = [sample,...samples.filter(item => item.id !== sample.id)];
        setSamples(next); onCountChange(next.length); setAdding(false);
        showToast("Thành công","Đã thêm ảnh nhãn chai vào danh sách gợi ý.","success");
    }
    async function confirmDelete() {
        if (!deleting || busy) return; setBusy(true); setDeleteError("");
        try {
            await FactoryServiceManager.deleteDefaultBottleLabel(deleting.id);
            const next = samples.filter(sample => sample.id !== deleting.id);
            setSamples(next); onCountChange(next.length); setDeleting(null);
            showToast("Thành công","Đã gỡ ảnh khỏi danh sách mẫu.","success");
        } catch (cause) { setDeleteError(toApiError(cause).response?.data?.message || "Chưa gỡ được ảnh mẫu. Vui lòng thử lại."); }
        finally { setBusy(false); }
    }

    return <div className="factory-label-manager">
        <header className="factory-label-heading"><div><h3>Nhãn & chai mẫu</h3><p>Ảnh tham khảo để khách chọn khi đặt phối hương.</p></div>
            <button type="button" className="btn btn-danger" disabled={loading} onClick={() => setAdding(true)}><FontAwesomeIcon icon={faPlus} />Thêm ảnh mẫu</button>
        </header>
        <div className="factory-label-toolbar"><div className="input-group"><span className="input-group-text bg-white"><FontAwesomeIcon icon={faMagnifyingGlass} /></span>
            <input className="form-control" type="search" aria-label="Tìm ảnh mẫu" placeholder="Tìm theo mã mẫu hoặc tên sản phẩm…" value={search} onChange={event => setSearch(event.target.value)} />
        </div><div className="d-flex align-items-center gap-3"><span className="text-secondary small" role="status">{loading ? "Đang tải…" : keyword ? `${filtered.length} / ${samples.length} ảnh mẫu` : `${samples.length} ảnh mẫu`}</span>
            <button type="button" className="btn btn-sm btn-outline-secondary" disabled={loading} onClick={reload} aria-label="Tải lại ảnh mẫu"><FontAwesomeIcon icon={faRotate} /></button></div>
        </div>
        {error && <div className="alert alert-danger py-2" role="alert">{error}<button type="button" className="btn btn-link btn-sm" disabled={loading} onClick={reload}>Thử lại</button></div>}
        {loading ? <div className="factory-label-empty" role="status"><span className="spinner-border spinner-border-sm text-secondary" />Đang tải ảnh mẫu…</div>
            : filtered.length ? <div className="factory-label-grid">{filtered.map(sample => <article className="factory-label-card" key={sample.id}>
                <button type="button" className="factory-label-card-image" onClick={() => setPreview(sample)} aria-label={`Xem ảnh mẫu ${sample.id}`}><SampleImage key={sample.imageUrl} src={sample.imageUrl} alt={`Nhãn chai mẫu ${sample.id}`} /></button>
                <div className="factory-label-card-content"><div><h4>{sample.productName || `Mẫu #${sample.id}`}</h4><small>{sample.uploadedAt ? `Thêm ngày ${new Date(sample.uploadedAt).toLocaleDateString("vi-VN")}` : "Ảnh gợi ý khi phối hương"}</small></div>
                    <div className="factory-label-card-actions"><button type="button" className="btn btn-sm btn-outline-secondary" onClick={() => setPreview(sample)}><FontAwesomeIcon icon={faEye} />Xem ảnh</button>
                        <button type="button" className="btn btn-sm btn-outline-danger" aria-label={`Gỡ ảnh mẫu ${sample.id}`} onClick={() => { setDeleting(sample); setDeleteError(""); }}><FontAwesomeIcon icon={faTrash} /></button></div>
                </div>
            </article>)}</div> : !error && <div className="factory-label-empty"><span className="factory-label-empty-icon"><FontAwesomeIcon icon={faImage} /></span>
                <div><h4>{keyword ? "Không có ảnh mẫu phù hợp" : "Chưa có ảnh mẫu"}</h4><p>{keyword ? "Thử tìm theo mã mẫu hoặc tên sản phẩm khác." : "Thêm ảnh nhãn hoặc chai thực tế để khách dễ chọn mẫu khi phối hương."}</p></div>
                {keyword && <button type="button" className="btn btn-sm btn-outline-secondary" onClick={() => setSearch("")}>Xóa tìm kiếm</button>}
            </div>}
        {adding && <AddSampleDialog onClose={() => setAdding(false)} onSaved={saved} />}
        {preview && <AdminDialog compact titleId="label-preview-title" onClose={() => setPreview(null)} className="factory-label-dialog">
            <div className="modal-header"><h2 className="modal-title" id="label-preview-title">Ảnh mẫu #{preview.id}</h2><button className="btn-close" aria-label="Đóng ảnh" onClick={() => setPreview(null)} /></div>
            <div className="modal-body"><div className="factory-label-full-image"><SampleImage src={preview.imageUrl} alt={`Ảnh mẫu ${preview.id}`} /></div>{preview.productName && <p className="small text-secondary mt-3 mb-0">Sản phẩm: {preview.productName}</p>}</div>
            <div className="modal-footer"><button type="button" className="btn btn-outline-secondary" onClick={() => setPreview(null)}>Đóng</button></div>
        </AdminDialog>}
        {deleting && <AdminDialog compact titleId="label-delete-title" onClose={() => setDeleting(null)} busy={busy} className="factory-label-dialog">
            <div className="modal-header"><h2 className="modal-title" id="label-delete-title">Gỡ ảnh mẫu #{deleting.id}?</h2><button className="btn-close" aria-label="Đóng xác nhận" onClick={() => setDeleting(null)} disabled={busy} /></div>
            <div className="modal-body">{deleteError && <div className="alert alert-danger" role="alert">{deleteError}</div>}<div className="factory-label-delete-image"><SampleImage src={deleting.imageUrl} alt="Ảnh mẫu cần gỡ" /></div>
                <p className="mb-0 mt-3">Ảnh sẽ được gỡ khỏi danh sách gợi ý khi khách chọn mẫu phối hương.</p></div>
            <div className="modal-footer"><button type="button" className="btn btn-outline-secondary" onClick={() => setDeleting(null)} disabled={busy}>Giữ lại</button><button type="button" className="btn btn-danger" onClick={() => void confirmDelete()} disabled={busy}>{busy ? "Đang gỡ…" : "Gỡ ảnh mẫu"}</button></div>
        </AdminDialog>}
    </div>;
}

function AddSampleDialog({ onClose, onSaved }: { onClose: () => void; onSaved: (sample: CustomBottleSampleItem) => void }) {
    const [file, setFile] = useState<File | null>(null);
    const [localPreview, setLocalPreview] = useState("");
    const [url, setUrl] = useState("");
    const [ready, setReady] = useState(false);
    const [imageFailed, setImageFailed] = useState(false);
    const [error, setError] = useState("");
    const [busy, setBusy] = useState(false);
    const [savingStage, setSavingStage] = useState("");
    const fileInput = useRef<HTMLInputElement>(null);
    const objectUrl = useRef<string | null>(null);
    const uploaded = useRef<{ file: File; asset: UploadedAsset } | null>(null);
    const submitting = useRef(false);
    useEffect(() => () => { if (objectUrl.current) URL.revokeObjectURL(objectUrl.current); }, []);
    const source = file ? localPreview : imageUrl(url);
    function clearLocalFile() {
        if (objectUrl.current) URL.revokeObjectURL(objectUrl.current);
        objectUrl.current = null; setFile(null); setLocalPreview(""); uploaded.current = null;
    }
    function chooseFile(event: ChangeEvent<HTMLInputElement>) {
        const selected = event.target.files?.[0]; event.target.value = "";
        if (!selected) return;
        if (!["image/jpeg","image/png","image/webp"].includes(selected.type)) { setError("Vui lòng chọn ảnh JPG, PNG hoặc WEBP."); return; }
        if (selected.size > 10*1024*1024) { setError("Ảnh tối đa 10 MB. Vui lòng chọn ảnh nhỏ hơn."); return; }
        clearLocalFile(); objectUrl.current = URL.createObjectURL(selected);
        setFile(selected); setLocalPreview(objectUrl.current); setUrl(""); setReady(false); setImageFailed(false); setError("");
    }
    async function save(event: FormEvent) {
        event.preventDefault(); if (!ready || !source || imageFailed || submitting.current) return;
        submitting.current = true; setBusy(true); setError("");
        try {
            let resolved = source;
            if (file) {
                setSavingStage("Đang tải ảnh…");
                if (uploaded.current?.file !== file) uploaded.current = { file, asset: await cloudinaryService.upload(file) };
                resolved = uploaded.current.asset.url;
            }
            setSavingStage("Đang lưu mẫu…");
            const result = await FactoryServiceManager.addDefaultBottleLabel({ imageUrl: resolved });
            onSaved(result.data);
        } catch (cause) { setError(toApiError(cause).response?.data?.message || (cause instanceof Error ? cause.message : "Không lưu được ảnh mẫu. Vui lòng thử lại.")); }
        finally { setBusy(false); submitting.current = false; }
    }
    return <AdminDialog compact titleId="label-add-title" onClose={onClose} busy={busy} className="factory-label-dialog">
        <div className="modal-header"><div><h2 className="modal-title" id="label-add-title">Thêm ảnh mẫu</h2><small className="text-secondary">Ảnh nhãn hoặc chai để khách tham khảo khi phối hương.</small></div><button className="btn-close" aria-label="Đóng form thêm ảnh" onClick={onClose} disabled={busy} /></div>
        <div className="modal-body"><form id="add-bottle-label-form" onSubmit={event => void save(event)}>
            {error && <div className="alert alert-danger py-2" role="alert">{error}</div>}
            <div className="factory-label-upload"><FontAwesomeIcon icon={faArrowUpFromBracket} /><strong>Chọn ảnh nhãn hoặc chai mẫu</strong><span>JPG, PNG, WEBP · Tối đa 10 MB</span>
                <button type="button" className="btn btn-outline-danger" onClick={() => fileInput.current?.click()} disabled={busy}>{file ? "Chọn ảnh khác" : "Chọn ảnh từ máy"}</button>
                <input type="file" ref={fileInput} accept="image/jpeg,image/png,image/webp" className="d-none" onChange={chooseFile} disabled={busy} aria-label="Chọn tệp ảnh mẫu" />
                {file && <small className="factory-label-file-name">{file.name}</small>}
            </div>
            <div className="factory-label-upload-divider">hoặc dùng liên kết ảnh</div>
            <label className="form-label" htmlFor="bottle-label-url">Liên kết ảnh</label>
            <input id="bottle-label-url" className="form-control" type="url" placeholder="https://…" value={url} disabled={busy} onChange={event => { clearLocalFile(); setUrl(event.target.value); setReady(false); setImageFailed(false); setError(""); }} />
            {url.trim() && !source && <p className="text-danger small mt-2 mb-0" role="alert">Vui lòng nhập liên kết ảnh http hoặc https hợp lệ.</p>}
            {source && <section className="factory-label-upload-preview"><h3>Xem trước</h3><div>
                <img key={source} src={source} alt="Xem trước ảnh mẫu đã chọn" onLoad={() => { setReady(true); setImageFailed(false); }} onError={() => { setReady(false); setImageFailed(true); }} hidden={imageFailed} />
                {imageFailed && <span className="text-danger small" role="alert">Không mở được ảnh. Hãy kiểm tra liên kết hoặc chọn ảnh khác.</span>}
                {!ready && !imageFailed && <span className="text-secondary small" role="status">Đang tải ảnh xem trước…</span>}
            </div></section>}
        </form></div>
        <div className="modal-footer"><button type="button" className="btn btn-outline-secondary" disabled={busy} onClick={onClose}>Hủy</button><button type="submit" form="add-bottle-label-form" className="btn btn-danger" disabled={busy || !ready || imageFailed || !source}>{busy ? savingStage : "Lưu ảnh mẫu"}</button></div>
    </AdminDialog>;
}
