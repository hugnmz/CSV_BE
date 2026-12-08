package com.chosinhvien.backend.common.utils;

import org.jsoup.Jsoup;
import org.jsoup.safety.Safelist;
import org.springframework.stereotype.Component;

@Component
public class HtmlSanitizerUtil {
    public static String sanitize(String input) {
        if (input == null) return null;
        // Loại bỏ thẻ HTML nguy hiểm, chỉ giữ văn bản an toàn
        return Jsoup.clean(input, Safelist.none()).trim();
    }
}
