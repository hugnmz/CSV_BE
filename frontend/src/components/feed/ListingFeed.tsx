import { useEffect, useRef } from 'react';
import { useInfiniteQuery } from '@tanstack/react-query';
import { Loader2, CheckCircle2, Package, RefreshCw } from 'lucide-react';
import { listingApi } from '../../api/listingApi';
import ListingCard from './ListingCard';
import { EmptyState, Skeleton } from '../ui';
import type { MarketPostFilter } from '../../types/listing.types';

function FeedSkeleton() {
  return (
    <div className="space-y-4">
      {Array.from({ length: 3 }, (_, idx) => (
        <div
          key={idx}
          className="space-y-3 rounded-xl border border-slate-200/80 bg-white p-4 sm:p-5"
        >
          <div className="flex items-center gap-2.5">
            <Skeleton className="h-8 w-8 rounded-full" />
            <div className="space-y-1.5">
              <Skeleton className="h-3.5 w-32" />
              <Skeleton className="h-3 w-24" />
            </div>
          </div>
          <Skeleton className="h-5 w-3/4" />
          <Skeleton className="h-4 w-1/3" />
          <Skeleton className="aspect-[16/10] w-full rounded-xl" />
        </div>
      ))}
    </div>
  );
}

export default function ListingFeed({ filter }: { filter: MarketPostFilter }) {
  const sentinelRef = useRef<HTMLDivElement>(null);

  const {
    data,
    fetchNextPage,
    hasNextPage,
    isFetchingNextPage,
    isLoading,
    isError,
    refetch,
  } = useInfiniteQuery({
    queryKey: ['listings', filter],
    queryFn: ({ pageParam }) => listingApi.getListings({ ...filter, cursor: pageParam }),
    initialPageParam: undefined as string | undefined,
    getNextPageParam: (lastPage) => (lastPage.hasNext ? lastPage.nextCursor : undefined),
  });

  useEffect(() => {
    const sentinel = sentinelRef.current;
    if (!sentinel) return;

    const observer = new IntersectionObserver(
      (entries) => {
        const target = entries[0];
        if (target.isIntersecting && hasNextPage && !isFetchingNextPage) {
          void fetchNextPage();
        }
      },
      {
        root: null,
        rootMargin: '300px',
        threshold: 0,
      },
    );

    observer.observe(sentinel);
    return () => observer.disconnect();
  }, [hasNextPage, isFetchingNextPage, fetchNextPage]);

  const apiPosts = data?.pages.flatMap((page) => page.content) ?? [];

  if (isLoading) {
    return <FeedSkeleton />;
  }

  if (isError) {
    return (
      <div className="rounded-xl border border-rose-200 bg-rose-50/60 p-6 text-center">
        <p className="text-sm font-medium text-rose-700">
          Không thể tải danh sách tin đăng lúc này.
        </p>
        <button
          type="button"
          onClick={() => void refetch()}
          className="mt-3 inline-flex min-h-9 items-center gap-1.5 rounded-lg border border-rose-200 bg-white px-3.5 text-xs font-semibold text-rose-700 hover:bg-rose-50"
        >
          <RefreshCw className="h-3.5 w-3.5" aria-hidden="true" />
          <span>Thử lại</span>
        </button>
      </div>
    );
  }

  if (apiPosts.length === 0) {
    return (
      <div className="rounded-xl border border-slate-200/80 bg-white">
        <EmptyState
          icon={<Package className="h-10 w-10" aria-hidden="true" />}
          title="Chưa có tin đăng nào"
          description={
            filter.keyword || filter.categoryId
              ? 'Thử thay đổi từ khóa hoặc chọn danh mục khác.'
              : 'Hãy là người đầu tiên đăng tin trao đổi.'
          }
        />
      </div>
    );
  }

  return (
    <div className="space-y-4">
      {apiPosts.map((post) => (
        <ListingCard key={post.id} post={post} />
      ))}

      <div ref={sentinelRef} className="h-4 w-full" />

      {isFetchingNextPage && (
        <div className="flex items-center justify-center gap-2 py-4 text-xs text-slate-500">
          <Loader2 className="h-4 w-4 animate-spin text-orange-600" aria-hidden="true" />
          <span>Đang tải thêm...</span>
        </div>
      )}

      {!hasNextPage && apiPosts.length > 0 && (
        <div className="py-6 text-center">
          <span className="inline-flex items-center gap-1.5 rounded-full bg-slate-100 px-3 py-1.5 text-xs font-medium text-slate-500">
            <CheckCircle2 className="h-3.5 w-3.5 text-emerald-600" aria-hidden="true" />
            <span>Đã hiển thị tất cả tin đăng</span>
          </span>
        </div>
      )}
    </div>
  );
}
