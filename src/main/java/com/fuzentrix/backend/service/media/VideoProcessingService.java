package com.fuzentrix.backend.service.media;

import com.fuzentrix.backend.entity.MediaAsset;
import com.fuzentrix.backend.exception.TranscodeException;
import com.fuzentrix.backend.repository.MediaAssetRepository;
import com.fuzentrix.backend.service.StorageService;
import com.fuzentrix.backend.util.S3KeyGenerator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.FileSystemUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
@Slf4j
public class VideoProcessingService {

    private final MediaAssetRepository mediaAssetRepository;
    private final StorageService storage;
    private final FFmpegRunner ffmpegRunner;
    private final HlsUploader hlsUploader;
    private final VideoProcessingHelper helper;
    private final S3KeyGenerator s3KeyGenerator;

    // Injected explicitly so HlsUploader's streaming upload runs on the same controlled thread pool
    // as the transcode job — not on ForkJoinPool.commonPool() which is shared across the entire JVM.
    @Qualifier("videoProcessingExecutor")
    private final Executor videoProcessingExecutor;

    /**
     * Full transcode pipeline for one asset. Called exclusively by TranscodeScheduler.
     *
     * NOT_SUPPORTED propagation suspends any caller transaction so long-running file I/O
     * does not hold a DB connection. Each helper.* call opens its own short-lived transaction.
     *
     * @Retryable is intentionally absent — when @Async and @Retryable are combined, the async
     * proxy wraps the retry proxy, so exceptions are never visible to the retry wrapper.
     * Retries are handled via POST /media/{publicId}/process (MultipartUploadService.retryProcessing).
     */
    @Async("videoProcessingExecutor")
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void process(Long mediaId) {
        log.info("[VideoProcessing] ── START mediaId={} ──────────────────────────", mediaId);
        helper.lockRecord(mediaId);

        Path tmpDir = null;
        try {
            tmpDir = Files.createTempDirectory("hls-" + UUID.randomUUID() + "-");
            MediaAsset asset = mediaAssetRepository.findById(mediaId)
                    .orElseThrow(() -> new TranscodeException("Asset not found: " + mediaId));

            long fileSizeBytes = asset.getFileSizeBytes() != null ? asset.getFileSizeBytes() : 0L;
            log.info("[VideoProcessing] Asset: publicId={} filename='{}' size={}B mimeType={}",
                    asset.getPublicId(), asset.getOriginalFilename(),
                    fileSizeBytes, asset.getMimeType());

            // Disk space guard — pipeline upload frees segments as they are uploaded (~1× raw size needed)
            long required = fileSizeBytes;
            long available = Files.getFileStore(tmpDir).getUsableSpace();
            log.info("[VideoProcessing] Disk check: required={}B available={}B", required, available);
            if (available < required) {
                throw new TranscodeException(
                    "Insufficient disk space: need " + required + " bytes, have " + available);
            }

            Path rawFile = tmpDir.resolve("in.mp4");
            log.info("[VideoProcessing] Downloading raw file from storage — key={}", asset.getS3Key());
            long downloadStart = System.currentTimeMillis();
            storage.downloadToFile(asset.getS3Key(), rawFile);
            log.info("[VideoProcessing] Download complete — {}ms", System.currentTimeMillis() - downloadStart);

            String hlsPrefix = s3KeyGenerator.generateHlsPrefix(asset.getCourseId(), asset.getPublicId());
            AtomicBoolean ffmpegDone = new AtomicBoolean(false);
            // workDir is effectively final — tmpDir cannot be captured directly because it is
            // assigned twice (null then the actual path), which violates lambda capture rules.
            final Path workDir = tmpDir;
            CountDownLatch watcherReady = new CountDownLatch(1);
            log.info("[VideoProcessing] Starting HLS uploader (pipeline mode) — prefix={}", hlsPrefix);
            // Use the named executor — NOT ForkJoinPool.commonPool() — so disk-heavy segment
            // uploads don't contend with unrelated JVM async work under load.
            CompletableFuture<Void> uploadFuture = CompletableFuture.runAsync(
                () -> hlsUploader.streamingUpload(workDir, hlsPrefix, ffmpegDone, watcherReady),
                videoProcessingExecutor
            );

            // Wait until WatchService is registered before starting FFmpeg.
            // Guarantees ENTRY_CREATE events fire for every segment — critical for re-encoding
            // workflows where FFmpeg is slow. Times out safely: fallback scan handles any misses.
            boolean watcherRegistered = watcherReady.await(10, TimeUnit.SECONDS);
            if (!watcherRegistered) {
                log.warn("[VideoProcessing] WatchService did not register within 10s — fallback scan will handle uploads");
            }

            // Run FFmpeg — blocks until transcode completes
            Path manifest = tmpDir.resolve("master.m3u8");
            log.info("[VideoProcessing] Launching FFmpeg — input={} manifest={}", rawFile.getFileName(), manifest.getFileName());
            long ffmpegStart = System.currentTimeMillis();
            ffmpegRunner.runHls(rawFile, manifest);
            log.info("[VideoProcessing] FFmpeg finished — {}ms", System.currentTimeMillis() - ffmpegStart);

            // ── Ordering guarantee (race-safe) ───────────────────────────────────────────────
            // parseDuration() reads master.m3u8 HERE, while ffmpegDone is still false.
            // HlsUploader only deletes master.m3u8 AFTER polling ffmpegDone == true (in its
            // flush block). Setting ffmpegDone AFTER parsing is therefore safe by happens-before.
            // ────────────────────────────────────────────────────────────────────────────────
            Integer durationSeconds = parseDuration(manifest);
            log.info("[VideoProcessing] Parsed duration: {}s — signalling uploader to flush", durationSeconds);

            ffmpegDone.set(true);  // signal uploader to flush last segment + manifest — MUST come after parseDuration()

            log.info("[VideoProcessing] Waiting for segment uploads to complete...");
            uploadFuture.join();

            helper.markReady(mediaId, asset, hlsPrefix + "master.m3u8", durationSeconds);
            log.info("[VideoProcessing] ── COMPLETE mediaId={} publicId={} duration={}s ──────────────────",
                    mediaId, asset.getPublicId(), durationSeconds);

        } catch (Exception e) {
            log.error("[VideoProcessing] ── FAILED mediaId={} reason='{}' ──────────────────────────",
                    mediaId, e.getMessage(), e);
            helper.markFailed(mediaId, e.getMessage());
        } finally {
            if (tmpDir != null) {
                FileSystemUtils.deleteRecursively(tmpDir.toFile());
                log.info("[VideoProcessing] Cleaned up temp dir for mediaId={}", mediaId);
            }
        }
    }

    private Integer parseDuration(Path manifest) {
        try {
            String content = Files.readString(manifest);
            Pattern p = Pattern.compile("#EXTINF:([\\d.]+),");
            Matcher m = p.matcher(content);
            double total = 0;
            while (m.find()) total += Double.parseDouble(m.group(1));
            return (int) Math.round(total);
        } catch (Exception e) {
            log.warn("[VideoProcessing] Could not parse HLS manifest duration: {}", e.getMessage());
            return null;
        }
    }
}
