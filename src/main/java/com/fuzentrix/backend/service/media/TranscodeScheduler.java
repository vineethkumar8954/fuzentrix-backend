package com.fuzentrix.backend.service.media;

import com.fuzentrix.backend.enums.UploadStatus;
import com.fuzentrix.backend.repository.MediaAssetRepository;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.OffsetDateTime;

@Service
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(
    name = "video.transcode.enabled",
    havingValue = "true",
    matchIfMissing = false   // OFF unless explicitly set to true — worker owns transcoding
)
public class TranscodeScheduler {

    private final MediaAssetRepository mediaAssetRepository;
    private final VideoProcessingService videoProcessingService;

    @Value("${ffmpeg.timeout-seconds:3600}")
    private long ffmpegTimeoutSeconds;

    /**
     * Emits a loud WARNING on startup so accidental enablement is visible immediately in logs.
     * The backend scheduler should only be active during local dev / rollback scenarios.
     * In production the dedicated fuzentrix-media-worker owns all transcoding.
     */
    @PostConstruct
    void warnIfEnabled() {
        log.warn("[TranscodeScheduler] *** ACTIVE *** — video.transcode.enabled=true. "
                + "This should only be set during local dev or an explicit rollback. "
                + "The dedicated media-worker owns transcoding in production.");
    }

    /**
     * FCFS transcode poller. Runs every 30 s (fixedDelay — no concurrent executions within one JVM).
     *
     * Flow:
     *  1. If any asset is PROCESSING → skip (only one concurrent transcode per instance).
     *  2. Pick oldest UPLOADED asset → set PROCESSING, commit, dispatch to @Async videoProcessingExecutor.
     *
     * Multi-instance note: fixedDelay prevents concurrent runs within a single JVM, but does not
     * protect against two app instances racing. Use ShedLock if horizontal scaling is required.
     */
    @Scheduled(fixedDelayString = "${video.transcode-poll-interval-ms:30000}")
    @Transactional
    @SchedulerLock(
        name = "TranscodeScheduler_poll",
        lockAtMostFor  = "${ffmpeg.timeout-seconds:3600}s", // auto-releases after max transcode time so crashed pods don't block forever
        lockAtLeastFor = "PT29S"                           // prevents double-entry within one 30s poll window
    )
    public void poll() {
        if (mediaAssetRepository.existsByUploadStatusAndIsDeletedFalse(UploadStatus.PROCESSING)) {
            log.info("[TranscodeScheduler] Poll: transcode already in progress — skipping");
            return;
        }

        mediaAssetRepository
                .findFirstByUploadStatusAndIsDeletedFalseOrderByCreatedAtAsc(UploadStatus.UPLOADED)
                .ifPresentOrElse(asset -> {
                    log.info("[TranscodeScheduler] Picked up asset for transcoding — publicId={} filename='{}' size={}B courseId={}",
                            asset.getPublicId(), asset.getOriginalFilename(),
                            asset.getFileSizeBytes(), asset.getCourseId());
                    asset.setUploadStatus(UploadStatus.PROCESSING);
                    mediaAssetRepository.save(asset);

                    // Dispatch AFTER this transaction commits so the async thread sees
                    // version=1 in the DB. Without this, the async thread can start before
                    // the commit, read version=0, and race with the scheduler's own save.
                    Long assetId = asset.getId();
                    TransactionSynchronizationManager.registerSynchronization(
                        new TransactionSynchronization() {
                            @Override
                            public void afterCommit() {
                                log.info("[TranscodeScheduler] Dispatching to videoProcessingExecutor — mediaId={}", assetId);
                                videoProcessingService.process(assetId);
                            }
                        }
                    );
                }, () -> log.info("[TranscodeScheduler] Poll: no UPLOADED assets — idle"));
    }

    /**
     * Sweeps assets stuck in PROCESSING back to UPLOADED so the poller can retry them.
     *
     * An asset is considered stuck when its transcodeStartedAt is older than the FFmpeg
     * timeout plus a 5-minute grace period, or when transcodeStartedAt is null (the async
     * task was dispatched but lockRecord() never ran — e.g. app crash at startup).
     *
     * Runs every 5 minutes. Uses a @Modifying bulk update to bypass @Version — safe because
     * stuck assets have no concurrent writer by definition.
     */
    @Scheduled(fixedDelay = 300_000)
    @Transactional
    @SchedulerLock(
        name = "TranscodeScheduler_sweepStuck",
        lockAtMostFor  = "PT4M",  // sweep is instant; 4 min ceiling handles slow DB under load
        lockAtLeastFor = "PT10S"
    )
    public void sweepStuckProcessing() {
        OffsetDateTime cutoff = OffsetDateTime.now().minusSeconds(ffmpegTimeoutSeconds + 300);
        int count = mediaAssetRepository.resetStuckProcessingAssets(
                UploadStatus.PROCESSING, UploadStatus.UPLOADED, cutoff);
        if (count > 0) {
            log.warn("Swept {} stuck PROCESSING asset(s) back to UPLOADED for retry", count);
        }
    }
}
