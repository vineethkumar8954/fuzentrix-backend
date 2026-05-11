package com.fuzentrix.backend.service.mail;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "app.mail")
@Getter
@Setter
public class AppMailProperties {

    private String provider = "smtp";
    private String from = "no-reply@localhost";
    private String replyTo = "support@localhost";
    private Zepto zepto = new Zepto();

    @Getter
    @Setter
    public static class Zepto {
        private String url = "https://api.zeptomail.in/v1.1/email";
        private String token = "";
        private String agentAlias = "";
    }
}
