import { useState } from 'react';
import { Navigate } from 'react-router-dom';
import { AlertCircle, BookOpen, Loader2, MessageSquare, ShieldCheck } from 'lucide-react';
import { authApi } from '../api/authApi';
import { useAuthStore } from '../stores/authStore';

export default function LoginPage() {
  const { isAuthenticated } = useAuthStore();
  const [isLoading, setIsLoading] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  if (isAuthenticated) {
    return <Navigate to="/" replace />;
  }

  const handleGoogleLogin = async () => {
    try {
      setIsLoading(true);
      setErrorMessage(null);
      const url = await authApi.getGoogleUrl();
      window.location.href = url;
    } catch {
      setErrorMessage('Không thể đăng nhập lúc này. Vui lòng thử lại.');
      setIsLoading(false);
    }
  };

  return (
    <div className="flex min-h-screen w-full items-center justify-center bg-slate-50 px-4 py-10 font-sans text-slate-900">
      <main className="grid w-full max-w-4xl grid-cols-1 overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-sm lg:grid-cols-12">
        {/* Cột giới thiệu gọn */}
        <section className="flex flex-col justify-between bg-orange-600 p-8 text-white lg:col-span-6 lg:p-10">
          <div className="space-y-6">
            <div className="inline-flex items-center gap-2.5">
              <div className="flex h-9 w-9 items-center justify-center rounded-xl bg-white text-xs font-bold text-orange-600">
                SV
              </div>
              <span className="text-base font-bold tracking-tight">Chợ Sinh Viên</span>
            </div>

            <div className="space-y-2.5">
              <h1 className="text-2xl font-bold leading-tight tracking-tight sm:text-3xl">
                Trao đổi giáo trình và đồ dùng ngay trong cộng đồng sinh viên.
              </h1>
              <p className="text-sm leading-relaxed text-orange-100">
                Tìm nhanh sách cũ, đồ học tập và kết nối trực tiếp với bạn cùng trường.
              </p>
            </div>
          </div>

          <ul className="mt-8 space-y-3 border-t border-white/20 pt-6 text-sm text-orange-50">
            <li className="flex items-center gap-3">
              <BookOpen className="h-4 w-4 shrink-0" aria-hidden="true" />
              <span>Giáo trình, tài liệu và đồ dùng sinh viên</span>
            </li>
            <li className="flex items-center gap-3">
              <MessageSquare className="h-4 w-4 shrink-0" aria-hidden="true" />
              <span>Nhắn tin và gọi trao đổi nhanh gọn</span>
            </li>
            <li className="flex items-center gap-3">
              <ShieldCheck className="h-4 w-4 shrink-0" aria-hidden="true" />
              <span>Đăng nhập an toàn qua tài khoản Google</span>
            </li>
          </ul>
        </section>

        {/* Cột đăng nhập */}
        <section className="flex flex-col justify-center p-8 lg:col-span-6 lg:p-10">
          <div className="mx-auto w-full max-w-sm space-y-6">
            <div className="space-y-1.5">
              <h2 className="text-xl font-bold tracking-tight text-slate-900">Đăng nhập</h2>
              <p className="text-sm text-slate-500">
                Sử dụng tài khoản Google để tiếp tục vào Chợ Sinh Viên.
              </p>
            </div>

            {errorMessage && (
              <div
                role="alert"
                className="flex items-start gap-2 rounded-xl border border-rose-200 bg-rose-50 p-3 text-xs text-rose-700"
              >
                <AlertCircle className="mt-0.5 h-4 w-4 shrink-0" aria-hidden="true" />
                <span>{errorMessage}</span>
              </div>
            )}

            <button
              type="button"
              onClick={() => void handleGoogleLogin()}
              disabled={isLoading}
              className="flex min-h-12 w-full items-center justify-center gap-3 rounded-xl border border-slate-200 bg-white px-4 text-sm font-semibold text-slate-800 shadow-2xs transition-colors hover:border-slate-300 hover:bg-slate-50 disabled:opacity-60"
            >
              {isLoading ? (
                <Loader2 className="h-5 w-5 animate-spin text-orange-600" aria-hidden="true" />
              ) : (
                <svg className="h-5 w-5 shrink-0" viewBox="0 0 24 24" aria-hidden="true">
                  <path
                    fill="#4285F4"
                    d="M22.56 12.25c0-.78-.07-1.53-.2-2.25H12v4.26h5.92c-.26 1.37-1.04 2.53-2.21 3.31v2.77h3.57c2.08-1.92 3.28-4.74 3.28-8.09z"
                  />
                  <path
                    fill="#34A853"
                    d="M12 23c2.97 0 5.46-.98 7.28-2.66l-3.57-2.77c-.98.66-2.23 1.06-3.71 1.06-2.86 0-5.29-1.93-6.16-4.53H2.18v2.84C3.99 20.53 7.7 23 12 23z"
                  />
                  <path
                    fill="#FBBC05"
                    d="M5.84 14.09c-.22-.66-.35-1.36-.35-2.09s.13-1.43.35-2.09V7.07H2.18C1.43 8.55 1 10.22 1 12s.43 3.45 1.18 4.93l2.85-2.22.81-.62z"
                  />
                  <path
                    fill="#EA4335"
                    d="M12 5.38c1.62 0 3.06.56 4.21 1.64l3.15-3.15C17.45 2.09 14.97 1 12 1 7.7 1 3.99 3.47 2.18 7.07l3.66 2.84c.87-2.6 3.3-4.53 6.16-4.53z"
                  />
                </svg>
              )}
              <span>{isLoading ? 'Đang chuyển hướng...' : 'Tiếp tục với Google'}</span>
            </button>

            <p className="text-xs leading-relaxed text-slate-400">
              Ưu tiên tài khoản email sinh viên để được gắn huy hiệu xác thực.
            </p>
          </div>
        </section>
      </main>
    </div>
  );
}
