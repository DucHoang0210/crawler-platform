package com.dev.shopping;

import com.dev.engine.ScrapeFailedException;

/** Trang đã bị gỡ (404, 410) dù sitemap còn ghi. */
class PageGoneException extends ScrapeFailedException {

    PageGoneException(String url) {
        super("Trang đã bị gỡ: " + url, null);
    }
}
