package com.fuzentrix.backend.service.media;

import com.fuzentrix.backend.exception.TranscodeException;
import com.fuzentrix.backend.service.StorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static java.nio.file.StandardWatchEventKinds.ENTRY_CREATE;

@Component
@RequiredArgsConstructor
@Slf4j
public class HlsUploader {

    private final StorageService storage;

    /**
     * Uploads HLS segments to storage as FFmpeg writes them — pipeline approach.
     *
     * Uses WatchService to detect new .ts files. When segment_N appears, segment_(N-1)
     * is complete (FFmpeg has moved on) and is uploaded + deleted immediately.
     * master.m3u8 is uploaded last — FFmpeg finalizes it only on exit.
     *
     * Call this concurrently with FFmpegRunner.runHls(). Set ffmpegDone=true after
     * FFmpeg exits so this method knows to flush the last segment and manifest.
     *
     * Peak disk usage: input file + ~1-2 segments at a time (~1× raw file size).
     */
    public void streamingUpload(Path tmpDir, String hlsPrefix,
                                AtomicBoolean ffmpegDone, CountDownLatch watcherReady) {
        try (WatchService watcher = tmpDir.getFileSystem().newWatchService()) {
            tmpDir.register(watcher, ENTRY_CREATE);
            watcherReady.countDown(); // WatchService is registered — FFmpeg may now start

            Path lastSeen = null;
            AtomicInteger segmentsUploaded = new AtomicInteger(0);

            log.info("[HlsUploader] Watching for segments — prefix={}", hlsPrefix);

            while (true) {
                WatchKey key = watcher.poll(500, TimeUnit.MILLISECONDS);

                if (key != null) {
                    for (WatchEvent<?> event : key.pollEvents()) {
                        if (event.context() == null) continue; // OVERFLOW events have null context
                        Path filename = (Path) event.context();
                        Path fullPath = tmpDir.resolve(filename);

                        if (filename.toString().endsWith(".ts")) {
                            if (lastSeen != null) {
                                log.info("[HlsUploader] Uploading segment (pipeline): {}", lastSeen.getFileName());
                                uploadAndDelete(lastSeen, hlsPrefix + lastSeen.getFileName());
                                segmentsUploaded.incrementAndGet();
                            }
                            lastSeen = fullPath;
                        }
                    }
                    key.reset();
                }

                // FFmpeg has finished — flush last segment and manifest
                if (ffmpegDone.get()) {
                    log.info("[HlsUploader] FFmpeg done signal received — flushing remaining files");

                    // Drain any WatchKey events that arrived during the last poll window
                    WatchKey drainKey;
                    while ((drainKey = watcher.poll()) != null) {
                        for (WatchEvent<?> event : drainKey.pollEvents()) {
                            if (event.context() == null) continue; // OVERFLOW events have null context
                            Path filename = (Path) event.context();
                            Path fullPath = tmpDir.resolve(filename);
                            if (filename.toString().endsWith(".ts")) {
                                if (lastSeen != null) {
                                    log.info("[HlsUploader] Uploading segment (drain): {}", lastSeen.getFileName());
                                    uploadAndDelete(lastSeen, hlsPrefix + lastSeen.getFileName());
                                    segmentsUploaded.incrementAndGet();
                                }
                                lastSeen = fullPath;
                            }
                        }
                        drainKey.reset();
                    }

                    // Upload the last segment detected via WatchService (lag-by-one)
                    if (lastSeen != null && Files.exists(lastSeen)) {
                        log.info("[HlsUploader] Uploading last segment: {}", lastSeen.getFileName());
                        uploadAndDelete(lastSeen, hlsPrefix + lastSeen.getFileName());
                        segmentsUploaded.incrementAndGet();
                    }

                    // Upload any .ts files WatchService missed (fast-transcode race: all segments
                    // written to disk before WatchService registered, so ENTRY_CREATE never fired)
                    try (var stream = Files.list(tmpDir)) {
                        stream.filter(p -> p.toString().endsWith(".ts"))
                              .sorted()
                              .forEach(p -> {
                                  log.info("[HlsUploader] Uploading missed segment (scan): {}", p.getFileName());
                                  uploadAndDelete(p, hlsPrefix + p.getFileName());
                                  segmentsUploaded.incrementAndGet();
                              });
                    } catch (IOException e) {
                        log.warn("[HlsUploader] Failed to scan tmpDir for missed segments: {}", e.getMessage());
                    }

                    Path manifest = tmpDir.resolve("master.m3u8");
                    if (Files.exists(manifest)) {
                        log.info("[HlsUploader] Uploading manifest: master.m3u8");
                        uploadAndDelete(manifest, hlsPrefix + "master.m3u8");
                    }
                    break;
                }
            }

            log.info("[HlsUploader] Upload complete — {} segments + manifest uploaded to prefix={}", segmentsUploaded.get(), hlsPrefix);

        } catch (IOException | InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new TranscodeException("HLS upload failed: " + e.getMessage(), e);
        }
    }

    private void uploadAndDelete(Path file, String key) {
        log.debug("Uploading segment: {}", file.getFileName());
        storage.uploadFile(file, key);
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            log.warn("Could not delete uploaded segment {}: {}", file.getFileName(), e.getMessage());
        }
    }
}
