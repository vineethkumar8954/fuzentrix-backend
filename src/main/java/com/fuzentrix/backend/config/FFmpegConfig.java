package com.fuzentrix.backend.config;

import lombok.Getter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

@Configuration
@Getter
public class FFmpegConfig {

    @Value("${ffmpeg.binary-path:/usr/bin/ffmpeg}")
    private String binaryPath;

    // Default 1 hour — covers large files with -c:v copy remux; raise for re-encode workflows
    @Value("${ffmpeg.timeout-seconds:3600}")
    private long timeoutSeconds;
}
