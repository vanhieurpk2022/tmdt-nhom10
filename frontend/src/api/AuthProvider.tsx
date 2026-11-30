import { useEffect, useState } from "react";
import { authService } from "./AuthService";
import { type UserResponse, AuthContext } from "./AuthContext";
import { useNavigate } from "react-router";
import { ROUTES } from "../routes/routes";

export function AuthProvider({ children }: { children: React.ReactNode }) {
    const [user, setUser] = useState<UserResponse | null>(null);
    const [loading, setLoading] = useState(true);
    const navigate = useNavigate();

    useEffect(() => {
        let cancelled = false;

        const loadUser = async () => {
            try {
                const res = await authService.getCurrentUser();

                if (cancelled) return;

                if (res?.status === 200) {
                    setUser(res.data);
                } else {
                    setUser(null);
                }
            } catch {
                if (!cancelled) {
                    setUser(null);
                }
            } finally {
                if (!cancelled) {
                    setLoading(false);
                }
            }
        };

        loadUser();

        return () => {
            cancelled = true;
        };
    }, []);

    useEffect(() => {
        const onSessionExpired = () => {
            setUser(null);
        };
        const onFactoryBlocked = (event: Event) => {
            const message = (event as CustomEvent<{ message?: string }>).detail?.message
                || "Xưởng của bạn đã bị khóa. Vui lòng liên hệ quản trị viên.";
            setUser(null);
            navigate(ROUTES.LOGIN, { replace: true, state: { error: message } });
        };
        window.addEventListener("auth:session-expired", onSessionExpired);
        window.addEventListener("auth:factory-blocked", onFactoryBlocked);
        return () => {
            window.removeEventListener("auth:session-expired", onSessionExpired);
            window.removeEventListener("auth:factory-blocked", onFactoryBlocked);
        };
    }, [navigate]);

    useEffect(() => {
        if (!user?.role.some(role => ["FACTORY", "STAFF"].includes(role.replace(/^ROLE_/, "")))) return;
        // Phát hiện xưởng vừa bị khóa cả khi người dùng đang để yên một trang quản lý.
        const checkAccess = () => {
            if (document.visibilityState === "visible") void authService.getCurrentUser().catch(() => {});
        };
        const interval = window.setInterval(checkAccess, 30_000);
        window.addEventListener("focus", checkAccess);
        return () => {
            window.clearInterval(interval);
            window.removeEventListener("focus", checkAccess);
        };
    }, [user]);

    return (
        <AuthContext.Provider
            value={{
                user,
                loading,
                setUser,
                setLoading,
            }}
        >
            {children}
        </AuthContext.Provider>
    );
}
