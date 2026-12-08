import { useInfiniteQuery } from '@tanstack/react-query';
import { Award, Sparkles, ChevronDown } from 'lucide-react';
import { schoolApi } from '../../api/schoolApi';
import type { PeerUser } from '../../api/schoolApi';
import { useAuthStore } from '../../stores/authStore';

// Danh sách dự phòng khi DB chưa có người dùng khác cùng trường
const FALLBACK_FELLOWS = [
  { id: 'fb-1', fullName: 'Tuấn Anh', schoolTag: 'KHTN - K22' },
  { id: 'fb-2', fullName: 'Lan Trinh', schoolTag: 'USSH - K21' },
];

export default function CommunitySidebar() {
  const isAuthenticated = useAuthStore((state) => state.isAuthenticated);

  const {
    data,
    fetchNextPage,
    hasNextPage,
    isFetchingNextPage,
    isLoading,
  } = useInfiniteQuery({
    queryKey: ['myPeers'],
    queryFn: ({ pageParam }) => schoolApi.getMyPeers(pageParam, 3),
    initialPageParam: undefined as string | undefined,
    getNextPageParam: (lastPage) => (lastPage.hasNext ? lastPage.nextCursor ?? undefined : undefined),
    enabled: isAuthenticated,
  });

  // Gom danh sách bạn bè từ các trang Cursor
  const peers: PeerUser[] = data?.pages.flatMap((page) => page.content) ?? [];
  const hasRealData = peers.length > 0;
  const totalCount = hasRealData ? peers.length : FALLBACK_FELLOWS.length;

  return (
    <aside className="w-64 flex-shrink-0 font-sans h-full overflow-y-auto pb-6 select-none pr-1">
      <div className="relative bg-white border border-slate-200/80 rounded-2xl p-4 sm:p-5 shadow-xs">

        {/* TIÊU ĐỀ */}
        <h3 className="font-bold text-slate-900 text-xs uppercase tracking-wider mb-4 pb-2 border-b border-slate-100 flex items-center justify-between">
          <span>KẾT NỐI CỘNG ĐỒNG</span>
          <span className="w-2 h-2 rounded-full bg-emerald-500" />
        </h3>

        {/* ĐỒNG MÔN */}
        <div className="mb-5">
          <p className="text-[11px] font-bold text-slate-400 uppercase mb-2.5 tracking-wider">
            ĐỒNG MÔN ({totalCount})
          </p>

          {isLoading ? (
            <p className="text-xs text-slate-400 italic">Đang tải đồng môn...</p>
          ) : hasRealData ? (
            <div className="space-y-2">
              {peers.map((student) => (
                <div key={student.id} className="flex items-center gap-2.5 p-1 rounded-xl hover:bg-slate-50 transition-colors">
                  <div className="w-7 h-7 rounded-full bg-slate-100 border border-slate-200 overflow-hidden flex items-center justify-center font-semibold text-xs text-slate-700 flex-shrink-0 shadow-2xs">
                    {student.avatarUrl ? (
                      <img src={student.avatarUrl} alt="" className="w-full h-full object-cover" />
                    ) : (
                      student.fullName.charAt(0)
                    )}
                  </div>
                  <div className="leading-tight truncate flex-1">
                    <p className="text-xs font-semibold text-slate-800 truncate">{student.fullName}</p>
                    <p className="text-[10px] text-slate-400 truncate">
                      {student.schoolName || student.schoolCode || 'Cùng trường'}
                    </p>
                  </div>
                </div>
              ))}

              {/* NÚT TẢI TIẾP THEO CURSOR */}
              {hasNextPage && (
                <button
                  onClick={() => fetchNextPage()}
                  disabled={isFetchingNextPage}
                  className="w-full mt-2 pt-2 border-t border-slate-100 text-[11px] font-medium text-orange-600 hover:text-orange-700 flex items-center justify-center gap-1 cursor-pointer disabled:opacity-50"
                >
                  <span>{isFetchingNextPage ? 'ĐANG TẢI...' : 'XEM THÊM ĐỒNG MÔN'}</span>
                  <ChevronDown className="w-3 h-3" />
                </button>
              )}
            </div>
          ) : (
            // Dữ liệu mẫu hiển thị khi chưa có thêm bạn học cùng trường trong DB
            <div className="space-y-2">
              {FALLBACK_FELLOWS.map((student) => (
                <div key={student.id} className="flex items-center gap-2.5 p-1 rounded-xl hover:bg-slate-50 transition-colors">
                  <div className="w-7 h-7 rounded-full bg-slate-100 border border-slate-200 flex items-center justify-center font-semibold text-xs text-slate-700 flex-shrink-0 shadow-2xs">
                    {student.fullName.charAt(0)}
                  </div>
                  <div className="leading-tight truncate">
                    <p className="text-xs font-semibold text-slate-800 truncate">{student.fullName}</p>
                    <p className="text-[10px] text-slate-400">{student.schoolTag}</p>
                  </div>
                </div>
              ))}
            </div>
          )}
        </div>

        {/* SỔ CÁI GIAO DỊCH */}
        <div className="mb-4 border-t border-slate-100 pt-3">
          <p className="text-[11px] font-bold text-slate-400 uppercase mb-2.5 tracking-wider">
            SỔ CÁI GIAO DỊCH
          </p>
          <div className="flex items-center justify-between bg-slate-50 border border-slate-100 rounded-xl p-2.5">
            <div className="flex items-center gap-2">
              <div className="w-6 h-6 rounded-lg bg-orange-100 text-orange-700 font-bold text-[10px] flex items-center justify-center">
                HB
              </div>
              <div className="leading-tight">
                <p className="text-xs font-semibold text-slate-800">Hai Băng</p>
                <p className="text-[10px] text-slate-400">Thành công: 3</p>
              </div>
            </div>
            <div className="flex items-center gap-1 text-slate-700">
              <Sparkles className="w-3.5 h-3.5 text-amber-500" />
              <Award className="w-4 h-4 text-orange-500" />
            </div>
          </div>
        </div>

        {/* NÚT XEM TOÀN BỘ SỔ */}
        <button
          onClick={() => alert('Chức năng Sổ cái giao dịch đang được kết nối!')}
          className="w-full py-2 px-3 border border-slate-200 hover:border-slate-300 bg-white hover:bg-slate-50 text-xs font-medium rounded-xl text-slate-700 shadow-2xs transition-colors cursor-pointer active:scale-[0.99]"
        >
          XEM TOÀN BỘ SỔ
        </button>
      </div>
    </aside>
  );
}
