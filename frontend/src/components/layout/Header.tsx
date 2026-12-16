import { useState } from 'react';
import {
  Search,
  Home,
  Plus,
  MessageSquare,
  Bell,
  User as UserIcon,
  Settings,
  LogOut,
  X,
} from 'lucide-react';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import { useAuthStore } from '../../stores/authStore';
import { useChatStore } from '../../stores/chatStore';
import {
  Avatar,
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuLabel,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from '../ui';

interface HeaderProps {
  searchKeyword: string;
  onSearchChange: (keyword: string) => void;
  onOpenCreateModal: () => void;
  onLogout: () => void;
  isLoggingOut?: boolean;
}

export default function Header({
  searchKeyword,
  onSearchChange,
  onOpenCreateModal,
  onLogout,
  isLoggingOut = false,
}: HeaderProps) {
  const { user } = useAuthStore();
  const { toggleDrawer, unreadCount } = useChatStore();
  const location = useLocation();
  const navigate = useNavigate();

  const [draftKeyword, setDraftKeyword] = useState<string | null>(null);
  const [mobileSearchOpen, setMobileSearchOpen] = useState(false);

  const isHome = location.pathname === '/';
  const inputValue = draftKeyword ?? searchKeyword;

  const handleInputChange = (value: string) => {
    setDraftKeyword(value);
    if (isHome) {
      onSearchChange(value);
    }
  };

  const handleSearchSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    onSearchChange(inputValue);
    setDraftKeyword(null);
    setMobileSearchOpen(false);
  };

  const handleClearSearch = () => {
    setDraftKeyword(null);
    onSearchChange('');
  };

  return (
    <header className="sticky top-0 z-40 border-b border-slate-200/80 bg-white/95 backdrop-blur-md">
      <div className="mx-auto flex h-16 max-w-7xl items-center justify-between gap-3 px-4 sm:px-6 lg:px-8">
        {/* Logo */}
        <Link to="/" className="group flex shrink-0 items-center gap-2.5 select-none">
          <div className="flex h-9 w-9 items-center justify-center rounded-xl bg-orange-600 text-xs font-bold tracking-wide text-white shadow-xs transition-colors group-hover:bg-orange-700">
            SV
          </div>
          <span className="hidden text-base font-bold tracking-tight text-slate-900 transition-colors group-hover:text-orange-600 sm:inline">
            Chợ Sinh Viên
          </span>
        </Link>

        {/* Thanh tìm kiếm Desktop */}
        <form onSubmit={handleSearchSubmit} className="hidden flex-1 max-w-md md:block">
          <div className="relative flex items-center rounded-lg border border-slate-200 bg-slate-50 px-3 py-2 transition-colors focus-within:border-orange-500 focus-within:bg-white focus-within:ring-2 focus-within:ring-orange-500/15">
            <Search className="mr-2 h-4 w-4 shrink-0 text-slate-400" aria-hidden="true" />
            <input
              type="text"
              value={inputValue}
              onChange={(e) => handleInputChange(e.target.value)}
              placeholder="Tìm giáo trình, đồ dùng..."
              aria-label="Tìm kiếm tin đăng"
              className="w-full bg-transparent text-sm text-slate-900 placeholder:text-slate-400 focus:outline-none"
            />
            {inputValue && (
              <button
                type="button"
                onClick={handleClearSearch}
                aria-label="Xóa từ khóa tìm kiếm"
                className="ml-1 rounded-md p-1 text-slate-400 hover:bg-slate-200/70 hover:text-slate-700"
              >
                <X className="h-3.5 w-3.5" aria-hidden="true" />
              </button>
            )}
          </div>
        </form>

        {/* Điều hướng chính & hành động */}
        <div className="flex items-center gap-1.5 sm:gap-2">
          {/* Nút mở tìm kiếm trên Mobile */}
          <button
            type="button"
            onClick={() => setMobileSearchOpen((prev) => !prev)}
            aria-label={mobileSearchOpen ? 'Đóng tìm kiếm' : 'Mở tìm kiếm'}
            aria-expanded={mobileSearchOpen}
            className="flex h-10 w-10 items-center justify-center rounded-lg text-slate-600 transition-colors hover:bg-slate-100 hover:text-slate-900 md:hidden"
          >
            {mobileSearchOpen ? (
              <X className="h-5 w-5" aria-hidden="true" />
            ) : (
              <Search className="h-5 w-5" aria-hidden="true" />
            )}
          </button>

          <nav aria-label="Điều hướng chính" className="flex items-center gap-1 sm:gap-1.5">
            <Link
              to="/"
              className={`inline-flex h-10 items-center gap-2 rounded-lg px-2.5 sm:px-3 text-sm font-semibold transition-colors ${
                isHome
                  ? 'bg-orange-50 text-orange-700'
                  : 'text-slate-600 hover:bg-slate-100 hover:text-slate-900'
              }`}
              aria-label="Trang chủ"
            >
              <Home className="h-4 w-4 shrink-0" aria-hidden="true" />
              <span className="hidden lg:inline">Trang chủ</span>
            </Link>

            <button
              type="button"
              onClick={onOpenCreateModal}
              className="inline-flex h-10 items-center gap-1.5 rounded-lg bg-orange-600 px-3 sm:px-3.5 text-sm font-semibold text-white shadow-xs transition-colors hover:bg-orange-700"
            >
              <Plus className="h-4 w-4 shrink-0" aria-hidden="true" />
              <span className="hidden sm:inline">Đăng tin</span>
            </button>

            <button
              type="button"
              onClick={toggleDrawer}
              className="relative inline-flex h-10 items-center gap-2 rounded-lg px-2.5 sm:px-3 text-sm font-semibold text-slate-600 transition-colors hover:bg-slate-100 hover:text-slate-900"
              aria-label="Tin nhắn"
            >
              <MessageSquare className="h-4 w-4 shrink-0" aria-hidden="true" />
              <span className="hidden lg:inline">Tin nhắn</span>
              {unreadCount > 0 && (
                <span className="flex h-4 min-w-4 items-center justify-center rounded-full bg-rose-600 px-1 text-[11px] font-bold text-white">
                  {unreadCount > 99 ? '99+' : unreadCount}
                </span>
              )}
            </button>
          </nav>

          {/* Thông báo */}
          <DropdownMenu>
            <DropdownMenuTrigger asChild>
              <button
                type="button"
                aria-label="Thông báo"
                className="flex h-10 w-10 items-center justify-center rounded-lg text-slate-600 transition-colors hover:bg-slate-100 hover:text-slate-900"
              >
                <Bell className="h-4 w-4" aria-hidden="true" />
              </button>
            </DropdownMenuTrigger>
            <DropdownMenuContent align="end" className="w-64">
              <DropdownMenuLabel>Thông báo</DropdownMenuLabel>
              <DropdownMenuSeparator />
              <div className="px-3 py-6 text-center text-xs text-slate-500">
                Chưa có thông báo mới.
              </div>
            </DropdownMenuContent>
          </DropdownMenu>

          {/* Menu tài khoản */}
          {user ? (
            <DropdownMenu>
              <DropdownMenuTrigger asChild>
                <button
                  type="button"
                  aria-label="Tài khoản"
                  className="flex h-10 w-10 items-center justify-center rounded-full transition-shadow hover:ring-2 hover:ring-orange-500/30 focus-visible:outline-2 focus-visible:outline-orange-600"
                >
                  <Avatar src={user.avatarUrl} name={user.fullName} size="sm" />
                </button>
              </DropdownMenuTrigger>
              <DropdownMenuContent align="end" className="w-56">
                <DropdownMenuLabel className="font-normal">
                  <p className="truncate text-sm font-semibold text-slate-900">{user.fullName}</p>
                  {user.schoolName && (
                    <p className="truncate text-xs text-slate-500">{user.schoolName}</p>
                  )}
                </DropdownMenuLabel>
                <DropdownMenuSeparator />
                <DropdownMenuItem onSelect={() => navigate(`/users/${user.id}`)}>
                  <UserIcon className="h-4 w-4 text-slate-500" aria-hidden="true" />
                  <span>Hồ sơ cá nhân</span>
                </DropdownMenuItem>
                <DropdownMenuItem onSelect={() => navigate(`/users/${user.id}/edit`)}>
                  <Settings className="h-4 w-4 text-slate-500" aria-hidden="true" />
                  <span>Chỉnh sửa hồ sơ</span>
                </DropdownMenuItem>
                <DropdownMenuSeparator />
                <DropdownMenuItem
                  disabled={isLoggingOut}
                  onSelect={onLogout}
                  className="text-rose-600 focus:bg-rose-50 focus:text-rose-700"
                >
                  <LogOut className="h-4 w-4" aria-hidden="true" />
                  <span>{isLoggingOut ? 'Đang đăng xuất...' : 'Đăng xuất'}</span>
                </DropdownMenuItem>
              </DropdownMenuContent>
            </DropdownMenu>
          ) : (
            <Link
              to="/login"
              className="inline-flex h-10 items-center rounded-lg border border-slate-200 px-3 text-sm font-semibold text-slate-700 hover:bg-slate-50"
            >
              Đăng nhập
            </Link>
          )}
        </div>
      </div>

      {/* Thanh tìm kiếm mở rộng trên Mobile */}
      {mobileSearchOpen && (
        <div className="border-t border-slate-100 bg-white px-4 py-3 md:hidden">
          <form onSubmit={handleSearchSubmit} className="flex items-center gap-2">
            <div className="relative flex flex-1 items-center rounded-lg border border-slate-200 bg-slate-50 px-3 py-2 focus-within:border-orange-500 focus-within:bg-white focus-within:ring-2 focus-within:ring-orange-500/15">
              <Search className="mr-2 h-4 w-4 shrink-0 text-slate-400" aria-hidden="true" />
              <input
                type="text"
                autoFocus
                value={inputValue}
                onChange={(e) => handleInputChange(e.target.value)}
                placeholder="Tìm giáo trình, đồ dùng..."
                aria-label="Tìm kiếm tin đăng"
                className="w-full bg-transparent text-base text-slate-900 placeholder:text-slate-400 focus:outline-none"
              />
              {inputValue && (
                <button
                  type="button"
                  onClick={handleClearSearch}
                  aria-label="Xóa từ khóa"
                  className="ml-1 rounded-md p-1 text-slate-400 hover:text-slate-700"
                >
                  <X className="h-4 w-4" aria-hidden="true" />
                </button>
              )}
            </div>
            <button
              type="submit"
              className="min-h-11 rounded-lg bg-orange-600 px-4 text-sm font-semibold text-white hover:bg-orange-700"
            >
              Tìm
            </button>
          </form>
        </div>
      )}
    </header>
  );
}
