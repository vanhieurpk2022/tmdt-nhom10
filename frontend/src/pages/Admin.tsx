import AdminWorkspace from "../components/admin/AdminWorkspace";
import { useCallback, useEffect, useState } from "react";
import OperationsOverviewAdmin from "../components/admin/dashboard/OperationOverviewAdmin";
import "../css/pages/user-admin.css";
import "../css/pages/dashboard/admin.css";
import type { FactoryRegisterResponse } from "../dto/factory/FactoryRegister";
import { AdminService } from "../api/admin/AdminApi";
import axios from "axios";

export function Admin() {
    const [factoryResponse, setFactoryResponse] = useState<FactoryRegisterResponse[]>([]);
    const [, setErrorMessage] = useState("");

    // lấy nhà máy đang đợi duyệt
    const fetchFactory = useCallback(async () => {
        try {
            const res = await AdminService.getFactoryRegis();
            if (res.status == 200) {
                setFactoryResponse(res.data ?? []);
            }
        } catch (error) {
            if (axios.isAxiosError(error)) {
                if (!error.response) {
                    setErrorMessage("Không kết nối được máy chủ, vui lòng thử lại");
                } else {
                    setErrorMessage(error.response.data?.message);
                }
            }
        }
    }, []);

    useEffect(() => {
        fetchFactory();
    }, [fetchFactory]);

    return (
        <AdminWorkspace active="dashboard">

            {/* Main content */}
            <main className="flex-grow-1 p-3 p-lg-4 admin-content" style={{ minWidth: 0 }}>
                <OperationsOverviewAdmin data={factoryResponse} onChanged={fetchFactory} />
            </main>
        </AdminWorkspace>
    );
}
