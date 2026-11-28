import {
    faBoxOpen,
    faCircleCheck,
    faCircleXmark,
    faTag,
} from "@fortawesome/free-solid-svg-icons";
import { FontAwesomeIcon } from "@fortawesome/react-fontawesome";
import type { FactoryProductStats } from "../../../dto/factory/FactoryProductRes";

interface ProductHeaderProps {
    stats: FactoryProductStats;
}

export function ProductHeader({ stats }: ProductHeaderProps) {
    const cards = [
        { label: "Tổng sản phẩm", value: stats.totalProducts, icon: faBoxOpen, tone: "danger" },
        { label: "Đang kinh doanh", value: stats.forSale, icon: faCircleCheck, tone: "success" },
        { label: "Hết hàng / tồn thấp", value: stats.outOfStock, icon: faCircleXmark, tone: "warning" },
        { label: "Tổng đã bán", value: stats.totalSold, icon: faTag, tone: "info" },
    ] as const;

    return (
        <div className="factory-products-header">
            <header className="factory-products-heading">
                <h2>Quản lý sản phẩm</h2>
                <p>Sản phẩm bán lẻ, công thức phối hương và mẫu nhãn chai của xưởng.</p>
            </header>

            <dl className="factory-products-stats" aria-label="Thống kê sản phẩm">
                {cards.map(card => (
                    <div key={card.label} className="factory-products-stat">
                        <dt>
                            {card.label}
                            <span className={`stat-icon tone-${card.tone}`} aria-hidden="true">
                                <FontAwesomeIcon icon={card.icon} />
                            </span>
                        </dt>
                        <dd>{card.value.toLocaleString("vi-VN")}</dd>
                    </div>
                ))}
            </dl>
        </div>
    );
}
export default ProductHeader;
