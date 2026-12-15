package com.chosinhvien.backend.media.service.impl;

import com.chosinhvien.backend.media.entity.MediaObject;
import com.chosinhvien.backend.media.service.MediaObjectTagSyncService;
import com.chosinhvien.backend.media.storage.UploadObjectStorage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Collection;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Chạy xóa/gắn tag status=temp trên S3/MinIO song song bằng Java 21 Virtual Threads
 * sau khi transaction DB commit thành công (không giữ kết nối DB trong lúc gọi S3).
 */
@Component
@Slf4j
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.media.enabled", havingValue = "true")
public class MediaObjectTagSyncServiceImpl implements MediaObjectTagSyncService {

    private final UploadObjectStorage storage;
    private final ExecutorService virtualExecutor = Executors.newVirtualThreadPerTaskExecutor();

    @Override
    public void clearTempTagsAfterCommit(Collection<MediaObject> objects) {
        List<ObjectCoord> coords = toCoords(objects);
        if (coords.isEmpty()) {
            return;
        }
        runAfterCommit(() -> executeParallel(coords, coord -> storage.clearTags(coord.bucket(), coord.key())));
    }

    @Override
    public void markTempTagsAfterCommit(Collection<MediaObject> objects) {
        List<ObjectCoord> coords = toCoords(objects);
        if (coords.isEmpty()) {
            return;
        }
        runAfterCommit(() -> executeParallel(
                coords,
                coord -> storage.setTags(coord.bucket(), coord.key(), UploadObjectStorage.TEMP_OBJECT_TAGS)));
    }

    private List<ObjectCoord> toCoords(Collection<MediaObject> objects) {
        if (objects == null || objects.isEmpty()) {
            return List.of();
        }
        return objects.stream()
                .filter(o -> o != null && o.getBucket() != null && o.getObjectKey() != null)
                .map(o -> new ObjectCoord(o.getBucket(), o.getObjectKey()))
                .distinct()
                .toList();
    }

    private void runAfterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    virtualExecutor.submit(action);
                }
            });
        } else {
            virtualExecutor.submit(action);
        }
    }

    private void executeParallel(List<ObjectCoord> coords, java.util.function.Consumer<ObjectCoord> op) {
        List<CompletableFuture<Void>> futures = coords.stream()
                .map(c -> CompletableFuture.runAsync(() -> op.accept(c), virtualExecutor))
                .toList();
        CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new)).join();
    }

    private record ObjectCoord(String bucket, String key) {}
}
