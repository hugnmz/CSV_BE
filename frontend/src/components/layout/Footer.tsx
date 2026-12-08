export default function Footer() {
  return (
    <footer className="w-full shrink-0 border-t border-slate-200/80 bg-white py-3 px-4 sm:px-6 text-xs font-sans text-slate-500 select-none z-30">
      <div className="max-w-7xl mx-auto flex flex-col sm:flex-row items-center justify-between gap-3">
        
        {/* LOGO */}
        <div className="flex items-center gap-2 font-bold text-xs tracking-wider text-slate-800">
          <span className="w-5 h-5 rounded-md bg-orange-500 text-white flex items-center justify-center text-[10px]">
            SV
          </span>
          <span>CHỢ SINH VIÊN</span>
        </div>

        {/* LIÊN KẾT BẢN TIN */}
        <nav className="flex items-center gap-5 uppercase text-[11px] font-semibold flex-wrap justify-center text-slate-600">
          <a href="#about" className="hover:text-slate-900 transition-colors">VỀ CHÚNG TÔI</a>
          <a href="#terms" className="hover:text-slate-900 transition-colors">ĐIỀU KHOẢN</a>
          <a href="#support" className="hover:text-slate-900 transition-colors">HỖ TRỢ</a>
          <a href="#experimental" className="hover:text-slate-900 transition-colors">TRƯỜNG THỬ NGHIỆM</a>
        </nav>

        {/* COPYRIGHT */}
        <p className="text-[11px] text-slate-400 font-normal">
          © 2024 Chợ Sinh Viên - Đồng hành cùng sinh viên
        </p>
      </div>
    </footer>
  );
}
