import { fallbackCartImage, type CartItem } from "../../data/cartData";

interface OrderProductListProps {
    items: CartItem[];
}

const currencyFormatter = new Intl.NumberFormat("vi-VN");

function formatPrice(price: number) {
    return `${currencyFormatter.format(price)}đ`;
}

export default function OrderProductList({ items }: OrderProductListProps) {
    return (
        <section className="order-success-card">
            <div className="order-success-section-heading d-flex align-items-start justify-content-between">
                <h2>Sản phẩm đã đặt</h2>
                <span>{items.length} sản phẩm</span>
            </div>

            <div className="order-success-product-list d-flex flex-column">
                {items.map((item) => (
                    <article className="order-success-product-row" key={item.id}>
                        <img src={item.image} alt={item.name} onError={(event) => {
                            const image = event.currentTarget;
                            const sources = [...new Set([item.image, ...(item.imageUrls ?? []), fallbackCartImage])];
                            const current = sources.indexOf(image.getAttribute("src") ?? "");
                            const next = sources[current + 1];
                            if (current >= 0 && next) image.src = next;
                        }} />
                        <div>
                            <h3>{item.name}</h3>
                            <p>{item.variant} · Số lượng: {item.quantity}</p>
                            <p>Xưởng: {item.factoryName} • #{item.factoryCode}</p>
                        </div>
                        <strong>{formatPrice(item.price * item.quantity)}</strong>
                    </article>
                ))}
            </div>
        </section>
    );
}
