import { useState, useEffect } from 'react';
import { Search, Home, Edit3, Mail, Bell, User as UserIcon } from 'lucide-react';
import { Link, useLocation } from 'react-router-dom';
import { useAuthStore } from '../../stores/authStore';
import { useChatStore } from '../../stores/chatStore';

interface HeaderProps {
  searchKeyword: string;
  onSearchChange: (keyword: string) => void;
  onOpenCreateModal: () => void;
}

export default function Header({ searchKeyword, onSearchChange, onOpenCreateModal }: HeaderProps) {
  const { user } = useAuthStore();
  const { toggleDrawer, unreadCount } = useChatStore();
  const location = useLocation();
  const [localKeyword, setLocalKeyword] = useState(searchKeyword);

  useEffect(() => {
    setLocalKeyword(searchKeyword);
  }, [searchKeyword]);

  const handleSearchSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    onSearchChange(localKeyword);
  };

  const isHome = location.pathname === '/';

  return (
    <header className="sticky top-0 z-40 bg-white/95 backdrop-blur-md border-b border-slate-200/80 px-4 sm:px-6 py-2.5 shadow-2xs">
      <div className="max-w-7xl mx-auto flex items-center justify-between gap-4">

        {/* LOGO "CHỢ SINH VIÊN" */}
        <Link to="/" className="flex items-center gap-2.5 select-none flex-shrink-0 group">
          <div className="w-8 h-8 rounded-xl bg-orange-500 group-hover:bg-orange-600 text-white font-bold flex items-center justify-center text-xs tracking-wider shadow-xs transition-colors">
            SV
          </div>
          <span className="font-bold text-base tracking-tight text-slate-900 group-hover:text-orange-600 hidden sm:inline transition-colors">
            Chợ Sinh Viên
          </span>
        </Link>

        {/* THANH TÌM KIẾM TINH GỌN */}
        <form onSubmit={handleSearchSubmit} className="flex-1 max-w-md hidden md:block">
          <div className="relative flex items-center bg-slate-100/70 hover:bg-slate-100 focus-within:bg-white focus-within:ring-2 focus-within:ring-orange-500/10 focus-within:border-orange-400 border border-transparent rounded-xl px-3 py-1.5 transition-all shadow-2xs">
            <Search className="w-3.5 h-3.5 text-slate-400 mr-2 pointer-events-none flex-shrink-0" />
            <input
              type="text"
              value={localKeyword}
              onChange={(e) => {
                setLocalKeyword(e.target.value);
                // Nếu ở trang chủ, có thể tìm kiếm trực tiếp
                if (isHome) {
                  onSearchChange(e.target.value);
                }
              }}
              placeholder="Tìm kiếm giáo trình, đồ dùng..."
              className="w-full bg-transparent text-xs text-slate-900 placeholder:text-slate-400 focus:outline-none font-normal"
            />
          </div>
        </form>

        {/* MENU ĐIỀU HƯỚNG */}
        <nav className="flex items-center gap-1 sm:gap-2 text-xs font-semibold">
          <Link
            to="/"
            className={`flex items-center gap-1.5 px-3 py-1.5 rounded-xl transition-colors ${
              isHome
                ? 'text-orange-600 bg-orange-50'
                : 'text-slate-600 hover:text-slate-900 hover:bg-slate-100'
            }`}
          >
            <Home className="w-4 h-4" />
            <span className="hidden sm:inline">TRANG CHỦ</span>
          </Link>

          <button
            type="button"
            onClick={onOpenCreateModal}
            className="flex items-center gap-1.5 text-slate-600 hover:text-slate-900 hover:bg-slate-100 px-3 py-1.5 rounded-xl transition-colors cursor-pointer"
          >
            <Edit3 className="w-4 h-4" />
            <span className="hidden sm:inline">ĐĂNG TIN</span>
          </button>

          <button
            type="button"
            onClick={toggleDrawer}
            className="relative flex items-center gap-1.5 text-slate-600 hover:text-slate-900 hover:bg-slate-100 px-3 py-1.5 rounded-xl transition-colors cursor-pointer"
            title="Mở hộp thư tin nhắn"
          >
            <Mail className="w-4 h-4" />
            <span className="hidden sm:inline">THƯ TỪ</span>
            {unreadCount > 0 && (
              <span className="bg-rose-500 text-white text-[10px] min-w-4 h-4 px-1 rounded-full flex items-center justify-center font-bold animate-pulse">
                {unreadCount > 99 ? '99+' : unreadCount}
              </span>
            )}
          </button>
        </nav>

        {/* TIỆN ÍCH & AVATAR */}
        <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={() => alert('Thông báo sẽ có ở Sprint 5!')}
            className="p-2 text-slate-500 hover:text-slate-800 hover:bg-slate-100 rounded-xl transition-colors cursor-pointer"
          >
            <Bell className="w-4 h-4" />
          </button>

          {/* AVATAR — click vào dẫn tới trang hồ sơ cá nhân */}
          <Link
            to={user ? `/users/${user.id}` : '/login'}
            title={user?.fullName ?? 'Hồ sơ cá nhân'}
            className="w-8 h-8 rounded-full border border-slate-200 overflow-hidden bg-slate-100 shadow-2xs flex items-center justify-center hover:ring-2 hover:ring-orange-400/30 transition-all"
          >
            {user?.avatarUrl ? (
              <img src={user.avatarUrl} alt={user.fullName} className="w-full h-full object-cover" />
            ) : (
              <UserIcon className="w-4 h-4 text-slate-400" />
            )}
          </Link>
        </div>

      </div>
    </header>
  );
}
