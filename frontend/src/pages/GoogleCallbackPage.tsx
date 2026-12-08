import { useNavigate, useSearchParams } from 'react-router-dom';
import { useAuthStore } from '../stores/authStore';
import { authApi } from '../api/authApi';
import { useEffect, useRef, useState } from 'react';
import { Loader2, AlertCircle } from 'lucide-react';

export default function GoogleCallbackPage() {
    const [searchParams] = useSearchParams();
    const navigate = useNavigate();
    const setAuth = useAuthStore((s) => s.setAuth);

    const [err, setErr] = useState<string | null>(null);
    const hasCalled = useRef(false);

    useEffect(() => {
        if (hasCalled.current) return;
        hasCalled.current = true;

        const googleErr = searchParams.get('error');
        const code = searchParams.get('code');

        if (googleErr) {
            setErr('Bạn đã hủy hoặc từ chối đăng nhập Google.');
            return;
        }

        if (!code) {
            setErr('Không nhận được mã xác thực từ Google.');
            return;
        }

        authApi.loginWithGoogleCode(code)
            .then((data) => {
                setAuth(data.accessToken, data.user);
                navigate('/', { replace: true });
            })
            .catch((error: unknown) => {
                const message =
                    (error as { response?: { data?: { errors?: string; message?: string } } })
                        ?.response?.data?.errors ||
                    (error as { response?: { data?: { message?: string } } })
                        ?.response?.data?.message ||
                    (error as Error)?.message ||
                    'Đăng nhập thất bại. Vui lòng thử lại.';
                setErr(message);
            });
    }, [searchParams, navigate, setAuth]);

    if (err) {
        return (
            <div className="min-h-screen w-full flex items-center justify-center p-4 bg-slate-50 font-sans">
                <div className="max-w-md w-full bg-white rounded-3xl p-8 border border-slate-200/80 shadow-[0_4px_24px_rgba(15,23,42,0.04)] text-center">
                    <div className="w-14 h-14 mx-auto mb-4 bg-red-50 text-red-500 rounded-full flex items-center justify-center">
                        <AlertCircle className="w-8 h-8" />
                    </div>
                    <h2 className="text-xl font-bold text-slate-900 mb-2">Đăng nhập thất bại</h2>
                    <p className="text-sm text-slate-600 mb-6">{err}</p>
                    <button
                        onClick={() => navigate('/login', { replace: true })}
                        className="w-full py-3 bg-orange-500 hover:bg-orange-600 text-white font-semibold rounded-xl transition-all shadow-sm active:scale-[0.99] cursor-pointer"
                    >
                        Quay lại trang đăng nhập
                    </button>
                </div>
            </div>
        );
    }

    return (
        <div className="min-h-screen w-full flex flex-col items-center justify-center p-4 bg-slate-50 font-sans">
            <div className="flex flex-col items-center gap-4">
                <Loader2 className="w-10 h-10 text-orange-500 animate-spin" />
                <p className="text-slate-700 font-medium text-base">Đang xác thực với Google, vui lòng chờ...</p>
            </div>
        </div>
    );
}