import { useEffect, useRef } from 'react';
import { useInfiniteQuery } from '@tanstack/react-query';
import { Loader2, CheckCircle2 } from 'lucide-react';
import { listingApi } from '../../api/listingApi';
import ListingCard from './ListingCard';
import type { MarketPostFilter } from '../../types/listing.types';

export default function ListingFeed({ filter }: { filter: MarketPostFilter }) {
  const sentinelRef = useRef<HTMLDivElement>(null);

  const {
    data,
    fetchNextPage,
    hasNextPage,
    isFetchingNextPage,
    isLoading,
    isError,
  } = useInfiniteQuery({
    queryKey: ['listings', filter],
    queryFn: ({ pageParam }) => listingApi.getListings({ ...filter, cursor: pageParam }),
    initialPageParam: undefined as string | undefined,
    getNextPageParam: (lastPage) => (lastPage.hasNext ? lastPage.nextCursor : undefined),
  });

  // Tự động tải thêm khi cuộn trang gần tới đáy (đón đầu trước 300px)
  useEffect(() => {
    const sentinel = sentinelRef.current;
    if (!sentinel) return;

    const observer = new IntersectionObserver(
        (entries) => {
          const target = entries[0];
          if (target.isIntersecting && hasNextPage && !isFetchingNextPage) {
            fetchNextPage();
          }
        },
        {
          root: null, // viewport trình duyệt
          rootMargin: '300px', // Đón đầu trước 300px
          threshold: 0,
        }
    );

    observer.observe(sentinel);
    return () => observer.disconnect();
  }, [hasNextPage, isFetchingNextPage, fetchNextPage]);

  const apiPosts = data?.pages.flatMap((page) => page.content) ?? [];

  if (isLoading) {
    return (
        <div className="py-20 flex flex-col items-center justify-center text-slate-400 gap-2">
          <Loader2 className="w-6 h-6 animate-spin text-orange-500" />
          <span className="text-xs">Đang tải danh sách bài đăng...</span>
        </div>
    );
  }

  if (isError) {
    return (
        <div className="py-8 text-center text-xs font-sans text-rose-600 border border-rose-200 rounded-xl p-4 bg-rose-50/50 my-4">
          Không thể tải danh sách bài đăng. Vui lòng làm mới hoặc thử lại sau.
        </div>
    );
  }

  return (
      <div className="space-y-4">
        {/* Danh sách thẻ bài viết */}
        {apiPosts.map((post) => (
            <ListingCard key={post.id} post={post} />
        ))}

        {/* Sentinel vô hình đặt ở cuối danh sách để IntersectionObserver phát hiện cuộn */}
        <div ref={sentinelRef} className="h-6 w-full" />

        {/* Hiển thị khi đang tải ngầm các trang kế tiếp */}
        {isFetchingNextPage && (
            <div className="py-6 flex items-center justify-center text-xs text-slate-500 gap-2">
              <Loader2 className="w-4 h-4 animate-spin text-orange-500" />
              <span>Đang tải thêm bài viết mới...</span>
            </div>
        )}

        {/* Đã xem hết dữ liệu */}
        {!hasNextPage && apiPosts.length > 0 && (
            <div className="py-8 text-center border-t border-slate-200/80 my-4">
              <div className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-full bg-slate-100 text-[11px] font-medium text-slate-500">
                <CheckCircle2 className="w-3.5 h-3.5 text-emerald-500" />
                <span>Bạn đã xem hết các bài đăng hiện tại</span>
              </div>
            </div>
        )}
      </div>
  );
}