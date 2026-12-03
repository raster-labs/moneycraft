package com.raster.moneycraft.print.service;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import jakarta.annotation.PreDestroy;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Semaphore;
import org.springframework.stereotype.Component;

/**
 * Thread-safe warm Playwright Chromium browser holder preventing per-request Chromium OS process
 * spawns. Isolates each PDF render inside a lightweight ephemeral {@link BrowserContext} with
 * strict air-gapped network interception (only {@code data:} and {@code about:} URLs permitted)
 * and shuts down cleanly on Spring {@link PreDestroy}.
 */
@Component
public class PlaywrightBrowserPool {

    private static final int MAX_CONCURRENT_RENDERS = 4;

    private final Semaphore renderSlots = new Semaphore(MAX_CONCURRENT_RENDERS, true);
    private final Object lifecycleLock = new Object();

    private Playwright playwright;
    private Browser browser;
    private volatile boolean unavailable;

    public Optional<byte[]> renderHtmlToPdf(String html, String paperSize, String orientation) {
        if (unavailable) {
            return Optional.empty();
        }
        boolean acquired = false;
        try {
            renderSlots.acquire();
            acquired = true;
            Browser activeBrowser = ensureBrowser();
            if (activeBrowser == null) {
                return Optional.empty();
            }
            try (BrowserContext context = activeBrowser.newContext(); Page page = context.newPage()) {
                page.route("**/*", route -> {
                    String url = route.request().url();
                    if (url.startsWith("data:") || url.startsWith("about:")) {
                        route.resume();
                    } else {
                        route.abort();
                    }
                });
                page.setContent(html);
                Page.PdfOptions options = buildPdfOptions(paperSize, orientation);
                return Optional.of(page.pdf(options));
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        } catch (RuntimeException ex) {
            synchronized (lifecycleLock) {
                closeResourcesQuietly();
                unavailable = true;
            }
            return Optional.empty();
        } finally {
            if (acquired) {
                renderSlots.release();
            }
        }
    }

    private Browser ensureBrowser() {
        synchronized (lifecycleLock) {
            if (unavailable) {
                return null;
            }
            if (browser != null && browser.isConnected()) {
                return browser;
            }
            closeResourcesQuietly();
            try {
                playwright = Playwright.create();
                browser = playwright.chromium().launch(
                    new BrowserType.LaunchOptions()
                        .setHeadless(true)
                        .setArgs(List.of("--disable-background-networking", "--no-sandbox"))
                );
                return browser;
            } catch (RuntimeException ex) {
                closeResourcesQuietly();
                unavailable = true;
                return null;
            }
        }
    }

    private static Page.PdfOptions buildPdfOptions(String paperSize, String orientation) {
        boolean landscape = "LANDSCAPE".equalsIgnoreCase(orientation);
        Page.PdfOptions opts = new Page.PdfOptions()
            .setPrintBackground(true)
            .setLandscape(landscape);

        String size = paperSize == null ? "A4" : paperSize.trim().toUpperCase();
        switch (size) {
            case "A5" -> opts.setFormat("A5");
            case "LETTER" -> opts.setFormat("Letter");
            case "LEGAL" -> opts.setFormat("Legal");
            case "THERMAL_80MM" -> opts.setWidth("80mm").setHeight("297mm");
            case "THERMAL_58MM" -> opts.setWidth("58mm").setHeight("297mm");
            default -> opts.setFormat("A4");
        }
        return opts;
    }

    @PreDestroy
    public void shutdown() {
        synchronized (lifecycleLock) {
            closeResourcesQuietly();
        }
    }

    private void closeResourcesQuietly() {
        if (browser != null) {
            try {
                browser.close();
            } catch (RuntimeException ignored) {
                // Ignore browser shutdown errors during teardown
            }
            browser = null;
        }
        if (playwright != null) {
            try {
                playwright.close();
            } catch (RuntimeException ignored) {
                // Ignore playwright shutdown errors during teardown
            }
            playwright = null;
        }
    }
}
