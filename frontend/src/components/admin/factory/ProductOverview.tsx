import type { RowData } from "@tanstack/react-table";
import { useState } from "react";
import { FontAwesomeIcon } from "@fortawesome/react-fontawesome";
import { faArrowDownAZ, faArrowUpAZ, faSort, faMagnifyingGlass, faChevronLeft, faChevronRight,
    faBoxOpen, faFlask, faCircleXmark, faWineBottle, faPlus, faDownload } from "@fortawesome/free-solid-svg-icons";
import type { AppTable } from "../../table/features";
import { ProductType } from "../../../enums/ProductType";
import FactoryBottleLabels from "./FactoryBottleLabels";
import "../../../css/pages/dashboard/admin.css";
import "../../../css/pages/dashboard/dashboard.css";

export type FactoryProductTab = "NORMAL" | "CUSTOM" | "DEFAULT_LABEL";
interface ProductOverviewProps<TData extends RowData> {
    table: AppTable<TData>;
    pageIndex: number;
    activeTab: FactoryProductTab;
    onTabChange: (tab: FactoryProductTab) => void;
    normalCount: number;
    customCount: number;
    onProduct?: (type?: ProductType) => void;
    onExportCsv?: () => void;
}

export default function ProductOverview<TData extends RowData>({ table, pageIndex, activeTab, onTabChange,
    normalCount, customCount, onProduct, onExportCsv }: ProductOverviewProps<TData>) {
    const [search, setSearch] = useState("");
    const [sampleCount, setSampleCount] = useState<number | null>(null);
    const totalRows = table.getFilteredRowModel().rows.length;
    const hasRows = table.getRowModel().rows.length > 0;
    const labels = activeTab === "DEFAULT_LABEL";
    const tabs = [
        { id: "NORMAL" as const, label: "Tiêu chuẩn", icon: faBoxOpen, count: normalCount },
        { id: "CUSTOM" as const, label: "Phối hương", icon: faFlask, count: customCount },
        { id: "DEFAULT_LABEL" as const, label: "Nhãn chai", icon: faWineBottle, count: sampleCount },
    ];

    return <section className="card border-0 shadow-sm rounded-4 overflow-hidden bg-white">
        <div className="factory-products-overview-header">
            <div className="factory-products-tabs" role="group" aria-label="Loại sản phẩm">
                {tabs.map(tab => <button key={tab.id} type="button" className={`factory-products-tab ${activeTab === tab.id ? "is-active" : ""}`}
                    aria-pressed={activeTab === tab.id} onClick={() => { onTabChange(tab.id); setSearch(""); table.setGlobalFilter(""); }}>
                    <FontAwesomeIcon icon={tab.icon} /><span>{tab.label}</span>
                    {tab.count !== null && <span className="factory-products-tab-count">{tab.count}</span>}
                </button>)}
            </div>
            {!labels && search.trim() && <span className="factory-products-result-count" role="status">{totalRows} kết quả</span>}
        </div>

        {labels ? <FactoryBottleLabels onCountChange={setSampleCount} /> : <>
            <div className="factory-products-toolbar">
                <div className="input-group factory-products-search">
                    <span className="input-group-text bg-white border-end-0 text-secondary"><FontAwesomeIcon icon={faMagnifyingGlass} /></span>
                    <input type="search" className="form-control border-start-0 ps-0" aria-label="Tìm kiếm sản phẩm"
                        placeholder={activeTab === "NORMAL" ? "Tìm tên sản phẩm…" : "Tìm công thức phối hương…"} value={search}
                        onChange={event => { setSearch(event.target.value); table.setGlobalFilter(event.target.value); }} />
                    {search && <button type="button" className="btn btn-white border border-start-0 bg-white text-secondary" aria-label="Xóa từ khóa tìm kiếm"
                        onClick={() => { setSearch(""); table.setGlobalFilter(""); }}><FontAwesomeIcon icon={faCircleXmark} /></button>}
                </div>
                <div className="factory-products-toolbar-actions">
                    {onExportCsv && <button type="button" className="btn btn-outline-secondary" onClick={onExportCsv}><FontAwesomeIcon icon={faDownload} /><span>Xuất danh sách</span></button>}
                    {onProduct && <button type="button" className={`btn ${activeTab === "CUSTOM" ? "factory-products-add-custom" : "btn-danger"}`}
                        onClick={() => onProduct(activeTab === "CUSTOM" ? ProductType.CUSTOM : ProductType.NORMAL)}>
                        <FontAwesomeIcon icon={activeTab === "CUSTOM" ? faFlask : faPlus} /><span>{activeTab === "CUSTOM" ? "Tạo phối hương" : "Thêm sản phẩm"}</span>
                    </button>}
                </div>
            </div>
            <div className="factory-products-table-scroll" role="region" aria-label="Danh sách sản phẩm" tabIndex={0}>
                <table className="table align-middle mb-0 factory-products-table">
                    <caption className="visually-hidden">Danh sách sản phẩm {activeTab === "CUSTOM" ? "phối hương" : "tiêu chuẩn"}</caption>
                    <colgroup>{table.getHeaderGroups()[0]?.headers.map(header => <col key={header.id} data-column={header.column.id} />)}</colgroup>
                    <thead>{table.getHeaderGroups().map(group => <tr key={group.id}>{group.headers.map(header => {
                        const sorted = header.column.getIsSorted(), canSort = header.column.getCanSort();
                        return <th key={header.id} scope="col" data-column={header.column.id}
                            aria-sort={canSort ? sorted === "asc" ? "ascending" : sorted === "desc" ? "descending" : "none" : undefined}>
                            {!header.isPlaceholder && (canSort ? <button className="factory-products-sort" type="button" onClick={header.column.getToggleSortingHandler()}>
                                <table.FlexRender header={header} /><FontAwesomeIcon icon={sorted === "asc" ? faArrowDownAZ : sorted === "desc" ? faArrowUpAZ : faSort} className={sorted ? "text-danger" : "text-secondary opacity-50"} size="sm" />
                            </button> : <table.FlexRender header={header} />)}
                        </th>;
                    })}</tr>)}</thead>
                    <tbody>{hasRows ? table.getRowModel().rows.map(row => <tr key={row.id}>
                        {row.getAllCells().map(cell => <td key={cell.id} data-column={cell.column.id}><table.FlexRender cell={cell} /></td>)}
                    </tr>) : <tr><td colSpan={table.getHeaderGroups()[0]?.headers.length ?? 1} className="text-center py-5 text-secondary">
                        {search ? "Không tìm thấy sản phẩm phù hợp." : "Chưa có sản phẩm trong danh sách."}
                    </td></tr>}</tbody>
                </table>
            </div>
            <footer className="d-flex justify-content-between align-items-center flex-wrap gap-2 px-3 py-3 border-top bg-white">
                <span className="text-secondary small">Tổng cộng <strong>{totalRows}</strong> sản phẩm ({activeTab === "NORMAL" ? "Tiêu chuẩn" : "Phối hương"})</span>
                <div className="d-flex align-items-center gap-2">
                    <button type="button" className="btn btn-sm btn-outline-secondary" onClick={() => table.previousPage()} disabled={!table.getCanPreviousPage()} aria-label="Trang trước"><FontAwesomeIcon icon={faChevronLeft} className="me-1" />Trước</button>
                    <span className="small text-secondary px-2">Trang <strong>{pageIndex + 1}</strong> / {Math.max(table.getPageCount(),1)}</span>
                    <button type="button" className="btn btn-sm btn-outline-secondary" onClick={() => table.nextPage()} disabled={!table.getCanNextPage()} aria-label="Trang sau">Sau<FontAwesomeIcon icon={faChevronRight} className="ms-1" /></button>
                </div>
            </footer>
        </>}
    </section>;
}
