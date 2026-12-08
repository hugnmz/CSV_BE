import React, { useState } from 'react';
import { Mail, Lock, Eye, EyeOff, ArrowRight } from 'lucide-react';
import { authApi } from '../api/authApi';
import { useAuthStore } from '../stores/authStore';
import { Navigate } from 'react-router-dom';

export default function LoginPage() {
  const { isAuthenticated } = useAuthStore();
  const [email, setEmail] = useState<string>('');
  const [password, setPassword] = useState<string>('');
  const [showPassword, setShowPassword] = useState<boolean>(false);
  const [rememberMe, setRememberMe] = useState<boolean>(true);
  const [isLoading, setIsLoading] = useState<boolean>(false);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  // Hiệu ứng tương tác chuột (Mouse-tracking spotlight & 3D tilt)
  const [mousePos, setMousePos] = useState({ x: -1000, y: -1000 });
  const [tilt, setTilt] = useState({ x: 0, y: 0 });

  if (isAuthenticated) {
    return <Navigate to="/" replace />;
  }

  const handleMouseMove = (e: React.MouseEvent<HTMLDivElement>) => {
    const { clientX, clientY } = e;
    setMousePos({ x: clientX, y: clientY });

    // Tính toán góc nghiêng 3D mượt mà (tối đa ±5 độ) theo tọa độ con trỏ
    const centerX = window.innerWidth / 2;
    const centerY = window.innerHeight / 2;
    const rotateY = Number((((clientX - centerX) / centerX) * 5).toFixed(2));
    const rotateX = Number((-((clientY - centerY) / centerY) * 5).toFixed(2));
    setTilt({ x: rotateX, y: rotateY });
  };

  const handleMouseLeave = () => {
    setMousePos({ x: -1000, y: -1000 });
    setTilt({ x: 0, y: 0 });
  };

  const handleGoogleLogin = async () => {
    try {
      setErrorMessage(null);
      const url = await authApi.getGoogleUrl();
      window.location.href = url;
    } catch (error) {
      console.error('Lỗi lấy Google OAuth URL:', error);
      setErrorMessage('Không thể khởi tạo đăng nhập Google. Vui lòng kiểm tra lại kết nối backend!');
    }
  };

  const handleSubmit = (e: React.FormEvent<HTMLFormElement>) => {
    e.preventDefault();
    setErrorMessage(null);
    setIsLoading(true);

    // Mô phỏng xác thực chuẩn (hiện tại backend hỗ trợ Google OAuth2 chính thống)
    setTimeout(() => {
      setIsLoading(false);
      setErrorMessage('Hiện tại hệ thống ưu tiên Đăng nhập bảo mật qua tài khoản Google trường (@*.edu.vn). Vui lòng chọn "Tiếp tục với Google" bên trên!');
    }, 600);
  };

  return (
    <div
      onMouseMove={handleMouseMove}
      onMouseLeave={handleMouseLeave}
      className="min-h-screen w-full flex items-center justify-center p-4 sm:p-6 lg:p-12 relative overflow-hidden bg-slate-50 font-sans selection:bg-orange-500 selection:text-white"
    >
      {/* HIỆU ỨNG SPOTLIGHT THEO VỊ TRÍ CHUỘT (Interactive Cursor Spotlight) */}
      <div
        className="pointer-events-none absolute inset-0 z-0 transition-opacity duration-300"
        style={{
          background:
            mousePos.x >= 0
              ? `radial-gradient(700px circle at ${mousePos.x}px ${mousePos.y}px, rgba(249, 115, 22, 0.12), rgba(251, 191, 36, 0.05) 35%, transparent 70%)`
              : 'transparent',
        }}
      />

      {/* 1. HỆ THỐNG CÁC KHỐI HÌNH ĐỘNG NỀN (Ambient Animated Gradient Blobs) */}
      <div className="absolute -top-24 -left-24 w-96 h-96 bg-gradient-to-br from-orange-400/20 to-amber-300/25 rounded-full blur-3xl pointer-events-none animate-blob" />
      <div className="absolute -bottom-28 -right-20 w-[420px] h-[420px] bg-gradient-to-tr from-orange-300/20 to-rose-300/15 rounded-full blur-3xl pointer-events-none animate-blob animation-delay-2000" />
      <div className="absolute top-1/2 left-1/4 -translate-y-1/2 w-80 h-80 bg-gradient-to-r from-amber-200/15 to-orange-200/10 rounded-full blur-3xl pointer-events-none animate-blob animation-delay-4000" />

      {/* Lưới chấm bi ambient tinh tế */}
      <div
        className="absolute inset-0 pointer-events-none opacity-[0.25]"
        style={{
          backgroundImage: 'radial-gradient(#CBD5E1 1px, transparent 1px)',
          backgroundSize: '24px 24px',
        }}
      />

      {/* Khung nội dung chính 2 cột - Mở rộng tối đa (max-w-6xl / 7xl) */}
      <main className="relative z-10 w-full max-w-6xl xl:max-w-7xl flex flex-col lg:flex-row items-center justify-center gap-10 lg:gap-14 my-auto">
        
        {/* CỘT TRÁI: TRANH MINH HỌA PHÓNG TO + CÁC THẺ HÌNH ĐỘNG NỔI + TƯƠNG TÁC 3D THEO CHUỘT */}
        <div className="w-full lg:w-[58%] xl:w-[60%] flex items-center justify-center">
          <div className="relative w-full max-w-[580px] lg:max-w-[640px] xl:max-w-[680px]">

            {/* THẺ ĐỘNG 1: TRÊN BÊN TRÁI - PARALLAX THEO CHUỘT */}
            <div
              className="absolute -top-3 -left-2 sm:-top-5 sm:-left-5 z-20 pointer-events-none transition-transform duration-200 ease-out"
              style={{
                transform: `translate3d(${-tilt.y * 3}px, ${-tilt.x * 3}px, 0)`,
              }}
            >
              <div className="bg-white/95 backdrop-blur-md border border-slate-200/90 rounded-2xl py-2 px-3.5 shadow-lg shadow-orange-500/10 flex items-center gap-2.5 animate-float select-none">
                <div className="w-7 h-7 rounded-xl bg-orange-100 flex items-center justify-center text-orange-600">
                  <span className="text-sm">📚</span>
                </div>
                <div>
                  <p className="text-[11px] font-bold text-slate-800 leading-tight">5,000+ Giáo trình</p>
                  <p className="text-[9px] text-slate-400 font-medium leading-tight">Cập nhật mỗi ngày</p>
                </div>
              </div>
            </div>

            {/* THẺ ĐỘNG 2: DƯỚI BÊN PHẢI - PARALLAX THEO CHUỘT */}
            <div
              className="absolute -bottom-3 -right-2 sm:-bottom-5 sm:-right-5 z-20 pointer-events-none transition-transform duration-200 ease-out"
              style={{
                transform: `translate3d(${tilt.y * 3}px, ${tilt.x * 3}px, 0)`,
              }}
            >
              <div className="bg-white/95 backdrop-blur-md border border-slate-200/90 rounded-2xl py-2 px-3.5 shadow-lg shadow-slate-900/10 flex items-center gap-2.5 animate-float-reverse select-none">
                <div className="w-7 h-7 rounded-xl bg-amber-100 flex items-center justify-center text-amber-600">
                  <span className="text-sm">⚡</span>
                </div>
                <div>
                  <p className="text-[11px] font-bold text-slate-800 leading-tight">Tiết kiệm đến 70%</p>
                  <p className="text-[9px] text-slate-400 font-medium leading-tight">Sách cũ & đồ dùng</p>
                </div>
              </div>
            </div>

            {/* THẺ ĐỘNG 3: TRÊN BÊN PHẢI - PARALLAX THEO CHUỘT */}
            <div
              className="hidden sm:block absolute top-6 -right-4 z-20 pointer-events-none transition-transform duration-200 ease-out"
              style={{
                transform: `translate3d(${-tilt.y * 2}px, ${tilt.x * 2}px, 0)`,
              }}
            >
              <div className="bg-white/95 backdrop-blur-md border border-slate-200/90 rounded-full py-1.5 px-3.5 shadow-md shadow-emerald-500/10 flex items-center gap-2 animate-float-delayed select-none">
                <span className="w-2 h-2 rounded-full bg-emerald-500 animate-pulse" />
                <span className="text-[11px] font-semibold text-slate-700">100% Sinh viên thực</span>
              </div>
            </div>

            {/* KHUNG TRANH CHÍNH - TO VÀ NGHIÊNG 3D MƯỢT MÀ THEO CHUỘT */}
            <div
              className="relative w-full rounded-3xl overflow-hidden shadow-[0_20px_50px_rgba(249,115,22,0.12)] border border-slate-200/90 bg-white group transition-all duration-300 ease-out hover:shadow-[0_25px_60px_rgba(249,115,22,0.22)]"
              style={{
                transform: `perspective(1000px) rotateX(${tilt.x}deg) rotateY(${tilt.y}deg)`,
              }}
            >
              <img
                src="/login/Gemini_Generated_Image_1t67m21t67m21t67.png"
                alt="Minh họa Đăng nhập Chợ Sinh Viên - Sách và Đồ cũ"
                className="w-full h-auto object-cover object-center group-hover:scale-[1.03] transition-transform duration-700 ease-out"
              />
            </div>

          </div>
        </div>

        {/* CỘT PHẢI: FORM ĐĂNG NHẬP (NGHIÊNG 3D ĐỐI ỨNG TẠO CHIỀU SÂU) */}
        <div className="w-full lg:w-[42%] xl:w-[40%] flex flex-col justify-center">
          <div
            className="relative bg-white/95 backdrop-blur-sm rounded-3xl p-7 sm:p-9 border border-slate-200/80 shadow-[0_8px_30px_rgba(15,23,42,0.06)] max-w-[430px] w-full mx-auto transition-all duration-300 ease-out hover:shadow-[0_12px_40px_rgba(15,23,42,0.1)]"
            style={{
              transform: `perspective(1000px) rotateX(${-tilt.x * 0.4}deg) rotateY(${-tilt.y * 0.4}deg)`,
            }}
          >
            
            {/* HUY HIỆU THƯƠNG HIỆU VỚI CHẤM NHẤP NHÁY (PULSE DOT) */}
            <div className="inline-flex items-center gap-2 px-3 py-1 rounded-full bg-orange-50 border border-orange-100/80 text-orange-600 text-xs font-semibold mb-4 select-none">
              <span className="relative flex h-2 w-2">
                <span className="animate-ping absolute inline-flex h-full w-full rounded-full bg-orange-400 opacity-75" />
                <span className="relative inline-flex rounded-full h-2 w-2 bg-orange-500" />
              </span>
              Chợ Sinh Viên
            </div>

            {/* TIÊU ĐỀ LỜI CHÀO */}
            <div className="mb-6">
              <h1 className="text-2xl sm:text-3xl font-bold text-slate-900 tracking-tight leading-tight">
                Chào mừng bạn!
              </h1>
              <p className="text-slate-500 text-xs sm:text-sm mt-1 font-normal leading-relaxed">
                Khám phá hàng ngàn món đồ và sách giáo trình từ cộng đồng sinh viên.
              </p>
            </div>

            {/* THÔNG BÁO LỖI NẾU CÓ */}
            {errorMessage && (
              <div className="mb-4 p-3 bg-red-50 border border-red-200 text-red-700 text-xs rounded-xl leading-relaxed">
                {errorMessage}
              </div>
            )}

            {/* NÚT ĐĂNG NHẬP GOOGLE */}
            <button
              type="button"
              onClick={handleGoogleLogin}
              className="w-full py-2.5 px-4 rounded-xl border border-slate-200 bg-white hover:bg-slate-50 hover:border-slate-300 text-slate-700 font-medium text-xs sm:text-sm transition-all duration-200 shadow-2xs active:scale-[0.99] flex items-center justify-center gap-2.5 cursor-pointer hover:shadow-xs"
            >
              <svg className="w-4 h-4 flex-shrink-0" viewBox="0 0 24 24">
                <path fill="#4285F4" d="M22.56 12.25c0-.78-.07-1.53-.2-2.25H12v4.26h5.92c-.26 1.37-1.04 2.53-2.21 3.31v2.77h3.57c2.08-1.92 3.28-4.74 3.28-8.09z" />
                <path fill="#34A853" d="M12 23c2.97 0 5.46-.98 7.28-2.66l-3.57-2.77c-.98.66-2.23 1.06-3.71 1.06-2.86 0-5.29-1.93-6.16-4.53H2.18v2.84C3.99 20.53 7.7 23 12 23z" />
                <path fill="#FBBC05" d="M5.84 14.09c-.22-.66-.35-1.36-.35-2.09s.13-1.43.35-2.09V7.06H2.18C1.43 8.55 1 10.22 1 12s.43 3.45 1.18 4.94l2.85-2.22.81-.63z" />
                <path fill="#EA4335" d="M12 5.38c1.62 0 3.06.56 4.21 1.64l3.15-3.15C17.45 2.09 14.97 1 12 1 7.7 1 3.99 3.47 2.18 7.06l3.66 2.84c.87-2.6 3.3-4.52 6.16-4.52z" />
              </svg>
              <span>Tiếp tục với Google</span>
            </button>

            {/* DÒNG PHÂN CÁCH TINH GỌN */}
            <div className="relative flex py-4 items-center">
              <div className="flex-grow border-t border-slate-200" />
              <span className="flex-shrink mx-3 text-[11px] tracking-wider text-slate-400 font-semibold uppercase">
                HOẶC EMAIL
              </span>
              <div className="flex-grow border-t border-slate-200" />
            </div>

            {/* FORM EMAIL & MẬT KHẨU */}
            <form className="space-y-3.5" onSubmit={handleSubmit}>
              {/* TRƯỜNG EMAIL */}
              <div>
                <label className="block text-xs font-semibold text-slate-700 mb-1.5">
                  Email
                </label>
                <div className="relative flex items-center bg-slate-50/70 border border-slate-200 rounded-xl px-3.5 py-2.5 focus-within:border-orange-500 focus-within:bg-white focus-within:ring-2 focus-within:ring-orange-500/10 transition-all">
                  <Mail className="text-slate-400 w-4 h-4 mr-2.5 pointer-events-none flex-shrink-0" />
                  <input
                    type="email"
                    required
                    value={email}
                    onChange={(e) => setEmail(e.target.value)}
                    placeholder="nguyenvana@st.edu.vn"
                    className="w-full bg-transparent text-xs sm:text-sm text-slate-900 placeholder:text-slate-400 outline-none font-normal"
                  />
                </div>
              </div>

              {/* TRƯỜNG MẬT KHẨU */}
              <div>
                <label className="block text-xs font-semibold text-slate-700 mb-1.5">
                  Mật khẩu
                </label>
                <div className="relative flex items-center bg-slate-50/70 border border-slate-200 rounded-xl px-3.5 py-2.5 focus-within:border-orange-500 focus-within:bg-white focus-within:ring-2 focus-within:ring-orange-500/10 transition-all">
                  <Lock className="text-slate-400 w-4 h-4 mr-2.5 pointer-events-none flex-shrink-0" />
                  <input
                    type={showPassword ? 'text' : 'password'}
                    required
                    value={password}
                    onChange={(e) => setPassword(e.target.value)}
                    placeholder="••••••••"
                    className="w-full bg-transparent text-xs sm:text-sm text-slate-900 placeholder:text-slate-400 outline-none font-normal"
                  />
                  <button
                    type="button"
                    onClick={() => setShowPassword(!showPassword)}
                    className="ml-2 text-slate-400 hover:text-slate-600 focus:outline-none transition-colors cursor-pointer"
                  >
                    {showPassword ? <Eye className="w-4 h-4" /> : <EyeOff className="w-4 h-4" />}
                  </button>
                </div>
              </div>

              {/* GHI NHỚ & QUÊN MẬT KHẨU */}
              <div className="flex items-center justify-between text-xs pt-0.5">
                <label className="flex items-center gap-2 text-slate-600 cursor-pointer select-none">
                  <input
                    type="checkbox"
                    checked={rememberMe}
                    onChange={(e) => setRememberMe(e.target.checked)}
                    className="w-3.5 h-3.5 rounded text-orange-500 focus:ring-orange-500/30 accent-orange-500 border-slate-300"
                  />
                  <span className="text-[11px] sm:text-xs">Ghi nhớ tôi</span>
                </label>
                <button
                  type="button"
                  className="font-medium text-xs text-orange-600 hover:text-orange-700 hover:underline cursor-pointer"
                >
                  Quên mật khẩu?
                </button>
              </div>

              {/* NÚT SUBMIT ĐĂNG NHẬP VỚI HIỆU ỨNG HOVER */}
              <button
                type="submit"
                disabled={isLoading}
                className="w-full mt-3 py-3 bg-orange-500 hover:bg-orange-600 text-white font-semibold rounded-xl shadow-[0_4px_14px_rgba(249,115,22,0.3)] hover:shadow-[0_6px_20px_rgba(249,115,22,0.4)] flex items-center justify-center gap-2 tracking-wide text-xs sm:text-sm uppercase transition-all duration-200 active:scale-[0.99] disabled:opacity-60 cursor-pointer group"
              >
                <span>{isLoading ? 'ĐANG XÁC THỰC...' : 'ĐĂNG NHẬP'}</span>
                <ArrowRight className="w-4 h-4 group-hover:translate-x-1 transition-transform duration-200" />
              </button>
            </form>

            {/* ĐIỀU HƯỚNG ĐĂNG KÝ */}
            <div className="text-center mt-5 text-xs text-slate-500">
              Chưa có tài khoản?{' '}
              <button
                type="button"
                className="font-semibold text-orange-600 hover:text-orange-700 hover:underline ml-1 cursor-pointer"
              >
                Đăng ký ngay
              </button>
            </div>

            {/* ĐIỀU KHOẢN VÀ CHÍNH SÁCH */}
            <div className="border-t border-slate-100 mt-5 pt-3.5 flex items-center justify-center gap-3 text-[11px] text-slate-400 font-normal">
              <a href="#terms" className="hover:text-slate-600 transition-colors">Điều khoản</a>
              <span>•</span>
              <a href="#privacy" className="hover:text-slate-600 transition-colors">Chính sách bảo mật</a>
            </div>

          </div>
        </div>

      </main>
    </div>
  );
}