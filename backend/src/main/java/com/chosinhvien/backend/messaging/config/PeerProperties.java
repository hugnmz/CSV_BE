package com.chosinhvien.backend.messaging.config;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Getter
@Setter
@ConfigurationProperties(prefix = "app.chat.peer")
public class PeerProperties {
    private boolean enabled = false;
    private boolean directEnabled = false;
    private Duration ownerLease = Duration.ofSeconds(45);
    private Duration heartbeatInterval = Duration.ofSeconds(10);
    private int maxOwnerGroupsPerAccount = 4;
    private int maxSessions = 10_000;
    private int maxPeerLinks = 10_000;
    private int maxPeerLinksPerSession = 8;
    private List<String> turnUrls = new ArrayList<>();
    private String turnSharedSecret = "";
    private Duration turnCredentialTtl = Duration.ofMinutes(10);
    private boolean turnControlEnabled;
    private String turnControlUrl = "";
}
