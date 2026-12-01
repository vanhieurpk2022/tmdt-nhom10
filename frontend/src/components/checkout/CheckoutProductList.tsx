import { fallbackCartImage, type CartItem } from "../../data/cartData";
import CheckoutSectionTitle from "./CheckoutSectionTitle";
import type { CheckoutQuote } from "../../api/OrderService";

interface CheckoutProductListProps {
    items: CartItem[];
    isLoading?: boolean;
    quote?: CheckoutQuote | null;
}

const currencyFormatter = new Intl.NumberFormat("vi-VN");

function formatPrice(price: number) {
    return `${currencyFormatter.format(price)} ₫`;
}

function ProductRow({ item }: { item: CartItem }) {
    return <article className="checkout-product-row">
        <div className="checkout-product-thumb">
            <img src={item.image} alt={item.name} onError={(event) => { event.currentTarget.src = fallbackCartImage; }} />
        </div>
        <div className="checkout-product-main">
            <div className="d-flex align-items-center gap-2 flex-wrap">
                <h3>{item.name}</h3>
                <span className={`checkout-stock-badge ${item.inStock ? "" : "checkout-stock-badge-empty"}`}>
                    {item.stockStatus ?? (item.inStock ? "Còn hàng" : "Hết hàng")}
                </span>
            </div>
            <p>{item.variant} · {item.origin}</p>
            <p>Xưởng: {item.factoryName} · #{item.factoryCode}</p>
            <p>Số lượng: {item.quantity}</p>
        </div>
        <strong>{formatPrice(item.price * item.quantity)}</strong>
    </article>;
}

export default function CheckoutProductList({ items, quote, isLoading = false }: CheckoutProductListProps) {
    const grouped = quote && quote.factories.length > 1;
    return (
        <section className="checkout-block">
            <CheckoutSectionTitle
                index={1}
                title="Sản phẩm trong đơn"
                action={<span className="checkout-muted-count">{items.length} sản phẩm</span>}
            />

            <div className={grouped ? "d-flex flex-column gap-3" : "checkout-product-list d-flex flex-column"}>
                {isLoading && (
                    <div className="checkout-empty-state">
                        <div className="spinner-border spinner-border-sm text-danger" role="status" aria-hidden="true" />
                        <span>Đang tải sản phẩm thanh toán...</span>
                    </div>
                )}

                {!isLoading && items.length === 0 && (
                    <div className="checkout-empty-state">
                        <strong>Chưa có sản phẩm để thanh toán</strong>
                        <span>Hãy quay lại giỏ hàng và chọn sản phẩm cần đặt.</span>
                    </div>
                )}

                {!isLoading && (grouped ? quote.factories.map(part => (
                    <section className="checkout-product-list" key={part.factoryId} aria-label={`Đơn của ${part.factoryName}`}>
                        <div className="d-flex flex-wrap justify-content-between gap-2 p-3 border-bottom bg-light">
                            <h3 className="h6 mb-0 fw-semibold">{part.factoryName}</h3>
                            <span className="small text-secondary">Phí vận chuyển: {formatPrice(part.shippingFee)}</span>
                        </div>
                        {items.filter(item => part.cartItemIds.includes(item.id)).map(item => <ProductRow key={item.id} item={item} />)}
                    </section>
                )) : items.map(item => <ProductRow key={item.id} item={item} />))}
            </div>
        </section>
    );
}
