package com.fuzentrix.backend.service.media;

import com.fuzentrix.backend.config.FFmpegConfig;
import com.fuzentrix.backend.exception.TranscodeException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

@Component
@RequiredArgsConstructor
@Slf4j
public class FFmpegRunner {

    private final FFmpegConfig cfg;

    /**
     * Remuxes the input MP4 into HLS segments + manifest in the same directory.
     * Uses -c:v copy -c:a copy — no re-encode, fast even for large files.
     * stdout and stderr are drained in parallel threads to prevent OS pipe buffer deadlock.
     */
    public void runHls(Path input, Path manifestOut) throws IOException, InterruptedException {
        ProcessBuilder pb = new ProcessBuilder(
            cfg.getBinaryPath(),
            "-hide_banner", "-nostats", "-y",
            "-i", input.toString(),
            "-c:v", "copy", "-c:a", "copy",
            "-f", "hls",
            "-hls_time", "6",
            "-hls_playlist_type", "vod",
            "-hls_segment_filename", input.getParent().resolve("segment_%03d.ts").toString(),
            manifestOut.toString()
        );

        log.info("Starting FFmpeg: input={} manifest={}", input.getFileName(), manifestOut.getFileName());
        Process process = pb.start();

        // Drain stdout and stderr in separate threads.
        // Reading sequentially BEFORE waitFor() fills the OS pipe buffer (~64 KB) and hangs FFmpeg.
        CompletableFuture<Void> stdoutDrain = CompletableFuture.runAsync(() -> {
            try (BufferedReader r = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                r.lines().forEach(line -> log.debug("[ffmpeg stdout] {}", line));
            } catch (IOException ignored) {}
        });
        CompletableFuture<Void> stderrDrain = CompletableFuture.runAsync(() -> {
            try (BufferedReader r = new BufferedReader(new InputStreamReader(process.getErrorStream()))) {
                r.lines().forEach(line -> log.info("[ffmpeg] {}", line));
            } catch (IOException ignored) {}
        });

        boolean finished = process.waitFor(cfg.getTimeoutSeconds(), TimeUnit.SECONDS);
        CompletableFuture.allOf(stdoutDrain, stderrDrain).join();

        if (!finished) {
            process.destroyForcibly();
            throw new TranscodeException("FFmpeg timed out after " + cfg.getTimeoutSeconds() + "s");
        }
        if (process.exitValue() != 0) {
            throw new TranscodeException("FFmpeg exited with code " + process.exitValue());
        }

        log.info("FFmpeg completed successfully: manifest={}", manifestOut.getFileName());
    }
}
