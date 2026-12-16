export default function Footer() {
  return (
    <footer className="w-full shrink-0 border-t border-slate-200/80 bg-white py-4 text-xs text-slate-500 select-none">
      <div className="mx-auto flex max-w-7xl flex-col items-center justify-between gap-2 px-4 sm:flex-row sm:px-6 lg:px-8">
        <div className="flex items-center gap-2 font-semibold text-slate-800">
          <span className="flex h-5 w-5 items-center justify-center rounded-md bg-orange-600 text-[10px] font-bold text-white">
            SV
          </span>
          <span>Chợ Sinh Viên</span>
        </div>

        <p className="text-xs text-slate-500">
          © {new Date().getFullYear()} Chợ Sinh Viên · Trao đổi đồ cũ sinh viên
        </p>
      </div>
    </footer>
  );
}
