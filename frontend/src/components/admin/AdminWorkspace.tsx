import { useState, type CSSProperties, type ReactNode } from "react";
import { Link } from "react-router";
import { Offcanvas } from "react-bootstrap";
import { FontAwesomeIcon } from "@fortawesome/react-fontawesome";
import { faBars } from "@fortawesome/free-solid-svg-icons";
import SidebarAdmin from "./dashboard/SideBarAdmin";
import { useAdminSidebar } from "../../api/AdminSidebarContext";
import { ROUTES } from "../../routes/routes";
import "../../css/pages/admin/workspace.css";

type AdminSection = "dashboard" | "factory" | "customer" | "order" | "product" | "settlement" | "refund";
const sectionProps = {
    dashboard: { isDashboard: true }, customer: { isCustomer: true }, order: { isOrder: true },
    product: { isProduct: true }, settlement: { isSettlement: true }, refund: { isRefund: true },
    factory: { isWorkshopManagement: true },
};

export default function AdminWorkspace({ active, children }: { active: AdminSection; children: ReactNode }) {
    const { isCollapsed, toggleSidebar } = useAdminSidebar();
    const [mobileOpen, setMobileOpen] = useState(false);
    const style = { "--admin-sidebar-width": isCollapsed ? "72px" : "250px" } as CSSProperties;
    return <div className={`admin-customer-page admin-workspace admin-workspace-${active}`} style={style}>
        <aside className="admin-workspace-sidebar" aria-label="Điều hướng quản trị">
            <SidebarAdmin {...sectionProps[active]} collapsed={isCollapsed} onToggleCollapse={toggleSidebar} />
        </aside>
        <div className="admin-mobile-bar">
            <Link to={ROUTES.ADMIN_DASHBOARD}>Oilia Admin</Link>
            <button type="button" className="btn btn-light border" aria-label="Mở menu quản trị"
                aria-expanded={mobileOpen} onClick={() => setMobileOpen(true)}>
                <FontAwesomeIcon icon={faBars} /> Menu
            </button>
        </div>
        <div className="admin-workspace-body">{children}</div>
        <Offcanvas show={mobileOpen} onHide={() => setMobileOpen(false)} className="admin-mobile-menu" aria-labelledby="admin-mobile-menu-title">
            <Offcanvas.Title id="admin-mobile-menu-title" className="visually-hidden">Menu quản trị</Offcanvas.Title>
            <Offcanvas.Body className="p-0" onClickCapture={event => {
                if ((event.target as HTMLElement).closest("a")) setMobileOpen(false);
            }}>
                <SidebarAdmin {...sectionProps[active]} collapsed={false} onToggleCollapse={() => setMobileOpen(false)} />
            </Offcanvas.Body>
        </Offcanvas>
    </div>;
}
