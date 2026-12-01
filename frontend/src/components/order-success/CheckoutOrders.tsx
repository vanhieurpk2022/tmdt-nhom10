import { Link } from "react-router";
import { formatOrderCode, getPaymentStatusLabel, type CheckoutResponse } from "../../api/OrderService";
import { getOrderStatusView } from "../../data/orderSuccessData";
import { ROUTES } from "../../routes/routes";

export default function CheckoutOrders({ checkout }: { checkout: CheckoutResponse }) {
    return <section className="mb-4" aria-labelledby="checkout-orders-title">
        <div className="d-flex align-items-center justify-content-between gap-2 mb-3">
            <h2 className="h6 fw-semibold mb-0" id="checkout-orders-title">Các đơn theo xưởng</h2>
            <span className="small text-secondary">{checkout.orders.length} đơn hàng</span>
        </div>
        <div className="d-flex flex-column gap-3">
            {checkout.orders.map(order => <article className="border rounded-3 p-3" key={order.id}>
                <div className="d-flex flex-wrap justify-content-between align-items-start gap-2 mb-2">
                    <div><h3 className="h6 fw-semibold mb-1">{order.factoryName}</h3>
                        <span className="small text-secondary">{formatOrderCode(order.id)}</span>
                    </div>
                    <span className={`badge rounded-pill bg-${order.status === "CANCELLED" ? "danger" : order.status === "DELIVERED" ? "success" : "warning"}-subtle text-dark fw-medium`}>
                        {getOrderStatusView(order.status).label}
                    </span>
                </div>
                <p className="small text-secondary mb-2">{order.items.map(item => `${item.productName} × ${item.quantity}`).join(" · ")}</p>
                <p className="small text-secondary mb-2">Vận chuyển: {order.shippingFee.toLocaleString("vi-VN")} ₫
                    {(order.discountAmount ?? 0) > 0 && ` · Giảm giá: ${order.discountAmount!.toLocaleString("vi-VN")} ₫`}
                </p>
                <div className="d-flex flex-wrap justify-content-between align-items-center gap-2">
                    <div><strong>{order.totalPrice.toLocaleString("vi-VN")} ₫</strong>
                        <span className="d-block small text-secondary">{getPaymentStatusLabel(order)}</span>
                    </div>
                    <Link className="btn btn-outline-secondary btn-sm" to={ROUTES.ORDER_DETAIL.replace(":id", String(order.id))}>Xem đơn hàng</Link>
                </div>
            </article>)}
        </div>
    </section>;
}
