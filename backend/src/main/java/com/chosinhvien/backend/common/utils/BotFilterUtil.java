package com.chosinhvien.backend.common.utils;

import org.springframework.util.StringUtils;
import java.util.regex.Pattern;

public final class BotFilterUtil {

    private static final int MAX_UA_LENGTH = 1024;

    private static final Pattern BOT_PATTERN = Pattern.compile(
            "(?<!cu)bot|crawler|spider|slurp|mediapartners-google|adsbot|" +
                    "facebookexternalhit|whatsapp|zalo|telegram|discord|slack|viber|line/|preview|" +
                    "curl|wget|python|postman|insomnia|apachebench|httpclient|go-http-client|" +
                    "java/|okhttp|axios|node-fetch|libwww|scrapy|" +
                    "headless|puppeteer|playwright|selenium|phantomjs|lighthouse|pagespeed|" +
                    "uptime|monitoring|pingdom|datadog|checker|scanner",
            Pattern.CASE_INSENSITIVE
    );

    private BotFilterUtil() {}

    public static boolean isBot(String userAgent) {
        if (!StringUtils.hasText(userAgent) || userAgent.length() > MAX_UA_LENGTH) {
            return true;
        }
        return BOT_PATTERN.matcher(userAgent).find();
    }
}